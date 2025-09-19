package tech.evenmore.plugins

import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.http.*
import kotlinx.serialization.Serializable
import tech.evenmore.telegram.TelegramHandler
import tech.evenmore.configValue

@Serializable
data class Ping(val status: String, val service: String = "tg-notion-bot")

fun Application.configureRouting(handler: TelegramHandler) {
    val webhookSecret = configValue("TELEGRAM_WEBHOOK_SECRET", "app.telegram.secret")

    routing {
        get("/") { call.respond(Ping("ok")) }
        get("/health") { call.respondText("ok") }
        get("/ready") { call.respondText("ready") }

        /*post("/telegram/webhook") {
            if (!webhookSecret.isNullOrBlank()) {
                val got = call.request.headers["X-Telegram-Bot-Api-Secret-Token"]
                if (got != webhookSecret) {
                    call.respond(HttpStatusCode.Forbidden, "forbidden"); return@post
                }
            }
            val raw = call.receiveText()
            handler.handle(raw)
            call.respondText("ok")
        }*/
    }
}