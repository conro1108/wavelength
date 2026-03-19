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

    // Active auto-reveal jobs keyed by roundId
    private val autoRevealJobs = ConcurrentHashMap<String, Job>()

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
                round_id = round.id,
                prompt = prompt,
                timer_seconds = session.timer_seconds,
            ),
        )

        // Schedule auto-reveal if session has a timer
        if (session.timer_seconds != null && session.timer_seconds > 0) {
            scheduleAutoReveal(session, round, session.timer_seconds)
        }

        return round
    }

    suspend fun advanceRound(session: Session, facilitatorParticipantId: String): Round {
        // Determine next prompt
        val currentRound = session.current_round_id?.let { sessionService.getRound(it) }
        val currentPrompt = currentRound?.let { sessionService.getPrompt(it.prompt_id) }
        val nextOrderNum = currentPrompt?.order_num ?: -1

        val nextPrompt = sessionService.getNextPrompt(session.id, nextOrderNum)
            ?: error("No more prompts available in session ${session.id}")

        // Cancel any pending auto-reveal for old round
        currentRound?.let { cancelAutoReveal(it.id) }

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
        check(round.session_id == sessionId) { "Round does not belong to session $sessionId" }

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

        // If all participants have responded, we could auto-reveal regardless of timer
        // But per design, timer expiry drives reveal — facilitator can also trigger manually
        // We'll leave auto-reveal to the timer / facilitator action

        return payload
    }

    suspend fun revealRound(session: Session, roundId: String): RoundRevealedPayload {
        val round = sessionService.getRound(roundId)
            ?: error("Round $roundId not found")
        check(round.status == "active") { "Round is not active (status=${round.status})" }
        check(round.session_id == session.id) { "Round does not belong to this session" }

        // Cancel timer if running
        cancelAutoReveal(roundId)

        // Update round status to revealed
        sessionService.updateRoundStatus(roundId, "revealed")

        val responses = sessionService.getResponses(roundId)
        val participants = sessionService.getParticipants(session.id)
        val participantMap = participants.associateBy { it.id }

        val revealedResponses = if (session.anonymous) {
            responses.map { r ->
                RevealedResponse(
                    participant_id = r.participant_id,
                    display_name = null,
                    value = r.value,
                )
            }.shuffled()
        } else {
            responses.map { r ->
                RevealedResponse(
                    participant_id = r.participant_id,
                    display_name = participantMap[r.participant_id]?.display_name,
                    value = r.value,
                )
            }
        }

        val stats = sessionService.computeStats(responses, participants.size)

        val payload = RoundRevealedPayload(
            round_id = roundId,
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
            payload = SessionEndedPayload(session_id = session.id),
        )
    }

    // ─── Auto-reveal timer ────────────────────────────────────────────────────

    private fun scheduleAutoReveal(session: Session, round: Round, timerSeconds: Int) {
        val job = scope.launch {
            try {
                delay(timerSeconds * 1000L)
                // Re-fetch session and round to ensure they haven't changed
                val currentSession = sessionService.getSession(session.id) ?: return@launch
                val currentRound = sessionService.getRound(round.id) ?: return@launch
                if (currentRound.status == "active" && currentSession.current_round_id == round.id) {
                    log.info("Auto-revealing round ${round.id} after ${timerSeconds}s timer")
                    revealRound(currentSession, round.id)
                }
            } catch (e: CancellationException) {
                // Normal — timer was cancelled (e.g. facilitator revealed early)
            } catch (e: Exception) {
                log.error("Auto-reveal error for round ${round.id}: ${e.message}", e)
            } finally {
                autoRevealJobs.remove(round.id)
            }
        }
        autoRevealJobs[round.id] = job
        log.debug("Scheduled auto-reveal for round ${round.id} in ${timerSeconds}s")
    }

    private fun cancelAutoReveal(roundId: String) {
        autoRevealJobs.remove(roundId)?.cancel()
    }

    private fun cancelAllAutoRevealsForSession(sessionId: String) {
        // We'd need a reverse-index to do this efficiently; for now iterate all jobs
        // In practice, only one round is active per session at a time
        autoRevealJobs.keys.toList().forEach { roundId ->
            autoRevealJobs[roundId]?.let { job ->
                // Best effort: cancel all — the round check inside will guard correctness
                job.cancel()
                autoRevealJobs.remove(roundId)
            }
        }
    }
}
