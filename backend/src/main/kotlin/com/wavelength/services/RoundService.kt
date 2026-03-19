package com.wavelength.services

import com.wavelength.models.*
import kotlinx.coroutines.*
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages round lifecycle: starting rounds, submitting responses, revealing, and auto-reveal timers.
 */
class RoundService(
    private val sessionService: SessionService,
    private val realtimeService: RealtimeService,
    private val scope: CoroutineScope,
) {
    private val log = LoggerFactory.getLogger(RoundService::class.java)

    // Active auto-reveal jobs keyed by "sessionId:roundId" to avoid cross-session collisions (M8)
    private val autoRevealJobs = ConcurrentHashMap<String, Job>()

    private fun autoRevealKey(sessionId: String, roundId: String) = "$sessionId:$roundId"

    suspend fun startRound(session: Session, promptId: String): Round {
        // Create round and point session to it
        val round = sessionService.createRound(session.id, promptId)
        sessionService.updateCurrentRound(session.id, round.id)

        // Activate session if still in lobby
        if (session.status == "lobby") {
            sessionService.updateSessionStatus(session.id, "active")
        }

        val prompt = sessionService.getPrompt(promptId)
            ?: error("Prompt $promptId not found")

        // Broadcast round_started to all session participants
        realtimeService.broadcast(
            sessionId = session.id,
            type = "round_started",
            payload = RoundStartedPayload(
                roundId = round.id,
                prompt = prompt,
                timerSeconds = session.timerSeconds,
            ),
        )

        // Schedule auto-reveal if session has a timer
        if (session.timerSeconds != null && session.timerSeconds > 0) {
            scheduleAutoReveal(session, round, session.timerSeconds)
        }

        return round
    }

    suspend fun advanceRound(session: Session, facilitatorParticipantId: String): Round {
        // Determine next prompt
        val currentRound = session.currentRoundId?.let { sessionService.getRound(it) }
        val currentPrompt = currentRound?.let { sessionService.getPrompt(it.promptId) }
        val nextOrderNum = currentPrompt?.orderNum ?: -1

        val nextPrompt = sessionService.getNextPrompt(session.id, nextOrderNum)
            ?: error("No more prompts available in session ${session.id}")

        // Cancel any pending auto-reveal for old round
        currentRound?.let { cancelAutoReveal(session.id, it.id) }

        return startRound(session, nextPrompt.id)
    }

    suspend fun submitResponse(
        sessionId: String,
        roundId: String,
        participantId: String,
        value: Double,
    ): ResponseCountPayload {
        require(value in 0.0..1.0) { "Response value must be between 0.0 and 1.0" }

        val round = sessionService.getRound(roundId)
            ?: error("Round $roundId not found")
        check(round.status == "active") { "Round is not accepting responses (status=${round.status})" }
        check(round.sessionId == sessionId) { "Round does not belong to session $sessionId" }

        sessionService.upsertResponse(roundId, participantId, value)

        val count = sessionService.getResponseCount(roundId)
        val participants = sessionService.getParticipants(sessionId)
        val total = participants.size

        val payload = ResponseCountPayload(count = count, total = total)

        // Broadcast updated count (without positions)
        realtimeService.broadcast(
            sessionId = sessionId,
            type = "response_count",
            payload = payload,
        )

        return payload
    }

    suspend fun revealRound(session: Session, roundId: String): RoundRevealedPayload {
        val round = sessionService.getRound(roundId)
            ?: error("Round $roundId not found")
        check(round.status == "active") { "Round is not active (status=${round.status})" }
        check(round.sessionId == session.id) { "Round does not belong to this session" }

        // Cancel timer if running
        cancelAutoReveal(session.id, roundId)

        // Update round status to revealed
        sessionService.updateRoundStatus(roundId, "revealed")

        val responses = sessionService.getResponses(roundId)
        val participants = sessionService.getParticipants(session.id)
        val participantMap = participants.associateBy { it.id }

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

        val stats = sessionService.computeStats(responses, participants.size)

        val payload = RoundRevealedPayload(
            roundId = roundId,
            responses = revealedResponses,
            stats = stats,
        )

        // Broadcast reveal to everyone
        realtimeService.broadcast(
            sessionId = session.id,
            type = "round_revealed",
            payload = payload,
        )

        return payload
    }

    suspend fun endSession(session: Session) {
        cancelAllAutoRevealsForSession(session.id)
        sessionService.updateSessionStatus(session.id, "completed")
        sessionService.updateCurrentRound(session.id, null)

        realtimeService.broadcast(
            sessionId = session.id,
            type = "session_ended",
            payload = SessionEndedPayload(sessionId = session.id),
        )
    }

    // ─── Auto-reveal timer ────────────────────────────────────────────────────

    private fun scheduleAutoReveal(session: Session, round: Round, timerSeconds: Int) {
        val key = autoRevealKey(session.id, round.id)
        val job = scope.launch {
            try {
                delay(timerSeconds * 1000L)
                // Re-fetch session and round to ensure they haven't changed
                val currentSession = sessionService.getSession(session.id) ?: return@launch
                val currentRound = sessionService.getRound(round.id) ?: return@launch
                if (currentRound.status == "active" && currentSession.currentRoundId == round.id) {
                    log.info("Auto-revealing round ${round.id} after ${timerSeconds}s timer")
                    revealRound(currentSession, round.id)
                }
            } catch (e: CancellationException) {
                // Normal — timer was cancelled (e.g. facilitator revealed early)
            } catch (e: Exception) {
                log.error("Auto-reveal error for round ${round.id}: ${e.message}", e)
            } finally {
                autoRevealJobs.remove(key)
            }
        }
        autoRevealJobs[key] = job
        log.debug("Scheduled auto-reveal for round ${round.id} in ${timerSeconds}s")
    }

    private fun cancelAutoReveal(sessionId: String, roundId: String) {
        autoRevealJobs.remove(autoRevealKey(sessionId, roundId))?.cancel()
    }

    private fun cancelAllAutoRevealsForSession(sessionId: String) {
        val prefix = "$sessionId:"
        autoRevealJobs.keys
            .filter { it.startsWith(prefix) }
            .forEach { key ->
                autoRevealJobs.remove(key)?.cancel()
            }
    }
}
