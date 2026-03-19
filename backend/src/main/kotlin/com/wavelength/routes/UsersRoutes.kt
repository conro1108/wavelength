package com.wavelength.routes

import com.wavelength.models.UpsertUserRequest
import com.wavelength.plugins.AUTH_JWT
import com.wavelength.services.SessionService
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Route.userRoutes(sessionService: SessionService) {
    route("/api/users") {

        // POST /api/users/me — upsert the authenticated user into the system
        authenticate(AUTH_JWT) {
            rateLimit(RateLimitName("general")) {
                post("/me") {
                    val principal = call.principal<UserIdPrincipal>()!!
                    val clerkId = principal.name

                    val body = call.receive<UpsertUserRequest>()
                    if (body.displayName.isBlank()) {
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "displayName is required"))
                    }

                    val user = sessionService.upsertUser(
                        clerkId = clerkId,
                        displayName = body.displayName.trim(),
                        avatarUrl = body.avatarUrl,
                    )

                    call.respond(HttpStatusCode.OK, user)
                }
            }
        }
    }
}
