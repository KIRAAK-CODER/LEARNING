package com.subtube.app

import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
        assertEquals("m.youtube.com" to "/shorts/abc?x=1", BlockerService.splitUrl("https://m.youtube.com/shorts/abc?x=1"))
        assertEquals("reddit.com" to "/", BlockerService.splitUrl("www.Reddit.com"))
        assertNull(BlockerService.splitUrl("how to focus"))
        assertNull(BlockerService.splitUrl("localhost"))
        assertEquals("reddit.com", BlockerService.cleanDomain("https://www.reddit.com/r/all"))
        assertTrue(BlockerService.hostMatches("old.reddit.com", "reddit.com"))
        assertFalse(BlockerService.hostMatches("notreddit.com", "reddit.com"))
    }

    @Test
    fun adultHosts() {
        for (h in listOf("pornhub.com", "xvideos.com", "es.xhamster.com", "javhd.com", "sex.com")) assertTrue(h, BlockerService.isAdultHost(h))
        for (h in listOf("java.com", "essex.ac.uk", "youtube.com", "javascript.info", "github.com")) assertFalse(h, BlockerService.isAdultHost(h))
    }

    @Test
    fun strictLockRefusesLooseningAndExpires() {
        val rule = Rule(isSite = true, target = "reddit.com", label = "reddit.com")
        assertTrue(Store.saveRule(rule))
        Store.setToggle(true) { s, v -> s.copy(blockShorts = v) }
        Store.startStrict(99)
        assertTrue(Store.strictRemaining() <= MAX_STRICT_DAYS * DAY_MS)
        assertTrue(Store.strictActive())
        assertFalse(Store.deleteRule(rule.id))
        assertFalse(Store.saveRule(rule.copy(mode = Mode.LIMIT)))
        assertFalse(Store.setToggle(false) { s, v -> s.copy(blockShorts = v) })
        assertTrue(Store.saveRule(Rule(isSite = false, target = "a.b", label = "x")))
        assertTrue(Store.setToggle(true) { s, v -> s.copy(blockReels = v) })
        assertEquals(2, Store.state.rules.size)

        advance(29 * DAY_MS)
        assertTrue(Store.strictActive())
        advance(DAY_MS + 60_000)
        assertFalse(Store.strictActive())
        assertTrue(Store.deleteRule(rule.id))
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

    private fun scrollTo(text: String) = compose.onNode(androidx.compose.ui.test.hasScrollAction())
        .performScrollToNode(androidx.compose.ui.test.hasText(text))

    @Test
    fun editAndDeleteRuleThroughTheUi() {
        Store.saveRule(Rule(isSite = true, target = "reddit.com", label = "reddit.com"))
        compose.onNodeWithText("Choose your channels").assertIsDisplayed()
        compose.onNodeWithText("Blocking").performClick()
        compose.onNodeWithText("Turn on the blocker").assertIsDisplayed()
        scrollTo("Always blocked")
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
        compose.onNodeWithText("7d 0h left").assertExists()
        scrollTo("Instagram")
        compose.onNodeWithText("Instagram").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Remove block").assertDoesNotExist()
        assertEquals(1, Store.state.rules.size)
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
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Channels")).performClick()
        compose.onNodeWithText("Locked for", substring = true).assertIsDisplayed()
        compose.onNodeWithText("@VenomsTech").assertIsDisplayed()
        compose.onNodeWithText("Search by name, @handle or link").assertDoesNotExist()
    }
}
