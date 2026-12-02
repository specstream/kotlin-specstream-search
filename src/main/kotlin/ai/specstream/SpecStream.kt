// SpecStream for Kotlin: live web search, page extraction, and the Google Custom Search, Bing Web
// Search v7, Tavily and Exa request shapes, on one key. One file on HttpURLConnection (JVM and Android)
// and kotlinx.serialization. https://github.com/specstream/kotlin-specstream-search (MIT)
package ai.specstream

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A reply outside 2xx, with the body in that route's own error shape. */
class SpecStreamException(val status: Int, val body: String) :
    RuntimeException("SpecStream answered HTTP $status: ${body.take(300)}")

@Serializable data class Source(
    val title: String? = null, val url: String? = null, val snippet: String? = null, val published: String? = null,
)
@Serializable data class Answer(val value: String? = null, val page: String? = null)
@Serializable data class SearchResult(val answer: Answer? = null, val sources: List<Source> = emptyList())
@Serializable data class Page(
    val url: String? = null, val status: String? = null, val reason: String? = null,
    val title: String? = null, val text: String = "", val published: String? = null,
)

@Serializable data class CseItem(val title: String? = null, val link: String? = null, val displayLink: String? = null, val snippet: String? = null)
@Serializable data class CseResponse(val items: List<CseItem> = emptyList())

@Serializable data class BingPage(val name: String? = null, val url: String? = null, val snippet: String? = null)
@Serializable data class BingWebPages(val value: List<BingPage> = emptyList())
@Serializable data class BingResponse(val webPages: BingWebPages? = null)

@Serializable data class TavilyResult(
    val title: String? = null, val url: String? = null, val content: String? = null,
    @SerialName("published_date") val publishedDate: String? = null,
)
@Serializable data class TavilyResponse(val answer: String? = null, val results: List<TavilyResult> = emptyList())

@Serializable data class ExaResult(val title: String? = null, val url: String? = null, val publishedDate: String? = null, val text: String? = null)
@Serializable data class ExaResponse(val results: List<ExaResult> = emptyList())

@Serializable data class Dialect(val id: String? = null, val name: String? = null, val kind: String? = null, val replaces: String? = null, val curl: String? = null)
@Serializable data class DataList(val page: String = "", val title: String? = null, val rows: Long = 0, @SerialName("price_usd") val priceUsd: Double? = null)

class SpecStream(
    private val apiKey: String = System.getenv("SPECSTREAM_API_KEY").orEmpty(),
    private val baseUrl: String = System.getenv("SPECSTREAM_API_BASE") ?: "https://api.specstream.ai",
    private val timeoutMillis: Int = 90_000,
) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    /** GET /v1/web-search on the fast tier: $1 per 1,000 searches, 937 ms median. */
    fun webSearch(query: String, num: Int = 10): SearchResult =
        decode(data(call("GET", "/v1/web-search", mapOf("q" to query, "num" to "$num", "speed" to "fast"), bearer())))

    /** POST /v1/extract: the main text of 1 to 20 pages, PDFs and Office files as Markdown, $0.80 per 1,000 pages. */
    fun extract(urls: List<String>): List<Page> {
        val body = buildJsonObject { putJsonArray("urls") { urls.take(20).forEach { add(it) } }; put("format", "markdown") }
        val data = data(call("POST", "/v1/extract", emptyMap(), bearer(), body.toString()))
        return json.decodeFromJsonElement(data.jsonObject["results"] ?: return emptyList())
    }

    /** GET /customsearch/v1, key= in the address, as Google's Custom Search JSON API took it. */
    fun googleCse(query: String, num: Int = 10): CseResponse =
        decode(call("GET", "/customsearch/v1", mapOf("key" to key(), "q" to query, "num" to "$num"), emptyMap()))

    /** GET /v7.0/search with Ocp-Apim-Subscription-Key, as Bing Web Search v7 took it. */
    fun bing(query: String, count: Int = 10): BingResponse =
        decode(call("GET", "/v7.0/search", mapOf("q" to query, "count" to "$count"), mapOf("Ocp-Apim-Subscription-Key" to key())))

    /** POST /tavily/search with a Bearer key, as Tavily took it. */
    fun tavily(query: String, maxResults: Int = 5): TavilyResponse =
        decode(call("POST", "/tavily/search", emptyMap(), bearer(),
            buildJsonObject { put("query", query); put("max_results", maxResults) }.toString()))

    /** POST /exa/search with x-api-key, as Exa took it. */
    fun exa(query: String, numResults: Int = 10): ExaResponse =
        decode(call("POST", "/exa/search", emptyMap(), mapOf("x-api-key" to key()),
            buildJsonObject { put("query", query); put("numResults", numResults) }.toString()))

    /** Every drop-in API SpecStream answers, live. No key. */
    fun dialects(): List<Dialect> =
        json.decodeFromJsonElement(data(call("GET", "/v1/search-dialects", emptyMap(), emptyMap())).jsonObject["dialects"]!!)

    /** Public data lists whose names match the words, largest first. No key. */
    fun findLists(words: String, limit: Int = 10): List<DataList> =
        json.decodeFromJsonElement(call("GET", "/v1/data/lists/search", mapOf("q" to words, "limit" to "$limit"), emptyMap()).jsonObject["lists"]!!)

    /** The 10 newest rows of a list, every value as text ("" when empty). No key. */
    fun listSample(page: String): List<Map<String, String>> {
        val reply = call("GET", "/v1/data/lists/sample", mapOf("page" to page), emptyMap()).jsonObject
        val columns = json.decodeFromJsonElement<List<String>>(reply["columns"] ?: return emptyList())
        val rows = json.decodeFromJsonElement<List<JsonObject>>(reply["rows"] ?: return emptyList())
        return rows.map { row -> columns.associateWith { (row[it] as? JsonPrimitive)?.contentOrNull.orEmpty() } }
    }

    private inline fun <reified T> decode(element: JsonElement): T = json.decodeFromJsonElement(element)

    private fun data(element: JsonElement): JsonElement = element.jsonObject["data"] ?: element

    private fun key(): String = apiKey.ifBlank {
        throw IllegalStateException("Set SPECSTREAM_API_KEY: create a key under Agents & API at https://specstream.ai/workspace")
    }

    private fun bearer() = mapOf("Authorization" to "Bearer ${key()}")

    private fun call(method: String, path: String, query: Map<String, String>, headers: Map<String, String>, body: String? = null): JsonElement {
        val qs = query.entries.joinToString("&") { "${enc(it.key)}=${enc(it.value)}" }
        val connection = URL(baseUrl.trimEnd('/') + path + if (qs.isEmpty()) "" else "?$qs").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "kotlin-specstream-search/1.0")
            headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw SpecStreamException(status, text)
            return json.parseToJsonElement(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
