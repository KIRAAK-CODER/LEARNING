package com.subtube.app.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.subtube.app.Store
import com.subtube.app.Video

@Composable
fun PlayerScreen(video: Video, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as Activity
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var fullscreenView by remember { mutableStateOf<View?>(null) }
    var exitFullscreen by remember { mutableStateOf<(() -> Unit)?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(video.id) { Store.update { it.copy(watched = it.watched + video.id) } }

    BackHandler { if (fullscreenView != null) exitFullscreen?.invoke() else onBack() }

    val playerView = remember {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            addFullscreenListener(object : FullscreenListener {
                override fun onEnterFullscreen(fullscreenView_: View, exitFullscreen_: () -> Unit) {
                    fullscreenView = fullscreenView_
                    exitFullscreen = exitFullscreen_
                }

                override fun onExitFullscreen() {
                    fullscreenView = null
                    exitFullscreen = null
                }
            })
            initialize(
                object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) = youTubePlayer.loadVideo(video.id, 0f)

                    override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                        // Re-cue at the end so YouTube's "more videos" wall never appears.
                        if (state == PlayerConstants.PlayerState.ENDED) youTubePlayer.cueVideo(video.id, 0f)
                    }

                    override fun onError(youTubePlayer: YouTubePlayer, e: PlayerConstants.PlayerError) {
                        error = when (e) {
                            PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ->
                                "The channel has switched off playback outside YouTube for this video."
                            PlayerConstants.PlayerError.VIDEO_NOT_FOUND -> "This video is no longer available."
                            else -> "The video could not be played. Check your internet and try again."
                        }
                    }
                },
                IFramePlayerOptions.Builder(context).controls(1).fullscreen(1).rel(0).build(),
            )
        }
    }

    DisposableEffect(Unit) {
        lifecycle.addObserver(playerView)
        onDispose {
            lifecycle.removeObserver(playerView)
            playerView.release()
        }
    }

    val isFullscreen = fullscreenView != null
    DisposableEffect(isFullscreen) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (isFullscreen) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = C.Text) }
            AndroidView(factory = { playerView }, modifier = Modifier.fillMaxWidth())
            Column(Modifier.padding(18.dp)) {
                Text(video.title, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    listOf(video.channelName, video.published).filter { it.isNotEmpty() }.joinToString("  ·  "),
                    color = C.Cyan, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
                )
                error?.let { Text(it, color = C.Danger, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp)) }
            }
        }
        fullscreenView?.let { view ->
            key(view) { AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().background(Color.Black)) }
        }
    }
}
