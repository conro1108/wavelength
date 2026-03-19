package com.wavelength

import com.wavelength.config.AppConfig
import com.wavelength.plugins.*
import com.wavelength.services.*
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.gotrue.GoTrue
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.callloging.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*
import io.ktor.server.websocket.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.time.Duration
import kotlin.time.Duration.Companion.minutes

fun main() {
    val config = AppConfig.fromEnv()
    embeddedServer(
        Netty,
        port = config.port,
        host = "0.0.0.0",
    ) {
        configureApp(config)
    }.start(wait = true)
}

fun Application.configureApp(config: AppConfig = AppConfig.fromEnv()) {
    val log = LoggerFactory.getLogger("Application")

    // ─── Supabase client ──────────────────────────────────────────────────────
    // Configure Supabase with SnakeCase naming strategy so that @SerialName("snake_case")
    // annotations on model fields map correctly to DB column names when deserializing
    // results from Supabase (snake_case columns → camelCase Kotlin fields via @SerialName).
    val supabaseJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        namingStrategy = JsonNamingStrategy.SnakeCase
    }

    val supabase = createSupabaseClient(
        supabaseUrl = config.supabaseUrl,
        supabaseKey = config.supabaseKey,
    ) {
        install(Postgrest) {
            serializer = KotlinXSerializer(supabaseJson)
        }
        install(GoTrue)
        install(Realtime)
    }

    // ─── Application-scoped coroutine scope ───────────────────────────────────
    val appScope = CoroutineScope(SupervisorJob())

    // ─── Services ─────────────────────────────────────────────────────────────
    val sessionService = SessionService(supabase)
    val authService = AuthService(config)
    val realtimeService = RealtimeService()
    val roundService = RoundService(sessionService, realtimeService, appScope)

    // ─── Plugins ──────────────────────────────────────────────────────────────
    install(CallLogging) {
        level = Level.INFO
    }

    install(CORS) {
        val originUrl = java.net.URL(config.frontendOrigin)
        val hostWithPort = if (originUrl.port != -1) "${originUrl.host}:${originUrl.port}" else originUrl.host
        allowHost(host = hostWithPort, schemes = listOf(originUrl.protocol))
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Options)
        allowCredentials = true
    }

    install(RateLimit) {
        // Strict limit on join and guest-ticket endpoints (prevent code enumeration)
        register(RateLimitName("join")) {
            rateLimiter(limit = 10, refillPeriod = 1.minutes)
        }
        // General limit for all other API endpoints
        register(RateLimitName("general")) {
            rateLimiter(limit = 60, refillPeriod = 1.minutes)
        }
    }

    install(WebSockets) {
        pingPeriod = Duration.ofSeconds(30)
        timeout = Duration.ofSeconds(60)
        maxFrameSize = 65536L
        masking = false
        contentConverter = KotlinxWebsocketSerializationConverter(
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = false
            }
        )
    }

    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            log.warn("Bad request: ${cause.message}")
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to (cause.message ?: "Bad request")))
        }
        exception<IllegalStateException> { call, cause ->
            log.warn("Conflict/state error: ${cause.message}")
            call.respond(HttpStatusCode.Conflict, mapOf("error" to (cause.message ?: "Conflict")))
        }
        exception<Throwable> { call, cause ->
            log.error("Unhandled exception", cause)
            call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Internal server error"))
        }
    }

    configureSerialization()
    configureSecurity(config, authService)
    configureRouting(sessionService, authService, roundService, realtimeService)

    // Cleanup hook
    environment.monitor.subscribe(ApplicationStopped) {
        log.info("Application stopping — cleaning up")
        appScope.cancel()
        runBlocking { supabase.close() }
    }
}
