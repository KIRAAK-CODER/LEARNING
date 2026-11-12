package com.subtube.app

import android.accessibilityservice.AccessibilityService
import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class AdminReceiver : DeviceAdminReceiver()

/**
 * Watches which app / website / screen is in front and covers it with [BlockOverlay] when a rule
 * in [Store] says so. Everything happens on the phone; nothing is sent anywhere.
 */
class BlockerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    internal lateinit var overlay: BlockOverlay
    private var foreground = ""
    /** Website rules matching the page currently open in a browser. */
    private var activeSiteRules: List<Rule> = emptyList()
    private var otherBrowsers: Set<String> = emptySet()
    private var testUntil = 0L
    private var ticks = 0

    private val tick = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 1000)
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!power.isInteractive) return
            // Count time against daily limits that still have time left.
            val counted = Store.state.rules.filter { !it.isSite && it.target == foreground } + activeSiteRules
            for (r in counted) if (r.mode == Mode.LIMIT && Store.blockReason(r) == null) Store.addUsage(r.id, 1)
            if (++ticks % 15 == 0) Store.flushUsage()
            // Re-check every second as well as on events: a limit can run out, a schedule can start,
            // and some phones drop accessibility events.
            safeCheck()
        }
    }

    override fun onCreate() {
        super.onCreate()
        overlay = BlockOverlay(this)
    }

    override fun onServiceConnected() {
        running = true
        instance = this
        otherBrowsers = runCatching {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), 0)
                .map { it.activityInfo.packageName }.toSet() - BROWSER_URL_IDS.keys - packageName
        }.getOrDefault(emptySet())
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 1000)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = false
        instance = null
        handler.removeCallbacksAndMessages(null)
        overlay.hide()
        Store.flushUsage()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = safeCheck()

    /** A bug here must never take the whole blocker down with it. */
    private fun safeCheck() {
        try {
            check()
        } catch (_: Exception) {
        }
    }

    /** The app window the user is looking at. Our own overlay and system bars are never it. */
    private fun appRoot(): AccessibilityNodeInfo? {
        val apps = runCatching { windows }.getOrNull().orEmpty().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val window = apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.firstOrNull()
        runCatching { window?.root }.getOrNull()?.let { return it }
        // Fallback for phones that do not report the window list.
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return null
        val pkg = root.packageName?.toString()
        return if (pkg == "com.android.systemui" || (pkg == packageName && overlay.isShown)) null else root
    }

    private fun check() {
        if (SystemClock.elapsedRealtime() < testUntil) return
        val root = appRoot() ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != foreground) {
            foreground = pkg
            activeSiteRules = emptyList()
            Store.flushUsage()
        }
        apply(decide(pkg, root))
    }

    private fun decide(pkg: String, root: AccessibilityNodeInfo): Verdict? {
        if (pkg == packageName) return null
        val s = Store.state
        if (Store.strictActive() && tampersWithStrictLock(pkg, root)) {
            return Verdict("This screen", "Strict Lock is on. It opens again when the lock ends.", Kind.SYSTEM)
        }
        Blocker.forApp(pkg, s)?.let { return it }
        if (s.blockShorts && pkg == Blocker.YOUTUBE && anyVisible(root, pkg, SHORTS_IDS)) return Blocker.SHORTS
        if (s.blockReels && pkg == Blocker.INSTAGRAM && anyVisible(root, pkg, REELS_IDS)) return Blocker.REELS

        val url = addressBarText(pkg, root) ?: return null
        val result = Blocker.forUrl(url, s)
        activeSiteRules = result.rules
        return result.verdict
    }

    internal fun apply(verdict: Verdict?) {
        if (verdict == null) return overlay.hide()
        if (overlay.current == verdict) return
        pauseMedia()
        overlay.show(verdict, onPrimary = { leave(verdict) }, onOpenSubTube = {
            performGlobalAction(GLOBAL_ACTION_HOME)
            runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        })
    }

    /** The button on the cover: leave the blocked thing, and make sure we really left. */
    private fun leave(v: Verdict) {
        when (v.kind) {
            Kind.APP, Kind.SYSTEM -> performGlobalAction(GLOBAL_ACTION_HOME)
            Kind.SITE, Kind.FEED -> {
                // Step back off the page. If the page before it is blocked too, leave the app.
                performGlobalAction(GLOBAL_ACTION_BACK)
                handler.postDelayed({
                    safeCheck()
                    if (overlay.current?.kind == v.kind) performGlobalAction(GLOBAL_ACTION_HOME)
                }, 900)
            }
            Kind.TEST -> {
                testUntil = 0
                overlay.hide()
            }
        }
        handler.postDelayed(::safeCheck, 350)
    }

    /** Shows the cover for a few seconds so the user can see that blocking works on their phone. */
    fun showTest() {
        testUntil = SystemClock.elapsedRealtime() + 8000
        val v = Verdict("This is what a blocked app or website looks like.", "It closes by itself in a few seconds.", Kind.TEST)
        overlay.show(v, onPrimary = { leave(v) }, onOpenSubTube = null)
        handler.postDelayed({ if (overlay.current?.kind == Kind.TEST) overlay.hide() }, 8000)
    }

    /** Stops a video that would otherwise keep playing underneath the cover. */
    private fun pauseMedia() = runCatching {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (!audio.isMusicActive) return@runCatching
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
    }

    private fun anyVisible(root: AccessibilityNodeInfo, pkg: String, ids: List<String>): Boolean =
        ids.any { id ->
            runCatching { root.findAccessibilityNodeInfosByViewId("$pkg:id/$id") }.getOrNull()?.any { it.isVisibleToUser } == true
        }

    /** The text in the browser's address bar, or null if this app is not a browser showing a page. */
    private fun addressBarText(pkg: String, root: AccessibilityNodeInfo): String? {
        val ids = BROWSER_URL_IDS[pkg]
            ?: if (pkg in otherBrowsers) GENERIC_URL_IDS.map { "$pkg:id/$it" } else return null
        val bar = ids.firstNotNullOfOrNull { id ->
            runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()?.firstOrNull()
        } ?: return null
        // While the user is typing, the bar holds a half-written address, not the open page.
        if (bar.isFocused) return null
        return bar.text?.toString()
    }

    /**
     * During Strict Lock, covers the system screens that could switch SubTube off:
     * uninstall, force stop, clear data, the accessibility switch, device admin, and the clock.
     */
    private fun tampersWithStrictLock(pkg: String, root: AccessibilityNodeInfo): Boolean {
        val isSystemScreen = pkg.contains("settings") || pkg.contains("packageinstaller") ||
            pkg.contains("securitycenter") || pkg.contains("permissioncontroller")
        if (!isSystemScreen) return false
        fun has(text: String) = runCatching { root.findAccessibilityNodeInfosByText(text) }.getOrNull()?.isNotEmpty() == true
        return (has("SubTube") && TAMPER_WORDS.any(::has)) || CLOCK_WORDS.any(::has)
    }

    companion object {
        /** True while Android has the service connected. Enabled-in-settings alone does not mean it is alive. */
        @Volatile
        var running = false
            private set
        var instance: BlockerService? = null
            private set

        // View ids of the full-screen Shorts / Reels players, as used by current open-source blockers.
        // They can change with app updates; this is the one place to edit if a new version slips through.
        val SHORTS_IDS = listOf("reel_recycler", "reel_watch_fragment_root", "reel_player_page_container", "reel_watch_player", "shorts_player")
        val REELS_IDS = listOf("clips_viewer_view_pager", "clips_view_pager", "root_clips_layout", "clips_viewer")

        /** Address-bar view ids for each known browser. */
        val BROWSER_URL_IDS: Map<String, List<String>> = buildMap {
            for (p in listOf(
                "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary", "com.brave.browser",
                "com.microsoft.emmx", "com.kiwibrowser.browser", "com.vivaldi.browser", "org.chromium.chrome",
                "com.heytap.browser", "com.coloros.browser", "com.vivo.browser", "com.android.browser",
            )) put(p, listOf("$p:id/url_bar", "$p:id/url", "$p:id/search_hint"))
            for (p in listOf("org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus"))
                put(p, listOf("$p:id/mozac_browser_toolbar_url_view", "$p:id/url_bar_title"))
            put("com.sec.android.app.sbrowser", listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"))
            put("com.opera.browser", listOf("com.opera.browser:id/url_field"))
            put("com.opera.mini.native", listOf("com.opera.mini.native:id/url_field"))
            put("com.duckduckgo.mobile.android", listOf("com.duckduckgo.mobile.android:id/omnibarTextInput"))
            put("com.mi.globalbrowser", listOf("com.mi.globalbrowser:id/url", "com.mi.globalbrowser:id/search_hint"))
            put("com.UCMobile.intl", listOf("com.UCMobile.intl:id/url"))
        }

        /** Tried, in order, on any other installed browser. */
        private val GENERIC_URL_IDS = listOf(
            "url_bar", "url_field", "location_bar_edit_text", "omnibarTextInput", "mozac_browser_toolbar_url_view",
            "address_bar", "addressbar_url", "url", "search_hint",
        )

        private val TAMPER_WORDS = listOf(
            "uninstall", "force stop", "deactivate", "use subtube", "clear storage", "clear data",
            "अनइंस्टॉल", "ज़बरदस्ती रोकें", "बंद करें", "डेटा मिटाएं",
        )
        private val CLOCK_WORDS = listOf("set time automatically", "automatic date", "use network-provided time", "set date")

        /** Whether SubTube is switched on under Accessibility in the phone's settings. */
        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, BlockerService::class.java)
            val on = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            // Android stores either the full or the short ".BlockerService" form.
            return on?.split(':')?.any { ComponentName.unflattenFromString(it) == me } == true
        }
    }
}
