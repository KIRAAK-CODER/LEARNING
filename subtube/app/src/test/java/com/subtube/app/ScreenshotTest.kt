package com.subtube.app

import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.subtube.app.ui.Page
import com.subtube.app.ui.Phase
import com.subtube.app.ui.PlayerControls
import com.subtube.app.ui.PlayerSettingsList
import com.subtube.app.ui.SubTubeTheme
import org.junit.Assert.assertEquals
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule as JRule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the main screens to build/screenshots so the design can be looked at without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:JRule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun cover() {
        val service = org.robolectric.Robolectric.setupService(BlockerService::class.java)
        service.apply(Verdict("Instagram", "You have used today's 30 min. It opens again tomorrow.", Kind.APP))
        val view = service.overlay.view!!
        val w = 1233
        val h = 2673
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        File("build/screenshots").mkdirs()
        File("build/screenshots/4-cover.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun player() {
        val calls = ArrayList<String>()
        val video = Video("0e3GPea1Tyg", "456,000 Squid Game In Real Life!", "UC1", "MrBeast", "", "25:42", "3 years ago", 1)
        val tracks = listOf("en-US.4" to "English (US) original", "hi.3" to "Hindi", "ta.3" to "Tamil", "te.3" to "Telugu")
        val info = PlayerInfo(
            "x", false, tracks.map { PlayerInfo.Option(it.first, it.second, it.first == "en-US.4") }, "hi.3",
            listOf(PlayerInfo.Option("hd1080", "1080p"), PlayerInfo.Option("hd720", "720p")), "hd720", listOf(PlayerInfo.Option("en|", "English")), "en|",
        )
        compose.runOnUiThread {
            compose.activity.setContent {
                SubTubeTheme {
                    Column(Modifier.fillMaxSize().background(Color(0xFF212121))) {
                        for (playing in listOf(false, true)) Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF35506B))) {
                            PlayerControls(
                                video, if (playing) Phase.PLAYING else Phase.PAUSED, true, { 312f }, { 0.4f }, 1542f, false, video, null, true, true,
                                onPlayPause = { calls += "play" }, onReplay = {}, onSeek = { calls += "seek" }, onSeekBy = { calls += "skip$it" }, onBoost = {},
                                onCaptions = { calls += "cc" }, onSettings = { calls += "settings" }, onFullscreen = { calls += "full$it" },
                                onNext = { calls += "next" }, onPrevious = {}, onBack = {},
                            )
                        }
                        PlayerSettingsList(Page.MAIN, info, "auto", 2, { calls += it.name }, {}, {}, {}, {}, {})
                        PlayerSettingsList(Page.AUDIO, info, "auto", 2, {}, { calls += it.id }, {}, {}, {}, {})
                    }
                }
            }
        }
        shot("11-player")
        for (label in listOf("Play", "Video settings", "Turn captions off", "Next video", "Full screen")) compose.onNodeWithContentDescription(label).performClick()
        compose.onNodeWithText("Tamil").performClick()
        compose.waitForIdle()
        assertEquals(listOf("play", "settings", "cc", "next", "fulltrue", "ta.3"), calls.toList())
        calls.clear()
        // Double-tap the right side of the playing video to skip ahead.
        compose.onAllNodesWithTag("player-controls")[1].performTouchInput { doubleClick(Offset(width * 0.85f, height * 0.5f)) }
        compose.waitForIdle()
        assertEquals(listOf("skip10"), calls.toList())
    }

    @Test
    fun screens() {
        val today = java.time.LocalDate.now()
        val week = Habits.weekOf(today)
        val start = today.minusDays(40).toEpochDay()
        val habits = listOf(
            Habit("h1", "Read", "20 pages", (1..7).toSet(), start),
            Habit("h2", "Gym", "45 min", setOf(1, 3, 5), start),
            Habit("h3", "Revise maths", "1 chapter", (1..6).toSet(), start),
        )
        Store.update {
            AppState(
                channels = listOf(Channel("UC1", "Venom's Tech", "", "@VenomsTech"), Channel("UC2", "Marques Brownlee", "", "@mkbhd")),
                videos = listOf(
                    Video("v1", "I Recreated the Most Viral Gaming Hard Drive!", "UC1", "Venom's Tech", "", "12:40", "5 hours ago", 3),
                    Video("v2", "Macbook Review: It's Not About That", "UC2", "Marques Brownlee", "", "15:14", "2 days ago", 2),
                ),
                shorts = listOf(
                    Video("s1", "This can SEE sound!", "UC2", "Marques Brownlee", "", "", "2.7M views", 0),
                    Video("s2", "The smallest gaming PC", "UC1", "Venom's Tech", "", "", "810K views", 0),
                ),
                watched = setOf("v2"),
                lastRefresh = System.currentTimeMillis(),
                rules = listOf(
                    Rule(isSite = false, target = "com.instagram.android", label = "Instagram", mode = Mode.LIMIT, limitMin = 30),
                    Rule(isSite = true, target = "youtube.com", label = "youtube.com", lockUntil = TrustedClock.now() + 182 * DAY_MS),
                    Rule(isSite = true, target = "reddit.com", label = "reddit.com"),
                    Rule(isSite = false, target = "com.snapchat.android", label = "Snapchat", mode = Mode.SCHEDULE),
                ),
                blockShorts = true, blockAdult = true,
                habitPlan = HabitPlan.CUSTOM, habits = habits,
                habitDone = buildSet {
                    for (d in week) if (!d.isAfter(today)) {
                        if (d.dayOfMonth % 4 != 0) add(Habits.key("h1", d))
                        if (d.dayOfWeek.value in setOf(1, 3) ) add(Habits.key("h2", d))
                        if (d.dayOfMonth % 2 == 0) add(Habits.key("h3", d))
                    }
                },
            )
        }
        Store.addUsage(Store.state.rules[0].id, 12 * 60)
        shot("1-feed")
        compose.onNodeWithText("Shorts").performClick()
        shot("5-shorts")
        compose.onNodeWithText("Channels").performClick()
        shot("6-channels")
        compose.onNodeWithText("Import all at once").performClick()
        shot("10-import")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("@VenomsTech").performClick()
        shot("9-channel-page")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Blocking").performClick()
        shot("2-blocking-top")
        compose.onNode(androidx.compose.ui.test.hasTestTag("blocking-list")).performScrollToNode(hasText("Snapchat"))
        shot("3-blocking-rules")
        compose.onNodeWithText("Habits").performClick()
        shot("7-habits")
        compose.onNode(androidx.compose.ui.test.hasTestTag("habits-list")).performScrollToNode(hasText("By task"))
        shot("8-habit-stats")
    }
}
