package com.wavelength.routes

import com.wavelength.models.HealthResponse
import com.wavelength.services.SessionService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Route.healthRoutes(sessionService: SessionService) {
    get("/health") {
        val supabaseOk = sessionService.healthCheck()
        val response = HealthResponse(
            status = if (supabaseOk) "ok" else "degraded",
            supabase = if (supabaseOk) "ok" else "error",
        )
        val status = if (supabaseOk) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable
        call.respond(status, response)
    }
}
