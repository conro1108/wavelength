package com.wavelength.routes

import com.wavelength.models.*
import com.wavelength.plugins.AUTH_JWT
import com.wavelength.services.AuthService
import com.wavelength.services.RealtimeService
import com.wavelength.services.RoundService
import com.wavelength.services.SessionService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.channels.consumeEach
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("WebSocketRoutes")

private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
    explicitNulls = false
}

fun Route.wsTicketRoutes(
    authService: AuthService,
    sessionService: SessionService,
) {
    route("/api/ws-ticket") {

        // POST /api/ws-ticket — exchange JWT for WS ticket (authenticated users)
        authenticate(AUTH_JWT) {
            rateLimit(RateLimitName("general")) {
                post {
                    val principal = call.principal<UserIdPrincipal>()!!
                    val clerkUserId = principal.name

                    // Expect sessionId in the request body
                    val body = try {
                        call.receive<JsonObject>()
                    } catch (e: Exception) {
                        return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Request body must include sessionId"))
                    }

                    val sessionId = body["sessionId"]?.jsonPrimitive?.content
                        ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "sessionId is required"))

                    val session = sessionService.getSession(sessionId)
                        ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))

                    val user = sessionService.getUserByClerkId(clerkUserId)
                        ?: return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "User not found — ensure user is registered"))

                    // Find the participant record for this user in this session
                    val participant = sessionService.getParticipantByUserId(sessionId, user.id)
                        ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "User is not a participant in this session"))

                    val ticket = authService.issueAuthTicket(
                        participantId = participant.id,
                        userId = user.id,
                        sessionId = sessionId,
                    )

                    call.respond(WsTicketResponse(ticket = ticket.ticket, expiresInSeconds = 30))
                }
            }
        }

        // POST /api/ws-ticket/guest — get WS ticket for guest (M1: require participantToken)
        rateLimit(RateLimitName("join")) {
            post("/guest") {
                val body = try {
                    call.receive<JsonObject>()
                } catch (e: Exception) {
                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Request body must include participantId and participantToken"))
                }

                val participantId = body["participantId"]?.jsonPrimitive?.content
                    ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "participantId is required"))

                val participantToken = body["participantToken"]?.jsonPrimitive?.content
                    ?: return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "participantToken is required"))

                val participant = sessionService.getParticipant(participantId)
                    ?: return@post call.respond(HttpStatusCode.NotFound, mapOf("error" to "Participant not found"))

                // Validate participantToken matches (M1)
                if (participant.participantToken != participantToken) {
                    return@post call.respond(HttpStatusCode.Unauthorized, mapOf("error" to "Invalid participant token"))
                }

                if (!participant.isGuest) {
                    return@post call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Use the authenticated ticket endpoint for non-guest participants"))
                }

                val ticket = authService.issueGuestTicket(
                    participantId = participantId,
                    sessionId = participant.sessionId,
                )

                call.respond(WsTicketResponse(ticket = ticket.ticket, expiresInSeconds = 30))
            }
        }
    }
}

fun Route.webSocketRoutes(
    authService: AuthService,
    sessionService: SessionService,
    roundService: RoundService,
    realtimeService: RealtimeService,
) {
    webSocket("/api/sessions/{id}/ws") {
        val sessionId = call.parameters["id"]
        if (sessionId == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Missing session id"))
            return@webSocket
        }

        val ticket = call.request.queryParameters["ticket"]
        if (ticket == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Missing ticket parameter"))
            return@webSocket
        }

        // Validate and consume the ticket
        val wsTicket = authService.consumeTicket(ticket)
        if (wsTicket == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid or expired ticket"))
            return@webSocket
        }

        if (wsTicket.sessionId != sessionId) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Ticket is not valid for this session"))
            return@webSocket
        }

        val participantId = wsTicket.participantId

        val session = sessionService.getSession(sessionId)
        if (session == null) {
            close(CloseReason(CloseReason.Codes.NORMAL, "Session not found"))
            return@webSocket
        }

        // Register the connection
        realtimeService.registerConnection(sessionId, participantId, this)

        try {
            // Send state snapshot immediately on connect
            sendStateSnapshot(session, participantId, sessionService, realtimeService)

            // Process incoming messages
            incoming.consumeEach { frame ->
                if (frame is Frame.Text) {
                    val text = frame.readText()
                    handleClientMessage(
                        text = text,
                        sessionId = sessionId,
                        participantId = participantId,
                        userId = wsTicket.userId,
                        sessionService = sessionService,
                        roundService = roundService,
                        realtimeService = realtimeService,
                    )
                }
            }
        } catch (e: Exception) {
            log.warn("WebSocket error for participant $participantId in session $sessionId: ${e.message}")
        } finally {
            realtimeService.removeConnection(sessionId, participantId)
        }
    }
}

private suspend fun DefaultWebSocketServerSession.sendStateSnapshot(
    session: com.wavelength.models.Session,
    participantId: String,
    sessionService: SessionService,
    realtimeService: RealtimeService,
) {
    val currentRound = session.currentRoundId?.let { sessionService.getRound(it) }
    val currentPrompt = currentRound?.let { sessionService.getPrompt(it.promptId) }
    val participants = sessionService.getParticipants(session.id)
    val responseCount = if (currentRound != null && currentRound.status == "active") {
        sessionService.getResponseCount(currentRound.id)
    } else 0

    realtimeService.sendToParticipant(
        sessionId = session.id,
        participantId = participantId,
        type = "state_snapshot",
        payload = StateSnapshotPayload(
            session = session,
            round = currentRound,
            prompt = currentPrompt,
            participants = participants,
            responseCount = responseCount,
            totalParticipants = participants.size,
        ),
    )
}

private suspend fun handleClientMessage(
    text: String,
    sessionId: String,
    participantId: String,
    userId: String?,
    sessionService: SessionService,
    roundService: RoundService,
    realtimeService: RealtimeService,
) {
    val message = try {
        json.parseToJsonElement(text).jsonObject
    } catch (e: Exception) {
        log.warn("Failed to parse WS message from $participantId: $text")
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = "Invalid message format", code = "PARSE_ERROR")
        )
        return
    }

    val type = message["type"]?.jsonPrimitive?.content
    val payload = message["payload"]?.jsonObject ?: JsonObject(emptyMap())

    when (type) {
        "submit_response" -> handleSubmitResponse(payload, sessionId, participantId, sessionService, roundService, realtimeService)
        "advance_round" -> handleAdvanceRound(payload, sessionId, participantId, userId, sessionService, roundService, realtimeService)
        "reveal" -> handleReveal(payload, sessionId, participantId, userId, sessionService, roundService, realtimeService)
        "end_session" -> handleEndSession(sessionId, participantId, userId, sessionService, roundService, realtimeService)
        else -> {
            realtimeService.sendToParticipant(
                sessionId, participantId, "error",
                ErrorPayload(message = "Unknown event type: $type", code = "UNKNOWN_EVENT")
            )
        }
    }
}

private suspend fun handleSubmitResponse(
    payload: JsonObject,
    sessionId: String,
    participantId: String,
    sessionService: SessionService,
    roundService: RoundService,
    realtimeService: RealtimeService,
) {
    val roundId = payload["roundId"]?.jsonPrimitive?.content
    val value = payload["value"]?.jsonPrimitive?.content?.toDoubleOrNull()

    if (roundId == null || value == null) {
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = "submit_response requires roundId and value", code = "INVALID_PAYLOAD")
        )
        return
    }

    if (value < 0.0 || value > 1.0) {
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = "value must be between 0.0 and 1.0", code = "INVALID_VALUE")
        )
        return
    }

    try {
        roundService.submitResponse(sessionId, roundId, participantId, value)
    } catch (e: Exception) {
        log.warn("submit_response failed for $participantId: ${e.message}")
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = e.message ?: "Failed to submit response", code = "SUBMIT_ERROR")
        )
    }
}

private suspend fun handleAdvanceRound(
    payload: JsonObject,
    sessionId: String,
    participantId: String,
    userId: String?,
    sessionService: SessionService,
    roundService: RoundService,
    realtimeService: RealtimeService,
) {
    val session = sessionService.getSession(sessionId) ?: return

    if (!isFacilitator(session, userId)) {
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = "Only the facilitator can advance rounds", code = "FORBIDDEN")
        )
        return
    }

    try {
        roundService.advanceRound(session, participantId)
    } catch (e: Exception) {
        log.warn("advance_round failed: ${e.message}")
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = e.message ?: "Failed to advance round", code = "ADVANCE_ERROR")
        )
    }
}

private suspend fun handleReveal(
    payload: JsonObject,
    sessionId: String,
    participantId: String,
    userId: String?,
    sessionService: SessionService,
    roundService: RoundService,
    realtimeService: RealtimeService,
) {
    val session = sessionService.getSession(sessionId) ?: return

    if (!isFacilitator(session, userId)) {
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = "Only the facilitator can reveal rounds", code = "FORBIDDEN")
        )
        return
    }

    val currentRoundId = session.currentRoundId
    if (currentRoundId == null) {
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = "No active round to reveal", code = "NO_ACTIVE_ROUND")
        )
        return
    }

    try {
        roundService.revealRound(session, currentRoundId)
    } catch (e: Exception) {
        log.warn("reveal failed: ${e.message}")
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = e.message ?: "Failed to reveal round", code = "REVEAL_ERROR")
        )
    }
}

private suspend fun handleEndSession(
    sessionId: String,
    participantId: String,
    userId: String?,
    sessionService: SessionService,
    roundService: RoundService,
    realtimeService: RealtimeService,
) {
    val session = sessionService.getSession(sessionId) ?: return

    if (!isFacilitator(session, userId)) {
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = "Only the facilitator can end the session", code = "FORBIDDEN")
        )
        return
    }

    try {
        roundService.endSession(session)
    } catch (e: Exception) {
        log.warn("end_session failed: ${e.message}")
        realtimeService.sendToParticipant(
            sessionId, participantId, "error",
            ErrorPayload(message = e.message ?: "Failed to end session", code = "END_SESSION_ERROR")
        )
    }
}

/**
 * Checks whether the given userId corresponds to the session's facilitator.
 * Guest users (userId == null) can never be facilitators.
 */
private fun isFacilitator(session: com.wavelength.models.Session, userId: String?): Boolean {
    if (userId == null) return false
    return session.facilitatorId == userId
}
