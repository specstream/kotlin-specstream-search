package ai.specstream

import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val client = SpecStream()
    val rest = args.drop(1).joinToString(" ")
    try {
        when (args.firstOrNull()) {
            "check" -> {
                val all = client.dialects()
                println("API reachable: ${all.mapNotNull { it.name }.toSet().size} drop-in APIs on ${all.size} routes")
                all.filter { it.replaces != null }.take(4).forEach { println("  %-32s replaces %s".format(it.name, it.replaces)) }
            }
            "search" -> client.webSearch(rest).let { r ->
                r.answer?.value?.let { println("Answer: $it\n  from ${r.answer.page}\n") }
                r.sources.forEachIndexed { i, s -> println("${i + 1}. ${s.title ?: s.url}\n   ${s.url}") }
            }
            "extract" -> client.extract(args.drop(1)).forEach { println(if (it.status == "ok") it.text else "Could not read ${it.url}: ${it.reason ?: it.status}") }
            "cse" -> client.googleCse(rest).items.forEach { println("${it.title}\n   ${it.link}") }
            "bing" -> client.bing(rest).webPages?.value.orEmpty().forEach { println("${it.name}\n   ${it.url}") }
            "tavily" -> client.tavily(rest).results.forEach { println("${it.title}\n   ${it.url}") }
            "exa" -> client.exa(rest).results.forEach { println("${it.title}\n   ${it.url}") }
            "lists" -> client.findLists(rest.ifBlank { "bank failures" }).forEach { println("%,10d  %s".format(it.rows, it.page)) }
            "sample" -> client.listSample(args.getOrElse(1) { "/data/bank-failures" }).forEach { println(it) }
            else -> println("Usage: check | search <q> | extract <url...> | cse|bing|tavily|exa <q> | lists <words> | sample <page>")
        }
    } catch (e: Exception) {
        System.err.println(e.message)
        exitProcess(1)
    }
}
