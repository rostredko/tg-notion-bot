package tech.evenmore

import io.ktor.server.application.*
import io.ktor.server.config.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import org.slf4j.LoggerFactory
import tech.evenmore.notion.NotionClient
import tech.evenmore.plugins.configureHTTP
import tech.evenmore.plugins.configureRouting
import tech.evenmore.plugins.configureSerialization
import tech.evenmore.services.Logger
import tech.evenmore.services.MappingService
import tech.evenmore.telegram.TelegramHandler

private val log = LoggerFactory.getLogger("Application")

fun main() {
    val serverCfg = loadServerConfig()
    embeddedServer(Netty, port = serverCfg.port, host = serverCfg.host, module = Application::module)
        .start(wait = true)
}

private data class ServerConfig(val host: String, val port: Int)

private fun loadServerConfig(): ServerConfig {
    val envPort = System.getenv("PORT")?.toIntOrNull()
    val envHost = System.getenv("HOST")
    val fileCfg = ApplicationConfig("application.yaml")
    val fileHost = fileCfg.propertyOrNull("ktor.deployment.host")?.getString()
    val filePort = fileCfg.propertyOrNull("ktor.deployment.port")?.getString()?.toIntOrNull()
    val host = envHost ?: fileHost ?: "0.0.0.0"
    val port = envPort ?: filePort ?: 8080
    log.info("Starting Ktor on {}:{}", host, port)
    return ServerConfig(host, port)
}

fun Application.module() {
    configureSerialization()
    configureHTTP()

    val notionToken = configValue("NOTION_TOKEN", "app.notion.token")
        ?: error("NOTION_TOKEN or app.notion.token is required")
    val contactsDb = configValue("NOTION_CONTACTS_DB", "app.notion.contactsDb")
        ?: error("NOTION_CONTACTS_DB or app.notion.contactsDb is required")
    val contactsKeyProp = configValue("NOTION_CONTACTS_KEY_PROP", "app.notion.contactsKeyProp", "Telegram") ?: "Telegram"
    val botToken = configValue("TELEGRAM_WEBHOOK_SECRET", "app.telegram.token")
        ?: error("TELEGRAM_TOKEN or app.telegram.token is required")
    val allowedCsv = configValue("APP_ALLOWED_TELEGRAM_IDS", "app.telegram.allowed_ids", "")
    val allowedIds = allowedCsv.orEmpty().split(",").mapNotNull { it.trim().toLongOrNull() }.toSet()

    val notion = NotionClient(notionToken)
    val mapping = MappingService(
        contactsDbId = contactsDb,
        notion = notion,
        contactsKeyProperty = contactsKeyProp
    )
    val logger = Logger(notion)

    log.info("Starting Telegram long-polling. Allowed IDs: ${if (allowedIds.isEmpty()) "[not configured]" else allowedIds}")

    val handler = TelegramHandler(
        botToken = botToken,
        mapping = mapping,
        logger = logger,
        allowedUserIds = allowedIds
    )
    configureRouting(handler)
    handler.start(applicationScope = this)

    log.info("Allowed Telegram IDs: {}", if (allowedIds.isEmpty()) "<any>" else allowedIds)
}

private fun Application.configValue(envKey: String, path: String, default: String? = null): String? {
    System.getenv(envKey)?.let { if (it.isNotBlank()) return it }
    environment.config.propertyOrNull(path)?.getString()?.let { if (it.isNotBlank()) return it }
    return default
}