package com.wavelength.plugins

import com.wavelength.config.AppConfig
import com.wavelength.services.AuthService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.response.*

const val AUTH_JWT = "jwt-auth"

fun Application.configureSecurity(config: AppConfig, authService: AuthService) {
    install(Authentication) {
        bearer(AUTH_JWT) {
            realm = "Wavelength API"
            authenticate { tokenCredential ->
                val claims = authService.verifyClerkJwt(tokenCredential.token)
                if (claims != null) {
                    UserIdPrincipal(claims.clerkUserId)
                } else {
                    null
                }
            }
        }
    }
}
