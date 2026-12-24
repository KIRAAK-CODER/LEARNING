package com.subtube.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject

/** What YouTube's player offers for the video that is open, as reported by assets/player_bridge.js. */
data class PlayerInfo(
    val video: String = "",
    /** An ad is showing: YouTube's own buttons must stay reachable. */
    val ad: Boolean = false,
    val audio: List<Option> = emptyList(),
    val audioNow: String = "",
    val quality: List<Option> = emptyList(),
    val qualityNow: String = "",
    val captions: List<Option> = emptyList(),
    val captionNow: String = "",
) {
    data class Option(val id: String, val name: String, val original: Boolean = false)

    /** The track being heard. Until one is chosen the player reports none, which means the original. */
    val audioTrack: Option? get() = audio.firstOrNull { it.id == audioNow } ?: audio.firstOrNull { it.original }

    companion object {
        fun parse(json: String): PlayerInfo {
            val o = JSONObject(json)
            fun list(key: String) = o.optJSONArray(key)?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Option(it.optString("id"), it.optString("name"), it.optBoolean("original")) }
            }.orEmpty().filter { it.id.isNotEmpty() && it.name.isNotEmpty() }.distinctBy { it.id }
            return PlayerInfo(
                o.optString("video"), o.optBoolean("ad"), list("audio"), o.optString("audioNow"),
                list("quality"), o.optString("qualityNow"), list("cc"), o.optString("ccNow"),
            )
        }

        /** The language part of a track id: "hi.3" and "hi|asr" are both "hi". */
        fun lang(id: String) = id.substringBefore('.').substringBefore('|')

        /** The option in language [want]: exactly that one, or a regional version of it ("en-US" for "en"). */
        fun inLanguage(options: List<Option>, want: String): Option? =
            options.firstOrNull { lang(it.id) == want } ?: options.firstOrNull { lang(it.id).substringBefore('-') == want.substringBefore('-') }

        private val HEIGHTS = mapOf("hd2160" to 2160, "hd1440" to 1440, "hd1080" to 1080, "hd720" to 720, "large" to 480, "medium" to 360, "small" to 240, "tiny" to 144)

        /** The best quality on offer that is not above [want]. */
        fun qualityFor(options: List<Option>, want: String): Option? {
            val max = HEIGHTS[want] ?: return null
            return options.filter { (HEIGHTS[it.id] ?: Int.MAX_VALUE) <= max }.maxByOrNull { HEIGHTS[it.id] ?: 0 }
        }
    }
}

/**
 * Talks to YouTube's player inside the web view for the things its public API leaves out: audio
 * tracks, quality, captions, and hiding YouTube's own buttons. Choices are remembered, so a video
 * with a Hindi track starts in Hindi once Hindi has been picked.
 */
class PlayerBridge(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private var reply: JavaScriptReplyProxy? = null
    private val applied = HashSet<String>()

    var info by mutableStateOf(PlayerInfo())
        private set
    var quality by mutableStateOf(prefs.getString("quality", "auto")!!)
        private set

    /** Must be called before the player page starts loading. */
    fun attach(web: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val origins = setOf("https://www.youtube.com", "https://www.youtube-nocookie.com")
        runCatching {
            WebViewCompat.addWebMessageListener(web, "MyTubeBridge", origins) { _, message, _, _, replyProxy ->
                reply = replyProxy
                message.data?.let { s -> runCatching { PlayerInfo.parse(s) }.getOrNull()?.let { i -> main.post { received(i) } } }
            }
            val js = app.assets.open("player_bridge.js").bufferedReader().use { it.readText() }
            WebViewCompat.addDocumentStartJavaScript(web, js, origins)
        }
    }

    internal fun received(i: PlayerInfo) {
        info = i
        if (i.ad || i.video.isEmpty()) return
        // Saved choices are applied once per video, as soon as the video says what it has.
        if (i.audio.size > 1 && applied.add("audio:" + i.video)) prefs.getString("audio", "")!!.takeIf { it.isNotEmpty() }?.let { want ->
            PlayerInfo.inLanguage(i.audio, want)?.takeIf { it.id != i.audioTrack?.id }?.let { send("audio", it.id) }
        }
        if (i.captions.isNotEmpty() && applied.add("cc:" + i.video)) prefs.getString("captions", "")!!.takeIf { it.isNotEmpty() }?.let { want ->
            PlayerInfo.inLanguage(i.captions, want)?.takeIf { it.id != i.captionNow }?.let { send("cc", it.id) }
        }
        if (i.quality.isNotEmpty() && quality != "auto" && applied.add("quality:" + i.video)) PlayerInfo.qualityFor(i.quality, quality)?.let { send("quality", it.id) }
    }

    fun chooseAudio(o: PlayerInfo.Option) {
        prefs.edit().putString("audio", if (o.original) "" else PlayerInfo.lang(o.id)).apply()
        info = info.copy(audioNow = o.id)
        send("audio", o.id)
    }

    /** null switches captions off. */
    fun chooseCaptions(o: PlayerInfo.Option?) {
        val lang = o?.let { PlayerInfo.lang(it.id) }.orEmpty()
        prefs.edit().putString("captions", lang).apply { if (lang.isNotEmpty()) putString("lastCaptions", lang) }.apply()
        info = info.copy(captionNow = o?.id.orEmpty())
        send("cc", o?.id.orEmpty())
    }

    /** The CC button: off if on, otherwise the last language used, or English, or whatever there is. */
    fun toggleCaptions() {
        if (info.captionNow.isNotEmpty()) return chooseCaptions(null)
        val last = prefs.getString("lastCaptions", "en")!!
        (PlayerInfo.inLanguage(info.captions, last) ?: PlayerInfo.inLanguage(info.captions, "en") ?: info.captions.firstOrNull())?.let(::chooseCaptions)
    }

    fun chooseQuality(id: String) {
        prefs.edit().putString("quality", id).apply()
        quality = id
        send("quality", id)
    }

    private fun send(type: String, id: String) {
        runCatching { reply?.postMessage(JSONObject().put("t", type).put("id", id).toString()) }
    }
}
