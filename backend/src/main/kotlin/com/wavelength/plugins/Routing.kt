package com.wavelength.plugins

import com.wavelength.routes.*
import com.wavelength.services.AuthService
import com.wavelength.services.RealtimeService
import com.wavelength.services.RoundService
import com.wavelength.services.SessionService
import io.ktor.server.application.*
import io.ktor.server.routing.*

fun Application.configureRouting(
    sessionService: SessionService,
    authService: AuthService,
    roundService: RoundService,
    realtimeService: RealtimeService,
) {
    routing {
        healthRoutes(sessionService)
        userRoutes(sessionService)
        sessionRoutes(sessionService, authService, realtimeService)
        wsTicketRoutes(authService, sessionService)
        webSocketRoutes(authService, sessionService, roundService, realtimeService)
    }
}
