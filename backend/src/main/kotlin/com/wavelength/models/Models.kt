package com.wavelength.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// ─── Database models ───────────────────────────────────────────────────────────

@Serializable
data class User(
    val id: String,
    val clerk_id: String,
    val display_name: String,
    val avatar_url: String? = null,
    val created_at: String? = null,
)

@Serializable
data class Session(
    val id: String,
    val code: String,
    val name: String,
    val created_by: String,
    val facilitator_id: String,
    val status: String,               // lobby | active | completed
    val anonymous: Boolean,
    val current_round_id: String? = null,
    val timer_seconds: Int? = null,
    val created_at: String? = null,
)

@Serializable
data class Prompt(
    val id: String,
    val session_id: String,
    val order_num: Int,
    val left_label: String,
    val right_label: String,
)

@Serializable
data class Round(
    val id: String,
    val session_id: String,
    val prompt_id: String,
    val status: String,               // pending | active | revealed
    val started_at: String? = null,
    val revealed_at: String? = null,
)

@Serializable
data class Participant(
    val id: String,
    val session_id: String,
    val user_id: String? = null,
    val display_name: String,
    val is_guest: Boolean,
    val joined_at: String? = null,
)

@Serializable
data class Response(
    val id: String,
    val round_id: String,
    val participant_id: String,
    val value: Double,
    val submitted_at: String? = null,
)

// ─── REST request/response bodies ─────────────────────────────────────────────

@Serializable
data class CreateSessionRequest(
    val name: String,
    val anonymous: Boolean = false,
    val timer_seconds: Int? = null,
    val prompts: List<CreatePromptRequest> = emptyList(),
)

@Serializable
data class CreatePromptRequest(
    val left_label: String,
    val right_label: String,
    val order_num: Int,
)

@Serializable
data class JoinSessionRequest(
    val code: String,
    val display_name: String,
    val user_id: String? = null,       // set by backend after auth, not client
)

@Serializable
data class JoinSessionResponse(
    val participant_id: String,
    val session_id: String,
    val session_name: String,
    val session_status: String,
)

@Serializable
data class AddPromptsRequest(
    val prompts: List<CreatePromptRequest>,
)

@Serializable
data class TransferFacilitatorRequest(
    val new_facilitator_participant_id: String,
)

@Serializable
data class WsTicketRequest(
    val participant_id: String? = null,  // for guest ticket endpoint
)

@Serializable
data class WsTicketResponse(
    val ticket: String,
    val expires_in_seconds: Int,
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
    val participants: List<Participant>,
    val current_round: Round? = null,
    val response_count: Int = 0,
)

@Serializable
data class RoundStats(
    val average: Double,
    val spread: Double,
    val min: Double,
    val max: Double,
    val total_responses: Int,
    val abstained_count: Int,
)

@Serializable
data class RevealedResponse(
    val participant_id: String,
    val display_name: String?,        // null in anonymous mode
    val value: Double,
)

@Serializable
data class SessionSummaryResponse(
    val session: Session,
    val rounds: List<RoundSummary>,
    val most_aligned_prompt: Prompt? = null,
    val most_divisive_prompt: Prompt? = null,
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
    val participants: List<Participant>,
    val response_count: Int,
    val total_participants: Int,
)

@Serializable
data class ParticipantJoinedPayload(
    val participant: Participant,
)

@Serializable
data class RoundStartedPayload(
    val round_id: String,
    val prompt: Prompt,
    val timer_seconds: Int? = null,
)

@Serializable
data class ResponseCountPayload(
    val count: Int,
    val total: Int,
)

@Serializable
data class RoundRevealedPayload(
    val round_id: String,
    val responses: List<RevealedResponse>,
    val stats: RoundStats,
)

@Serializable
data class FacilitatorChangedPayload(
    val participant_id: String,
    val display_name: String,
)

@Serializable
data class SessionEndedPayload(
    val session_id: String,
)

@Serializable
data class ErrorPayload(
    val message: String,
    val code: String,
)

// Client → Server payloads

@Serializable
data class SubmitResponsePayload(
    val round_id: String,
    val value: Double,
)

@Serializable
data class AdvanceRoundPayload(
    val prompt_id: String? = null,    // optional: specify which prompt; if null, takes next by order_num
)

// ─── Internal WS ticket ───────────────────────────────────────────────────────

data class WsTicket(
    val ticket: String,
    val participantId: String,
    val userId: String?,              // null for guests
    val sessionId: String,
    val expiresAt: Long,              // epoch millis
)
