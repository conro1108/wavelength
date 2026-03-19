package com.wavelength.services

import com.wavelength.models.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Count
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonNull
import org.slf4j.LoggerFactory
import java.util.UUID

class SessionService(private val supabase: SupabaseClient) {

    private val log = LoggerFactory.getLogger(SessionService::class.java)

    // ─── Sessions ─────────────────────────────────────────────────────────────

    suspend fun createSession(
        name: String,
        createdByUserId: String,
        anonymous: Boolean,
        timerSeconds: Int?,
        promptRequests: List<CreatePromptRequest>,
        creatorDisplayName: String,
    ): Pair<Session, Participant> {
        val code = generateUniqueCode()

        val session = supabase.from("sessions").insert(
            buildJsonObject {
                put("code", code)
                put("name", name)
                put("created_by", createdByUserId)
                put("facilitator_id", createdByUserId)
                put("status", "lobby")
                put("anonymous", anonymous)
                if (timerSeconds != null) put("timer_seconds", timerSeconds)
            }
        ) {
            select()
        }.decodeSingle<Session>()

        // Insert prompts if provided
        if (promptRequests.isNotEmpty()) {
            addPrompts(session.id, promptRequests)
        }

        // Auto-join facilitator as participant (M6)
        val facilitatorParticipant = createParticipant(
            sessionId = session.id,
            userId = createdByUserId,
            displayName = creatorDisplayName,
            isGuest = false,
        )

        return Pair(session, facilitatorParticipant)
    }

    suspend fun getSession(sessionId: String): Session? {
        return try {
            supabase.from("sessions").select {
                filter { eq("id", sessionId) }
            }.decodeSingleOrNull<Session>()
        } catch (e: Exception) {
            log.error("Error fetching session $sessionId: ${e.message}")
            null
        }
    }

    suspend fun getSessionByCode(code: String): Session? {
        return try {
            supabase.from("sessions").select {
                filter { eq("code", code.uppercase()) }
            }.decodeSingleOrNull<Session>()
        } catch (e: Exception) {
            log.error("Error fetching session by code $code: ${e.message}")
            null
        }
    }

    suspend fun getSessionDetail(sessionId: String): SessionDetailResponse? {
        val session = getSession(sessionId) ?: return null
        val prompts = getPrompts(sessionId)
        val participants = getParticipants(sessionId)
        val currentRound = session.currentRoundId?.let { getRound(it) }
        val responseCount = if (currentRound != null && currentRound.status == "active") {
            getResponseCount(currentRound.id)
        } else 0

        return SessionDetailResponse(
            session = session,
            prompts = prompts,
            participants = participants,
            currentRound = currentRound,
            responseCount = responseCount,
        )
    }

    /** Returns sessions where the user is a participant or the creator. */
    suspend fun getUserSessions(userId: String): List<Session> {
        return try {
            // Sessions the user created/facilitates
            val createdSessions = supabase.from("sessions").select {
                filter { eq("created_by", userId) }
                order("created_at", Order.DESCENDING)
            }.decodeList<Session>()

            // Sessions the user joined as a participant (but didn't create)
            val participantSessionIds = supabase.from("participants").select(Columns.list("session_id")) {
                filter { eq("user_id", userId) }
            }.decodeList<Map<String, String>>()
                .mapNotNull { it["session_id"] }
                .filter { sid -> createdSessions.none { it.id == sid } }

            val joinedSessions = if (participantSessionIds.isNotEmpty()) {
                supabase.from("sessions").select {
                    filter { isIn("id", participantSessionIds) }
                    order("created_at", Order.DESCENDING)
                }.decodeList<Session>()
            } else emptyList()

            (createdSessions + joinedSessions).distinctBy { it.id }
        } catch (e: Exception) {
            log.error("Error fetching sessions for user $userId: ${e.message}")
            emptyList()
        }
    }

    suspend fun updateSessionStatus(sessionId: String, status: String) {
        supabase.from("sessions").update(
            buildJsonObject { put("status", status) }
        ) {
            filter { eq("id", sessionId) }
        }
    }

    suspend fun updateCurrentRound(sessionId: String, roundId: String?) {
        supabase.from("sessions").update(
            buildJsonObject {
                if (roundId != null) put("current_round_id", roundId)
                else putJsonNull("current_round_id")
            }
        ) {
            filter { eq("id", sessionId) }
        }
    }

    suspend fun transferFacilitator(sessionId: String, newFacilitatorUserId: String) {
        supabase.from("sessions").update(
            buildJsonObject { put("facilitator_id", newFacilitatorUserId) }
        ) {
            filter { eq("id", sessionId) }
        }
    }

    // ─── Prompts ──────────────────────────────────────────────────────────────

    suspend fun addPrompts(sessionId: String, promptRequests: List<CreatePromptRequest>): List<Prompt> {
        val promptData = promptRequests.map { req ->
            buildJsonObject {
                put("session_id", sessionId)
                put("order_num", req.orderNum)
                put("left_label", req.leftLabel)
                put("right_label", req.rightLabel)
            }
        }
        return supabase.from("prompts").insert(promptData) {
            select()
        }.decodeList<Prompt>()
    }

    suspend fun getPrompts(sessionId: String): List<Prompt> {
        return supabase.from("prompts").select {
            filter { eq("session_id", sessionId) }
            order("order_num", Order.ASCENDING)
        }.decodeList<Prompt>()
    }

    suspend fun getNextPrompt(sessionId: String, currentOrderNum: Int): Prompt? {
        return supabase.from("prompts").select {
            filter {
                eq("session_id", sessionId)
                gt("order_num", currentOrderNum)
            }
            order("order_num", Order.ASCENDING)
            limit(1)
        }.decodeSingleOrNull<Prompt>()
    }

    suspend fun getPrompt(promptId: String): Prompt? {
        return supabase.from("prompts").select {
            filter { eq("id", promptId) }
        }.decodeSingleOrNull<Prompt>()
    }

    // ─── Participants ─────────────────────────────────────────────────────────

    suspend fun createParticipant(
        sessionId: String,
        userId: String?,
        displayName: String,
        isGuest: Boolean,
    ): Participant {
        val token = UUID.randomUUID().toString()
        return supabase.from("participants").insert(
            buildJsonObject {
                put("session_id", sessionId)
                if (userId != null) put("user_id", userId)
                put("display_name", displayName)
                put("is_guest", isGuest)
                put("participant_token", token)
            }
        ) {
            select()
        }.decodeSingle<Participant>()
    }

    suspend fun getParticipant(participantId: String): Participant? {
        return supabase.from("participants").select {
            filter { eq("id", participantId) }
        }.decodeSingleOrNull<Participant>()
    }

    suspend fun getParticipantByUserId(sessionId: String, userId: String): Participant? {
        return supabase.from("participants").select {
            filter {
                eq("session_id", sessionId)
                eq("user_id", userId)
            }
        }.decodeSingleOrNull<Participant>()
    }

    suspend fun getParticipants(sessionId: String): List<ParticipantPublic> {
        return supabase.from("participants").select {
            filter { eq("session_id", sessionId) }
            order("joined_at", Order.ASCENDING)
        }.decodeList<Participant>().map { it.toPublic() }
    }

    // ─── Rounds ───────────────────────────────────────────────────────────────

    suspend fun createRound(sessionId: String, promptId: String): Round {
        return supabase.from("rounds").insert(
            buildJsonObject {
                put("session_id", sessionId)
                put("prompt_id", promptId)
                put("status", "active")
                put("started_at", nowIso())
            }
        ) {
            select()
        }.decodeSingle<Round>()
    }

    suspend fun getRound(roundId: String): Round? {
        return supabase.from("rounds").select {
            filter { eq("id", roundId) }
        }.decodeSingleOrNull<Round>()
    }

    suspend fun updateRoundStatus(roundId: String, status: String) {
        val update = if (status == "revealed") {
            buildJsonObject {
                put("status", status)
                put("revealed_at", nowIso())
            }
        } else {
            buildJsonObject { put("status", status) }
        }
        supabase.from("rounds").update(update) {
            filter { eq("id", roundId) }
        }
    }

    // ─── Responses ────────────────────────────────────────────────────────────

    suspend fun upsertResponse(roundId: String, participantId: String, value: Double): Response {
        return supabase.from("responses").upsert(
            buildJsonObject {
                put("round_id", roundId)
                put("participant_id", participantId)
                put("value", value)
                put("submitted_at", nowIso())
            },
        ) {
            select()
            onConflict = "round_id,participant_id"
        }.decodeSingle<Response>()
    }

    suspend fun getResponseCount(roundId: String): Int {
        return supabase.from("responses").select(Columns.list("id")) {
            filter { eq("round_id", roundId) }
            count(Count.EXACT)
            head()
        }.countOrNull()?.toInt() ?: 0
    }

    suspend fun getResponses(roundId: String): List<Response> {
        return supabase.from("responses").select {
            filter { eq("round_id", roundId) }
        }.decodeList<Response>()
    }

    // ─── Users ────────────────────────────────────────────────────────────────

    suspend fun upsertUser(clerkId: String, displayName: String, avatarUrl: String?): User {
        return supabase.from("users").upsert(
            buildJsonObject {
                put("clerk_id", clerkId)
                put("display_name", displayName)
                if (avatarUrl != null) put("avatar_url", avatarUrl)
            }
        ) {
            select()
            onConflict = "clerk_id"
        }.decodeSingle<User>()
    }

    suspend fun getUserById(userId: String): User? {
        return supabase.from("users").select {
            filter { eq("id", userId) }
        }.decodeSingleOrNull<User>()
    }

    suspend fun getUserByClerkId(clerkId: String): User? {
        return supabase.from("users").select {
            filter { eq("clerk_id", clerkId) }
        }.decodeSingleOrNull<User>()
    }

    // ─── Summary ──────────────────────────────────────────────────────────────

    suspend fun getSessionSummary(sessionId: String): SessionSummaryResponse? {
        val session = getSession(sessionId) ?: return null
        val prompts = getPrompts(sessionId)
        val promptMap = prompts.associateBy { it.id }

        val rounds = supabase.from("rounds").select {
            filter {
                eq("session_id", sessionId)
                eq("status", "revealed")
            }
            order("started_at", Order.ASCENDING)
        }.decodeList<Round>()

        // Fetch participants once outside the loop (m2: fix N+1)
        val participants = getParticipants(sessionId)
        val participantMap = participants.associateBy { it.id }

        val roundSummaries = rounds.map { round ->
            val prompt = promptMap[round.promptId]
            val responses = getResponses(round.id)

            val stats = if (responses.isNotEmpty()) computeStats(responses, participants.size) else null
            val revealedResponses = if (session.anonymous) {
                responses.map { r ->
                    RevealedResponse(
                        id = r.id,
                        participantId = r.participantId,
                        displayName = null,
                        value = r.value,
                    )
                }.shuffled()
            } else {
                responses.map { r ->
                    RevealedResponse(
                        id = r.id,
                        participantId = r.participantId,
                        displayName = participantMap[r.participantId]?.displayName,
                        value = r.value,
                    )
                }
            }

            RoundSummary(
                round = round,
                prompt = prompt ?: Prompt("", sessionId, 0, "", ""),
                stats = stats,
                responses = revealedResponses,
            )
        }

        // Most aligned = smallest spread; most divisive = largest spread
        val roundsWithStats = roundSummaries.filter { it.stats != null }
        val mostAligned = roundsWithStats.minByOrNull { it.stats!!.spread }?.prompt
        val mostDivisive = roundsWithStats.maxByOrNull { it.stats!!.spread }?.prompt

        return SessionSummaryResponse(
            session = session,
            rounds = roundSummaries,
            mostAlignedPrompt = mostAligned,
            mostDivisivePrompt = mostDivisive,
        )
    }

    // ─── Health ───────────────────────────────────────────────────────────────

    suspend fun healthCheck(): Boolean {
        return try {
            // Simple query to verify Supabase connectivity
            supabase.from("sessions").select(Columns.list("id")) {
                limit(1)
            }
            true
        } catch (e: Exception) {
            log.warn("Supabase health check failed: ${e.message}")
            false
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    fun computeStats(responses: List<Response>, totalParticipants: Int): RoundStats {
        val values = responses.map { it.value }
        val average = values.average()
        val min = values.min()
        val max = values.max()
        val spread = max - min
        val abstainedCount = totalParticipants - values.size
        val spreadLabel = when {
            spread < 0.1 -> "Tight consensus!"
            spread < 0.2 -> "Mostly aligned"
            spread < 0.35 -> "Some disagreement"
            else -> "All over the place!"
        }
        return RoundStats(
            average = average,
            spread = spread,
            spreadLabel = spreadLabel,
            min = min,
            max = max,
            totalResponses = values.size,
            abstainedCount = abstainedCount,
        )
    }

    private suspend fun generateUniqueCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"  // omit ambiguous chars
        repeat(10) {
            val code = (1..6).map { chars.random() }.joinToString("")
            val existing = getSessionByCode(code)
            if (existing == null) return code
        }
        // Extremely unlikely to reach here, but fallback with UUID prefix
        return UUID.randomUUID().toString().take(6).uppercase()
    }

    private fun nowIso(): String =
        java.time.Instant.now().toString()
}
