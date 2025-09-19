package tech.evenmore.telegram

import dev.inmo.tgbotapi.bot.ktor.telegramBot
import dev.inmo.tgbotapi.extensions.api.send.reply
import dev.inmo.tgbotapi.extensions.behaviour_builder.BehaviourContext
import dev.inmo.tgbotapi.extensions.behaviour_builder.buildBehaviourWithLongPolling
import dev.inmo.tgbotapi.extensions.behaviour_builder.triggers_handling.onContentMessage
import dev.inmo.tgbotapi.extensions.behaviour_builder.triggers_handling.onText
import dev.inmo.tgbotapi.extensions.utils.extensions.raw.*
import dev.inmo.tgbotapi.types.message.abstracts.CommonMessage
import dev.inmo.tgbotapi.types.message.abstracts.ContentMessage
import dev.inmo.tgbotapi.types.message.content.TextContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import tech.evenmore.services.Logger
import tech.evenmore.services.MappingService
import java.util.concurrent.ConcurrentHashMap

class TelegramHandler(
    private val botToken: String,
    private val mapping: MappingService,
    private val logger: Logger,
    private val allowedUserIds: Set<Long> = emptySet()
) {
    private val log = LoggerFactory.getLogger("TelegramHandler")

    private val softTtlMs: Long = System.getenv("APP_FORWARD_SOFT_MS")?.toLongOrNull() ?: 20_000L
    private val hardTtlMs: Long = System.getenv("APP_FORWARD_HARD_MS")?.toLongOrNull() ?: 120_000L
    private val maxLifeMs: Long = System.getenv("APP_FORWARD_MAX_MS")?.toLongOrNull() ?: 120_000L

    private data class ForwardSession(
        val targetSender: String,
        val pageId: String,
        val createdAtMs: Long,
        @Volatile var lastTouchMs: Long
    )

    private val sessionsByChat = ConcurrentHashMap<Long, ForwardSession>()
    private val lastClosedByChat = ConcurrentHashMap<Long, ForwardSession>() // для грейса

    fun start(applicationScope: CoroutineScope): Job {
        val bot = telegramBot(botToken)
        return applicationScope.launch {
            bot.buildBehaviourWithLongPolling(
                scope = this,
                timeoutSeconds = 30,
                autoDisableWebhooks = true,
                autoSkipTimeoutExceptions = true
            ) {
                onContentMessage { msg ->
                    if (!isAllowed(msg)) return@onContentMessage
                }

                onText { msg: ContentMessage<TextContent> ->
                    if (!isAllowed(msg as CommonMessage<*>)) return@onText

                    val now = System.currentTimeMillis()
                    val chatKey = msg.chat.id.chatId.long

                    val text = msg.content.text
                    val (senderLabel, _) = extractSender(msg)
                    val tsSeconds = ((msg.forward_date?.asDate ?: msg.date)).unixMillisLong / 1000L
                    val isForward = isForwarded(msg)

                    var session = sessionsByChat[chatKey]?.takeIf { aliveSoft(it, now) }
                    if (session != null && now - session.createdAtMs > maxLifeMs) {
                        closeSession(chatKey, session); session = null
                    }

                    var createdNow = false
                    var resurrected = false

                    if (session == null && isForward) {
                        session = startNewSession(chatKey, senderLabel, now)
                        createdNow = session != null
                    }

                    if (session == null) {
                        val prev = lastClosedByChat[chatKey]
                        if (prev != null && now - prev.lastTouchMs <= hardTtlMs) {
                            val canStartNew = isForward && canResolve(senderLabel)
                            if (!canStartNew) {
                                sessionsByChat[chatKey] = prev.copy(lastTouchMs = now)
                                session = sessionsByChat[chatKey]
                                resurrected = true
                                log.info(
                                    "Resurrected session for chat {} -> '{}' page={}",
                                    chatKey, prev.targetSender, prev.pageId
                                )
                            }
                        }
                    }

                    val (targetPageId, anchorSenderForMsg) = if (session != null) {
                        session.lastTouchMs = now
                        session.pageId to session.targetSender
                    } else {
                        val page = safeResolve(senderLabel)
                        if (page.isNullOrBlank()) {
                            say(
                                msg, "✅ Got it, but didn't find Contact in Notion DB='$senderLabel'. "
                            )
                            return@onText
                        }
                        page to senderLabel
                    }

                    try {
                        logger.appendCommunication(
                            pageId = targetPageId,
                            sender = senderLabel,
                            text = text,
                            timestampSeconds = tsSeconds
                        )
                        when {
                            createdNow -> say(
                                msg,
                                "✅ Started forward session for '$anchorSenderForMsg' and logged to Notion."
                            )

                            resurrected -> say(
                                msg,
                                "✅ Resurrected old session for '$anchorSenderForMsg' and logged to Notion."
                            )

                            else -> say(msg, "✅ Logged to Notion (sender: $senderLabel)")
                        }
                    } catch (e: Exception) {
                        log.error("appendCommunication failed for page {}", targetPageId, e)
                        say(msg, "⚠️ Error while logged to Notion")
                    }

                    sessionsByChat[chatKey]?.let { if (!aliveSoft(it, now)) closeSession(chatKey, it) }
                }
            }
        }
    }

    private suspend fun BehaviourContext.say(
        msg: ContentMessage<*>,
        text: String
    ) {
        reply(msg, text)
    }

    private fun aliveSoft(s: ForwardSession, now: Long) = now - s.lastTouchMs <= softTtlMs

    private fun closeSession(chatKey: Long, s: ForwardSession) {
        sessionsByChat.remove(chatKey)
        lastClosedByChat[chatKey] = s.copy()
        log.info("Closed session for chat {} -> '{}' page={}", chatKey, s.targetSender, s.pageId)
    }

    private suspend fun startNewSession(chatKey: Long, firstSenderLabel: String, now: Long): ForwardSession? {
        val pageId = safeResolve(firstSenderLabel)
        if (pageId.isNullOrBlank()) {
            log.info("No Contact for first sender='{}' -> session NOT started", firstSenderLabel)
            return null
        }
        val s = ForwardSession(
            targetSender = firstSenderLabel,
            pageId = pageId,
            createdAtMs = now,
            lastTouchMs = now
        )
        sessionsByChat[chatKey] = s
        log.info("Started forward session for chat {} -> '{}' page={}", chatKey, firstSenderLabel, pageId)
        return s
    }

    private suspend fun safeResolve(label: String): String? =
        try {
            mapping.resolve(label)
        } catch (e: Exception) {
            log.error("Mapping.resolve failed for '{}'", label, e); null
        }

    private suspend fun canResolve(label: String): Boolean =
        safeResolve(label)?.isNotBlank() == true

    private fun isAllowed(msg: CommonMessage<*>): Boolean {
        if (allowedUserIds.isEmpty()) return true
        val uid: Long? = msg.from?.id?.chatId?.long ?: msg.chat.id.chatId.long
        return uid != null && uid in allowedUserIds
    }

    private fun isForwarded(msg: ContentMessage<*>) =
        msg.forward_from != null || msg.forward_sender_name != null || msg.forward_from_chat != null

    private fun extractSender(msg: ContentMessage<*>): Pair<String, Long?> {
        msg.forward_from?.let { u ->
            val label = u.username?.username
                ?: listOfNotNull(u.firstName, u.lastName).joinToString(" ").trim()
                    .ifBlank { u.id.chatId.long.toString() }
            return label to u.id.chatId.long
        }
        msg.forward_sender_name?.let { name -> if (name.isNotBlank()) return name to null }
        msg.forward_from_chat?.let { ch ->
            val title = when (ch) {
                is dev.inmo.tgbotapi.types.chat.ChannelChat -> ch.title
                is dev.inmo.tgbotapi.types.chat.SupergroupChat -> ch.title
                else -> null
            }
            if (!title.isNullOrBlank()) return title to null
        }
        val from = msg.from
        val label = from?.username?.username
            ?: listOfNotNull(from?.firstName, from?.lastName).joinToString(" ").trim()
                .ifBlank { from?.id?.chatId?.long?.toString() ?: "UnknownSender" }
        val uid = from?.id?.chatId?.long
        return label to uid
    }
}