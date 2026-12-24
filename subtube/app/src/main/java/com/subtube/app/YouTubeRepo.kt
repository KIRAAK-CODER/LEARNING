package com.subtube.app

import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Reads public YouTube pages directly. No Google login, no API key. */
object YouTubeRepo {
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 25_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "en")
        c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI")
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("YouTube answered ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun initialData(html: String): JSONObject? {
        val start = html.indexOf("var ytInitialData = ")
        if (start < 0) return null
        val from = start + "var ytInitialData = ".length
        val end = html.indexOf(";</script>", from)
        if (end < 0) return null
        return runCatching { JSONObject(html.substring(from, end)) }.getOrNull()
    }

    /** Collects every object stored under [key], anywhere in the tree. */
    private fun collect(node: Any?, key: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> for (k in node.keys()) {
                val v = node.opt(k)
                if (k == key && v is JSONObject) out.add(v)
                collect(v, key, out)
            }
            is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), key, out)
        }
    }

    private fun JSONObject.path(vararg keys: Any): Any? {
        var cur: Any? = this
        for (k in keys) {
            cur = when {
                cur is JSONObject && k is String -> cur.opt(k)
                cur is JSONArray && k is Int -> cur.opt(k)
                else -> return null
            }
        }
        return cur
    }

    private fun text(o: Any?): String = when (o) {
        is String -> o
        is JSONObject -> when {
            o.has("simpleText") -> o.optString("simpleText")
            o.has("content") -> o.optString("content")
            o.has("runs") -> {
                val runs = o.optJSONArray("runs")
                (0 until (runs?.length() ?: 0)).joinToString("") { runs!!.optJSONObject(it)?.optString("text").orEmpty() }
            }
            else -> ""
        }
        else -> ""
    }

    private fun fixUrl(u: String) = if (u.startsWith("//")) "https:$u" else u

    private val idRegex = Regex("\"externalId\":\"(UC[\\w-]{22})\"")
    private val canonicalRegex = Regex("<link rel=\"canonical\" href=\"https://www\\.youtube\\.com/channel/(UC[\\w-]{22})\"")
    private val titleRegex = Regex("<meta property=\"og:title\" content=\"([^\"]*)\"")
    private val imageRegex = Regex("<meta property=\"og:image\" content=\"([^\"]*)\"")

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    private fun channelFromPage(url: String): Channel? {
        val html = get(url)
        val id = idRegex.find(html)?.groupValues?.get(1) ?: canonicalRegex.find(html)?.groupValues?.get(1) ?: return null
        val name = titleRegex.find(html)?.groupValues?.get(1)?.let(::unescape) ?: return null
        val avatar = imageRegex.find(html)?.groupValues?.get(1)?.let(::unescape).orEmpty()
        val handle = Regex("youtube\\.com/(@[\\w.\\-]+)").find(url)?.groupValues?.get(1).orEmpty()
        return Channel(id, name, avatar, handle)
    }

    /** Accepts a channel name, an @handle, or a channel link. */
    suspend fun searchChannels(query: String): List<Channel> = withContext(Dispatchers.IO) {
        val q = query.trim()
        when {
            q.contains("youtube.com/") -> {
                val url = (if (q.startsWith("http")) q else "https://$q")
                    .replace("://m.youtube.com", "://www.youtube.com").replace("://youtube.com", "://www.youtube.com")
                listOfNotNull(channelFromPage(url))
            }
            q.startsWith("@") && !q.contains(' ') -> listOfNotNull(channelFromPage("https://www.youtube.com/$q"))
            else -> {
                // sp=EgIQAg== restricts the search to channels.
                val url = "https://www.youtube.com/results?search_query=${URLEncoder.encode(q, "UTF-8")}&sp=EgIQAg%3D%3D"
                val found = ArrayList<JSONObject>()
                collect(initialData(get(url)), "channelRenderer", found)
                // YouTube now and then answers with an empty page; one more try usually gets the results.
                if (found.isEmpty()) collect(initialData(get(url)), "channelRenderer", found)
                found.mapNotNull { r ->
                    val id = r.optString("channelId")
                    if (id.isEmpty()) return@mapNotNull null
                    val thumbs = r.path("thumbnail", "thumbnails") as? JSONArray
                    val avatar = thumbs?.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
                    // YouTube puts the @handle in subscriberCountText on this page.
                    val handle = text(r.opt("subscriberCountText")).takeIf { it.startsWith("@") }.orEmpty()
                    // ... and the subscriber count in videoCountText.
                    val subs = listOf("videoCountText", "subscriberCountText").map { text(r.opt(it)) }.firstOrNull { it.contains("subscriber") }.orEmpty()
                    Channel(id, text(r.opt("title")), fixUrl(avatar), handle, subscribers = Import.count(subs))
                }.distinctBy { it.id }.take(12)
            }
        }
    }

    private val channelIdRegex = Regex("UC[\\w-]{22}")

    /**
     * Finds the channel for one line of an import: a channel id, a link, an @handle or a name.
     * [fallbackName] is used when the channel's page can't be read but its id is known.
     */
    suspend fun resolve(entry: String, fallbackName: String = ""): Channel? = withContext(Dispatchers.IO) {
        val e = entry.trim()
        val id = channelIdRegex.find(e)?.value
        when {
            id != null && !e.contains("@") -> runCatching { channelFromPage("https://www.youtube.com/channel/$id") }.getOrNull()
                ?: fallbackName.takeIf { it.isNotBlank() }?.let { Channel(id, it, "", "") }
            // An exact handle or link; if it was misread, the name still finds the channel.
            e.startsWith("@") || e.contains("youtube.com/") -> runCatching { searchChannels(e).firstOrNull() }.getOrNull()
                ?: fallbackName.takeIf { it.isNotBlank() && it != e }?.let { n -> runCatching { Import.best(n, searchChannels(n)) }.getOrNull() }
            else -> {
                // One retry: with forty names in a row, a dropped connection should not lose a channel.
                val results = runCatching { searchChannels(e) }.getOrNull() ?: runCatching { delay(800); searchChannels(e) }.getOrNull()
                results?.let { Import.best(e, it) }
            }
        }
    }

    private val agoRegex = Regex("(\\d+)\\s*([a-zA-Z]+)")

    /** "11h ago", "3 days ago", "Streamed 2 weeks ago" -> approximate timestamp. */
    private fun parseAgo(s: String, now: Long): Long {
        val m = agoRegex.find(s) ?: return now
        val n = m.groupValues[1].toLongOrNull() ?: return now
        val u = m.groupValues[2].lowercase()
        val unit = when {
            u.startsWith("mo") -> 30 * DAY_MS
            u.startsWith("y") -> 365 * DAY_MS
            u.startsWith("w") -> 7 * DAY_MS
            u.startsWith("d") -> DAY_MS
            u.startsWith("h") -> 3_600_000L
            u.startsWith("m") -> 60_000L
            else -> 1_000L
        }
        return now - n * unit
    }

    /** Every ordinary video listed on a page, in page order. Works for the Videos tab and for playlists. */
    private fun parseVideos(data: JSONObject, ch: Channel, now: Long): List<Video> {
        val out = ArrayList<Video>()

        val lockups = ArrayList<JSONObject>()
        collect(data, "lockupViewModel", lockups)
        for (l in lockups) {
            if (l.optString("contentType") != "LOCKUP_CONTENT_TYPE_VIDEO") continue
            val id = l.optString("contentId")
            if (id.isEmpty()) continue
            val title = text(l.path("metadata", "lockupMetadataViewModel", "title"))
            val parts = ArrayList<JSONObject>()
            collect(l.path("metadata", "lockupMetadataViewModel", "metadata"), "text", parts)
            val published = parts.map { text(it) }.firstOrNull { it.contains("ago") }.orEmpty()
            val badges = ArrayList<JSONObject>()
            collect(l.opt("contentImage"), "thumbnailBadgeViewModel", badges)
            val duration = badges.map { it.optString("text") }.firstOrNull { it.contains(':') }.orEmpty()
            val sources = l.path("contentImage", "thumbnailViewModel", "image", "sources") as? JSONArray
            val thumb = sources?.optJSONObject(sources.length() - 1)?.optString("url").orEmpty()
            out.add(Video(id, title, ch.id, ch.name, thumb.ifEmpty { "https://i.ytimg.com/vi/$id/mqdefault.jpg" },
                duration, published, parseAgo(published, now)))
        }

        // Older page layouts.
        for (key in listOf("videoRenderer", "playlistVideoRenderer")) {
            val renderers = ArrayList<JSONObject>()
            collect(data, key, renderers)
            for (r in renderers) {
                val id = r.optString("videoId")
                if (id.isEmpty()) continue
                val published = text(r.opt("publishedTimeText"))
                out.add(Video(id, text(r.opt("title")), ch.id, ch.name, "https://i.ytimg.com/vi/$id/mqdefault.jpg",
                    text(r.opt("lengthText")), published, parseAgo(published, now)))
            }
        }
        return out.distinctBy { it.id }
    }

    /**
     * Latest uploads from the channel's Videos tab. Shorts live on a separate tab,
     * so they never show up here.
     */
    private fun fetchVideos(ch: Channel): List<Video> {
        val data = initialData(get("https://www.youtube.com/channel/${ch.id}/videos")) ?: return emptyList()
        val out = parseVideos(data, ch, System.currentTimeMillis())
        // An empty page means YouTube changed its layout or blocked us; treat it as a failure
        // so the videos we already have are kept.
        if (out.isEmpty()) throw java.io.IOException("No videos found for ${ch.name}")
        // Keep page order as a tie-breaker: videos with the same "3 days ago" stay newest-first.
        return out.mapIndexed { i, v -> v.copy(publishedAt = v.publishedAt - i) }
    }

    private val playlistCache = HashMap<String, List<Playlist>>()
    private val playlistVideoCache = HashMap<String, List<Video>>()

    /** The playlists a channel has published, as shown on its Playlists tab. */
    /**
     * A channel's playlists and courses. Courses (lesson series such as a full Python course) sit in
     * their own tab on YouTube and some appear only there, so both tabs are read and merged.
     */
    suspend fun playlists(ch: Channel): List<Playlist> = withContext(Dispatchers.IO) {
        playlistCache[ch.id]?.let { return@withContext it }
        val courses = runCatching { coursesTab(ch) }.getOrDefault(emptyList())
        val lists = playlistsTab(ch)
        val courseIds = courses.map { it.id }.toSet()
        val found = (courses + lists.map { if (it.id in courseIds) it.copy(course = true) else it }).distinctBy { it.id }
        playlistCache[ch.id] = found
        found
    }

    private fun selectedTab(data: JSONObject, title: String): Boolean {
        val tabs = ArrayList<JSONObject>()
        collect(data, "tabRenderer", tabs)
        return tabs.any { it.optBoolean("selected") && it.optString("title") == title }
    }

    private fun playlistsTab(ch: Channel): List<Playlist> {
        val data = initialData(get("https://www.youtube.com/channel/${ch.id}/playlists")) ?: return emptyList()
        // A channel with no Playlists tab is redirected to its Home tab.
        if (!selectedTab(data, "Playlists")) return emptyList()
        val lockups = ArrayList<JSONObject>()
        collect(data, "lockupViewModel", lockups)
        return lockups.mapNotNull { l ->
            val type = l.optString("contentType")
            val course = type == "LOCKUP_CONTENT_TYPE_COURSE"
            if (type != "LOCKUP_CONTENT_TYPE_PLAYLIST" && !course) return@mapNotNull null
            val id = l.optString("contentId")
            if (id.isEmpty()) return@mapNotNull null
            val sources = l.path("contentImage", "collectionThumbnailViewModel", "primaryThumbnail", "thumbnailViewModel", "image", "sources") as? JSONArray
            val thumb = sources?.optJSONObject(minOf(1, sources.length() - 1))?.optString("url").orEmpty()
            val badges = ArrayList<JSONObject>()
            collect(l.opt("contentImage"), "thumbnailBadgeViewModel", badges)
            val count = badges.map { it.optString("text") }.firstOrNull { it.contains("video") || it.contains("lesson") || it.contains("episode") }.orEmpty()
            Playlist(id, text(l.path("metadata", "lockupMetadataViewModel", "title")), thumb, count, course)
        }.distinctBy { it.id }
    }

    private fun coursesTab(ch: Channel): List<Playlist> {
        val data = initialData(get("https://www.youtube.com/channel/${ch.id}/courses")) ?: return emptyList()
        if (!selectedTab(data, "Courses")) return emptyList()
        val found = ArrayList<JSONObject>()
        collect(data, "playlistRenderer", found)
        return found.mapNotNull { r ->
            val id = r.optString("playlistId").ifEmpty { return@mapNotNull null }
            val thumbs = (r.path("thumbnails", 0, "thumbnails") as? JSONArray)
            val thumb = thumbs?.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
            val n = r.optString("videoCount")
            Playlist(id, text(r.opt("title")), fixUrl(thumb), if (n.isNotEmpty()) "$n lessons" else text(r.opt("videoCountText")), course = true)
        }.distinctBy { it.id }
    }

    /** The videos in a playlist, in playlist order (the first page YouTube serves, about 100). */
    suspend fun playlistVideos(pl: Playlist, ch: Channel): List<Video> = withContext(Dispatchers.IO) {
        playlistVideoCache[pl.id]?.let { return@withContext it }
        val data = initialData(get("https://www.youtube.com/playlist?list=${pl.id}")) ?: return@withContext emptyList()
        val found = parseVideos(data, ch, System.currentTimeMillis())
        if (found.isNotEmpty()) playlistVideoCache[pl.id] = found
        found
    }

    /**
     * Shorts from the channel's own Shorts tab. A channel without one is redirected to its
     * Home tab, so the selected tab is checked before anything is read.
     */
    private fun fetchShorts(ch: Channel): List<Video> {
        val data = initialData(get("https://www.youtube.com/channel/${ch.id}/shorts")) ?: return emptyList()
        val tabs = ArrayList<JSONObject>()
        collect(data, "tabRenderer", tabs)
        if (tabs.none { it.optBoolean("selected") && it.optString("title") == "Shorts" }) return emptyList()
        val items = ArrayList<JSONObject>()
        collect(data, "shortsLockupViewModel", items)
        return items.mapNotNull { s ->
            val id = (s.path("onTap", "innertubeCommand", "reelWatchEndpoint", "videoId") as? String).orEmpty()
            if (id.isEmpty()) return@mapNotNull null
            val sources = s.path("thumbnailViewModel", "image", "sources") as? JSONArray
            val thumb = sources?.optJSONObject(sources.length() - 1)?.optString("url").orEmpty()
            Video(
                id, text(s.path("overlayMetadata", "primaryText")), ch.id, ch.name,
                thumb.ifEmpty { "https://i.ytimg.com/vi/$id/frame0.jpg" }, "", text(s.path("overlayMetadata", "secondaryText")), 0,
            )
        }.distinctBy { it.id }.take(30)
    }

    /** Refreshes every channel. Returns the names of channels that failed to load. */
    suspend fun refreshAll(): List<String> = coroutineScope {
        Store.purgeExpiredChannels()
        val channels = Store.state.channels
        val results = channels.map { ch ->
            // Shorts are a bonus: if that page fails, the channel's videos still count as loaded.
            async(Dispatchers.IO) { Triple(ch, runCatching { fetchVideos(ch) }, runCatching { fetchShorts(ch) }.getOrNull()) }
        }.awaitAll()
        val failed = results.filter { it.second.isFailure }.map { it.first.name }
        Store.update { s ->
            val live = s.channels.map { it.id }.toSet()
            val fresh = results.filter { it.second.isSuccess }.associate { it.first.id to it.second.getOrThrow() }
            // A channel that failed keeps the videos we already had for it.
            val kept = s.videos.filter { v -> v.channelId !in fresh && v.channelId in live }
            val all = (fresh.values.flatten() + kept).filter { it.channelId in live }.sortedByDescending { it.publishedAt }

            val freshShorts = results.filter { it.third != null }.associate { it.first.id to it.third!! }
            val shortsByChannel = channels.filter { it.id in live }.map { ch -> freshShorts[ch.id] ?: s.shorts.filter { it.channelId == ch.id } }
            // Shorts carry no date, so take turns: every channel's newest first, then second newest, and so on.
            val depth = shortsByChannel.maxOfOrNull { it.size } ?: 0
            val shorts = (0 until depth).flatMap { i -> shortsByChannel.mapNotNull { it.getOrNull(i) } }

            val ids = (all + shorts).map { it.id }.toSet()
            s.copy(videos = all, shorts = shorts, lastRefresh = System.currentTimeMillis(), watched = s.watched intersect ids)
        }
        failed
    }
}
