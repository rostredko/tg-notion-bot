package tech.evenmore

import io.ktor.server.config.*

private val appCfg by lazy { ApplicationConfig("application.yaml") }

fun configValue(env: String, path: String, default: String? = null): String? =
    System.getenv(env) ?: appCfg.propertyOrNull(path)?.getString() ?: default
