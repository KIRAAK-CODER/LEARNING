package com.subtube.app

import android.accessibilityservice.AccessibilityService
import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class AdminReceiver : DeviceAdminReceiver()

/**
 * Watches which app / website / screen is in front and enforces the rules in [Store].
 * Everything happens on the phone; nothing is sent anywhere.
 */
class BlockerService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var foreground = ""
    /** Website rules matching the page currently open in a browser. */
    private var activeSiteRules: List<Rule> = emptyList()
    private var lastBlockAt = 0L
    private var feedFirstSeenAt = 0L
    private var ticks = 0

    private val tick = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 1000)
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!power.isInteractive) return
            // Count time against daily limits that still have time left.
            val s = Store.state
            val counted = s.rules.filter { !it.isSite && it.target == foreground } + activeSiteRules
            for (r in counted) if (r.mode == Mode.LIMIT && Store.blockReason(r) == null) Store.addUsage(r.id, 1)
            if (++ticks % 15 == 0) Store.flushUsage()
            // Re-check so a limit running out or a schedule starting takes effect mid-session.
            if (counted.isNotEmpty()) check()
        }
    }

    override fun onServiceConnected() {
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 1000)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        Store.flushUsage()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        check()
    }

    private fun check() {
        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val pkg = root.packageName?.toString() ?: return
        // The notification shade and keyboards sit on top of the real app; ignore them.
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod")) return
        if (pkg != foreground) {
            foreground = pkg
            activeSiteRules = emptyList()
            feedFirstSeenAt = 0
            Store.flushUsage()
        }
        if (pkg == packageName) return
        val s = Store.state

        if (Store.strictActive() && guardsStrictLock(pkg, root)) return

        for (r in s.rules) {
            if (r.isSite || r.target != pkg) continue
            Store.blockReason(r)?.let { return block(r.label, it) }
        }

        if (s.blockShorts && pkg == YOUTUBE && anyVisible(root, YOUTUBE, SHORTS_IDS)) return leaveFeed("YouTube Shorts")
        if (s.blockReels && pkg == INSTAGRAM && anyVisible(root, INSTAGRAM, REELS_IDS)) return leaveFeed("Instagram Reels")
        feedFirstSeenAt = 0

        BROWSER_URL_IDS[pkg]?.let { checkBrowser(root, it, s) }
    }

    private fun anyVisible(root: AccessibilityNodeInfo, pkg: String, ids: List<String>): Boolean =
        ids.any { id ->
            runCatching { root.findAccessibilityNodeInfosByViewId("$pkg:id/$id") }.getOrNull()
                ?.any { it.isVisibleToUser } == true
        }

    /** First steps back out of the Shorts/Reels player; if that did not work, closes the app. */
    private fun leaveFeed(name: String) {
        val now = SystemClock.elapsedRealtime()
        when {
            feedFirstSeenAt == 0L -> {
                feedFirstSeenAt = now
                performGlobalAction(GLOBAL_ACTION_BACK)
                Toast.makeText(this, "$name are blocked", Toast.LENGTH_SHORT).show()
            }
            now - feedFirstSeenAt > 1200 -> {
                feedFirstSeenAt = 0
                block(name, SWITCHED_OFF)
            }
        }
    }

    private fun checkBrowser(root: AccessibilityNodeInfo, ids: List<String>, s: AppState) {
        val bar = ids.firstNotNullOfOrNull { id ->
            runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()?.firstOrNull()
        } ?: return
        // While the user is typing, the bar holds a half-written address, not the open page.
        if (bar.isFocused) return
        val (host, path) = splitUrl(bar.text?.toString() ?: return) ?: run {
            activeSiteRules = emptyList()
            return
        }

        val matching = s.rules.filter { it.isSite && hostMatches(host, it.target) }
        activeSiteRules = matching
        for (r in matching) Store.blockReason(r)?.let { return block(r.label, it) }

        if (s.blockShorts && hostMatches(host, "youtube.com") && path.startsWith("/shorts")) return block("YouTube Shorts", SWITCHED_OFF)
        if (s.blockReels && hostMatches(host, "instagram.com") && path.startsWith("/reel")) return block("Instagram Reels", SWITCHED_OFF)
        if (s.blockAdult && isAdultHost(host)) return block("This website", "Adult websites are switched off in SubTube.")
    }

    /**
     * During Strict Lock, closes the system screens that could switch SubTube off:
     * uninstall, force stop, clear data, the accessibility switch, device admin, and the clock.
     */
    private fun guardsStrictLock(pkg: String, root: AccessibilityNodeInfo): Boolean {
        val isSystemScreen = pkg.contains("settings") || pkg.contains("packageinstaller") ||
            pkg.contains("securitycenter") || pkg.contains("permissioncontroller")
        if (!isSystemScreen) return false
        fun has(text: String) = runCatching { root.findAccessibilityNodeInfosByText(text) }.getOrNull()?.isNotEmpty() == true
        val aboutUs = has("SubTube") && TAMPER_WORDS.any(::has)
        val clock = CLOCK_WORDS.any(::has)
        if (!aboutUs && !clock) return false
        block("This screen", "Strict Lock is on. It opens again when the lock ends.")
        return true
    }

    private fun block(what: String, reason: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBlockAt < 700) return
        lastBlockAt = now
        Store.flushUsage()
        performGlobalAction(GLOBAL_ACTION_HOME)
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra("what", what)
                .putExtra("reason", reason)
        )
    }

    companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val INSTAGRAM = "com.instagram.android"
        private const val SWITCHED_OFF = "You switched this off in SubTube."

        // View ids of the full-screen Shorts / Reels players. They can change with app updates;
        // this is the one place to edit if a new YouTube or Instagram version slips through.
        val SHORTS_IDS = listOf("reel_recycler", "reel_watch_fragment_root", "reel_player_page_container", "reel_watch_player", "shorts_player")
        val REELS_IDS = listOf("clips_viewer_view_pager", "clips_view_pager", "root_clips_layout", "clips_viewer")

        /** Address-bar view ids for each supported browser. */
        val BROWSER_URL_IDS: Map<String, List<String>> = buildMap {
            for (p in listOf(
                "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.brave.browser",
                "com.microsoft.emmx", "com.kiwibrowser.browser", "com.vivaldi.browser", "org.chromium.chrome",
            )) put(p, listOf("$p:id/url_bar"))
            for (p in listOf("org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus"))
                put(p, listOf("$p:id/mozac_browser_toolbar_url_view", "$p:id/url_bar_title"))
            put("com.sec.android.app.sbrowser", listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"))
            put("com.opera.browser", listOf("com.opera.browser:id/url_field"))
            put("com.opera.mini.native", listOf("com.opera.mini.native:id/url_field"))
            put("com.duckduckgo.mobile.android", listOf("com.duckduckgo.mobile.android:id/omnibarTextInput"))
            put("com.mi.globalbrowser", listOf("com.mi.globalbrowser:id/url"))
            put("com.UCMobile.intl", listOf("com.UCMobile.intl:id/url"))
        }

        private val TAMPER_WORDS = listOf(
            "uninstall", "force stop", "deactivate", "use subtube", "clear storage", "clear data",
            "अनइंस्टॉल", "ज़बरदस्ती रोकें", "बंद करें", "डेटा मिटाएं",
        )
        private val CLOCK_WORDS = listOf("set time automatically", "automatic date", "use network-provided time", "set date")

        fun isEnabled(context: Context): Boolean {
            val me = ComponentName(context, BlockerService::class.java).flattenToString()
            val on = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return on?.split(':')?.any { it.equals(me, ignoreCase = true) } == true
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
}
