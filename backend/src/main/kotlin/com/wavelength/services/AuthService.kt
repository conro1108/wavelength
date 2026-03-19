package com.wavelength.services

import com.wavelength.config.AppConfig
import com.wavelength.models.WsTicket
import org.bitbucket.b_c.jose4j.jwk.HttpsJwks
import org.bitbucket.b_c.jose4j.jwt.consumer.JwtConsumerBuilder
import org.bitbucket.b_c.jose4j.keys.resolvers.HttpsJwksVerificationKeyResolver
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ClerkClaims(
    val clerkUserId: String,
    val email: String?,
)

class AuthService(private val config: AppConfig) {

    private val log = LoggerFactory.getLogger(AuthService::class.java)

    // Lazily initialized JWKS resolver with key caching
    private val httpsJwks: HttpsJwks by lazy {
        HttpsJwks(config.clerkJwksUrl).also {
            it.setDefaultCacheDuration(3600L)  // cache JWKS for 1 hour
        }
    }

    private val jwksResolver: HttpsJwksVerificationKeyResolver by lazy {
        HttpsJwksVerificationKeyResolver(httpsJwks)
    }

    private val jwtConsumer by lazy {
        JwtConsumerBuilder()
            .setRequireExpirationTime()
            .setAllowedClockSkewInSeconds(30)
            .setRequireSubject()
            .setExpectedIssuer(config.clerkIssuer)
            .setVerificationKeyResolver(jwksResolver)
            .build()
    }

    // In-memory ticket store: ticket -> WsTicket
    private val tickets = ConcurrentHashMap<String, WsTicket>()

    fun verifyClerkJwt(token: String): ClerkClaims? {
        return try {
            val claims = jwtConsumer.processToClaims(token)
            val subject = claims.subject  // Clerk user ID (e.g. "user_2abc...")
            val email = claims.getClaimValue("email", String::class.java)
            ClerkClaims(clerkUserId = subject, email = email)
        } catch (e: Exception) {
            log.debug("JWT verification failed: ${e.message}")
            null
        }
    }

    fun issueAuthTicket(participantId: String, userId: String, sessionId: String): WsTicket {
        val ticket = WsTicket(
            ticket = UUID.randomUUID().toString(),
            participantId = participantId,
            userId = userId,
            sessionId = sessionId,
            expiresAt = System.currentTimeMillis() + 30_000L,
        )
        tickets[ticket.ticket] = ticket
        scheduleTicketExpiry(ticket.ticket)
        return ticket
    }

    fun issueGuestTicket(participantId: String, sessionId: String): WsTicket {
        val ticket = WsTicket(
            ticket = UUID.randomUUID().toString(),
            participantId = participantId,
            userId = null,
            sessionId = sessionId,
            expiresAt = System.currentTimeMillis() + 30_000L,
        )
        tickets[ticket.ticket] = ticket
        scheduleTicketExpiry(ticket.ticket)
        return ticket
    }

    /**
     * Validates and consumes a ticket (single-use). Returns null if invalid or expired.
     */
    fun consumeTicket(ticket: String): WsTicket? {
        val stored = tickets.remove(ticket) ?: return null
        if (System.currentTimeMillis() > stored.expiresAt) {
            log.debug("Ticket $ticket expired")
            return null
        }
        return stored
    }

    private fun scheduleTicketExpiry(ticket: String) {
        // Background cleanup: remove expired ticket after TTL + buffer
        Thread.ofVirtual().start {
            Thread.sleep(35_000L)
            tickets.remove(ticket)
        }
    }

    /** Purge all expired tickets — call periodically if desired. */
    fun purgeExpiredTickets() {
        val now = System.currentTimeMillis()
        tickets.entries.removeIf { it.value.expiresAt < now }
    }
}
