package com.subtube.app

import android.accessibilityservice.AccessibilityService
import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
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
    /** Until this time a cover put up by an "app is opening" event is not taken down again. */
    private var holdUntil = 0L
    private var launchers: Set<String> = emptySet()
    private var scanPkg = ""
    private var scanAt = 0L
    private var scanResult: String? = null
    /** Adult words found in a search box by the last screen scan, if any. */
    private var scanSearch: String? = null
    private var ticks = 0
    /** The app the user just left with the cover's button; its last moments on screen are not re-covered. */
    private var leavingPkg = ""
    private var leavingUntil = 0L
    /** While a tab is being closed the cover stays up, whatever the browser shows in between. */
    private var closingUntil = 0L

    private val tick = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 1000)
            // Anything that escapes here would crash the service, and Android switches a crashing
            // accessibility service off. That was the "it turns itself off" problem; never let it out.
            try {
                tickOnce()
            } catch (_: Throwable) {
            }
        }
    }

    private fun tickOnce() {
        run {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!power.isInteractive) return
            // Count time against daily limits that still have time left.
            val counted = (Store.state.rules.filter { Blocker.coversApp(it, foreground) } + activeSiteRules).distinctBy { it.id }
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
        launchers = runCatching {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet()
        }.getOrDefault(emptySet())
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 1000)
        runCatching { goForeground() }
    }

    /** The ongoing notification: makes Android treat the blocker as in use, so it isn't killed to save memory or battery. */
    private fun goForeground() {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(
            android.app.NotificationChannel("blocker", "Blocker running", android.app.NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps My Tube's blocks working. You can hide this in the phone's notification settings."
                setShowBadge(false)
            }
        )
        val open = android.app.PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE,
        )
        val n = android.app.Notification.Builder(this, "blocker")
            .setSmallIcon(R.drawable.ic_lock)
            .setContentTitle("My Tube is protecting you")
            .setContentText("Your blocks are on")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (android.os.Build.VERSION.SDK_INT >= 34) startForeground(7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, n)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = false
        instance = null
        handler.removeCallbacksAndMessages(null)
        runCatching { overlay.hide() }
        runCatching { Store.flushUsage() }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            onEvent(event)
        } catch (_: Throwable) {
        }
    }

    private fun onEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // A blocked app is opening. The window list can lag behind this event by up to a second,
            // so cover it now instead of letting it show in the meantime.
            val pkg = event.packageName?.toString()
            val leaving = pkg == leavingPkg && SystemClock.elapsedRealtime() < leavingUntil
            val verdict = if (pkg != null && pkg != packageName && !leaving) runCatching { Blocker.forApp(pkg, Store.state) }.getOrNull() else null
            if (verdict != null) {
                holdUntil = SystemClock.elapsedRealtime() + 700
                apply(verdict)
            }
            handler.postDelayed(::safeCheck, 200)
            handler.postDelayed(::safeCheck, 750)
        }
        safeCheck()
    }

    /** A bug here must never take the whole blocker down with it. */
    private fun safeCheck() {
        try {
            check()
        } catch (_: Throwable) {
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
        if (SystemClock.elapsedRealtime() < testUntil || SystemClock.elapsedRealtime() < closingUntil) return
        val root = appRoot() ?: return
        val pkg = root.packageName?.toString() ?: return
        // On the way out of a blocked app the window list still shows it for a moment (or it shrinks
        // into a floating player). Covering it again then made the button look like it did nothing.
        if (pkg == leavingPkg && SystemClock.elapsedRealtime() < leavingUntil) return
        if (pkg != foreground) {
            foreground = pkg
            activeSiteRules = emptyList()
            Store.flushUsage()
        }
        val verdict = decide(pkg, root)
        if (verdict == null && SystemClock.elapsedRealtime() < holdUntil) return
        apply(verdict)
    }

    private fun decide(pkg: String, root: AccessibilityNodeInfo): Verdict? {
        if (pkg == packageName) return null
        val s = Store.state
        if (Store.guardActive() && tampersWithStrictLock(pkg, root)) {
            return Verdict("This screen", "Your lock is on. This opens again when the lock ends.", Kind.SYSTEM)
        }
        Blocker.forApp(pkg, s)?.let { return it }
        if (s.blockShorts && pkg == Blocker.YOUTUBE && anyVisible(root, pkg, SHORTS_IDS)) return Blocker.SHORTS
        if (s.blockReels && pkg == Blocker.INSTAGRAM && anyVisible(root, pkg, REELS_IDS)) return Blocker.REELS

        lastApp = pkg
        val url = addressBarText(pkg, root)
        lastAddress = url
        if (url != null) {
            val result = Blocker.forUrl(url, s)
            activeSiteRules = result.rules
            result.verdict?.let { return it }
        }
        // A search made inside an app (YouTube, the Google app, ...) has no address to read,
        // but the words are still sitting in its search box.
        return if (s.safeSearch && scanSearch != null) Blocker.SEARCH else null
    }

    internal fun apply(verdict: Verdict?) {
        if (verdict == null) return overlay.hide()
        if (overlay.current == verdict) return
        pauseMedia()
        overlay.show(verdict, onPrimary = { runCatching { leave(verdict) } }, onOpenSubTube = { runCatching { openMyTube() } })
    }

    /**
     * Brings My Tube to the front. Not by way of the home screen: Android holds back apps that try to
     * open right after Home was pressed, which left the user on the home screen instead. The cover
     * stays until My Tube is up, and the request is repeated in other ways if the phone ignores it.
     */
    private fun openMyTube() {
        overlay.busy("Opening My Tube…")
        val from = foreground
        leavingPkg = from
        leavingUntil = SystemClock.elapsedRealtime() + 3200
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        fun arrived() = appRootPackage() == packageName
        fun viaPendingIntent() = runCatching {
            val pi = android.app.PendingIntent.getActivity(this, 1, intent, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            val options = if (android.os.Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
            pi.send(this, 0, null, null, null, null, options)
        }
        runCatching { startActivity(intent) }
        handler.postDelayed({ if (arrived()) overlay.hide() else viaPendingIntent() }, 900)
        handler.postDelayed({
            if (!arrived()) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                handler.postDelayed({ runCatching { startActivity(intent) } }, 300)
            }
            overlay.hide()
        }, 2000)
        handler.postDelayed({ scanAt = 0; safeCheck() }, 3400)
    }

    /** The package in front, counting My Tube itself even while the cover is up. */
    private fun appRootPackage(): String? {
        val apps = runCatching { windows }.getOrNull().orEmpty().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val w = apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.firstOrNull()
        return (runCatching { w?.root }.getOrNull() ?: runCatching { rootInActiveWindow }.getOrNull())?.packageName?.toString()
    }

    /** Goes to the home screen two ways, because some phones ignore one of them while a cover is up. */
    private fun goHome(fromPkg: String) {
        leavingPkg = fromPkg
        leavingUntil = SystemClock.elapsedRealtime() + 2500
        performGlobalAction(GLOBAL_ACTION_HOME)
        runCatching {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        overlay.hide()
    }

    /** The button on the cover: leave the blocked thing, and make sure we really left. */
    private fun leave(v: Verdict) {
        val from = foreground
        holdUntil = 0
        when (v.kind) {
            Kind.APP, Kind.SYSTEM -> goHome(from)
            Kind.SITE -> closeTab(from)
            Kind.FEED -> stepBack(from) { goHome(from) }
            Kind.TEST -> {
                testUntil = 0
                overlay.hide()
            }
        }
        handler.postDelayed({ scanAt = 0; safeCheck() }, 2700)
    }

    /** Goes back one page or screen, and calls [stillThere] if that did not get away from what is blocked. */
    private fun stepBack(from: String, stillThere: () -> Unit) {
        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({
            closingUntil = 0
            try {
                if (stillBlocked(from)) stillThere() else { overlay.ready(); safeCheck() }
            } catch (_: Throwable) {
                stillThere()
            }
        }, 700)
    }

    private fun stillBlocked(pkg: String): Boolean {
        scanAt = 0
        val root = appRoot() ?: return false
        return root.packageName?.toString() == pkg && decide(pkg, root) != null
    }

    /**
     * Closes only the tab with the blocked page and leaves the browser open on the next one, the way
     * a person would: hold the tabs button, then pick "Close tab". The cover hides the menu meanwhile.
     */
    private fun closeTab(from: String) {
        overlay.busy("Closing…")
        closingUntil = SystemClock.elapsedRealtime() + 6000
        val windowsBefore = rootsOf(from).size

        fun finish() {
            closingUntil = 0
            scanAt = 0
            overlay.ready()
            safeCheck()
        }
        // No way to close the tab: go back a page, or else open a blank start page over it.
        fun otherwise() {
            closingUntil = SystemClock.elapsedRealtime() + 3500
            stepBack(from) {
                val known = from in BROWSER_URL_IDS || from in otherBrowsers
                if (!known || runCatching { startActivity(startPage(from)) }.isFailure) return@stepBack goHome(from)
                closingUntil = SystemClock.elapsedRealtime() + 2500
                handler.postDelayed({ if (runCatching { stillBlocked(from) }.getOrDefault(true)) { closingUntil = 0; goHome(from) } else finish() }, 1500)
            }
        }
        fun pickClose(tries: Int) {
            val roots = rootsOf(from)
            val item = roots.firstNotNullOfOrNull { TabCloser.closeItem(it) }
                // A menu in a language we don't know: in Chrome's menu "Close tab" is always the first line.
                ?: if (tries <= 3 && roots.size > windowsBefore && from in BROWSER_URL_IDS) TabCloser.firstItem(roots.last()) else null
            when {
                item != null && TabCloser.click(item) -> handler.postDelayed(::finish, 700)
                tries > 0 -> handler.postDelayed({ pickClose(tries - 1) }, 150)
                else -> otherwise()
            }
        }
        val roots = rootsOf(from)
        // A page opened inside another app (a Chrome custom tab) has its own close button.
        val direct = roots.firstNotNullOfOrNull { TabCloser.closeButton(it) }
        val tabs = roots.firstNotNullOfOrNull { TabCloser.tabsButton(it) }
        when {
            tabs != null && tabs.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) -> handler.postDelayed({ pickClose(8) }, 200)
            direct != null && TabCloser.click(direct) -> handler.postDelayed(::finish, 700)
            else -> otherwise()
        }
    }

    /** Reuses the blocked tab where the browser allows it, so nothing of the page is left behind. */
    private fun startPage(pkg: String) = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/")).setPackage(pkg)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun rootsOf(pkg: String): List<AccessibilityNodeInfo> {
        val all = runCatching { windows }.getOrNull().orEmpty().mapNotNull { w -> runCatching { w.root }.getOrNull() }
        return (all.ifEmpty { listOfNotNull(runCatching { rootInActiveWindow }.getOrNull()) }).filter { it.packageName?.toString() == pkg }
    }

    /** Shows the cover for a few seconds so the user can see that blocking works on their phone. */
    fun showTest() {
        testUntil = SystemClock.elapsedRealtime() + 8000
        val v = Verdict("This is what a blocked app or website looks like.", "It closes by itself in a few seconds.", Kind.TEST)
        overlay.show(v, onPrimary = { runCatching { leave(v) } }, onOpenSubTube = null)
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

    /**
     * The address of the page on screen, or null if there is none. Known browsers are read by their
     * address-bar id; everything else (the Google app, in-app browsers, browsers we have never
     * heard of) falls back to [scanForAddress].
     */
    private fun addressBarText(pkg: String, root: AccessibilityNodeInfo): String? {
        val known = BROWSER_URL_IDS[pkg]
        val bar = known?.firstNotNullOfOrNull { id -> runCatching { root.findAccessibilityNodeInfosByViewId(id) }.getOrNull()?.firstOrNull() }
        if (bar != null) {
            // While the user is typing, the bar holds a half-written address, not the open page.
            if (bar.isFocused) return null
            bar.text?.toString()?.takeIf(Blocker::looksLikeAddress)?.let {
                scanSearch = null
                return it
            }
        }
        if (pkg in launchers || pkg == "com.android.systemui") {
            scanSearch = null
            return null
        }
        val isBrowser = known != null || pkg in otherBrowsers
        // Walking the screen costs more than an id lookup, so do it at most a couple of times a second.
        val now = SystemClock.elapsedRealtime()
        if (pkg == scanPkg && now - scanAt < (if (isBrowser) 500 else 700)) return scanResult
        scanPkg = pkg
        scanAt = now
        val scan = runCatching { scanScreen(root, isBrowser) }.getOrNull()
        scanResult = scan?.address
        scanSearch = scan?.search
        return scanResult
    }

    internal class Scan(val address: String?, val search: String?)

    internal fun scanForAddress(root: AccessibilityNodeInfo, isBrowser: Boolean): String? = scanScreen(root, isBrowser).address

    /**
     * One walk over the screen that looks for two things.
     *
     * The address bar, by shape rather than by name: a short piece of text that reads like a web
     * address, sitting in the top (or, in browsers, bottom) bar and outside the page itself. Apps
     * that are not browsers only count when a web page is actually being shown.
     *
     * A search box holding adult words: a text field or anything named "search"/"query" near the
     * top. A box the user is still typing in is skipped, so the cover comes up when the search is
     * sent, not halfway through a word.
     */
    internal fun scanScreen(root: AccessibilityNodeInfo, isBrowser: Boolean): Scan {
        val screenH = resources.displayMetrics.heightPixels
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        val rect = Rect()
        var visited = 0
        var sawWebPage = false
        var best: String? = null
        var bestScore = 0
        var search: String? = null
        while (queue.isNotEmpty() && visited < 260) {
            val n = queue.removeFirst()
            visited++
            val cls = n.className?.toString().orEmpty()
            if (cls.contains("WebView")) {
                // The page's own text is neither the address bar nor a search box; never look inside it.
                sawWebPage = true
                continue
            }
            val text = n.text?.toString()
            if (text != null && !(n.isFocused && n.isEditable)) {
                val id = n.viewIdResourceName.orEmpty().lowercase()
                if (Blocker.looksLikeAddress(text)) {
                    n.getBoundsInScreen(rect)
                    val named = ADDRESS_HINTS.any { id.contains(it) }
                    val inBar = rect.top < screenH * 0.22f || (isBrowser && rect.bottom > screenH * 0.86f)
                    val score = (if (named) 2 else 0) + (if (inBar) 1 else 0) + (if (cls.contains("EditText")) 1 else 0)
                    if ((named || inBar) && score > bestScore) {
                        best = text
                        bestScore = score
                    }
                } else if (search == null && text.length in 2..200 && (cls.contains("EditText") || id.contains("search") || id.contains("query"))) {
                    n.getBoundsInScreen(rect)
                    if (rect.top < screenH * 0.3f && Blocker.isAdultQuery(text)) search = text
                }
            }
            for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
        }
        return Scan(if (isBrowser || sawWebPage) best else null, search)
    }

    /**
     * During Strict Lock, covers the system screens that could switch SubTube off:
     * uninstall, force stop, clear data, the accessibility switch, device admin, and the clock.
     */
    internal fun tampersWithStrictLock(pkg: String, root: AccessibilityNodeInfo): Boolean {
        val isSystemScreen = pkg.contains("settings") || pkg.contains("packageinstaller") ||
            pkg.contains("securitycenter") || pkg.contains("permissioncontroller")
        if (!isSystemScreen) return false
        // Read the screen ourselves rather than asking the system to search it: that search behaves
        // differently across Android versions and phone makers.
        val seen = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 400) {
            val n = queue.removeFirst()
            visited++
            n.text?.let { seen.append(it).append('\n') }
            n.contentDescription?.let { seen.append(it).append('\n') }
            for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
        }
        val text = seen.toString().lowercase()
        return (text.contains("my tube") && TAMPER_WORDS.any(text::contains)) || CLOCK_WORDS.any(text::contains)
    }

    companion object {
        /** True while Android has the service connected. Enabled-in-settings alone does not mean it is alive. */
        @Volatile
        var running = false
            private set
        var instance: BlockerService? = null
            private set

        /** For the troubleshooting card: the last app looked at, and the address read from it (if any). */
        @Volatile
        var lastApp = ""
            private set
        @Volatile
        var lastAddress: String? = null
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

        /** Words that show up in the view id of an address bar, whatever the browser. */
        private val ADDRESS_HINTS = listOf("url", "address", "omnibox", "omnibar", "location_bar", "browser_title", "browser_text", "toolbar_title")

        private val TAMPER_WORDS = listOf(
            "uninstall", "force stop", "deactivate", "use my tube", "stop my tube", "turn off", "clear storage", "clear data", "remove",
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
