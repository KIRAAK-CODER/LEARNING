package com.subtube.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtube.app.ui.BlockingScreen
import com.subtube.app.ui.C
import com.subtube.app.ui.ChannelsScreen
import com.subtube.app.ui.PlayerScreen
import com.subtube.app.ui.SubTubeScreen
import com.subtube.app.ui.SubTubeTheme
import com.subtube.app.ui.screenGlow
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

    Box(Modifier.fillMaxSize().background(screenGlow)) {
        val video = playing
        when {
            video != null -> PlayerScreen(video) { playing = null }
            managing -> Box(Modifier.statusBarsPadding().navigationBarsPadding()) { ChannelsScreen { managing = false } }
            else -> Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    if (tab == 0) SubTubeScreen(onPlay = { playing = it }, onManage = { managing = true })
                    else BlockingScreen()
                }
                Row(
                    Modifier.fillMaxWidth().background(C.Surface).padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NavItem("SUBTUBE", Icons.Rounded.PlayArrow, tab == 0, Modifier.weight(1f)) { setTab(0) }
                    NavItem("BLOCKING", Icons.Rounded.Shield, tab == 1, Modifier.weight(1f)) { setTab(1) }
                }
            }
        }
    }
}

@Composable
private fun NavItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) C.Cyan else C.Dim
    Row(
        modifier.height(48.dp).clip(RoundedCornerShape(14.dp))
            .background(if (selected) C.Cyan.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Box(Modifier.width(8.dp))
        Text(label, color = color, fontSize = 12.sp, letterSpacing = 2.sp, fontFamily = FontFamily.Monospace)
    }
}
