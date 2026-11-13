package com.subtube.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SmartDisplay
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtube.app.ui.AppBackground
import com.subtube.app.ui.glassBorder
import com.subtube.app.ui.BlockingScreen
import com.subtube.app.ui.C
import com.subtube.app.ui.ChannelsScreen
import com.subtube.app.ui.HabitsScreen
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
            Store.purgeExpiredChannels()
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
    var playingShort by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }

    AppBackground {
        val video = playing
        when {
            video != null -> PlayerScreen(video, playingShort) { playing = null }
            managing -> Box(Modifier.statusBarsPadding().navigationBarsPadding()) { ChannelsScreen { managing = false } }
            else -> Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> SubTubeScreen(onPlay = { v, short -> playingShort = short; playing = v }, onManage = { managing = true })
                        1 -> BlockingScreen()
                        else -> HabitsScreen()
                    }
                }
                val shape = RoundedCornerShape(30.dp)
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp).fillMaxWidth().height(60.dp)
                        .clip(shape).background(Color(0xF20F0E0C)).border(1.dp, glassBorder, shape).padding(6.dp),
                ) {
                    NavItem("Videos", if (tab == 0) Icons.Rounded.SmartDisplay else Icons.Outlined.SmartDisplay, tab == 0, Modifier.weight(1f)) { setTab(0) }
                    NavItem("Blocking", if (tab == 1) Icons.Rounded.Shield else Icons.Outlined.Shield, tab == 1, Modifier.weight(1f)) { setTab(1) }
                    NavItem("Habits", if (tab == 2) Icons.Rounded.TaskAlt else Icons.Outlined.TaskAlt, tab == 2, Modifier.weight(1f)) { setTab(2) }
                }
            }
        }
    }
}

@Composable
private fun NavItem(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) C.Text else C.Muted
    Row(
        modifier.fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(if (selected) C.Accent.copy(alpha = 0.14f) else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) C.Accent else C.Muted, modifier = Modifier.size(20.dp))
        Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp), maxLines = 1)
    }
}
