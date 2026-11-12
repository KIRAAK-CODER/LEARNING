package com.subtube.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.subtube.app.ui.BlockingScreen
import com.subtube.app.ui.C
import com.subtube.app.ui.ChannelsScreen
import com.subtube.app.ui.PlayerScreen
import com.subtube.app.ui.SubTubeScreen
import com.subtube.app.ui.SubTubeTheme
import com.subtube.app.ui.ticker

class MainActivity : ComponentActivity() {
    private val tab = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab.intValue = savedInstanceState?.getInt("tab") ?: 0
        setContent { SubTubeTheme { App(tab.intValue) { tab.intValue = it } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tab.intValue = 0
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab.intValue)
    }

    // Redraw countdowns and permission states every few seconds, only while the app is on screen.
    private val handler = Handler(Looper.getMainLooper())
    private val tickLoop = object : Runnable {
        override fun run() {
            ticker.longValue++
            handler.postDelayed(this, 5000)
        }
    }

    override fun onResume() {
        super.onResume()
        tickLoop.run()
    }

    override fun onPause() {
        handler.removeCallbacks(tickLoop)
        super.onPause()
    }
}

@Composable
private fun App(tab: Int, setTab: (Int) -> Unit) {
    var playing by remember { mutableStateOf<Video?>(null) }
    var managing by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        val video = playing
        when {
            video != null -> PlayerScreen(video) { playing = null }
            managing -> Box(Modifier.statusBarsPadding().navigationBarsPadding()) { ChannelsScreen { managing = false } }
            else -> Column(Modifier.fillMaxSize().statusBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    if (tab == 0) SubTubeScreen(onPlay = { playing = it }, onManage = { managing = true })
                    else BlockingScreen()
                }
                NavigationBar(containerColor = C.Surface) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = C.Accent, selectedTextColor = C.Text, indicatorColor = C.Accent.copy(alpha = 0.16f),
                        unselectedIconColor = C.Muted, unselectedTextColor = C.Muted,
                    )
                    NavigationBarItem(
                        selected = tab == 0, onClick = { setTab(0) }, colors = colors, label = { Text("Videos") },
                        icon = { Icon(if (tab == 0) Icons.Rounded.SmartDisplay else Icons.Outlined.SmartDisplay, null) },
                    )
                    NavigationBarItem(
                        selected = tab == 1, onClick = { setTab(1) }, colors = colors, label = { Text("Blocking") },
                        icon = { Icon(if (tab == 1) Icons.Rounded.Shield else Icons.Outlined.Shield, null) },
                    )
                }
            }
        }
    }
}
