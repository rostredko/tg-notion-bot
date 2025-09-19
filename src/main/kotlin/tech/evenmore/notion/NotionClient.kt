package tech.evenmore.notion

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.java.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

class NotionClient(private val token: String) {
    private val json = Json { ignoreUnknownKeys = true }
    private val base = "https://api.notion.com/v1"
    private val notionVersion = "2022-06-28"

    private val client = HttpClient(Java) {
        install(ContentNegotiation) { json(json) }
        defaultRequest {
            header("Authorization", "Bearer $token")
            header("Notion-Version", notionVersion)
            contentType(ContentType.Application.Json)
        }
    }

    suspend fun queryByRichTextEquals(dbId: String, property: String, equals: String): String? {
        val body = DatabaseQuery(
            filter = Filter(property = property, richText = RichTextFilter(equals = equals)),
            page_size = 1
        )
        val res: QueryResponse = client.post("$base/databases/$dbId/query") { setBody(body) }.body()
        return res.results.firstOrNull()?.id
    }

    suspend fun appendParagraph(pageId: String, text: String) {
        val body = AppendChildrenRequest(
            children = listOf(
                ParagraphBlock(
                    paragraph = Paragraph(
                        rich_text = listOf(RichText(text = TextObject(content = text)))
                    )
                )
            )
        )
        client.patch("$base/blocks/$pageId/children") { setBody(body) }.body<Unit>()
    }

    @Serializable
    data class DatabaseQueryRelation(val filter: RelationFilter, val page_size: Int = 1)
    @Serializable
    data class RelationFilter(val property: String, val relation: RelationContains)
    @Serializable
    data class RelationContains(val contains: String)
}

@Serializable
data class DatabaseQuery(val filter: Filter, val page_size: Int = 1)
@Serializable
data class Filter(val property: String, @SerialName("rich_text") val richText: RichTextFilter)
@Serializable
data class RichTextFilter(val equals: String)
@Serializable
data class QueryResponse(val results: List<Page> = emptyList())
@Serializable
data class Page(val id: String)

@Serializable
data class AppendChildrenRequest(val children: List<ParagraphBlock>)
@Serializable
data class ParagraphBlock(val type: String = "paragraph", val paragraph: Paragraph)
@Serializable
data class Paragraph(@SerialName("rich_text") val rich_text: List<RichText>)
@Serializable
data class RichText(val type: String = "text", val text: TextObject)
@Serializable
data class TextObject(val content: String)