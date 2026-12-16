package com.clma.search

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/** Canned HTTP answer for provider tests. */
internal data class Canned(val code: Int = 200, val body: String = "{}", val message: String = "Msg")

/** Records what a provider sent and replays canned answers; restores the real client afterwards. */
internal class FakeSearchHttp(private val answer: (Request) -> Canned) {
    val requests = mutableListOf<Request>()

    fun exercise(block: suspend FakeSearchHttp.() -> Unit) {
        val saved = SearchService.httpClient
        SearchService.httpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val canned = answer(request)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(canned.code)
                .message(canned.message)
                .body(canned.body.toResponseBody())
                .build()
        }.build()
        try {
            runBlocking { block() }
        } finally {
            SearchService.httpClient = saved
        }
    }

    val last: Request get() = requests.last()
}

internal fun Request.bodyText(): String = Buffer().also { body!!.writeTo(it) }.readUtf8()

internal fun Request.bodyJson(): JsonObject = Json.parseToJsonElement(bodyText()).jsonObject
