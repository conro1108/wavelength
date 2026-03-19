package com.wavelength.routes

import com.wavelength.models.AddPromptsRequest
import com.wavelength.plugins.AUTH_JWT
import com.wavelength.services.SessionService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

/**
 * Prompt-specific routes. The main prompt management (add prompts to a session)
 * is also handled in SessionRoutes; this file provides any additional prompt-centric
 * endpoints that might be needed (e.g., listing prompts standalone).
 */
fun Route.promptRoutes(sessionService: SessionService) {
    route("/api/prompts") {

        // GET /api/prompts/:id — fetch single prompt
        get("/{id}") {
            val promptId = call.parameters["id"]
                ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing prompt id"))

            val prompt = sessionService.getPrompt(promptId)
                ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "Prompt not found"))

            call.respond(prompt)
        }
    }
}
