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

    /** The lines of a subscriptions screenshot that look like channel names. */
    fun namesFromScreenshot(lines: List<String>): List<Entry> = lines
        .map { it.trim().trimEnd('•', '·', '.', ' ').trimStart('•', '·', '@', ' ') }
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
    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).lowercase().filter { it.isLetterOrDigit() }.replace("rn", "m")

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
