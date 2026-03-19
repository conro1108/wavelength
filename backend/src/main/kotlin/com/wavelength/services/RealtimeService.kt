package com.wavelength.services

import com.wavelength.models.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages active WebSocket connections per session and broadcasts events to them.
 * Acts as the in-process pub/sub layer; events are also written to Supabase for
 * persistence but client delivery happens directly via these WS connections.
 */
class RealtimeService {

    private val log = LoggerFactory.getLogger(RealtimeService::class.java)

    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    // sessionId -> set of (participantId, WebSocketSession) pairs
    private val sessionConnections = ConcurrentHashMap<String, ConcurrentHashMap<String, DefaultWebSocketServerSession>>()
    private val sessionMutexes = ConcurrentHashMap<String, Mutex>()

    private fun mutexFor(sessionId: String) =
        sessionMutexes.getOrPut(sessionId) { Mutex() }

    suspend fun registerConnection(sessionId: String, participantId: String, ws: DefaultWebSocketServerSession) {
        mutexFor(sessionId).withLock {
            sessionConnections
                .getOrPut(sessionId) { ConcurrentHashMap() }[participantId] = ws
        }
        log.info("WS registered: session=$sessionId participant=$participantId")
    }

    suspend fun removeConnection(sessionId: String, participantId: String) {
        mutexFor(sessionId).withLock {
            sessionConnections[sessionId]?.remove(participantId)
            if (sessionConnections[sessionId]?.isEmpty() == true) {
                sessionConnections.remove(sessionId)
                sessionMutexes.remove(sessionId)
            }
        }
        log.info("WS removed: session=$sessionId participant=$participantId")
    }

    fun getConnectionCount(sessionId: String): Int =
        sessionConnections[sessionId]?.size ?: 0

    suspend fun broadcast(sessionId: String, type: String, payload: Any, excludeParticipantId: String? = null) {
        val connections = sessionConnections[sessionId] ?: return
        val message = buildMessage(type, payload)
        val deadConnections = mutableListOf<String>()

        for ((participantId, ws) in connections) {
            if (participantId == excludeParticipantId) continue
            try {
                ws.send(Frame.Text(message))
            } catch (e: Exception) {
                log.warn("Failed to send to participant $participantId: ${e.message}")
                deadConnections.add(participantId)
            }
        }

        // Clean up dead connections
        if (deadConnections.isNotEmpty()) {
            mutexFor(sessionId).withLock {
                deadConnections.forEach { connections.remove(it) }
            }
        }
    }

    suspend fun sendToParticipant(sessionId: String, participantId: String, type: String, payload: Any) {
        val ws = sessionConnections[sessionId]?.get(participantId) ?: return
        val message = buildMessage(type, payload)
        try {
            ws.send(Frame.Text(message))
        } catch (e: Exception) {
            log.warn("Failed to send to participant $participantId: ${e.message}")
            removeConnection(sessionId, participantId)
        }
    }

    private fun buildMessage(type: String, payload: Any): String {
        val payloadElement = when (payload) {
            is StateSnapshotPayload -> json.encodeToJsonElement(payload)
            is ParticipantJoinedPayload -> json.encodeToJsonElement(payload)
            is RoundStartedPayload -> json.encodeToJsonElement(payload)
            is ResponseCountPayload -> json.encodeToJsonElement(payload)
            is RoundRevealedPayload -> json.encodeToJsonElement(payload)
            is FacilitatorChangedPayload -> json.encodeToJsonElement(payload)
            is SessionEndedPayload -> json.encodeToJsonElement(payload)
            is ErrorPayload -> json.encodeToJsonElement(payload)
            else -> throw IllegalArgumentException("Unknown payload type: ${payload::class.simpleName}")
        }
        val wrapper = buildJsonObject {
            put("type", type)
            put("payload", payloadElement)
        }
        return json.encodeToString(wrapper)
    }
}
