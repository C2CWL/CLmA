package com.clma.app.web

import android.content.Context
import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.HttpHeaders
import io.ktor.server.plugins.BadRequestException as KtorBadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.files.FilesManager
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.FolderRepository
import com.clma.app.service.ChatService
import com.clma.app.utils.JsonInstant
import com.clma.app.web.dto.ErrorResponse
import com.clma.app.web.dto.WebAuthTokenRequest
import com.clma.app.web.dto.WebAuthTokenResponse
import com.clma.app.web.routes.aiIconRoutes
import com.clma.app.web.routes.assetsRoutes
import com.clma.app.web.routes.conversationRoutes
import com.clma.app.web.routes.eventsRoutes
import com.clma.app.web.routes.filesRoutes
import com.clma.app.web.routes.folderRoutes
import com.clma.app.web.routes.settingsRoutes
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Date

private const val WEB_JWT_ISSUER = "rikkahub-web"
private const val WEB_JWT_AUDIENCE = "rikkahub-web-client"
private const val WEB_JWT_SUBJECT = "web-access"
private const val WEB_SESSION_TTL_SECONDS = 24 * 60 * 60
private const val WEB_AUTH_REALM = "rikkahub-web-api"

internal fun Application.configureWebApi(
    context: Context,
    chatService: ChatService,
    conversationRepo: ConversationRepository,
    folderRepo: FolderRepository,
    settingsStore: SettingsStore,
    filesManager: FilesManager,
    port: Int,
) {
    // Bind tokens to this listener and its configured password, without using the password alone as a signing key.
    val instanceKey = ByteArray(32).also(SecureRandom()::nextBytes)
    fun signingKey(password: String): ByteArray = MessageDigest.getInstance("SHA-256")
        .digest(instanceKey + password.toByteArray(Charsets.UTF_8))

    install(ContentNegotiation) {
        json(JsonInstant)
    }

    install(StatusPages) {
        status(HttpStatusCode.NotFound) { call, status ->
            call.respond(status, ErrorResponse("Not Found", status.value))
        }
        exception<ApiException> { call, cause ->
            call.respond(cause.status, ErrorResponse(cause.message, cause.status.value))
        }
        exception<KtorBadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid request", 400))
        }
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid request", 400))
        }
    }

    intercept(ApplicationCallPipeline.Plugins) {
        call.response.headers.append("Referrer-Policy", "no-referrer")
        val host = call.request.headers[HttpHeaders.Host]
        val origin = call.request.headers[HttpHeaders.Origin]
        if (!allowsWebRequest(port, host, origin)) {
            call.respond(HttpStatusCode.Forbidden, ErrorResponse("Invalid request origin", 403))
            finish()
        }
    }

    install(Authentication) {
        jwt("auth-jwt") {
            realm = WEB_AUTH_REALM
            verifier { _ ->
                buildWebJwtVerifier(signingKey(settingsStore.settingsFlow.value.webServerAccessPassword))
            }
            validate { credential ->
                if (settingsStore.settingsFlow.value.webServerAccessPassword.isBlank()) null
                else io.ktor.server.auth.jwt.JWTPrincipal(credential.payload)
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Unauthorized", 401))
            }
        }
    }

    routing {
        route("/api") {
            post("/auth/token") {
                val accessPassword = settingsStore.settingsFlow.value.webServerAccessPassword
                if (accessPassword.isBlank()) {
                    throw BadRequestException("Access password is not configured")
                }

                val request = call.receive<WebAuthTokenRequest>()
                if (!secureEquals(request.password, accessPassword)) {
                    throw UnauthorizedException("Invalid password")
                }

                call.response.headers.append(HttpHeaders.CacheControl, "no-store")
                val now = System.currentTimeMillis()
                val expiresAt = now + WEB_SESSION_TTL_SECONDS * 1000L
                call.respond(WebAuthTokenResponse(createWebJwt(signingKey(accessPassword), now, expiresAt), expiresAt))
            }

            aiIconRoutes(context)
            authenticate("auth-jwt") {
                conversationRoutes(chatService, conversationRepo, folderRepo, settingsStore, filesManager, context.filesDir)
                folderRoutes(chatService, folderRepo, settingsStore)
                eventsRoutes(chatService, conversationRepo, folderRepo, settingsStore)
                settingsRoutes(settingsStore)
                filesRoutes(filesManager, context, conversationRepo, settingsStore)
                assetsRoutes(context)
            }
        }
    }
}

private fun createWebJwt(secret: ByteArray, now: Long, expiresAt: Long): String {
    return JWT.create()
        .withIssuer(WEB_JWT_ISSUER)
        .withAudience(WEB_JWT_AUDIENCE)
        .withSubject(WEB_JWT_SUBJECT)
        .withIssuedAt(Date(now))
        .withExpiresAt(Date(expiresAt))
        .sign(Algorithm.HMAC256(secret))
}

private fun buildWebJwtVerifier(secret: ByteArray): JWTVerifier {
    return JWT.require(Algorithm.HMAC256(secret))
        .withIssuer(WEB_JWT_ISSUER)
        .withAudience(WEB_JWT_AUDIENCE)
        .withSubject(WEB_JWT_SUBJECT)
        .build()
}

private fun secureEquals(left: String, right: String): Boolean {
    return MessageDigest.isEqual(left.toByteArray(Charsets.UTF_8), right.toByteArray(Charsets.UTF_8))
}
