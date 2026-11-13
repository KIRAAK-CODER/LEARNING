package com.subtube.app

enum class Kind { APP, SITE, FEED, SYSTEM, TEST }

/** What to cover the screen with: [what] is blocked, because of [reason]. */
data class Verdict(val what: String, val reason: String, val kind: Kind)

/** The blocking decisions, kept free of Android screen-reading so they can be tested directly. */
object Blocker {
    const val YOUTUBE = "com.google.android.youtube"
    const val INSTAGRAM = "com.instagram.android"
    private const val SWITCHED_OFF = "You switched this off in SubTube."

    val SHORTS = Verdict("YouTube Shorts", SWITCHED_OFF, Kind.FEED)
    val REELS = Verdict("Instagram Reels", SWITCHED_OFF, Kind.FEED)

    fun forApp(pkg: String, s: AppState): Verdict? {
        for (r in s.rules) {
            if (r.isSite || r.target != pkg) continue
            Store.blockReason(r)?.let { return Verdict(r.label, it, Kind.APP) }
        }
        return null
    }

    class UrlResult(val verdict: Verdict?, val rules: List<Rule>)

    /** [raw] is whatever the browser's address bar shows. [rules] are the website rules for that page. */
    fun forUrl(raw: String, s: AppState): UrlResult {
        val (host, path) = splitUrl(raw) ?: return UrlResult(null, emptyList())
        val matching = s.rules.filter { it.isSite && hostMatches(host, it.target) }
        for (r in matching) Store.blockReason(r)?.let { return UrlResult(Verdict(r.label, it, Kind.SITE), matching) }
        val verdict = when {
            s.blockShorts && hostMatches(host, "youtube.com") && path.startsWith("/shorts") -> SHORTS.copy(kind = Kind.SITE)
            s.blockReels && hostMatches(host, "instagram.com") && path.startsWith("/reel") -> REELS.copy(kind = Kind.SITE)
            s.blockAdult && isAdultHost(host) -> Verdict("This website", ADULT_REASON, Kind.SITE)
            s.blockAdult && isSearchEngine(host) && isAdultSearch(path) -> Verdict("This search", ADULT_REASON, Kind.SITE)
            else -> null
        }
        return UrlResult(verdict, matching)
    }

    /** "https://m.youtube.com/shorts/x?y" -> ("m.youtube.com", "/shorts/x?y"); null if not an address. */
    fun splitUrl(raw: String): Pair<String, String>? {
        var t = raw.trim().lowercase()
        if (t.isEmpty() || t.contains(' ')) return null
        t = t.substringAfter("://")
        val hostEnd = t.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val host = (if (hostEnd < 0) t else t.substring(0, hostEnd)).substringBefore(':').removePrefix("www.")
        if (!host.contains('.')) return null
        return host to (if (hostEnd < 0) "/" else t.substring(hostEnd))
    }

    fun hostMatches(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    /** Turns whatever the user typed ("https://www.Reddit.com/r/x") into a bare domain. */
    fun cleanDomain(input: String): String? = splitUrl(input)?.first

    private const val ADULT_REASON = "Adult content is blocked in SubTube."

    /** A real address has a dotted host ending in letters; "9.30" or "v1.2" do not count. */
    private val HOST = Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)*\\.[a-z]{2,}$")

    fun looksLikeAddress(text: String): Boolean {
        if (text.length !in 4..2000) return false
        val host = splitUrl(text)?.first ?: return false
        return HOST.matches(host)
    }

    // Matched anywhere inside the host name, so "bestpornvideos.xyz" and mirror domains are caught too.
    private val ADULT_WORDS = listOf(
        "porn", "p0rn", "pr0n", "xxx", "xnxx", "xxnx", "xvideo", "xhamster", "hentai", "hanime", "nhentai",
        "redtube", "youjizz", "brazzers", "bangbros", "naughtyamerica", "realitykings", "mofos", "playboy", "penthouse",
        "onlyfans", "fansly", "fapello", "faphouse", "fapdu", "chaturbate", "stripchat", "bongacams", "livejasmin",
        "myfreecams", "camsoda", "cam4", "camgirl", "camwhore", "spankbang", "eporner", "tube8", "tnaflix", "txxx",
        "hclips", "beeg", "motherless", "rule34", "erome", "nsfw", "nude", "nudity", "boobs", "pussy", "milf", "bdsm",
        "fetish", "erotic", "escort", "hookup", "literotica", "sexstories", "xossip", "antarvasna", "desibaba", "desi49",
        "masa49", "kamababa", "mmsbee", "mmsdose", "aagmaal", "indianbf", "bfvideo", "bluefilm", "xmaza", "hotmoza",
        "missav", "supjav", "jable", "thisav", "javhd", "javmost", "iporntv", "ixxx", "adultfriendfinder", "fuck", "lust",
        "thothub", "coomer", "kemono", "imagefap", "sex", "jav",
    )
    /** Ordinary words and places that merely contain "sex". */
    private val SEX_SAFE = listOf("essex", "sussex", "wessex", "middlesex", "unisex", "sexton", "sextet", "sextant")
    private val ADULT_DOMAINS = listOf(
        "4tube.com", "drtuber.com", "sunporno.com", "manyvids.com", "clips4sale.com", "f95zone.to", "e-hentai.org",
        "pichunter.com", "ashemaletube.com", "cliphunter.com", "vjav.com", "upornia.com", "hqporner.com", "daftsex.com",
    )

    fun isAdultHost(host: String): Boolean {
        if (ADULT_DOMAINS.any { hostMatches(host, it) }) return true
        val labels = host.split('.')
        return ADULT_WORDS.any { w ->
            when (w) {
                // Too short to trust inside longer words ("java"): require it at the start of a label.
                "jav" -> labels.any { it.startsWith("jav") && !it.startsWith("java") }
                "sex" -> labels.any { l -> l.contains("sex") && SEX_SAFE.none { l.contains(it) } }
                else -> host.contains(w)
            }
        }
    }

    private val SEARCH_HOSTS = listOf("bing.com", "duckduckgo.com", "yahoo.com", "yandex.com", "search.brave.com", "ecosia.org", "startpage.com")

    private fun isSearchEngine(host: String) =
        host.startsWith("google.") || host.contains(".google.") || SEARCH_HOSTS.any { hostMatches(host, it) }

    private val ADULT_SEARCH_WORDS = setOf(
        "sex", "sexy", "porn", "porno", "pornhub", "xxx", "nude", "nudes", "naked", "hentai", "nsfw", "boobs", "pussy",
        "milf", "xvideos", "xnxx", "xhamster", "onlyfans", "bluefilm", "chudai", "sexvideo", "bfvideo",
    )

    /** Whether a search-results address ("/search?q=...") is looking for adult content. */
    fun isAdultSearch(path: String): Boolean {
        val words = path.replace("%20", " ").split(Regex("[^a-z0-9]+"))
        return words.any { it in ADULT_SEARCH_WORDS || it.contains("porn") || it.contains("xxx") }
    }
}
