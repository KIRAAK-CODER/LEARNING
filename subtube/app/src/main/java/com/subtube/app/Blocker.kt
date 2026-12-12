package com.subtube.app

enum class Kind { APP, SITE, FEED, SYSTEM, TEST }

/** What to cover the screen with: [what] is blocked, because of [reason]. */
data class Verdict(val what: String, val reason: String, val kind: Kind)

/** The blocking decisions, kept free of Android screen-reading so they can be tested directly. */
object Blocker {
    const val YOUTUBE = "com.google.android.youtube"
    const val INSTAGRAM = "com.instagram.android"
    private const val SWITCHED_OFF = "You switched this off in My Tube."

    val SHORTS = Verdict("YouTube Shorts", SWITCHED_OFF, Kind.FEED)
    val REELS = Verdict("Instagram Reels", SWITCHED_OFF, Kind.FEED)
    /** A blocked search inside an app; in a browser the same verdict is used with [Kind.SITE]. */
    val SEARCH = Verdict("This search", "Safe Search is on in My Tube.", Kind.FEED)

    fun forApp(pkg: String, s: AppState): Verdict? {
        for (r in s.rules) {
            if (!coversApp(r, pkg)) continue
            Store.blockReason(r)?.let { return Verdict(appLabel(r), it, Kind.APP) }
        }
        return null
    }

    /**
     * Blocking a website also blocks that website's own app, the way people expect "block YouTube"
     * to work: youtube.com covers the YouTube app too.
     */
    val SITE_APPS: Map<String, List<String>> = mapOf(
        "youtube.com" to listOf(YOUTUBE, "com.google.android.youtube.tv", "com.vanced.android.youtube", "app.revanced.android.youtube"),
        "instagram.com" to listOf(INSTAGRAM, "com.instagram.lite", "com.instagram.barcelona"),
        "facebook.com" to listOf("com.facebook.katana", "com.facebook.lite"),
        "x.com" to listOf("com.twitter.android"),
        "twitter.com" to listOf("com.twitter.android"),
        "reddit.com" to listOf("com.reddit.frontpage"),
        "snapchat.com" to listOf("com.snapchat.android"),
        "tiktok.com" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "netflix.com" to listOf("com.netflix.mediaclient"),
        "primevideo.com" to listOf("com.amazon.avod.thirdpartyclient"),
        "hotstar.com" to listOf("in.startv.hotstar"),
        "pinterest.com" to listOf("com.pinterest"),
        "linkedin.com" to listOf("com.linkedin.android"),
        "threads.net" to listOf("com.instagram.barcelona"),
        "sharechat.com" to listOf("in.mohalla.sharechat"),
        "mxplayer.in" to listOf("com.mxtech.videoplayer.ad"),
        "telegram.org" to listOf("org.telegram.messenger"),
        "discord.com" to listOf("com.discord"),
    )

    fun coversApp(r: Rule, pkg: String): Boolean =
        if (r.isSite) SITE_APPS[r.target]?.contains(pkg) == true else r.target == pkg

    private fun appLabel(r: Rule): String =
        if (!r.isSite) r.label else r.target.substringBefore('.').replaceFirstChar { it.uppercase() }.let { if (it == "Youtube") "YouTube" else it }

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
            s.safeSearch && isAdultSearchUrl(host, path) -> SEARCH.copy(kind = Kind.SITE)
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

    private const val ADULT_REASON = "Adult content is blocked in My Tube."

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

    // Whole words, so "sussex" or "essexboy" never match "sex". English, Hinglish and Hindi.
    private val SEARCH_WORDS = setOf(
        "sex", "sexy", "sexi", "seks", "sexual", "porn", "porno", "pron", "p0rn", "xxx", "nude", "nudes", "nudity", "naked",
        "hentai", "nsfw", "boob", "boobs", "tits", "nipple", "nipples", "pussy", "vagina", "penis", "milf", "bdsm", "fetish",
        "erotic", "erotica", "horny", "orgasm", "blowjob", "handjob", "threesome", "anal", "fuck", "fucking", "fucked",
        "stripper", "striptease", "escort", "escorts", "camgirl", "upskirt", "onlyfans", "xvideos", "xnxx", "xhamster",
        "pornhub", "redtube", "youporn", "brazzers", "playboy", "bluefilm", "sexvideo", "bfvideo", "chudai", "chut", "lund",
        "gaand", "randi", "nangi", "nanga", "ashleel", "kamasutra", "masturbate", "masturbation", "hotsex", "adultvideo",
        "सेक्स", "सेक्सी", "नंगी", "नंगा", "चुदाई", "पोर्न", "अश्लील",
    )
    /** Counted even inside a longer word: "bestpornvideos", "xxxhd". */
    private val SEARCH_FRAGMENTS = listOf("porn", "xxx", "hentai", "xnxx", "xvideo")
    private val SEARCH_PHRASES = listOf(
        "blue film", "bf video", "sexy video", "adult video", "adult movie", "hot bhabhi", "desi mms", "viral mms", "leaked mms",
        "18+ video", "ब्लू फिल्म",
    )

    /** Whether something typed into a search box is looking for adult content. */
    fun isAdultQuery(raw: String): Boolean {
        val text = runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw).lowercase().replace('+', ' ')
        if (SEARCH_PHRASES.any(text::contains)) return true
        return text.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).any { w -> w in SEARCH_WORDS || SEARCH_FRAGMENTS.any(w::contains) }
    }

    /**
     * Whether a page address is an adult search. On a search engine the whole path counts; on any
     * other site only the part after "?", which is where a site's own search box puts the words.
     */
    fun isAdultSearchUrl(host: String, path: String): Boolean {
        val query = if (isSearchEngine(host)) path else path.substringAfter('?', "")
        return query.isNotEmpty() && isAdultQuery(query)
    }
}
