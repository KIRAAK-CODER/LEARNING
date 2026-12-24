package com.subtube.app

import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule as JRule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LogicTest {
    @Before
    fun reset() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("subtube", 0).edit().clear().commit()
        app.getSharedPreferences("clock", 0).edit().clear().commit()
        Store.init(app)
        Store.update { AppState() }
    }

    // Robolectric drives the wall clock and elapsedRealtime from one shadow clock.
    private fun advance(ms: Long) = org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(ms))

    @Test
    fun urlParsing() {
        assertEquals("m.youtube.com" to "/shorts/abc?x=1", Blocker.splitUrl("https://m.youtube.com/shorts/abc?x=1"))
        assertEquals("reddit.com" to "/", Blocker.splitUrl("www.Reddit.com"))
        assertNull(Blocker.splitUrl("how to focus"))
        assertNull(Blocker.splitUrl("localhost"))
        assertEquals("reddit.com", Blocker.cleanDomain("https://www.reddit.com/r/all"))
        assertTrue(Blocker.hostMatches("old.reddit.com", "reddit.com"))
        assertFalse(Blocker.hostMatches("notreddit.com", "reddit.com"))
    }

    @Test
    fun adultHosts() {
        for (h in listOf(
            "pornhub.com", "xvideos.com", "es.xhamster.com", "javhd.com", "sex.com", "bestpornvideos.xyz", "xnxx.tv",
            "desisexvideos.in", "masa49.com", "antarvasna3.com", "freenudes.net", "hqporner.com", "sexy-videos.co",
        )) assertTrue(h, Blocker.isAdultHost(h))
        for (h in listOf(
            "java.com", "essex.ac.uk", "youtube.com", "javascript.info", "github.com", "sussexcricket.co.uk",
            "middlesex.gov.uk", "google.com", "wikipedia.org", "amazon.in", "analytics.google.com",
        )) assertFalse(h, Blocker.isAdultHost(h))
    }

    @Test
    fun safeSearchBlocksAdultSearchesOnAnySite() {
        Store.update { it.copy(safeSearch = true) }
        val s = Store.state
        fun blocked(url: String) = Blocker.forUrl(url, s).verdict
        assertEquals(Verdict("This search", "Safe Search is on in My Tube.", Kind.SITE), blocked("google.com/search?q=porn+videos&sca_esv=1"))
        for (url in listOf(
            "https://www.google.co.in/search?q=sexy%20video", "bing.com/images/search?q=nude+pics", "duckduckgo.com/?q=xxx+hd",
            "m.youtube.com/results?search_query=hot+bhabhi", "example.com/find?q=bestpornvideos", "reddit.com/search/?q=nsfw",
            "google.com/search?q=%E0%A4%B8%E0%A5%87%E0%A4%95%E0%A5%8D%E0%A4%B8+video", "google.com/search?q=blue+film",
        )) assertEquals(url, "This search", blocked(url)?.what)
        for (url in listOf(
            "google.com/search?q=sussex+university", "google.com/search?q=java+tutorial", "google.com/search?q=essex+weather",
            "m.youtube.com/results?search_query=venom+tech", "example.com/porn-addiction-help", "google.com/search?q=analysis+of+data",
            "google.com/search?q=cricket+score",
        )) assertNull(url, blocked(url))
        Store.update { it.copy(safeSearch = false) }
        assertNull(Blocker.forUrl("google.com/search?q=porn", Store.state).verdict)
    }

    @Test
    fun safeSearchReadsSearchBoxesInsideApps() {
        service = org.robolectric.Robolectric.setupService(BlockerService::class.java)
        val h = service.resources.displayMetrics.heightPixels
        val frame = "android.widget.FrameLayout"
        fun box(text: String, top: Int = 20, id: String? = "com.app:id/search_query", cls: String = "android.widget.TextView") = node(cls, text, top, id)

        // YouTube-style results screen: the query sits in a bar at the top.
        assertEquals("sexy video", service.scanScreen(node(frame, null, 0, null, box("sexy video")), false).search)
        assertEquals("xxx", service.scanScreen(node(frame, null, 0, null, box("xxx", id = null, cls = "android.widget.EditText")), false).search)
        // An ordinary search is left alone.
        assertNull(service.scanScreen(node(frame, null, 0, null, box("venom tech review")), false).search)
        // The same words in ordinary content (a title lower down, a label that is not a search box) do not count.
        assertNull(service.scanScreen(node(frame, null, 0, null, box("sexy video", top = h / 2)), false).search)
        assertNull(service.scanScreen(node(frame, null, 0, null, box("sexy video", id = "com.app:id/title")), false).search)
        // Still typing: wait until the search is sent.
        val typing = box("sex", id = null, cls = "android.widget.EditText").also { it.isFocused = true; it.isEditable = true }
        assertNull(service.scanScreen(node(frame, null, 0, null, typing), false).search)
    }

    @Test
    fun whatCountsAsAnAddress() {
        for (t in listOf("pornhub.com", "https://m.youtube.com/watch?v=1", "reddit.com/r/all", "sub.domain.co.in")) assertTrue(t, Blocker.looksLikeAddress(t))
        for (t in listOf("9.30", "v1.2", "Search or type URL", "hello", "12.5.3", "a.b")) assertFalse(t, Blocker.looksLikeAddress(t))
    }

    private fun node(cls: String, text: String? = null, top: Int = 0, id: String? = null, vararg children: android.view.accessibility.AccessibilityNodeInfo) =
        android.view.accessibility.AccessibilityNodeInfo.obtain().also { n ->
            n.className = cls
            n.text = text
            n.viewIdResourceName = id
            n.setBoundsInScreen(android.graphics.Rect(0, top, 300, top + 40))
            children.forEach { org.robolectric.Shadows.shadowOf(n).addChild(it) }
        }

    @Test
    fun addressIsFoundWithoutKnowingTheBrowser() {
        service = org.robolectric.Robolectric.setupService(BlockerService::class.java)
        val h = service.resources.displayMetrics.heightPixels
        val tv = "android.widget.TextView"
        val page = { node("android.webkit.WebView", null, h / 4, null, node(tv, "youtube.com", h / 2)) }

        // In-app browser of an unknown app: a domain in the top bar, with a web page below it.
        val inApp = node("android.widget.FrameLayout", null, 0, null, node(tv, "pornhub.com", 20), page())
        assertEquals("pornhub.com", service.scanForAddress(inApp, isBrowser = false))

        // Text inside the page is never mistaken for the address.
        val pageOnly = node("android.widget.FrameLayout", null, 0, null, node(tv, "Reader", 20), page())
        assertNull(service.scanForAddress(pageOnly, isBrowser = false))

        // An ordinary app with a link near the top (a profile, a chat) is left alone: no web page on screen.
        val chat = node("android.widget.FrameLayout", null, 0, null, node(tv, "youtube.com/@someone", 20))
        assertNull(service.scanForAddress(chat, isBrowser = false))

        // A browser we have no ids for, address bar at the bottom, named something url-ish.
        val bottomBar = node("android.widget.FrameLayout", null, 0, null, page(), node("android.widget.EditText", "https://xnxx.com/a", h - 60, "com.new.browser:id/url_view"))
        assertEquals("https://xnxx.com/a", service.scanForAddress(bottomBar, isBrowser = true))

        // A link in the middle of a browser's own screen (history, bookmarks) is not the address bar.
        val middle = node("android.widget.FrameLayout", null, 0, null, node(tv, "reddit.com", h / 2))
        assertNull(service.scanForAddress(middle, isBrowser = true))
    }

    @Test
    fun strictLockCoversScreensThatCouldSwitchSubTubeOff() {
        service = org.robolectric.Robolectric.setupService(BlockerService::class.java)
        val tv = "android.widget.TextView"
        fun screen(vararg texts: String) = node("android.widget.FrameLayout", null, 0, null, *texts.map { node(tv, it, 100) }.toTypedArray())

        // App info, the uninstall dialog, the accessibility switch, device admin, and the clock.
        assertTrue(service.tampersWithStrictLock("com.android.settings", screen("My Tube", "Uninstall", "Force stop")))
        assertTrue(service.tampersWithStrictLock("com.google.android.packageinstaller", screen("My Tube", "Do you want to uninstall this app?")))
        assertTrue(service.tampersWithStrictLock("com.android.settings", screen("My Tube", "Use My Tube")))
        assertTrue(service.tampersWithStrictLock("com.android.settings", screen("My Tube", "Deactivate this device admin app")))
        assertTrue(service.tampersWithStrictLock("com.android.settings", screen("Date & time", "Set time automatically")))
        // Ordinary settings screens and other apps are left alone.
        assertFalse(service.tampersWithStrictLock("com.android.settings", screen("Wi-Fi", "Bluetooth", "Display")))
        assertFalse(service.tampersWithStrictLock("com.android.settings", screen("My Tube", "Notifications")))
        assertFalse(service.tampersWithStrictLock("com.whatsapp", screen("My Tube", "Uninstall")))
    }

    @Test
    fun habitsAreTickedAndCounted() {
        val mon = java.time.LocalDate.of(2026, 11, 9)
        val fri = mon.plusDays(4)
        val read = Habit(name = "Read", target = "20 pages", days = (1..7).toSet(), createdDay = mon.toEpochDay())
        val gym = Habit(name = "Gym", target = "45 min", days = setOf(1, 3, 5), createdDay = mon.toEpochDay())
        val late = Habit(name = "Late", target = "", days = (1..7).toSet(), createdDay = mon.plusDays(3).toEpochDay())
        listOf(read, gym, late).forEach(Store::saveHabit)

        assertFalse("not planned on Tuesday", Store.toggleHabit(gym.id, mon.plusDays(1), fri))
        assertFalse("the future cannot be ticked", Store.toggleHabit(read.id, fri.plusDays(1), fri))
        assertFalse("did not exist yet", Store.toggleHabit(late.id, mon, fri))
        for (d in 0L..4L) assertTrue(Store.toggleHabit(read.id, mon.plusDays(d), fri))
        assertTrue(Store.toggleHabit(gym.id, mon, fri))
        assertTrue(Store.toggleHabit(gym.id, mon.plusDays(2), fri))
        assertTrue(Store.toggleHabit(late.id, mon.plusDays(3), fri))
        val s = Store.state
        val week = Habits.weekOf(fri)
        assertEquals(mon, week.first())
        assertEquals(7, week.size)

        assertEquals(1f, Habits.dayRate(s, mon))                      // read + gym, both done
        assertEquals(1f, Habits.dayRate(s, mon.plusDays(1)))          // only read planned
        assertEquals(1f / 3f, Habits.dayRate(s, fri)!!, 0.001f)       // read done; gym and late not
        val gymTally = Habits.tally(s, gym, week, fri)
        assertEquals(2 to 3, gymTally.done to gymTally.planned)
        val lateTally = Habits.tally(s, late, week, fri)
        assertEquals("days before it existed are not misses", 1 to 2, lateTally.done to lateTally.planned)
        val all = Habits.overall(s, week, fri)
        assertEquals(8 to 10, all.done to all.planned)
        // Friday is unfinished, so the streak is Monday to Thursday; finishing Friday makes it five.
        assertEquals(4, Habits.streak(s, fri))
        Store.toggleHabit(gym.id, fri, fri)
        Store.toggleHabit(late.id, fri, fri)
        assertEquals(5, Habits.streak(Store.state, fri))

        // Unticking works, deleting a habit removes its ticks, and it all survives a restart.
        assertTrue(Store.toggleHabit(read.id, mon, fri))
        assertEquals(0.5f, Habits.dayRate(Store.state, mon))
        Store.deleteHabit(gym.id)
        assertTrue(Store.state.habitDone.none { it.startsWith(gym.id) })
        Store.update { it.copy(habitPlan = HabitPlan.CUSTOM) }
        val before = Store.state
        Store.init(RuntimeEnvironment.getApplication())
        assertEquals(before, Store.state)
        assertEquals(31, Habits.monthOf(java.time.LocalDate.of(2026, 12, 15)).size)
    }

    @Test
    fun presetWebsiteBlocksAreAddedOnce() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("subtube", 0).edit().clear().commit()
        Store.init(app)
        assertTrue(Store.state.blockAdult)
        assertEquals(PRESET_SITES, Store.state.rules.filter { it.isSite }.map { it.target })
        assertTrue("Safe Search starts switched on", Store.state.safeSearch)
        assertEquals(Kind.SITE, Blocker.forUrl("m.facebook.com/home", Store.state).verdict?.kind)
        // Removing one and restarting must not bring it back.
        Store.deleteRule(Store.state.rules.first().id)
        Store.init(app)
        assertEquals(PRESET_SITES.drop(1), Store.state.rules.map { it.target })
    }

    @Test
    fun appAndWebsiteVerdicts() {
        Store.saveRule(Rule(isSite = false, target = "com.instagram.android", label = "Instagram"))
        Store.saveRule(Rule(isSite = true, target = "reddit.com", label = "reddit.com"))
        val limited = Rule(isSite = true, target = "x.com", label = "x.com", mode = Mode.LIMIT, limitMin = 10)
        Store.saveRule(limited)
        Store.update { it.copy(blockShorts = true, blockAdult = true) }
        val s = Store.state

        assertEquals(Verdict("Instagram", "You blocked this in My Tube.", Kind.APP), Blocker.forApp("com.instagram.android", s))
        assertNull(Blocker.forApp("com.whatsapp", s))

        assertEquals(Kind.SITE, Blocker.forUrl("https://old.reddit.com/r/all", s).verdict?.kind)
        assertEquals("reddit.com", Blocker.forUrl("reddit.com", s).verdict?.what)
        assertNull(Blocker.forUrl("notreddit.com/x", s).verdict)
        assertNull("a search being typed is not a page", Blocker.forUrl("reddit funny posts", s).verdict)
        assertNull(Blocker.forUrl("youtube.com/watch?v=abc", s).verdict)
        assertEquals("YouTube Shorts", Blocker.forUrl("m.youtube.com/shorts/abc", s).verdict?.what)
        assertNull("Reels toggle is off", Blocker.forUrl("instagram.com/reels/abc", s).verdict)
        assertEquals("This website", Blocker.forUrl("https://www.pornhub.com/", s).verdict?.what)

        // A daily limit lets the page through, reports the rule so its time is counted, then blocks.
        val before = Blocker.forUrl("x.com/home", s)
        assertNull(before.verdict)
        assertEquals(listOf(limited.id), before.rules.map { it.id })
        Store.addUsage(limited.id, 600)
        assertEquals(Kind.SITE, Blocker.forUrl("x.com/home", s).verdict?.kind)
    }

    private lateinit var service: BlockerService

    private fun overlayTexts(): List<String> {
        val out = ArrayList<String>()
        fun walk(v: android.view.View) {
            if (v is android.widget.TextView) out.add(v.text.toString())
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        service.overlay.view?.let(::walk)
        return out
    }

    private fun tapOverlay(label: String) {
        fun find(v: android.view.View): android.view.View? {
            if (v is android.widget.TextView && v.text.toString() == label) return v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        find(service.overlay.view!!)!!.performClick()
    }

    @Test
    fun coverSaysKeepYourPromiseWithTheRightButton() {
        service = org.robolectric.Robolectric.setupService(BlockerService::class.java)
        val actions = org.robolectric.Shadows.shadowOf(service).globalActionsPerformed

        service.apply(Verdict("Instagram", "You blocked this in My Tube.", Kind.APP))
        assertTrue(overlayTexts().containsAll(listOf("Keep your promise", "Instagram is blocked", "Close app")))
        tapOverlay("Close app")
        assertEquals(listOf(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME), actions.toList())
        assertTrue("the cover goes away at once", overlayTexts().isEmpty())
        // On the way out the blocked app is not covered again.
        service.apply(null)

        service.apply(Verdict("reddit.com", "You blocked this in My Tube.", Kind.SITE))
        assertTrue(overlayTexts().containsAll(listOf("Keep your promise", "reddit.com is blocked", "Close tab")))
        assertFalse("only one cover at a time", overlayTexts().contains("Close app"))
        tapOverlay("Close tab")
        assertEquals(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK, actions.last())
        org.robolectric.shadows.ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS)

        service.apply(null)
        assertTrue(overlayTexts().isEmpty())

        service.showTest()
        assertTrue(overlayTexts().containsAll(listOf("The blocker is working", "Got it")))
        tapOverlay("Got it")
        assertTrue(overlayTexts().isEmpty())
    }

    @Test
    fun temporaryChannelRemovesItself() {
        assertTrue(Store.addChannel(Channel("UC1", "Keep", "", "")))
        assertTrue(Store.addChannel(Channel("UC2", "Temp", "", ""), days = 3))
        Store.update { it.copy(videos = listOf(Video("v", "t", "UC2", "Temp", "", "", "", 1)), shorts = listOf(Video("s", "t", "UC2", "Temp", "", "", "", 0))) }
        Store.lockChannels()
        advance(2 * DAY_MS)
        Store.purgeExpiredChannels()
        assertEquals(2, Store.state.channels.size)
        advance(DAY_MS + 60_000)
        Store.purgeExpiredChannels()
        assertEquals(listOf("UC1"), Store.state.channels.map { it.id })
        assertTrue(Store.state.videos.isEmpty() && Store.state.shorts.isEmpty())
    }

    @Test
    fun strictLockRefusesLooseningAndExpires() {
        val rule = Rule(isSite = true, target = "reddit.com", label = "reddit.com")
        assertTrue(Store.saveRule(rule))
        Store.setToggle(true) { s, v -> s.copy(blockShorts = v) }
        Store.startStrict(400)
        assertTrue(Store.strictRemaining() <= 365 * DAY_MS)
        assertTrue(Store.strictActive())
        assertFalse(Store.deleteRule(rule.id))
        assertFalse(Store.saveRule(rule.copy(mode = Mode.LIMIT)))
        assertFalse(Store.setToggle(false) { s, v -> s.copy(blockShorts = v) })
        assertTrue(Store.saveRule(Rule(isSite = false, target = "a.b", label = "x")))
        assertTrue(Store.setToggle(true) { s, v -> s.copy(blockReels = v) })
        assertEquals(2, Store.state.rules.size)

        advance(364 * DAY_MS)
        assertTrue(Store.strictActive())
        advance(DAY_MS + 60_000)
        assertFalse(Store.strictActive())
        assertTrue(Store.deleteRule(rule.id))
    }

    @Test
    fun blockingAWebsiteAlsoBlocksItsApp() {
        val s = AppState(rules = listOf(Rule(isSite = true, target = "youtube.com", label = "youtube.com")))
        val v = Blocker.forApp(Blocker.YOUTUBE, s)
        assertNotNull(v)
        assertEquals("YouTube", v!!.what)
        assertEquals(Kind.APP, v.kind)
        assertNull(Blocker.forApp("com.android.chrome", s))
        assertNull(Blocker.forApp(Blocker.INSTAGRAM, s))
        assertNotNull(Blocker.forApp("com.instagram.android", AppState(rules = listOf(Rule(isSite = true, target = "instagram.com", label = "instagram.com")))))
    }

    @Test
    fun aSingleBlockCanBeLockedForSixMonths() {
        val r = Rule(isSite = true, target = "youtube.com", label = "youtube.com")
        assertTrue(Store.saveRule(r.copy(lockUntil = Store.lockEnd(180))))
        val saved = Store.state.rules.single()
        assertTrue(Store.ruleLockRemaining(saved) > 179 * DAY_MS)
        assertTrue(Store.guardActive())
        assertFalse(Store.strictActive())
        // Can't be removed, loosened or have its lock shortened...
        assertFalse(Store.deleteRule(r.id))
        assertFalse(Store.saveRule(saved.copy(mode = Mode.LIMIT)))
        assertFalse(Store.saveRule(saved.copy(lockUntil = Store.lockEnd(30))))
        // ...but it can be locked for longer, never past a year.
        assertTrue(Store.saveRule(saved.copy(lockUntil = Store.lockEnd(365))))
        assertTrue(Store.saveRule(Store.state.rules.single().copy(lockUntil = Store.lockEnd(365) + 400 * DAY_MS)))
        assertTrue(Store.ruleLockRemaining(Store.state.rules.single()) <= 365 * DAY_MS + 60_000)
        // Other blocks stay free to change.
        val other = Rule(isSite = true, target = "reddit.com", label = "reddit.com")
        assertTrue(Store.saveRule(other))
        assertTrue(Store.deleteRule(other.id))
        // The lock survives a restart and ends on time.
        Store.init(RuntimeEnvironment.getApplication())
        assertTrue(Store.ruleLockRemaining(Store.state.rules.single()) > 364 * DAY_MS)
        advance(366 * DAY_MS)
        assertFalse(Store.guardActive())
        assertTrue(Store.deleteRule(r.id))
    }

    @Test
    fun closeTabHoldsTheTabsButtonAndPicksCloseTab() {
        // The page itself may say "Close tab"; only the browser's own buttons count.
        val page = node("android.webkit.WebView", "YouTube", 200, null, node("android.widget.Button", "Close tab", 300).apply { isClickable = true })
        val button = node("android.widget.ImageButton", null, 40, "com.android.chrome:id/tab_switcher_button").apply { isLongClickable = true }
        val chrome = node("android.widget.FrameLayout", null, 0, null, button, page)
        assertEquals("com.android.chrome:id/tab_switcher_button", TabCloser.tabsButton(chrome)?.viewIdResourceName)
        assertNull(TabCloser.closeItem(chrome))
        assertNull(TabCloser.closeButton(chrome))
        // A browser we have no id for: the button says how many tabs there are.
        val other = node("android.widget.ImageButton", null, 40).apply { isLongClickable = true; contentDescription = "3 open tabs" }
        assertEquals("3 open tabs", TabCloser.tabsButton(node("android.widget.FrameLayout", null, 0, null, other))?.contentDescription)

        for (label in listOf("Close tab", "टैब बंद करें")) {
            val menu = node("android.widget.ListView", null, 0, null, node("android.widget.TextView", label, 60).apply { isClickable = true }, node("android.widget.TextView", "New tab", 100).apply { isClickable = true })
            assertEquals(label, TabCloser.closeItem(menu)?.text)
            assertEquals(label, TabCloser.firstItem(menu)?.text)
        }
    }

    @Test
    fun screenshotLayoutKeepsNamesAndDropsLogosAndButtons() {
        fun l(text: String, left: Float, top: Float, h: Float = 0.04f) = Import.Line(text, left, top, top + h)
        val lines = listOf(
            l("9:41", 0.05f, 0.02f), l("All subscriptions", 0.16f, 0.12f, 0.055f), l("A-Z", 0.05f, 0.2f),
            l("VENOM", 0.06f, 0.31f, 0.02f), l("Venom Tech", 0.21f, 0.30f), l("PW", 0.07f, 0.46f), l("Physics Wallah - Alakh…", 0.21f, 0.45f),
            l("Apna College", 0.212f, 0.60f), l("@ApnaCollegeOfficial • 6M subscribers", 0.21f, 0.65f, 0.03f),
            l("खान सर", 0.208f, 0.80f), l("Home", 0.06f, 2.0f, 0.025f), l("Subscriptions", 0.6f, 2.0f, 0.025f),
        )
        val names = Import.namesFromLayout(lines)
        assertEquals(listOf("Venom Tech", "Physics Wallah - Alakh", "Apna College", "खान सर"), names.map { it.label })
        assertEquals("@ApnaCollegeOfficial", names[2].query)
        // Hindi comes from the Hindi reading, the rest from the Latin one.
        val merged = Import.mergeReadings(listOf(l("Venom Tech", 0.21f, 0.3f), l("GIR R", 0.21f, 0.45f)), listOf(l("Venorn Tech", 0.21f, 0.3f), l("खान सर", 0.21f, 0.45f)))
        assertEquals(listOf("Venom Tech", "खान सर"), merged.map { it.text })
        // The right channel is picked even when YouTube lists another one first.
        val results = listOf(Channel("1", "Tech Burner Shorts", "", ""), Channel("2", "Tech Burner", "", ""))
        assertEquals("2", Import.best("Tech Burner", results)?.id)
        // A tiny copy with the exact name loses to the real, slightly differently named channel.
        val copies = listOf(Channel("1", "Physics Wallah Alakh", "", "", subscribers = 40), Channel("2", "Physics Wallah - Alakh Pandey", "", "", subscribers = Import.count("14.2M subscribers")))
        assertEquals("2", Import.best("Physics Wallah - Alakh", copies)?.id)
    }

    @Test
    fun playerReadsAudioTracksAndRemembersTheLanguage() {
        val json = """{"video":"%s","ad":false,"audio":[{"id":"ar.3","name":"Arabic","original":false},{"id":"en-US.4","name":"English (US) original","original":true},{"id":"hi.3","name":"Hindi","original":false}],
            "audioNow":"und","quality":[{"id":"hd1080","name":"1080p"},{"id":"large","name":"480p"}],"qualityNow":"large","cc":[{"id":"en|","name":"English"}],"ccNow":""}"""
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val i = PlayerInfo.parse(json.format("a"))
        assertEquals("English (US) original", i.audioTrack?.name)
        assertEquals("en-US.4", PlayerInfo.inLanguage(i.audio, "en")?.id)
        assertEquals("large", PlayerInfo.qualityFor(i.quality, "hd720")?.id)
        val b = PlayerBridge(context)
        b.received(i)
        b.chooseAudio(i.audio[2])
        assertEquals("Hindi", b.info.audioTrack?.name)
        assertEquals("hi", context.getSharedPreferences("player", 0).getString("audio", ""))
        b.toggleCaptions()
        assertEquals("en|", b.info.captionNow)
        b.toggleCaptions()
        assertEquals("", b.info.captionNow)
        assertTrue("the script ships with the app", context.assets.open("player_bridge.js").bufferedReader().readText().contains("setAudioTrack"))
    }

    @Test
    fun importReadsScreenshotsListsAndTakeout() {
        val shot = listOf(
            "9:41", "Subscriptions", "All", "Most relevant", "Venom Tech", "Veritasium •", "New content", "1.2M subscribers",
            "Kurzgesagt – In a Nutshell", "3 days ago", "84%", "Physics Wallah - Alakh Pandey", "Home", "Shorts", "You", "veritasium",
        )
        assertEquals(listOf("Venom Tech", "Veritasium", "Kurzgesagt – In a Nutshell", "Physics Wallah - Alakh Pandey"), Import.namesFromScreenshot(shot).map { it.query })
        assertEquals(
            listOf("Venom Tech", "@mkbhd", "https://youtube.com/@veritasium"),
            Import.fromPaste("Venom Tech\n@mkbhd\n\n- https://youtube.com/@veritasium\nvenom tech").map { it.query },
        )
        val csv = "Channel Id,Channel Url,Channel Title\nUCBJycsmduvYEL83R_U4JriQ,http://www.youtube.com/channel/UCBJycsmduvYEL83R_U4JriQ,Marques Brownlee\n" +
            "UCsXVk37bltHxD1rDPwtNM8Q,http://www.youtube.com/channel/UCsXVk37bltHxD1rDPwtNM8Q,\"Kurzgesagt, In a Nutshell\"\n"
        val t = Import.fromTakeoutCsv(csv)
        assertEquals(listOf("UCBJycsmduvYEL83R_U4JriQ", "UCsXVk37bltHxD1rDPwtNM8Q"), t.map { it.query })
        assertEquals(listOf("Marques Brownlee", "Kurzgesagt, In a Nutshell"), t.map { it.label })
        // The same file inside a Takeout zip.
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("Takeout/YouTube and YouTube Music/subscriptions/subscriptions.csv"))
            z.write(csv.toByteArray())
            z.closeEntry()
        }
        assertEquals(2, Import.fromTakeout(java.io.ByteArrayInputStream(bytes.toByteArray()), isZip = true).size)
        // Names read from a screenshot are checked against what YouTube found.
        assertTrue(Import.sameName("Venom Tech", "Venom Tech"))
        assertTrue(Import.sameName("Veritasiurn", "Veritasium"))
        assertTrue(Import.sameName("@mkbhd", "mkbhd"))
        assertFalse(Import.sameName("Venom Tech", "Tech Burner"))
        // Adding many at once.
        assertEquals(2, Store.addChannels(listOf(Channel("UC1", "A", "", ""), Channel("UC2", "B", "", ""), Channel("UC1", "A", "", ""))))
        assertEquals(0, Store.addChannels(listOf(Channel("UC2", "B", "", ""))))
        Store.lockChannels()
        assertEquals(0, Store.addChannels(listOf(Channel("UC3", "C", "", ""))))
    }

    @Test
    fun askSendsTheVideoOnceAndFindsTimestamps() {
        val history = listOf(Ai.Message(true, "Summarize"), Ai.Message(false, "It is about X [1:05]."), Ai.Message(true, "More?"))
        val body = Ai.body("abc123", history)
        val contents = body.getJSONArray("contents")
        assertEquals(3, contents.length())
        val first = contents.getJSONObject(0).getJSONArray("parts")
        assertEquals("https://www.youtube.com/watch?v=abc123", first.getJSONObject(0).getJSONObject("file_data").getString("file_uri"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals(1, contents.getJSONObject(2).getJSONArray("parts").length())
        assertEquals(listOf(65, 3723), Ai.timestamps("see [1:05] and [1:02:03], not [99]").map { it.second })
        assertEquals("Hello world", Ai.answer("""{"candidates":[{"content":{"parts":[{"text":"Hello "},{"text":"world"}]}}]}"""))
    }

    @Test
    fun manualClockJumpAcrossRebootDoesNotEndStrictLock() {
        val cr = RuntimeEnvironment.getApplication().contentResolver
        Store.startStrict(5)
        // Reboot with a manually set clock 40 days ahead: must not count.
        android.provider.Settings.Global.putInt(cr, android.provider.Settings.Global.AUTO_TIME, 0)
        android.provider.Settings.Global.putInt(cr, android.provider.Settings.Global.BOOT_COUNT, 7)
        advance(40 * DAY_MS)
        assertTrue(Store.strictActive())
        assertTrue(Store.strictRemaining() > 4 * DAY_MS)
    }

    @Test
    fun stateSurvivesRestart() {
        Store.saveRule(Rule(isSite = false, target = "com.x", label = "X", mode = Mode.SCHEDULE, startMin = 60, endMin = 120))
        Store.addChannel(Channel("UC1", "One", "a", "@one"))
        Store.startStrict(3)
        Store.addUsage(Store.state.rules[0].id, 90)
        Store.flushUsage()
        val before = Store.state
        Store.init(RuntimeEnvironment.getApplication())
        assertEquals(before, Store.state)
        assertEquals(90, Store.usedSeconds(before.rules[0].id))
    }

    @Test
    fun dailyLimitAndSchedule() {
        val limit = Rule(isSite = false, target = "com.x", label = "X", mode = Mode.LIMIT, limitMin = 5)
        assertNull(Store.blockReason(limit))
        Store.addUsage(limit.id, 299)
        assertNull(Store.blockReason(limit))
        Store.addUsage(limit.id, 1)
        assertNotNull(Store.blockReason(limit))

        val c = java.util.Calendar.getInstance()
        val now = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
        fun sched(s: Int, e: Int) = Rule(isSite = false, target = "y", label = "Y", mode = Mode.SCHEDULE, startMin = (s + 1440) % 1440, endMin = (e + 1440) % 1440)
        assertNotNull(Store.blockReason(sched(now - 10, now + 10)))
        assertNull(Store.blockReason(sched(now + 10, now + 20)))
        assertNotNull("overnight window", Store.blockReason(sched(now - 10, now - 20)))
        assertNull(Store.blockReason(sched(now + 10, now - 10)))
    }

    @Test
    fun channelListLocksForThirtyDays() {
        assertTrue(Store.addChannel(Channel("UC1", "One", "", "")))
        assertEquals(0, Store.channelLockRemaining())
        Store.lockChannels()
        assertFalse(Store.addChannel(Channel("UC2", "Two", "", "")))
        assertFalse(Store.removeChannel("UC1"))
        advance(29 * DAY_MS)
        assertFalse(Store.addChannel(Channel("UC2", "Two", "", "")))
        advance(DAY_MS + 60_000)
        assertTrue(Store.addChannel(Channel("UC2", "Two", "", "")))

        // Not locking by hand: the list locks itself a day after the first edit.
        assertTrue(Store.editWindowRemaining() > 0)
        advance(EDIT_WINDOW_MS + 60_000)
        assertFalse(Store.addChannel(Channel("UC3", "Three", "", "")))
        advance(CHANNEL_LOCK_DAYS * DAY_MS)
        assertTrue(Store.addChannel(Channel("UC3", "Three", "", "")))
        assertEquals(3, Store.state.channels.size)
    }

    @Test
    fun liveYouTube() = runBlocking {
        val found = runCatching { YouTubeRepo.searchChannels("venom tech") }.getOrNull()
        assumeTrue("no network", found != null)
        println("search -> " + found!!.take(3))
        assertTrue(found.isNotEmpty() && found[0].avatar.startsWith("https://"))
        val byHandle = YouTubeRepo.searchChannels("@mkbhd").single()
        val byLink = YouTubeRepo.searchChannels("youtube.com/@mkbhd").single()
        assertEquals("Marques Brownlee", byHandle.name)
        assertEquals(byHandle.id, byLink.id)

        // Names as a screenshot reader gives them: misread, cut short, or in Hindi.
        for ((read, real) in listOf("Veritasiurn" to "Veritasium", "Physics Wallah - Alakh" to "Physics Wallah", "Apna College" to "Apna College", "MrBeast" to "MrBeast")) {
            val c = YouTubeRepo.resolve(read, read)
            println("resolve $read -> $c")
            assertTrue("$read -> ${c?.name}", c != null && c.name.contains(real))
        }

        Store.addChannel(found[0])
        Store.addChannel(byHandle)
        assertEquals(emptyList<String>(), YouTubeRepo.refreshAll())
        val videos = Store.state.videos
        println("videos -> ${videos.size}: " + videos.take(4))
        assertTrue(videos.size > 20)
        assertEquals(2, videos.map { it.channelId }.toSet().size)
        assertTrue(videos.all { it.title.isNotBlank() && it.thumb.startsWith("https://") })
        assertTrue(videos.count { it.duration.contains(':') } > videos.size / 2)
        assertTrue(videos.count { it.published.contains("ago") } > videos.size / 2)
        assertEquals(videos.sortedByDescending { it.publishedAt }, videos)

        // Shorts come only from the subscribed channels, and never mix into the videos list.
        val shorts = Store.state.shorts
        println("shorts -> ${shorts.size}: " + shorts.take(2))
        assertTrue(shorts.isNotEmpty())
        assertTrue(shorts.all { it.channelId in setOf(found[0].id, byHandle.id) && it.title.isNotBlank() && it.thumb.startsWith("https://") })
        assertTrue(shorts.map { it.id }.intersect(videos.map { it.id }.toSet()).isEmpty())

        // A channel's playlists, and the videos inside one, for following a series.
        val playlists = YouTubeRepo.playlists(byHandle)
        println("playlists -> ${playlists.size}: " + playlists.take(2))
        assertTrue(playlists.size >= 3)
        assertTrue(playlists.all { it.id.isNotBlank() && it.title.isNotBlank() && it.thumb.startsWith("https://") })
        val inside = YouTubeRepo.playlistVideos(playlists[0], byHandle)
        println("playlist videos -> ${inside.size}: " + inside.take(2).map { it.title })
        assertTrue(inside.isNotEmpty() && inside.all { it.id.isNotBlank() && it.title.isNotBlank() })

        // Courses (lesson series) live in their own tab; Shradha Khapra's Python course is one.
        val shradha = Channel("UC1XBh-m27kkgwLAwu_SRJBg", "Shradha Khapra", "", "")
        val sk = YouTubeRepo.playlists(shradha)
        println("courses -> " + sk.map { (if (it.course) "C " else "P ") + it.title })
        val python = sk.first { it.course && it.title.contains("Python") }
        assertTrue(python.thumb.startsWith("https://"))
        val lessons = YouTubeRepo.playlistVideos(python, shradha)
        println("python lessons -> ${lessons.size}")
        assertTrue(lessons.size > 5)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class UiTest {
    @get:JRule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun reset() {
        Store.update { AppState() }
    }

    // While a bottom sheet settles, touch coordinates are unreliable under Robolectric,
    // so trigger the control's click action directly.
    private fun tapInSheet(text: String) = compose.onNodeWithText(text)
        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

    private fun scrollTo(text: String) = compose.onNode(androidx.compose.ui.test.hasTestTag("blocking-list"))
        .performScrollToNode(androidx.compose.ui.test.hasText(text))

    @Test
    fun editAndDeleteRuleThroughTheUi() {
        Store.saveRule(Rule(isSite = true, target = "reddit.com", label = "reddit.com"))
        compose.onNodeWithText("Choose your channels").assertIsDisplayed()
        compose.onNodeWithText("Blocking").performClick()
        compose.onNodeWithText("Turn on the blocker").assertIsDisplayed()
        scrollTo("Always blocked · website and app")
        compose.onNodeWithText("reddit.com").performClick()
        tapInSheet("Daily limit")
        compose.onNodeWithText("Time allowed per day").assertExists()
        tapInSheet("Save")
        compose.waitForIdle()
        assertEquals(Mode.LIMIT, Store.state.rules.single().mode)
        compose.onNodeWithText("0 min of 30 min used today").assertIsDisplayed()

        compose.onNodeWithText("reddit.com").performClick()
        tapInSheet("Remove block")
        compose.waitForIdle()
        assertTrue(Store.state.rules.isEmpty())
    }

    @Test
    fun strictLockShowsCountdownAndKeepsRules() {
        Store.saveRule(Rule(isSite = false, target = "com.instagram.android", label = "Instagram"))
        compose.onNodeWithText("Blocking").performClick()
        scrollTo("Start Strict Lock")
        compose.onNodeWithText("Start Strict Lock").performClick()
        compose.onNodeWithText("Start lock").performClick()
        compose.waitForIdle()
        assertTrue(Store.strictActive())
        compose.onNodeWithText("7 days left").assertExists()
        scrollTo("Instagram")
        compose.onNodeWithText("Instagram").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Remove block").assertDoesNotExist()
        compose.onNodeWithText("Extend lock").assertExists()
        assertEquals(1, Store.state.rules.size)
    }

    @Test
    fun lockOneBlockForSixMonthsFromTheEditor() {
        Store.saveRule(Rule(isSite = true, target = "youtube.com", label = "youtube.com"))
        compose.onNodeWithText("Blocking").performClick()
        scrollTo("youtube.com")
        compose.onNodeWithText("youtube.com").performClick()
        tapInSheet("6 months")
        compose.onNodeWithText("Locked until", substring = true).assertExists()
        tapInSheet("Save")
        compose.onNodeWithText("Lock it").performClick()
        compose.waitForIdle()
        val r = Store.state.rules.single()
        assertTrue(Store.ruleLockRemaining(r) > 179 * DAY_MS)
        assertFalse(Store.deleteRule(r.id))
        compose.onNodeWithText("Locked · 6 months left").assertExists()
        // Opening it again offers only a longer lock.
        compose.onNodeWithText("youtube.com").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Remove block").assertDoesNotExist()
        compose.onNodeWithText("Extend lock").assertExists()
    }


    @Test
    fun shortsOpenAsASwipeableList() {
        val shorts = (1..3).map { Video("s$it", "Short number $it", "UC1", "Chan", "", "", "", 0) }
        Store.update { AppState(channels = listOf(Channel("UC1", "Chan", "", "")), shorts = shorts, lastRefresh = System.currentTimeMillis()) }
        compose.onNodeWithText("Shorts").performClick()
        compose.onNodeWithText("Short number 2").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("2 of 3").assertExists()
        compose.onNode(androidx.compose.ui.test.hasTestTag("shorts-pager")).performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithText("3 of 3").assertIsDisplayed()
    }

    @Test
    fun habitsScreenAsksForAPlanThenTicksToday() {
        compose.onNodeWithText("Habits").performClick()
        compose.onNodeWithText("How do you want to plan?").assertIsDisplayed()
        compose.onNodeWithText("Custom").performClick()
        compose.waitForIdle()
        assertEquals(HabitPlan.CUSTOM, Store.state.habitPlan)
        compose.onNodeWithText("Add your first task").assertIsDisplayed()

        val today = java.time.LocalDate.now()
        val h = Habit(name = "Read", target = "20 pages", days = (1..7).toSet(), createdDay = today.minusDays(10).toEpochDay())
        Store.saveHabit(h)
        compose.onAllNodesWithText("0/1")[0].assertIsDisplayed()
        compose.onAllNodesWithText("Read")[0].performClick()
        compose.waitForIdle()
        assertTrue(Habits.done(Store.state, h, today))
        compose.onAllNodesWithText("1/1")[0].assertIsDisplayed()
        compose.onNodeWithText("All done. Well kept.").assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasTestTag("habits-list")).performScrollToNode(androidx.compose.ui.test.hasText("By task"))
        compose.onNodeWithText("By task").assertIsDisplayed()
    }

    @Test
    fun feedAndChannelScreensRender() {
        Store.update {
            it.copy(
                channels = listOf(Channel("UC1", "Venom's Tech", "", "@VenomsTech")),
                videos = listOf(Video("v1", "A long video title", "UC1", "Venom's Tech", "", "15:14", "2 days ago", 1)),
                lastRefresh = System.currentTimeMillis(),
            )
        }
        compose.onNodeWithText("A long video title").assertIsDisplayed()
        compose.onNodeWithText("15:14").assertIsDisplayed()
        Store.lockChannels()
        compose.onNodeWithText("Channels").performClick()
        compose.onNodeWithText("Locked for", substring = true).assertIsDisplayed()
        compose.onNodeWithText("@VenomsTech").assertIsDisplayed()
        compose.onNodeWithText("Search by name, @handle or link").assertDoesNotExist()
    }
}
