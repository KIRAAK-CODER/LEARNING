package com.subtube.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
    fun screens() {
        Store.update {
            AppState(
                channels = listOf(Channel("UC1", "Venom's Tech", "", "@VenomsTech"), Channel("UC2", "Marques Brownlee", "", "@mkbhd")),
                videos = listOf(
                    Video("v1", "I Recreated the Most Viral Gaming Hard Drive!", "UC1", "Venom's Tech", "", "12:40", "5 hours ago", 3),
                    Video("v2", "Macbook Review: It's Not About That", "UC2", "Marques Brownlee", "", "15:14", "2 days ago", 2),
                ),
                watched = setOf("v2"),
                lastRefresh = System.currentTimeMillis(),
                rules = listOf(
                    Rule(isSite = false, target = "com.instagram.android", label = "Instagram", mode = Mode.LIMIT, limitMin = 30),
                    Rule(isSite = true, target = "reddit.com", label = "reddit.com"),
                    Rule(isSite = false, target = "com.snapchat.android", label = "Snapchat", mode = Mode.SCHEDULE),
                ),
                blockShorts = true, blockAdult = true,
            )
        }
        Store.addUsage(Store.state.rules[0].id, 12 * 60)
        shot("1-feed")
        compose.onNodeWithText("BLOCKING").performClick()
        shot("2-blocking-top")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Snapchat"))
        shot("3-blocking-rules")
    }
}
