package com.subtube.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Ask about this video", answered by Google's Gemini, which can watch a public YouTube video
 * itself. It uses the user's own free API key from Google AI Studio, so there is no My Tube server
 * and no sign-in; the key stays on the phone.
 */
object Ai {
    data class Message(val fromUser: Boolean, val text: String)

    class AiError(message: String) : Exception(message)

    private const val PREFS = "ai"
    private val MODELS = listOf("gemini-2.5-flash", "gemini-flash-latest", "gemini-2.0-flash")

    fun key(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("key", "").orEmpty()

    fun saveKey(context: Context, key: String) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("key", key.trim()).apply()

    private const val INSTRUCTIONS = """You are a study helper inside a YouTube app. The user is watching the attached video.
Answer only from the video. Keep answers short and clear, with short paragraphs or bullet points.
When you point at a moment in the video, write its time in square brackets like [4:05] or [1:02:30].
Reply in the language the user writes in; if they write Hinglish (Hindi in English letters), reply in Hinglish."""

    /** The request body Gemini expects. The video goes with the first question only. */
    fun body(videoId: String, history: List<Message>): JSONObject {
        val contents = JSONArray()
        history.forEachIndexed { i, m ->
            val parts = JSONArray()
            if (i == 0) parts.put(JSONObject().put("file_data", JSONObject().put("file_uri", "https://www.youtube.com/watch?v=$videoId")))
            parts.put(JSONObject().put("text", m.text))
            contents.put(JSONObject().put("role", if (m.fromUser) "user" else "model").put("parts", parts))
        }
        return JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", INSTRUCTIONS))))
            .put("contents", contents)
            // Low resolution frames: a long lecture still fits the free tier, and answers come faster.
            .put("generationConfig", JSONObject().put("mediaResolution", "MEDIA_RESOLUTION_LOW"))
    }

    /** Sends the conversation and returns Gemini's answer. [history] ends with the user's question. */
    suspend fun ask(key: String, videoId: String, history: List<Message>): String = withContext(Dispatchers.IO) {
        if (key.isBlank()) throw AiError("Add your Gemini API key first.")
        val payload = body(videoId, history).toString()
        var last: AiError? = null
        for (model in MODELS) {
            val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "POST"
                conn.connectTimeout = 20_000
                conn.readTimeout = 180_000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("x-goog-api-key", key.trim())
                conn.outputStream.use { it.write(payload.toByteArray()) }
                val code = conn.responseCode
                val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
                if (code in 200..299) return@withContext answer(text)
                val err = runCatching { JSONObject(text).getJSONObject("error").optString("message") }.getOrDefault("")
                last = AiError(explain(code, err))
                // A model that doesn't exist for this key: try the next one. Anything else won't get better.
                if (code != 404) throw last
            } catch (e: AiError) {
                throw e
            } catch (e: Exception) {
                throw AiError("Couldn't reach Gemini. Check your internet and try again.")
            } finally {
                conn.disconnect()
            }
        }
        throw last ?: AiError("Gemini didn't answer. Try again.")
    }

    fun answer(json: String): String {
        val o = JSONObject(json)
        val parts = o.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val text = (0 until (parts?.length() ?: 0)).joinToString("") { parts!!.optJSONObject(it)?.optString("text").orEmpty() }.trim()
        if (text.isNotEmpty()) return text
        val blocked = o.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        throw AiError(if (blocked.isNotEmpty()) "Gemini wouldn't answer that one." else "Gemini didn't answer. Try asking another way.")
    }

    private fun explain(code: Int, message: String): String = when {
        code == 400 && message.contains("API key", true) -> "That API key isn't valid. Copy it again from Google AI Studio."
        code == 403 -> "That API key isn't allowed to use Gemini. Make a new key in Google AI Studio."
        code == 429 -> "The free Gemini limit is used up for now. Try again in a minute, or tomorrow for long videos."
        message.contains("token", true) && message.contains("exceed", true) -> "This video is too long for the free key. Try a shorter one."
        message.isNotEmpty() -> "Gemini: $message"
        else -> "Gemini error $code. Try again."
    }

    private val TIME = Regex("\\[((?:\\d{1,2}:)?\\d{1,2}:\\d{2})]")

    /** Seconds for every [m:ss] / [h:mm:ss] in an answer, with where it sits, so taps can seek. */
    fun timestamps(text: String): List<Pair<IntRange, Int>> = TIME.findAll(text).map { m ->
        val secs = m.groupValues[1].split(':').fold(0) { acc, p -> acc * 60 + p.toInt() }
        m.range to secs
    }.toList()
}
