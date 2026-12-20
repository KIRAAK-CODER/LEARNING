package com.subtube.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtube.app.ui.AppBackground
import com.subtube.app.ui.BlockingScreen
import com.subtube.app.ui.C
import com.subtube.app.ui.ChannelScreen
import com.subtube.app.ui.ChannelsScreen
import com.subtube.app.ui.PlaylistScreen
import com.subtube.app.ui.HabitsScreen
import com.subtube.app.ui.ImportScreen
import com.subtube.app.ui.ShortsScreen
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

    // Leaving the app while a video plays keeps it going in a small floating window.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (com.subtube.app.ui.PlayerBus.playing && android.os.Build.VERSION.SDK_INT >= 26) runCatching {
            enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build())
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.subtube.app.ui.PlayerBus.inPip = isInPictureInPictureMode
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
    // What is open on top of the tabs, from the outside in: a channel, one of its playlists, a video.
    var playing by remember { mutableStateOf<Video?>(null) }
    var playingShort by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf<List<Video>>(emptyList()) }
    var channel by remember { mutableStateOf<Channel?>(null) }
    var playlist by remember { mutableStateOf<Playlist?>(null) }
    var managing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    fun play(v: Video, short: Boolean, from: List<Video>) {
        playingShort = short
        queue = from
        playing = v
    }
    fun openChannel(id: String) {
        Store.state.channels.firstOrNull { it.id == id }?.let { playlist = null; channel = it }
    }

    AppBackground {
        val video = playing
        val ch = channel
        val pl = playlist
        when {
            video != null && playingShort -> Box(Modifier.fillMaxSize()) {
                // Swipe through the Shorts of the list it was opened from (home, or one channel).
                ShortsScreen(
                    queue.ifEmpty { Store.state.shorts }, video,
                    onChannel = { v -> playing = null; openChannel(v.channelId) },
                    onBack = { playing = null },
                )
            }
            video != null -> key(video.id) {
                PlayerScreen(
                    video, playingShort, queue,
                    onPlayOther = { play(it, false, queue) },
                    onChannel = { playing = null; openChannel(video.channelId) },
                    onBack = { playing = null },
                )
            }
            ch != null && pl != null -> Box(Modifier.statusBarsPadding().navigationBarsPadding()) {
                PlaylistScreen(ch, pl, onBack = { playlist = null }, onPlay = { v, all -> play(v, false, all) })
            }
            ch != null -> Box(Modifier.statusBarsPadding().navigationBarsPadding()) {
                ChannelScreen(ch, onBack = { channel = null }, onPlay = ::play, onPlaylist = { playlist = it })
            }
            importing -> Box(Modifier.statusBarsPadding().navigationBarsPadding()) { ImportScreen(onBack = { importing = false }) }
            managing -> Box(Modifier.statusBarsPadding().navigationBarsPadding()) {
                ChannelsScreen(onBack = { managing = false }, onChannel = { openChannel(it.id) }, onImport = { importing = true })
            }
            else -> Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> SubTubeScreen(
                            onPlay = { v, short -> play(v, short, emptyList()) }, onManage = { managing = true }, onChannel = ::openChannel,
                            onImport = { importing = true }, onFixBlocker = { setTab(1) },
                            onShorts = { v, list -> play(v, true, list) },
                        )
                        1 -> BlockingScreen()
                        else -> HabitsScreen()
                    }
                }
                HorizontalDivider(color = C.Outline)
                Row(Modifier.fillMaxWidth().height(60.dp)) {
                    NavItem("Home", if (tab == 0) Icons.Rounded.SmartDisplay else Icons.Outlined.SmartDisplay, tab == 0, Modifier.weight(1f)) { setTab(0) }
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
    Column(
        modifier.fillMaxHeight().selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        Text(label, color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(top = 3.dp), maxLines = 1)
    }
}
