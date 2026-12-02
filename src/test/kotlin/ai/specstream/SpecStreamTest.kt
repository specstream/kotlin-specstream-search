package ai.specstream

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each route against a local stub of its reply shape (nulls included), with the key where that route takes it. */
class SpecStreamTest {
    private lateinit var server: HttpServer
    private val seen = mutableMapOf<String, String>()

    private val replies = mapOf(
        "/v1/web-search" to """{"data":{"request_id":"r","query":"q","took_ms":700,"price_usd":0.001,"answer":null,
            "sources":[{"url":"https://example.org/a","title":null,"snippet":"s","published":null,"site":"example.org"}]}}""",
        "/v1/extract" to """{"data":{"request_id":"r","took_ms":900,"price_usd":0.0008,"results":[
            {"url":"https://example.org/a","status":"ok","title":null,"text":"# A","published":null},
            {"url":"https://example.org/x","status":"blocked","reason":"the site refused","title":null,"text":"","published":null}]}}""",
        "/customsearch/v1" to """{"kind":"customsearch#search","items":[{"title":"A","link":"https://example.org/a","displayLink":"example.org","snippet":null}]}""",
        "/v7.0/search" to """{"_type":"SearchResponse","webPages":{"value":[{"name":"A","url":"https://example.org/a","snippet":"s"}]}}""",
        "/tavily/search" to """{"query":"q","answer":null,"results":[{"title":"A","url":"https://example.org/a","content":"s","score":0.9,"published_date":null}]}""",
        "/exa/search" to """{"results":[{"title":null,"url":"https://example.org/a","publishedDate":"2026-11-30"}]}""",
    )

    @BeforeTest fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val auth = listOf("Authorization", "Ocp-Apim-Subscription-Key", "x-api-key")
                .joinToString("|") { exchange.requestHeaders.getFirst(it) ?: "" }
            seen[path] = "${exchange.requestURI.rawQuery ?: ""} $auth ${exchange.requestBody.readBytes().decodeToString()}"
            val body = (replies[path] ?: """{"detail":"no route"}""").toByteArray()
            exchange.sendResponseHeaders(if (path in replies) 200 else 404, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    @AfterTest fun stop() = server.stop(0)

    private fun client(key: String = "test_key") = SpecStream(key, "http://127.0.0.1:${server.address.port}")

    @Test fun webSearchOnFastTierWithNullAnswer() {
        val result = client().webSearch("eu ai act", 5)
        assertNull(result.answer)
        assertEquals(Source(null, "https://example.org/a", "s", null), result.sources.single())
        assertTrue(seen["/v1/web-search"]!!.startsWith("q=eu%20ai%20act&num=5&speed=fast Bearer test_key"))
    }

    @Test fun extractKeepsPagesThatCouldNotBeRead() {
        val pages = client().extract(listOf("https://example.org/a", "https://example.org/x"))
        assertEquals("# A", pages[0].text)
        assertEquals("the site refused", pages[1].reason)
        assertTrue(seen["/v1/extract"]!!.contains("\"format\":\"markdown\""))
    }

    @Test fun eachDropInRouteTakesTheKeyWhereItsApiDid() {
        assertEquals("https://example.org/a", client().googleCse("crm").items.single().link)
        assertTrue(seen["/customsearch/v1"]!!.startsWith("key=test_key&q=crm"))
        assertEquals("A", client().bing("crm").webPages!!.value.single().name)
        assertTrue(seen["/v7.0/search"]!!.contains("|test_key|"))
        assertNull(client().tavily("crm").results.single().publishedDate)
        assertTrue(seen["/tavily/search"]!!.contains("Bearer test_key") && seen["/tavily/search"]!!.contains("\"max_results\":5"))
        assertEquals("2026-11-30", client().exa("crm").results.single().publishedDate)
        assertTrue(seen["/exa/search"]!!.contains("||test_key"))
    }

    @Test fun noKeyAndErrorsSayWhatToDo() {
        assertFailsWith<IllegalStateException> { client("").webSearch("x") }
        val error = assertFailsWith<SpecStreamException> { client().dialects() }
        assertEquals(404, error.status)
    }

    @Test fun liveNoKeyRoutes() {
        val live = SpecStream("", "https://api.specstream.ai")
        val dialects = live.dialects()
        println("live: ${dialects.mapNotNull { it.name }.toSet().size} drop-in APIs on ${dialects.size} routes")
        assertTrue(dialects.any { it.name == "Bing Web Search API v7" })
        assertTrue(live.findLists("bank failures texas").any { it.page == "/data/bank-failures/state/texas" })
        val rows = live.listSample("/data/crowdfunding/security/safe")
        assertEquals(10, rows.size)
        assertTrue(rows.all { it.getValue("SEC CIK").length == 10 })
        println("live: newest SAFE raise ${rows[0]["Company"]}, CIK ${rows[0]["SEC CIK"]}")
    }
}
