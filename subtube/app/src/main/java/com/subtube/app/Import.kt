package com.subtube.app

import java.io.InputStream
import java.text.Normalizer
import java.util.zip.ZipInputStream

/**
 * Turns whatever the user brings (screenshot text, a pasted list, a Google Takeout file) into a list
 * of things to look up on YouTube. Kept free of Android so it can be tested directly.
 */
object Import {
    /** One line to look up: [query] goes to YouTube, [label] is what the user sees. */
    data class Entry(val query: String, val label: String = query)

    // Words from YouTube's own screens (and the phone's status bar) that are never channel names.
    private val NOISE = setOf(
        "subscriptions", "subscription", "all", "manage", "home", "shorts", "you", "library", "search", "explore",
        "most relevant", "new activity", "a-z", "a–z", "new content", "personalized", "personalised", "live", "today",
        "yesterday", "this week", "this month", "older", "continue watching", "videos", "posts", "channels", "create",
        "notifications", "settings", "history", "playlists", "downloads", "your videos", "watch later", "liked videos",
        "subscribe", "subscribed", "mix", "music", "gaming", "news", "sports", "learning", "trending", "premium",
        "back", "done", "edit", "cancel", "ok", "more", "show more", "show less", "view all", "see all", "all subscriptions",
        "सब्सक्रिप्शन", "होम", "आप", "सभी",
    )
    private val TIME = Regex("^\\d{1,2}[:.]\\d{2}(\\s?[ap]m)?$", RegexOption.IGNORE_CASE)
    private val COUNTS = Regex("^[\\d.,]+\\s*[kmb]?\\s*(subscribers?|videos?|views?|%)?$", RegexOption.IGNORE_CASE)
    private val AGO = Regex("\\b(ago|minutes?|hours?|days?|weeks?|months?|years?|views?|subscribers?|watching)\\b", RegexOption.IGNORE_CASE)

    /** One line of text in a screenshot and where it sits, as fractions of the screenshot's width. */
    data class Line(val text: String, val left: Float, val top: Float, val bottom: Float) {
        val height get() = bottom - top
    }

    private val HANDLE = Regex("@[\\p{L}\\p{N}._-]{3,30}")

    /**
     * Channel names from a screenshot, using where each line sits. In a subscriptions list the names
     * all start at the same distance from the left, so whatever is written inside the channel
     * pictures, on buttons and in the bars is left out. An @handle under a name identifies the channel
     * exactly, so it is what gets looked up.
     */
    fun namesFromLayout(lines: List<Line>): List<Entry> {
        // The left edge shared by the most lines that could be names.
        val possible = lines.filter { namesFromScreenshot(listOf(it.text)).isNotEmpty() }
        val column = possible.maxByOrNull { a -> possible.count { kotlin.math.abs(it.left - a.left) < 0.025f } }
            ?.let { a -> possible.filter { kotlin.math.abs(it.left - a.left) < 0.025f } }.orEmpty()
        if (column.size < 3) return namesFromScreenshot(lines.map { it.text })
        // On a list page the names are one size; a much taller or smaller line is a heading or a note.
        val size = column.map { it.height }.sorted()[column.size / 2]
        val names = column.filter { it.height in size * 0.6f..size * 1.6f && !it.text.trim().startsWith("@") }.sortedBy { it.top }
        return names.flatMap { n ->
            val label = namesFromScreenshot(listOf(n.text)).firstOrNull()?.label ?: return@flatMap emptyList()
            val handle = lines.firstOrNull { it.top > n.top && it.top - n.bottom < size * 1.2f && kotlin.math.abs(it.left - n.left) < 0.04f && HANDLE.containsMatchIn(it.text) }
            listOf(Entry(handle?.let { HANDLE.find(it.text)!!.value.trimEnd('.', '-') } ?: label, label))
        }.distinctBy { it.label.lowercase() }
    }

    /**
     * The same screenshot read twice, once for Latin letters and once for Hindi. Lines with Hindi in
     * them come from the second reading, everything else from the first.
     */
    fun mergeReadings(latin: List<Line>, hindi: List<Line>): List<Line> {
        val better = hindi.filter { l -> l.text.count { it in '\u0900'..'\u097F' } >= 2 }
        return latin.filter { l -> better.none { h -> minOf(l.bottom, h.bottom) - maxOf(l.top, h.top) > 0.5f * minOf(l.height, h.height) && kotlin.math.abs(l.left - h.left) < 0.08f } } + better
    }

    /**
     * The one of YouTube's results that is really [asked]. Popular channels have tiny copies with the
     * very same name, so audience counts as well as the name: an exact name is worth a hundred times
     * the subscribers, no more.
     */
    fun best(asked: String, results: List<Channel>): Channel? {
        fun exact(c: Channel) = norm(c.name) == norm(asked) || norm(c.handle) == norm(asked)
        return results.filter { exact(it) || sameName(asked, it.name) }
            .maxByOrNull { kotlin.math.log10(it.subscribers + 1.0) + if (exact(it)) 2 else 0 } ?: results.firstOrNull()
    }

    /** "14.2M subscribers" -> 14200000. */
    fun count(text: String): Long {
        val m = Regex("([\\d.,]+)\\s*([KMB]?)", RegexOption.IGNORE_CASE).find(text) ?: return 0
        val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return 0
        return (n * when (m.groupValues[2].uppercase()) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; else -> 1.0 }).toLong()
    }

    /** The lines of a subscriptions screenshot that look like channel names. */
    fun namesFromScreenshot(lines: List<String>): List<Entry> = lines
        .map { it.trim().trimEnd('•', '·', '.', '…', ' ').trimStart('•', '·', '@', ' ') }
        .filter { l ->
            l.length in 2..40 &&
                l.lowercase() !in NOISE &&
                !TIME.matches(l) && !COUNTS.matches(l) && !AGO.containsMatchIn(l) &&
                l.count { it.isLetter() } >= 2
        }
        .distinctBy { it.lowercase() }
        .map { Entry(it) }

    /** A pasted list: one channel per line (or comma separated) as a name, @handle or link. */
    fun fromPaste(text: String): List<Entry> = text
        .split('\n', ',', ';')
        .map { it.trim().removePrefix("-").removePrefix("•").trim() }
        .filter { it.length >= 2 }
        .distinctBy { it.lowercase() }
        .map { Entry(it) }

    /**
     * Google Takeout's subscriptions.csv: "Channel Id,Channel Url,Channel Title". Also accepts the
     * whole Takeout .zip, in which case the csv is found inside it.
     */
    fun fromTakeout(input: InputStream, isZip: Boolean): List<Entry> {
        val text = if (!isZip) input.bufferedReader().readText() else ZipInputStream(input).use { zip ->
            var found: String? = null
            while (found == null) {
                val e = zip.nextEntry ?: break
                if (e.name.lowercase().endsWith(".csv") && e.name.lowercase().contains("subscri")) found = zip.bufferedReader().readText()
            }
            found.orEmpty()
        }
        return fromTakeoutCsv(text)
    }

    fun fromTakeoutCsv(text: String): List<Entry> = text.lines().mapNotNull { line ->
        val id = Regex("UC[\\w-]{22}").find(line)?.value ?: return@mapNotNull null
        // The title is the last column; it may be quoted and contain commas.
        val title = line.substringAfter("$id,", "").substringAfter(',', "").trim().removeSurrounding("\"").replace("\"\"", "\"")
            .ifEmpty { line.split(',').lastOrNull()?.trim()?.removeSurrounding("\"").orEmpty() }
        Entry(id, title.ifEmpty { id })
    }.distinctBy { it.query }

    // "rn" is the classic misreading of "m" in screenshots, so both sides treat them alike.
    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).lowercase().filter { it.isLetterOrDigit() || it in '\u0900'..'\u097F' }.replace("rn", "m")

    /** Whether the channel YouTube found really is the one asked for, so wrong guesses start unticked. */
    fun sameName(asked: String, found: String): Boolean {
        val a = norm(asked.removePrefix("@"))
        val b = norm(found)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b || b.contains(a) || a.contains(b)) return true
        // Allow a letter or two misread from a screenshot.
        if (kotlin.math.abs(a.length - b.length) > 2) return false
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        return d[a.length][b.length] <= (if (a.length >= 8) a.length / 4 else 1)
    }
}
