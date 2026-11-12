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
            s.blockAdult && isAdultHost(host) -> Verdict("This website", "Adult websites are switched off in SubTube.", Kind.SITE)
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

    private val ADULT_WORDS = listOf(
        "porn", "xxx", "hentai", "xvideos", "xnxx", "xhamster", "redtube", "youjizz", "brazzers", "onlyfans",
        "chaturbate", "stripchat", "spankbang", "eporner", "rule34", "fapello", "erome", "nsfw", "camgirl",
        "sexvid", "desisex", "hclips", "tube8", "youporn", "motherless", "bongacams", "livejasmin", "fansly",
        "xmovies", "sexstories", "literotica", "nudes", "fuck", "milf", "jav",
    )
    private val ADULT_DOMAINS = listOf(
        "sex.com", "beeg.com", "txxx.com", "tnaflix.com", "drtuber.com", "sunporno.com", "4tube.com",
        "cam4.com", "myfreecams.com", "manyvids.com", "clips4sale.com", "f95zone.to", "e-hentai.org",
        "imagefap.com", "thothub.to", "coomer.su", "kemono.su", "missav.com", "missav.ws", "aagmaal.com",
    )

    fun isAdultHost(host: String): Boolean {
        if (ADULT_DOMAINS.any { hostMatches(host, it) }) return true
        // "jav" alone is too short to trust inside longer words (e.g. "java"); require it as a label start.
        return ADULT_WORDS.any { w ->
            if (w == "jav") host.split('.').any { it.startsWith("jav") && !it.startsWith("java") } else host.contains(w)
        }
    }
}
