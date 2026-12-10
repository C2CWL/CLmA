// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/x-research.ts, server/routes/x-research.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.connections

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal object BotXResearch {
    val names = com.clma.app.data.ai.tools.RetiredChatToolIds.xSourceNames
    private val api = "https://api.x.com/2/".toHttpUrl()
    private val handlePattern = Regex("[A-Za-z0-9_]{1,15}")
    private val idPattern = Regex("[0-9]{1,20}")
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(20, TimeUnit.SECONDS).build()

    suspend fun research(name: String, input: String, token: String): JsonObject = withContext(Dispatchers.IO) {
        val fields = mapOf("tweet.fields" to "author_id,created_at", "expansions" to "author_id")
        val response = when (name) {
            "x_search" -> {
                require(input.length in 1..512)
                get(token, "tweets/search/recent", fields + mapOf("query" to input, "max_results" to "10"))
            }
            "x_post" -> {
                val id = if (idPattern.matches(input)) input else {
                    val url = input.toHttpUrl()
                    require(url.isHttps && url.host in setOf("x.com", "www.x.com", "twitter.com", "www.twitter.com"))
                    url.pathSegments.let { parts ->
                        require(
                            (parts.size == 3 && parts[1] == "status") ||
                                (parts.size == 4 && parts.take(3) == listOf("i", "web", "status"))
                        )
                        parts.last()
                    }
                }
                require(idPattern.matches(id))
                get(token, "tweets/$id", fields)
            }
            else -> {
                val handle = input.removePrefix("@")
                require(handlePattern.matches(handle))
                val profile = get(token, "users/by/username/$handle", mapOf("user.fields" to "description,public_metrics"))
                val user = profile["data"] as? JsonObject ?: throw ConnectionFailure("x_result_unavailable")
                if (name == "x_profile") return@withContext buildJsonObject {
                    put("sources", buildJsonArray {
                        add(buildJsonObject {
                            put("url", "https://x.com/$handle")
                            put("title", user["name"].text().take(150))
                            put("author", "@$handle")
                            put("text", user["description"].text().take(1000))
                            user["public_metrics"]?.let { put("metrics", it) }
                        })
                    })
                }
                val id = user["id"].text()
                require(idPattern.matches(id))
                get(token, "users/$id/tweets", fields + ("max_results" to "10"))
            }
        }
        val posts = when (val data = response["data"]) {
            is JsonArray -> data.filterIsInstance<JsonObject>()
            is JsonObject -> listOf(data)
            else -> emptyList()
        }
        val users = ((response["includes"] as? JsonObject)?.get("users") as? JsonArray)
            .orEmpty().filterIsInstance<JsonObject>().associateBy { it["id"].text() }
        buildJsonObject {
            put("sources", buildJsonArray {
                for (post in posts.take(10)) {
                    val id = post["id"].text()
                    if (!idPattern.matches(id)) continue
                    val handle = users[post["author_id"].text()]?.get("username").text()
                    val verifiedHandle = handle.takeIf(handlePattern::matches)
                    add(buildJsonObject {
                        put("url", "https://x.com/${verifiedHandle ?: "i/web"}/status/$id")
                        put("author", verifiedHandle?.let { "@$it" }.orEmpty())
                        put("date", post["created_at"].text().take(40))
                        put("text", post["text"].text().take(500))
                    })
                }
            })
            if (response["errors"] != null && posts.isEmpty()) put("error", "x_result_unavailable")
            put("more", (response["meta"] as? JsonObject)?.get("next_token") != null)
        }
    }

    private fun get(token: String, path: String, parameters: Map<String, String>): JsonObject {
        val url = api.newBuilder().addPathSegments(path).apply {
            parameters.forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ConnectionFailure("x_http_${response.code}")
            val source = requireNotNull(response.body).source()
            require(!source.request(1_048_577)) { "x_response_too_large" }
            Json.parseToJsonElement(source.readUtf8()).jsonObject
        }
    }

    private fun JsonElement?.text(): String = (this as? JsonPrimitive)?.contentOrNull.orEmpty()
}

internal class ConnectionFailure(val code: String) : Exception()
