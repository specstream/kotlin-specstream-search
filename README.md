# Kotlin client for live web search, page extraction and the Google CSE, Bing, Tavily and Exa APIs

One Kotlin file for the JVM and Android, on `HttpURLConnection` and kotlinx.serialization, for [SpecStream](https://specstream.ai/search-api?src=gh-kotlin), the live web data engine. One key answers SpecStream's own Search and Extract APIs and the drop-in routes that speak Google Custom Search, Bing Web Search v7, Tavily and Exa in their own request and reply shapes.

| Method | Route on `https://api.specstream.ai` | Key goes | Returns |
|---|---|---|---|
| `webSearch` | `GET /v1/web-search` on the fast tier | `Authorization: Bearer` | `SearchResult(answer, sources)` |
| `extract` | `POST /v1/extract`, up to 20 URLs | `Authorization: Bearer` | `List<Page>`, text as Markdown |
| `googleCse` | `GET /customsearch/v1` | `key=` in the address | `CseResponse(items)` |
| `bing` | `GET /v7.0/search` | `Ocp-Apim-Subscription-Key` | `BingResponse(webPages.value)` |
| `tavily` | `POST /tavily/search` | `Authorization: Bearer` | `TavilyResponse(results)` |
| `exa` | `POST /exa/search` | `x-api-key` | `ExaResponse(results)` |
| `dialects`, `findLists`, `listSample` | `/v1/search-dialects`, `/v1/data/lists/...` | none | drop-in APIs, public data lists, newest rows |

Every search runs on the fast tier: $1 per 1,000 searches, 937 ms median over 6,548 live calls in the 7 days to December 1, 2026. Google ends the Custom Search JSON API on January 1, 2027, and Microsoft retired the Bing Search APIs in August 2025; both requests answer here unchanged.

## Run

```bash
git clone https://github.com/specstream/kotlin-specstream-search
cd kotlin-specstream-search
./gradlew -q run --args="check"          # live, no key
```

```
API reachable: 70 drop-in APIs on 78 routes
  Google Custom Search JSON API    replaces https://www.googleapis.com
  Tavily                           replaces https://api.tavily.com
  Exa                              replaces https://api.exa.ai
  Brave Search API                 replaces https://api.search.brave.com
```

Get a key under Agents & API at [specstream.ai/workspace](https://specstream.ai/workspace). A new account gets $2 of credit with no card, which is 2,000 fast searches.

```bash
export SPECSTREAM_API_KEY=your_key
./gradlew -q run --args="search EU AI Act guidance for general purpose models"
./gradlew -q run --args="extract https://kotlinlang.org/docs/whatsnew20.html"
./gradlew -q run --args="cse best crm for startups"
./gradlew -q run --args="lists bank failures texas"
```

## In your code

Copy [`SpecStream.kt`](src/main/kotlin/ai/specstream/SpecStream.kt) into your project and add the serialization plugin and library:

```kotlin
plugins { kotlin("plugin.serialization") version "2.0.21" }
dependencies { implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3") }
```

```kotlin
val client = SpecStream()                       // reads SPECSTREAM_API_KEY, or SpecStream("your_key")

val result = client.webSearch("latest PostgreSQL release notes", num = 10)
result.answer?.value?.let { println("Answer: $it (${result.answer.page})") }
result.sources.forEach { println("${it.title}  ${it.url}") }

val pages = client.extract(listOf("https://www.postgresql.org/docs/release/"))
println(pages.first().text)                     // Markdown, also from PDFs and Office files
```

Every field the API may leave out or send as `null` is nullable or has a default, so a missing date or title never breaks decoding. A reply outside 2xx throws `SpecStreamException` with the status and the body in that route's own error shape. Calls block, so on Android run them off the main thread, for example `withContext(Dispatchers.IO) { client.webSearch(q) }`, and declare the `INTERNET` permission.

## Moving code you already have

Keep your request and change the base address:

```diff
- https://www.googleapis.com/customsearch/v1?key=GOOGLE_KEY&cx=CX&q=...
+ https://api.specstream.ai/customsearch/v1?key=SPECSTREAM_KEY&q=...
- https://api.bing.microsoft.com/v7.0/search
+ https://api.specstream.ai/v7.0/search
- https://api.tavily.com/search
+ https://api.specstream.ai/tavily/search
- https://api.exa.ai/search
+ https://api.specstream.ai/exa/search
```

`client.dialects()` lists all 70 APIs SpecStream answers, live, each with the address it replaces. SerpApi, Serper, Brave, Firecrawl and Jina Reader are among them.

## Tested

`./gradlew test` (Kotlin 2.0.21, Gradle 8.10, JDK 21, bytecode for Java 11) runs every method against a local stub of its route's reply shape with null answers, titles and dates, checks that each route sends the key where its original API took it, the fast tier and the error type, then calls the no key routes live: 70 drop-in APIs on 78 routes, the Texas bank failures list, and the newest SAFE crowdfunding raises with their 10 digit SEC CIKs intact. On Android the same `HttpURLConnection` and kotlinx.serialization calls apply.

## Prices

| | Price |
|---|---|
| Free credit on sign-up | $2, which is 2,000 fast searches, no card |
| Fast search, every drop-in route | $1 per 1,000 |
| Default search tier | $5 per 1,000 |
| Extract API, page text as Markdown | $0.80 per 1,000 pages |
| [Monthly Pro Pass](https://specstream.ai/v1/billing/credit-plans/checkout?plan=starter) | $49 a month: 5,000 ready list rows a month and $49 of API credit |

* Search API, first on WideSearch and 99 on SimpleQA Verified: [specstream.ai/search-api](https://specstream.ai/search-api)
* Extract API: [specstream.ai/extract-api](https://specstream.ai/extract-api)
* Moving from Google Custom Search: [specstream.ai/migrate/google-cse](https://specstream.ai/migrate/google-cse)
* Moving from Bing Web Search v7: [specstream.ai/migrate/bing-web-search-v7](https://specstream.ai/migrate/bing-web-search-v7)
* Every drop-in API: [specstream.ai/migrate](https://specstream.ai/migrate)
* Prices: [specstream.ai/pricing](https://specstream.ai/pricing)

## Related data and plans

* Side by side: [SerpApi alternative](https://specstream.ai/alternatives/serpapi), [Exa alternative](https://specstream.ai/alternatives/exa), [Tavily alternative](https://specstream.ai/alternatives/tavily), [Firecrawl alternative](https://specstream.ai/alternatives/firecrawl)
* Open samples with DOIs: [SpecStream tools](https://zenodo.org/records/23904369) and [Open Web Authority 100K](https://zenodo.org/records/24798026)
* API reference, quickstarts and the MCP server: [specstream.ai/docs](https://specstream.ai/docs)
* Every request ready to run in Postman: [SpecStream API collection](https://www.postman.com/specstream-9463290/specstream/collection/b1o0cmn/specstream-api)
* Ready datasets searched in plain words: [dataset finder](https://specstream.ai/tools/dataset-finder)
* Current offers: [specstream.ai/deals](https://specstream.ai/deals)
* Monthly plans: Starter $49, Growth $199 and Scale $499, each fee paid back as API credit; Enterprise from $2,500 a month. Every new account starts with $2 of credit, no card: [specstream.ai/pricing](https://specstream.ai/pricing)

## License

MIT
