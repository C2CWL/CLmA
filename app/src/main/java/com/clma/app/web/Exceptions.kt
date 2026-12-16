package com.clma.app.web

import io.ktor.http.HttpStatusCode

/**
 * Errors raised by the web API handlers. The status-pages plugin turns each one into
 * an `{"error": <message>, "code": <status>}` response with the matching HTTP status.
 */
sealed class ApiException(
    override val message: String,
    val status: HttpStatusCode,
) : RuntimeException(message)

class BadRequestException(message: String) :
    ApiException(message, HttpStatusCode.BadRequest)

class UnauthorizedException(message: String) :
    ApiException(message, HttpStatusCode.Unauthorized)

class ForbiddenException(message: String) :
    ApiException(message, HttpStatusCode.Forbidden)

class NotFoundException(message: String) :
    ApiException(message, HttpStatusCode.NotFound)

class ConflictException(message: String) :
    ApiException(message, HttpStatusCode.Conflict)
