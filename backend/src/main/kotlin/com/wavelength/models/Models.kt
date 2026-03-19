package com.wavelength.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// ─── Database models ───────────────────────────────────────────────────────────

@Serializable
data class User(
    val id: String,
    @SerialName("clerk_id") val clerkId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class Session(
    val id: String,
    val code: String,
    val name: String,
    @SerialName("created_by") val createdBy: String,
    @SerialName("facilitator_id") val facilitatorId: String,
    val status: String,               // lobby | active | completed
    val anonymous: Boolean,
    @SerialName("current_round_id") val currentRoundId: String? = null,
    @SerialName("timer_seconds") val timerSeconds: Int? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class Prompt(
    val id: String,
    @SerialName("session_id") val sessionId: String,
    @SerialName("order_num") val orderNum: Int,
    @SerialName("left_label") val leftLabel: String,
    @SerialName("right_label") val rightLabel: String,
)

@Serializable
data class Round(
    val id: String,
    @SerialName("session_id") val sessionId: String,
    @SerialName("prompt_id") val promptId: String,
    val status: String,               // pending | active | revealed
    @SerialName("started_at") val startedAt: String? = null,
    @SerialName("revealed_at") val revealedAt: String? = null,
)

@Serializable
data class Participant(
    val id: String,
    @SerialName("session_id") val sessionId: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("display_name") val displayName: String,
    @SerialName("is_guest") val isGuest: Boolean,
    @SerialName("joined_at") val joinedAt: String? = null,
    @SerialName("participant_token") val participantToken: String? = null,
)

/** Public-safe view of a participant — omits participantToken. Used in API responses and WS broadcasts. */
@Serializable
data class ParticipantPublic(
    val id: String,
    @SerialName("session_id") val sessionId: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("display_name") val displayName: String,
    @SerialName("is_guest") val isGuest: Boolean,
    @SerialName("joined_at") val joinedAt: String? = null,
)

fun Participant.toPublic() = ParticipantPublic(
    id = id,
    sessionId = sessionId,
    userId = userId,
    displayName = displayName,
    isGuest = isGuest,
    joinedAt = joinedAt,
)

@Serializable
data class Response(
    val id: String,
    @SerialName("round_id") val roundId: String,
    @SerialName("participant_id") val participantId: String,
    val value: Double,
    @SerialName("submitted_at") val submittedAt: String? = null,
)

// ─── REST request/response bodies ─────────────────────────────────────────────

@Serializable
data class CreateSessionRequest(
    val name: String,
    val anonymous: Boolean = false,
    val timerSeconds: Int? = null,
    val prompts: List<CreatePromptRequest> = emptyList(),
)

@Serializable
data class CreatePromptRequest(
    val leftLabel: String,
    val rightLabel: String,
    val orderNum: Int,
)

@Serializable
data class CreateSessionResponse(
    val session: Session,
    val participantId: String,
)

@Serializable
data class JoinSessionRequest(
    val code: String,
    val displayName: String,
    val userId: String? = null,       // set by backend after auth, not client
)

@Serializable
data class JoinSessionResponse(
    val participantId: String,
    val participantToken: String,
    val session: Session,
)

@Serializable
data class AddPromptsRequest(
    val prompts: List<CreatePromptRequest>,
)

@Serializable
data class TransferFacilitatorRequest(
    val newFacilitatorParticipantId: String,
)

@Serializable
data class UpsertUserRequest(
    val displayName: String,
    val avatarUrl: String? = null,
)

@Serializable
data class WsTicketRequest(
    val participantId: String? = null,  // for guest ticket endpoint
)

@Serializable
data class WsTicketResponse(
    val ticket: String,
    val expiresInSeconds: Int,
)

@Serializable
data class HealthResponse(
    val status: String,
    val supabase: String,
)

@Serializable
data class SessionDetailResponse(
    val session: Session,
    val prompts: List<Prompt>,
    val participants: List<ParticipantPublic>,
    val currentRound: Round? = null,
    val responseCount: Int = 0,
)

@Serializable
data class RoundStats(
    val average: Double,
    val spread: Double,
    val spreadLabel: String,
    val min: Double,
    val max: Double,
    val totalResponses: Int,
    val abstainedCount: Int,
)

@Serializable
data class RevealedResponse(
    val id: String,
    val participantId: String,
    val displayName: String?,        // null in anonymous mode
    val value: Double,
)

@Serializable
data class SessionSummaryResponse(
    val session: Session,
    val rounds: List<RoundSummary>,
    val mostAlignedPrompt: Prompt? = null,
    val mostDivisivePrompt: Prompt? = null,
)

@Serializable
data class RoundSummary(
    val round: Round,
    val prompt: Prompt,
    val stats: RoundStats? = null,
    val responses: List<RevealedResponse> = emptyList(),
)

// ─── WebSocket event models ────────────────────────────────────────────────────

@Serializable
data class WsMessage(
    val type: String,
    val payload: JsonElement,
)

// Server → Client payloads

@Serializable
data class StateSnapshotPayload(
    val session: Session,
    val round: Round? = null,
    val prompt: Prompt? = null,
    val participants: List<ParticipantPublic>,
    val responseCount: Int,
    val totalParticipants: Int,
)

@Serializable
data class ParticipantJoinedPayload(
    val participant: ParticipantPublic,
)

@Serializable
data class RoundStartedPayload(
    val roundId: String,
    val prompt: Prompt,
    val timerSeconds: Int? = null,
)

@Serializable
data class ResponseCountPayload(
    val count: Int,
    val total: Int,
)

@Serializable
data class RoundRevealedPayload(
    val roundId: String,
    val responses: List<RevealedResponse>,
    val stats: RoundStats,
)

@Serializable
data class FacilitatorChangedPayload(
    val userId: String,
    val participantId: String,
    val displayName: String,
)

@Serializable
data class SessionEndedPayload(
    val sessionId: String,
)

@Serializable
data class ErrorPayload(
    val message: String,
    val code: String,
)

// Client → Server payloads

@Serializable
data class SubmitResponsePayload(
    val roundId: String,
    val value: Double,
)

@Serializable
data class AdvanceRoundPayload(
    val promptId: String? = null,    // optional: specify which prompt; if null, takes next by orderNum
)

// ─── Internal WS ticket ───────────────────────────────────────────────────────

data class WsTicket(
    val ticket: String,
    val participantId: String,
    val userId: String?,              // null for guests
    val sessionId: String,
    val expiresAt: Long,              // epoch millis
)
