package com.subtube.app

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

const val DAY_MS = 24L * 60 * 60 * 1000
/** Longest lock there is, for Strict Lock and for a single block: a year, never "forever". */
const val MAX_STRICT_DAYS = 365
const val CHANNEL_LOCK_DAYS = 30
val PRESET_SITES = listOf("youtube.com", "instagram.com", "facebook.com")
/** Once you start editing the channel list, it locks itself after this long. */
const val EDIT_WINDOW_MS = DAY_MS

data class Channel(
    val id: String,
    val name: String,
    val avatar: String,
    val handle: String,
    /** Trusted-clock time at which a temporary channel removes itself; 0 = keep. */
    val expiresAt: Long = 0,
    /** Only known for search results, where it helps tell a real channel from a copy. Not saved. */
    val subscribers: Long = 0,
)

data class Video(
    val id: String,
    val title: String,
    val channelId: String,
    val channelName: String,
    val thumb: String,
    val duration: String,
    val published: String,
    val publishedAt: Long,
)

/** A playlist on a channel. Fetched when its channel page is opened; not stored. */
/** A playlist on a channel; [course] = one of YouTube's "Courses" (a lesson series). Fetched when the channel page opens; not stored. */
data class Playlist(val id: String, val title: String, val thumb: String, val count: String, val course: Boolean = false)

enum class Mode { BLOCK, LIMIT, SCHEDULE }

data class Rule(
    val id: String = UUID.randomUUID().toString(),
    val isSite: Boolean,
    /** Package name for an app, bare domain for a website. */
    val target: String,
    val label: String,
    val mode: Mode = Mode.BLOCK,
    val limitMin: Int = 30,
    val startMin: Int = 22 * 60,
    val endMin: Int = 6 * 60,
    /** Trusted-clock time until which this block can't be removed or loosened; 0 = not locked. */
    val lockUntil: Long = 0,
)

enum class HabitPlan { WEEKLY, MONTHLY, CUSTOM }

data class Habit(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    /** How much to do each time, in the user's own words ("20 pages", "30 min"). */
    val target: String,
    /** ISO weekdays this habit is planned for: 1 = Monday ... 7 = Sunday. */
    val days: Set<Int>,
    /** Epoch day it was created; earlier days are never counted as missed. */
    val createdDay: Long,
)

data class AppState(
    val channels: List<Channel> = emptyList(),
    val videos: List<Video> = emptyList(),
    /** Shorts from the subscribed channels only; `published` holds the view count text. */
    val shorts: List<Video> = emptyList(),
    val watched: Set<String> = emptySet(),
    val rules: List<Rule> = emptyList(),
    val blockShorts: Boolean = false,
    val blockReels: Boolean = false,
    val blockAdult: Boolean = false,
    /** Covers adult searches in any browser or app. */
    val safeSearch: Boolean = false,
    /** Trusted-clock time at which Strict Lock ends; 0 = off. */
    val strictUntil: Long = 0,
    /** Trusted-clock time at which the channel list unlocks; 0 = not locked. */
    val channelLockUntil: Long = 0,
    /** Trusted-clock time of the first channel edit in the current open window; 0 = none yet. */
    val editWindowStart: Long = 0,
    val lastRefresh: Long = 0,
    /** Null until the user has chosen how they plan. */
    val habitPlan: HabitPlan? = null,
    val habits: List<Habit> = emptyList(),
    /** One entry per tick: "habitId|epochDay". */
    val habitDone: Set<String> = emptySet(),
)

class SubTubeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
    }
}

/**
 * A clock the user cannot fast-forward from Settings. While the phone stays on it advances with
 * elapsedRealtime; across a reboot it only catches up to the wall clock if automatic time is on.
 */
object TrustedClock {
    private lateinit var prefs: SharedPreferences
    private lateinit var ctx: Context
    private var trusted = 0L
    private var lastElapsed = 0L
    private var boot = 0
    private var lastSave = 0L

    fun init(context: Context) {
        ctx = context
        prefs = context.getSharedPreferences("clock", Context.MODE_PRIVATE)
        trusted = prefs.getLong("trusted", 0)
        lastElapsed = prefs.getLong("elapsed", 0)
        boot = prefs.getInt("boot", -1)
    }

    @Synchronized
    fun now(): Long {
        val wall = System.currentTimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val bootNow = Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0)
        if (trusted == 0L) {
            trusted = wall
        } else if (bootNow == boot && elapsed >= lastElapsed) {
            trusted += elapsed - lastElapsed
        } else {
            val autoTime = Settings.Global.getInt(ctx.contentResolver, Settings.Global.AUTO_TIME, 0) == 1
            if (autoTime && wall > trusted) trusted = wall
        }
        val changedBoot = bootNow != boot
        lastElapsed = elapsed
        boot = bootNow
        if (changedBoot || elapsed - lastSave > 20_000 || lastSave == 0L) {
            lastSave = elapsed
            prefs.edit().putLong("trusted", trusted).putLong("elapsed", elapsed).putInt("boot", boot).apply()
        }
        return trusted
    }
}

object Store {
    private lateinit var prefs: SharedPreferences
    var state by mutableStateOf(AppState())
        private set

    // Seconds used today, per rule id.
    private var usageDay = ""
    private val usage = HashMap<String, Int>()
    private var usageDirty = false

    fun init(context: Context) {
        TrustedClock.init(context)
        prefs = context.getSharedPreferences("subtube", Context.MODE_PRIVATE)
        prefs.getString("state", null)?.let { runCatching { state = decode(JSONObject(it)) } }
        addPresetsOnce()
        addSafeSearchOnce()
        loadUsage()
    }

    /** The website blocks every install starts with. Added once; after that they are ordinary rules. */
    private fun addPresetsOnce() {
        if (prefs.getBoolean("presets_v1", false)) return
        update { s ->
            val missing = PRESET_SITES.filter { d -> s.rules.none { it.isSite && it.target == d } }
            s.copy(blockAdult = true, rules = s.rules + missing.map { Rule(isSite = true, target = it, label = it) })
        }
        prefs.edit().putBoolean("presets_v1", true).apply()
    }

    /** Safe Search arrived in a later version; switch it on once for everyone, new or updating. */
    private fun addSafeSearchOnce() {
        if (prefs.getBoolean("presets_v2", false)) return
        update { it.copy(safeSearch = true) }
        prefs.edit().putBoolean("presets_v2", true).apply()
    }

    @Synchronized
    fun update(change: (AppState) -> AppState) {
        state = change(state)
        prefs.edit().putString("state", encode(state).toString()).apply()
    }

    // ---- Strict Lock ----

    fun strictRemaining(): Long = (state.strictUntil - TrustedClock.now()).coerceAtLeast(0)
    fun strictActive(): Boolean = state.strictUntil != 0L && strictRemaining() > 0

    fun startStrict(days: Int) {
        val until = TrustedClock.now() + days.coerceIn(1, MAX_STRICT_DAYS) * DAY_MS
        // Can be extended while running, never shortened, never past a year from now.
        update { it.copy(strictUntil = maxOf(it.strictUntil, until)) }
    }

    // ---- Channel list lock ----

    /** Milliseconds until the channel list can be edited again; 0 = editable now. */
    fun channelLockRemaining(): Long {
        val s = state
        val now = TrustedClock.now()
        if (s.channelLockUntil > now) return s.channelLockUntil - now
        if (s.editWindowStart != 0L) {
            // Edit window ran out without a manual lock: it locked itself at that moment.
            val autoLockAt = s.editWindowStart + EDIT_WINDOW_MS
            val until = autoLockAt + CHANNEL_LOCK_DAYS * DAY_MS
            if (now in autoLockAt until until) return until - now
        }
        return 0
    }

    /** Milliseconds left in the open edit window, or -1 if no edit has been made yet. */
    fun editWindowRemaining(): Long {
        val s = state
        if (s.editWindowStart == 0L || channelLockRemaining() > 0) return -1
        val left = s.editWindowStart + EDIT_WINDOW_MS - TrustedClock.now()
        return if (left > 0) left else -1
    }

    private fun touchEditWindow(s: AppState): AppState {
        val now = TrustedClock.now()
        val windowOpen = s.editWindowStart != 0L && now < s.editWindowStart + EDIT_WINDOW_MS
        return if (windowOpen) s else s.copy(editWindowStart = now, channelLockUntil = 0)
    }

    /** [days] = null keeps the channel; otherwise it removes itself after that many days. */
    fun addChannel(c: Channel, days: Int? = null): Boolean {
        if (channelLockRemaining() > 0 || state.channels.any { it.id == c.id }) return false
        val channel = c.copy(expiresAt = if (days == null) 0 else TrustedClock.now() + days * DAY_MS)
        update { touchEditWindow(it).let { s -> s.copy(channels = s.channels + channel) } }
        return true
    }

    /** Adds many channels at once (an import). Returns how many were new. */
    fun addChannels(list: List<Channel>): Int {
        if (channelLockRemaining() > 0) return 0
        val fresh = list.distinctBy { it.id }.filter { c -> state.channels.none { it.id == c.id } }.map { it.copy(expiresAt = 0) }
        if (fresh.isEmpty()) return 0
        update { touchEditWindow(it).let { s -> s.copy(channels = s.channels + fresh) } }
        return fresh.size
    }

    /** Drops temporary channels whose time is up. Runs regardless of the list lock. */
    fun purgeExpiredChannels() {
        val now = TrustedClock.now()
        if (state.channels.none { it.expiresAt != 0L && it.expiresAt <= now }) return
        update { s ->
            val keep = s.channels.filter { it.expiresAt == 0L || it.expiresAt > now }
            val ids = keep.map { it.id }.toSet()
            s.copy(channels = keep, videos = s.videos.filter { it.channelId in ids }, shorts = s.shorts.filter { it.channelId in ids })
        }
    }

    fun removeChannel(id: String): Boolean {
        if (channelLockRemaining() > 0) return false
        update {
            touchEditWindow(it).let { s ->
                s.copy(
                    channels = s.channels.filter { c -> c.id != id },
                    videos = s.videos.filter { v -> v.channelId != id },
                    shorts = s.shorts.filter { v -> v.channelId != id },
                )
            }
        }
        return true
    }

    fun lockChannels() {
        if (state.channels.isEmpty()) return
        update { it.copy(channelLockUntil = TrustedClock.now() + CHANNEL_LOCK_DAYS * DAY_MS, editWindowStart = 0) }
    }

    // ---- Rules ----

    /** Milliseconds this block stays locked; 0 = it can be changed. */
    fun ruleLockRemaining(r: Rule): Long = if (r.lockUntil == 0L) 0 else (r.lockUntil - TrustedClock.now()).coerceAtLeast(0)

    /** Trusted-clock end time for a lock of [days] starting now; 0 days = no lock. */
    fun lockEnd(days: Int): Long = if (days <= 0) 0 else TrustedClock.now() + days.coerceAtMost(MAX_STRICT_DAYS) * DAY_MS

    /** True while anything is locked: Strict Lock, or any single block. Settings that could switch My Tube off are covered then. */
    fun guardActive(): Boolean = strictActive() || state.rules.any { ruleLockRemaining(it) > 0 }

    /** Whether [r] may be changed or removed right now. */
    fun ruleFrozen(r: Rule): Boolean = strictActive() || ruleLockRemaining(r) > 0

    /**
     * Adding is always allowed. A block under Strict Lock or its own lock can't be changed or removed;
     * the only change it accepts is a longer lock.
     */
    fun saveRule(rule: Rule): Boolean {
        val old = state.rules.firstOrNull { it.id == rule.id }
        var r = rule.copy(lockUntil = rule.lockUntil.coerceAtMost(TrustedClock.now() + MAX_STRICT_DAYS * DAY_MS))
        if (old != null && ruleFrozen(old)) {
            if (r.copy(lockUntil = old.lockUntil) != old || r.lockUntil < old.lockUntil) return false
        }
        if (old != null && r.lockUntil < old.lockUntil && ruleLockRemaining(old) > 0) r = r.copy(lockUntil = old.lockUntil)
        update { s -> s.copy(rules = if (old != null) s.rules.map { if (it.id == r.id) r else it } else s.rules + r) }
        return true
    }

    fun deleteRule(id: String): Boolean {
        val r = state.rules.firstOrNull { it.id == id } ?: return true
        if (ruleFrozen(r)) return false
        update { s -> s.copy(rules = s.rules.filter { it.id != id }) }
        return true
    }

    /** Toggles can always be switched on; switching off is refused during Strict Lock. */
    fun setToggle(on: Boolean, apply: (AppState, Boolean) -> AppState): Boolean {
        if (!on && strictActive()) return false
        update { apply(it, on) }
        return true
    }

    // ---- Habits ----

    fun saveHabit(h: Habit) = update { s ->
        s.copy(habits = if (s.habits.any { it.id == h.id }) s.habits.map { if (it.id == h.id) h else it } else s.habits + h)
    }

    fun deleteHabit(id: String) = update { s ->
        s.copy(habits = s.habits.filter { it.id != id }, habitDone = s.habitDone.filterNot { it.startsWith("$id|") }.toSet())
    }

    /** Ticks or unticks a habit for a day. Future days and days it is not planned for are ignored. */
    fun toggleHabit(id: String, day: LocalDate, today: LocalDate = LocalDate.now()): Boolean {
        val h = state.habits.firstOrNull { it.id == id } ?: return false
        if (day.isAfter(today) || !Habits.planned(h, day)) return false
        val key = Habits.key(id, day)
        update { s -> s.copy(habitDone = if (key in s.habitDone) s.habitDone - key else s.habitDone + key) }
        return true
    }

    // ---- Daily usage ----

    private fun today(): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    private fun loadUsage() {
        usageDay = today()
        usage.clear()
        prefs.getString("usage_$usageDay", null)?.let {
            runCatching {
                val o = JSONObject(it)
                for (k in o.keys()) usage[k] = o.getInt(k)
            }
        }
    }

    @Synchronized
    private fun rollDay() {
        if (usageDay != today()) {
            prefs.edit().remove("usage_$usageDay").apply()
            loadUsage()
        }
    }

    @Synchronized
    fun usedSeconds(ruleId: String): Int {
        rollDay()
        return usage[ruleId] ?: 0
    }

    @Synchronized
    fun addUsage(ruleId: String, seconds: Int) {
        rollDay()
        usage[ruleId] = (usage[ruleId] ?: 0) + seconds
        usageDirty = true
    }

    @Synchronized
    fun flushUsage() {
        if (!usageDirty) return
        usageDirty = false
        prefs.edit().putString("usage_$usageDay", JSONObject(usage as Map<*, *>).toString()).apply()
    }

    /** Why this rule blocks right now, or null if it currently allows access. */
    fun blockReason(rule: Rule): String? = when (rule.mode) {
        Mode.BLOCK -> "You blocked this in My Tube."
        Mode.LIMIT ->
            if (usedSeconds(rule.id) >= rule.limitMin * 60) "You have used today's ${fmtMinutes(rule.limitMin)}. It opens again tomorrow." else null
        Mode.SCHEDULE -> {
            val c = Calendar.getInstance()
            val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            val inside = if (rule.startMin <= rule.endMin) m in rule.startMin until rule.endMin
            else m >= rule.startMin || m < rule.endMin
            if (inside) "Blocked on your schedule until ${fmtClock(rule.endMin)}." else null
        }
    }

    // ---- JSON ----

    private fun encode(s: AppState) = JSONObject().apply {
        put("channels", JSONArray(s.channels.map {
            JSONObject().put("id", it.id).put("name", it.name).put("avatar", it.avatar).put("handle", it.handle).put("expiresAt", it.expiresAt)
        }))
        put("videos", JSONArray(s.videos.map(::encodeVideo)))
        put("shorts", JSONArray(s.shorts.map(::encodeVideo)))
        put("watched", JSONArray(s.watched.toList()))
        put("rules", JSONArray(s.rules.map {
            JSONObject().put("id", it.id).put("isSite", it.isSite).put("target", it.target).put("label", it.label)
                .put("mode", it.mode.name).put("limitMin", it.limitMin).put("startMin", it.startMin).put("endMin", it.endMin)
                .put("lockUntil", it.lockUntil)
        }))
        put("blockShorts", s.blockShorts)
        put("blockReels", s.blockReels)
        put("blockAdult", s.blockAdult)
        put("safeSearch", s.safeSearch)
        put("strictUntil", s.strictUntil)
        put("channelLockUntil", s.channelLockUntil)
        put("editWindowStart", s.editWindowStart)
        put("lastRefresh", s.lastRefresh)
        s.habitPlan?.let { put("habitPlan", it.name) }
        put("habits", JSONArray(s.habits.map {
            JSONObject().put("id", it.id).put("name", it.name).put("target", it.target)
                .put("days", JSONArray(it.days.sorted())).put("createdDay", it.createdDay)
        }))
        put("habitDone", JSONArray(s.habitDone.toList()))
    }

    private fun encodeVideo(v: Video) = JSONObject().put("id", v.id).put("title", v.title).put("channelId", v.channelId)
        .put("channelName", v.channelName).put("thumb", v.thumb).put("duration", v.duration)
        .put("published", v.published).put("publishedAt", v.publishedAt)

    private fun decodeVideo(o: JSONObject) = Video(
        o.getString("id"), o.getString("title"), o.getString("channelId"), o.getString("channelName"),
        o.optString("thumb"), o.optString("duration"), o.optString("published"), o.optLong("publishedAt"),
    )

    private fun <T> JSONArray?.items(read: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).map { read(getJSONObject(it)) }

    private fun decode(o: JSONObject) = AppState(
        channels = o.optJSONArray("channels").items {
            Channel(it.getString("id"), it.getString("name"), it.optString("avatar"), it.optString("handle"), it.optLong("expiresAt"))
        },
        videos = o.optJSONArray("videos").items(::decodeVideo),
        shorts = o.optJSONArray("shorts").items(::decodeVideo),
        watched = o.optJSONArray("watched")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(),
        rules = o.optJSONArray("rules").items {
            Rule(
                it.getString("id"), it.getBoolean("isSite"), it.getString("target"), it.getString("label"),
                Mode.valueOf(it.getString("mode")), it.getInt("limitMin"), it.getInt("startMin"), it.getInt("endMin"),
                it.optLong("lockUntil"),
            )
        },
        blockShorts = o.optBoolean("blockShorts"),
        blockReels = o.optBoolean("blockReels"),
        blockAdult = o.optBoolean("blockAdult"),
        safeSearch = o.optBoolean("safeSearch"),
        strictUntil = o.optLong("strictUntil"),
        channelLockUntil = o.optLong("channelLockUntil"),
        editWindowStart = o.optLong("editWindowStart"),
        lastRefresh = o.optLong("lastRefresh"),
        habitPlan = o.optString("habitPlan").takeIf { it.isNotEmpty() }?.let(HabitPlan::valueOf),
        habits = o.optJSONArray("habits").items {
            val d = it.getJSONArray("days")
            Habit(it.getString("id"), it.getString("name"), it.optString("target"), (0 until d.length()).map(d::getInt).toSet(), it.getLong("createdDay"))
        },
        habitDone = o.optJSONArray("habitDone")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(),
    )
}

fun fmtClock(min: Int): String {
    val h = min / 60
    val m = min % 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
}

fun fmtMinutes(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} hr"
    else -> "${min / 60} hr ${min % 60} min"
}

fun fmtRemaining(ms: Long): String {
    val totalMin = ms / 60_000
    val d = totalMin / (24 * 60)
    val h = (totalMin / 60) % 24
    val m = totalMin % 60
    return when {
        d >= 60 -> "${d / 30} months" + when (d % 30) { 0L -> ""; 1L -> " 1 day"; else -> " ${d % 30} days" }
        d >= 3 -> "$d days"
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m.coerceAtLeast(1)}m"
    }
}
