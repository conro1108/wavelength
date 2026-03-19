package com.wavelength.routes

import com.wavelength.models.*
import com.wavelength.plugins.AUTH_JWT
import com.wavelength.services.AuthService
import com.wavelength.services.RealtimeService
import com.wavelength.services.SessionService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Route.sessionRoutes(
    sessionService: SessionService,
    authService: AuthService,
    realtimeService: RealtimeService,
) {
    route("/api/sessions") {

        // POST /api/sessions — create session (auth required)
        authenticate(AUTH_JWT) {
            post {
                val principal = call.principal<UserIdPrincipal>()!!
                val clerkUserId = principal.name

                val body = call.receive<CreateSessionRequest>()
                if (body.name.isBlank()) {
                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Session name is required"))
                }

                val user = sessionService.getUserByClerkId(clerkUserId)
                    ?: return@post call.respond(
                        HttpStatusCode.Unauthorized,
                        mapOf("error" to "User not found — call upsert endpoint first")
                    )

                val session = sessionService.createSession(
                    name = body.name.trim(),
                    createdByUserId = user.id,
                    anonymous = body.anonymous,
                    timerSeconds = body.timer_seconds,
                    promptRequests = body.prompts,
                )

                call.respond(HttpStatusCode.Created, session)
            }
        }

        // GET /api/sessions/:id — session details
        get("/{id}") {
            val sessionId = call.parameters["id"]
                ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

            val detail = sessionService.getSessionDetail(sessionId)
                ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

            call.respond(detail)
        }

        // GET /api/sessions/:id/summary
        get("/{id}/summary") {
            val sessionId = call.parameters["id"]
                ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

            val summary = sessionService.getSessionSummary(sessionId)
                ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

            call.respond(summary)
        }

        // POST /api/sessions/join — join by code (guest or auth)
        post("/join") {
            val body = call.receive<JoinSessionRequest>()
            if (body.code.isBlank() || body.display_name.isBlank()) {
                return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "code and display_name are required"))
            }

            val session = sessionService.getSessionByCode(body.code)
                ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found — check the code and try again"))

            if (session.status == "completed") {
                return@post call.respond(HttpStatusCode.Gone, mapOf("error" to "This session has ended"))
            }

            // Check for duplicate name in session
            val existingParticipants = sessionService.getParticipants(session.id)
            val nameConflict = existingParticipants.any {
                it.display_name.equals(body.display_name.trim(), ignoreCase = true)
            }
            if (nameConflict) {
                return@post call.respond(
                    HttpStatusCode.Conflict,
                    mapOf("error" to "Display name '${body.display_name}' is already taken in this session")
                )
            }

            val participant = sessionService.createParticipant(
                sessionId = session.id,
                userId = null,
                displayName = body.display_name.trim(),
                isGuest = true,
            )

            // Broadcast participant joined to other members
            realtimeService.broadcast(
                sessionId = session.id,
                type = "participant_joined",
                payload = ParticipantJoinedPayload(participant = participant),
                excludeParticipantId = participant.id,
            )

            call.respond(
                HttpStatusCode.Created,
                JoinSessionResponse(
                    participant_id = participant.id,
                    session_id = session.id,
                    session_name = session.name,
                    session_status = session.status,
                )
            )
        }

        // POST /api/sessions/:id/prompts — add prompts (facilitator only)
        authenticate(AUTH_JWT) {
            post("/{id}/prompts") {
                val principal = call.principal<UserIdPrincipal>()!!
                val clerkUserId = principal.name
                val sessionId = call.parameters["id"]
                    ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

                val session = sessionService.getSession(sessionId)
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                val user = sessionService.getUserByClerkId(clerkUserId)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "User not found"))

                if (session.facilitator_id != user.id) {
                    return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Only the facilitator can add prompts"))
                }

                val body = call.receive<AddPromptsRequest>()
                if (body.prompts.isEmpty()) {
                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "At least one prompt is required"))
                }

                val prompts = sessionService.addPrompts(sessionId, body.prompts)
                call.respond(HttpStatusCode.Created, prompts)
            }

            // POST /api/sessions/:id/transfer — transfer facilitator role
            post("/{id}/transfer") {
                val principal = call.principal<UserIdPrincipal>()!!
                val clerkUserId = principal.name
                val sessionId = call.parameters["id"]
                    ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

                val session = sessionService.getSession(sessionId)
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                val user = sessionService.getUserByClerkId(clerkUserId)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "User not found"))

                if (session.facilitator_id != user.id) {
                    return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Only the current facilitator can transfer control"))
                }

                val body = call.receive<TransferFacilitatorRequest>()
                val newParticipant = sessionService.getParticipant(body.new_facilitator_participant_id)
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Participant not found"))

                if (newParticipant.session_id != sessionId) {
                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Participant is not in this session"))
                }

                val newFacilitatorUserId = newParticipant.user_id
                    ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Cannot transfer facilitator role to a guest"))

                sessionService.transferFacilitator(sessionId, newFacilitatorUserId)

                // Broadcast facilitator changed
                realtimeService.broadcast(
                    sessionId = sessionId,
                    type = "facilitator_changed",
                    payload = FacilitatorChangedPayload(
                        participant_id = newParticipant.id,
                        display_name = newParticipant.display_name,
                    ),
                )

                call.respond(HttpStatusCode.OK, mapOf("status" to "ok", "new_facilitator_participant_id" to newParticipant.id))
            }
        }
    }
}
