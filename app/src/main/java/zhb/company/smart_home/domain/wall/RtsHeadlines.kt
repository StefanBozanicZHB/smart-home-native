package zhb.company.smart_home.domain.wall

/**
 * Top headlines from the RTS news page (`https://www.rts.rs/vesti.html`). RTS no longer publishes
 * a usable RSS feed, so the page is read: every story link there looks like
 * `<a href="/vesti/<section>/<id>/<slug>.html" title="<headline>">`, top stories first. Stories are
 * taken once each (by id), in page order. If RTS changes the page, this finds nothing and the wall
 * says so; it never reads anything else from the page.
 */
object RtsHeadlines {
    const val URL = "https://www.rts.rs/vesti.html"

    private val LINK = Regex("""href="/vesti/[a-z0-9-]+/(\d+)/[^"]+\.html"\s+title="([^"]{12,300})"""")

    fun parse(html: String, max: Int = 10): List<String> {
        val seen = HashSet<String>()
        return LINK.findAll(html)
            .filter { seen.add(it.groupValues[1]) }
            .map { unescape(it.groupValues[2]).trim() }
            .filter { it.isNotEmpty() }
            .take(max)
            .toList()
    }

    private fun unescape(s: String): String = s
        .replace("&quot;", "\"").replace("&#34;", "\"")
        .replace("&#39;", "'").replace("&apos;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
}
