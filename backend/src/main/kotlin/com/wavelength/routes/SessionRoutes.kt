package com.wavelength.routes

import com.wavelength.models.*
import com.wavelength.plugins.AUTH_JWT
import com.wavelength.services.AuthService
import com.wavelength.services.RealtimeService
import com.wavelength.services.SessionService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

fun Route.sessionRoutes(
    sessionService: SessionService,
    authService: AuthService,
    realtimeService: RealtimeService,
) {
    route("/api/sessions") {

        // GET /api/sessions — user's sessions (auth required) (C7)
        authenticate(AUTH_JWT) {
            rateLimit(RateLimitName("general")) {
                get {
                    val principal = call.principal<UserIdPrincipal>()!!
                    val clerkUserId = principal.name

                    val user = sessionService.getUserByClerkId(clerkUserId)
                        ?: return@get call.respond(
                            HttpStatusCode.Unauthorized,
                            mapOf("error" to "User not found — call upsert endpoint first")
                        )

                    val sessions = sessionService.getUserSessions(user.id)
                    call.respond(sessions)
                }
            }
        }

        // POST /api/sessions — create session (auth required)
        authenticate(AUTH_JWT) {
            rateLimit(RateLimitName("general")) {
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

                    val (session, facilitatorParticipant) = sessionService.createSession(
                        name = body.name.trim(),
                        createdByUserId = user.id,
                        anonymous = body.anonymous,
                        timerSeconds = body.timerSeconds,
                        promptRequests = body.prompts,
                        creatorDisplayName = user.displayName,
                    )

                    call.respond(HttpStatusCode.Created, CreateSessionResponse(
                        session = session,
                        participantId = facilitatorParticipant.id,
                    ))
                }
            }
        }

        // GET /api/sessions/:id — session details
        rateLimit(RateLimitName("general")) {
            get("/{id}") {
                val sessionId = call.parameters["id"]
                    ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

                val detail = sessionService.getSessionDetail(sessionId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                call.respond(detail)
            }
        }

        // GET /api/sessions/:id/summary
        rateLimit(RateLimitName("general")) {
            get("/{id}/summary") {
                val sessionId = call.parameters["id"]
                    ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

                val summary = sessionService.getSessionSummary(sessionId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                call.respond(summary)
            }
        }

        // GET /api/sessions/:id/participants (m6)
        rateLimit(RateLimitName("general")) {
            get("/{id}/participants") {
                val sessionId = call.parameters["id"]
                    ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

                val session = sessionService.getSession(sessionId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                val participants = sessionService.getParticipants(session.id)
                call.respond(participants)
            }
        }

        // POST /api/sessions/join — join by code (guest or auth)
        rateLimit(RateLimitName("join")) {
            post("/join") {
                val body = call.receive<JoinSessionRequest>()
                if (body.code.isBlank() || body.displayName.isBlank()) {
                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "code and displayName are required"))
                }

                val session = sessionService.getSessionByCode(body.code)
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found — check the code and try again"))

                if (session.status == "completed") {
                    return@post call.respond(HttpStatusCode.Gone, mapOf("error" to "This session has ended"))
                }

                // Check for duplicate name in session
                val existingParticipants = sessionService.getParticipants(session.id)
                val nameConflict = existingParticipants.any {
                    it.displayName.equals(body.displayName.trim(), ignoreCase = true)
                }
                if (nameConflict) {
                    return@post call.respond(
                        HttpStatusCode.Conflict,
                        mapOf("error" to "Display name '${body.displayName}' is already taken in this session")
                    )
                }

                // Check if the request carries a valid Clerk JWT — if so, join as authenticated user
                val authHeader = call.request.headers["Authorization"]
                val bearerToken = authHeader?.removePrefix("Bearer ")?.takeIf { authHeader.startsWith("Bearer ") }
                val clerkClaims = bearerToken?.let { authService.verifyClerkJwt(it) }
                val authenticatedUser = clerkClaims?.let { sessionService.getUserByClerkId(it.clerkUserId) }

                val participant = if (authenticatedUser != null) {
                    sessionService.createParticipant(
                        sessionId = session.id,
                        userId = authenticatedUser.id,
                        displayName = body.displayName.trim(),
                        isGuest = false,
                    )
                } else {
                    sessionService.createParticipant(
                        sessionId = session.id,
                        userId = null,
                        displayName = body.displayName.trim(),
                        isGuest = true,
                    )
                }

                // Broadcast participant joined to other members
                realtimeService.broadcast(
                    sessionId = session.id,
                    type = "participant_joined",
                    payload = ParticipantJoinedPayload(participant = participant.toPublic()),
                    excludeParticipantId = participant.id,
                )

                call.respond(
                    HttpStatusCode.Created,
                    JoinSessionResponse(
                        participantId = participant.id,
                        participantToken = participant.participantToken ?: "",
                        session = session,
                    )
                )
            }
        }

        // POST /api/sessions/:id/prompts — add prompts (facilitator only)
        authenticate(AUTH_JWT) {
            rateLimit(RateLimitName("general")) {
                post("/{id}/prompts") {
                    val principal = call.principal<UserIdPrincipal>()!!
                    val clerkUserId = principal.name
                    val sessionId = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

                    val session = sessionService.getSession(sessionId)
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                    val user = sessionService.getUserByClerkId(clerkUserId)
                        ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "User not found"))

                    if (session.facilitatorId != user.id) {
                        return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Only the facilitator can add prompts"))
                    }

                    val body = call.receive<AddPromptsRequest>()
                    if (body.prompts.isEmpty()) {
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "At least one prompt is required"))
                    }

                    val prompts = sessionService.addPrompts(sessionId, body.prompts)
                    call.respond(HttpStatusCode.Created, prompts)
                }
            }

            // POST /api/sessions/:id/transfer — transfer facilitator role
            rateLimit(RateLimitName("general")) {
                post("/{id}/transfer") {
                    val principal = call.principal<UserIdPrincipal>()!!
                    val clerkUserId = principal.name
                    val sessionId = call.parameters["id"]
                        ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing session id"))

                    val session = sessionService.getSession(sessionId)
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                    val user = sessionService.getUserByClerkId(clerkUserId)
                        ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "User not found"))

                    if (session.facilitatorId != user.id) {
                        return@post call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Only the current facilitator can transfer control"))
                    }

                    val body = call.receive<TransferFacilitatorRequest>()
                    val newParticipant = sessionService.getParticipant(body.newFacilitatorParticipantId)
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Participant not found"))

                    if (newParticipant.sessionId != sessionId) {
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Participant is not in this session"))
                    }

                    val newFacilitatorUserId = newParticipant.userId
                        ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Cannot transfer facilitator role to a guest"))

                    sessionService.transferFacilitator(sessionId, newFacilitatorUserId)

                    // Fetch the updated user record for display name
                    val newFacilitatorUser = sessionService.getUserById(newFacilitatorUserId)

                    // Broadcast facilitator changed — send userId (for session.facilitatorId) and participantId (for UI)
                    realtimeService.broadcast(
                        sessionId = sessionId,
                        type = "facilitator_changed",
                        payload = FacilitatorChangedPayload(
                            userId = newFacilitatorUserId,
                            participantId = newParticipant.id,
                            displayName = newFacilitatorUser?.displayName ?: newParticipant.displayName,
                        ),
                    )

                    call.respond(HttpStatusCode.OK, mapOf("status" to "ok", "newFacilitatorParticipantId" to newParticipant.id))
                }
            }
        }
    }
}
