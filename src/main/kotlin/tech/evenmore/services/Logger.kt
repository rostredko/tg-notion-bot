package tech.evenmore.services

import tech.evenmore.notion.NotionClient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class Logger(private val notion: NotionClient) {
    private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss (XXX)")

    suspend fun appendCommunication(
        pageId: String,
        sender: String,
        text: String,
        timestampSeconds: Long
    ) {
        val ts = Instant.ofEpochSecond(timestampSeconds)
        val human = fmt.withZone(ZoneId.systemDefault()).format(ts)

        val note = buildString {
            appendLine("🕓 $human")
            appendLine("👤 $sender")
            append("Message: $text")
        }

        notion.appendParagraph(pageId, note)
    }
}