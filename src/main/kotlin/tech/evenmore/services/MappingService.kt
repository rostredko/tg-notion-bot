package tech.evenmore.services

import tech.evenmore.notion.NotionClient

class MappingService(
    private val contactsDbId: String,
    private val notion: NotionClient,
    private val contactsKeyProperty: String = "Telegram"
) {
    suspend fun resolve(senderLabel: String): String? {
        return notion.queryByRichTextEquals(
            dbId = contactsDbId,
            property = contactsKeyProperty,
            equals = senderLabel.trim()
        )
    }
}