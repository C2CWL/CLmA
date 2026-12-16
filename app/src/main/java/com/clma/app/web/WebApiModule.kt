package com.clma.app.web

import android.content.Context
import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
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
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.plugins.BadRequestException as KtorBadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Date

// These claim values are part of the issued tokens; changing them would log every web client out.
private const val TOKEN_ISSUER = "rikkahub-web"
private const val TOKEN_AUDIENCE = "rikkahub-web-client"
private const val TOKEN_SUBJECT = "web-access"
private const val AUTH_REALM = "rikkahub-web-api"
private const val SESSION_LIFETIME_MS = 24L * 60 * 60 * 1000

/** Installs the JSON /api of the embedded web server: origin checks, password login, JWT auth and all routes. */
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
    val listenerSecret = ByteArray(32).also { SecureRandom().nextBytes(it) }
    fun signingKey(password: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(listenerSecret + password.toByteArray(Charsets.UTF_8))

    fun currentPassword(): String = settingsStore.settingsFlow.value.webServerAccessPassword

    install(ContentNegotiation) { json(JsonInstant) }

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
            realm = AUTH_REALM
            verifier { _ -> jwtVerifier(signingKey(currentPassword())) }
            validate { credential ->
                if (currentPassword().isBlank()) null else JWTPrincipal(credential.payload)
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Unauthorized", 401))
            }
        }
    }

    routing {
        route("/api") {
            post("/auth/token") {
                val password = currentPassword()
                if (password.isBlank()) throw BadRequestException("Access password is not configured")

                val body = call.receive<WebAuthTokenRequest>()
                if (!MessageDigest.isEqual(body.password.toByteArray(Charsets.UTF_8), password.toByteArray(Charsets.UTF_8))) {
                    throw UnauthorizedException("Invalid password")
                }

                call.response.headers.append(HttpHeaders.CacheControl, "no-store")
                val issuedAt = System.currentTimeMillis()
                val expiresAt = issuedAt + SESSION_LIFETIME_MS
                val token = JWT.create()
                    .withIssuer(TOKEN_ISSUER)
                    .withAudience(TOKEN_AUDIENCE)
                    .withSubject(TOKEN_SUBJECT)
                    .withIssuedAt(Date(issuedAt))
                    .withExpiresAt(Date(expiresAt))
                    .sign(Algorithm.HMAC256(signingKey(password)))
                call.respond(WebAuthTokenResponse(token, expiresAt))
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

private fun jwtVerifier(secret: ByteArray): JWTVerifier =
    JWT.require(Algorithm.HMAC256(secret))
        .withIssuer(TOKEN_ISSUER)
        .withAudience(TOKEN_AUDIENCE)
        .withSubject(TOKEN_SUBJECT)
        .build()
