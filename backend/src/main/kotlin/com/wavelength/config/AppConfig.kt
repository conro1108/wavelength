package com.wavelength.config

data class AppConfig(
    val supabaseUrl: String,
    val supabaseKey: String,
    val clerkJwksUrl: String,
    val clerkIssuer: String,
    val port: Int,
    val frontendOrigin: String,
) {
    companion object {
        fun fromEnv(): AppConfig {
            fun require(name: String): String =
                System.getenv(name)
                    ?: error("Required environment variable '$name' is not set")

            return AppConfig(
                supabaseUrl = require("SUPABASE_URL"),
                supabaseKey = require("SUPABASE_KEY"),
                clerkJwksUrl = require("CLERK_JWKS_URL"),
                clerkIssuer = require("CLERK_ISSUER"),
                port = System.getenv("PORT")?.toIntOrNull() ?: 8080,
                frontendOrigin = System.getenv("FRONTEND_ORIGIN") ?: "http://localhost:5173",
            )
        }
    }
}
