package com.subtube.app.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants.PlaybackRate
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.subtube.app.Store
import com.subtube.app.Video
import kotlinx.coroutines.delay

private val RATES = listOf(
    PlaybackRate.RATE_0_75 to "0.75x", PlaybackRate.RATE_1 to "1x", PlaybackRate.RATE_1_25 to "1.25x",
    PlaybackRate.RATE_1_5 to "1.5x", PlaybackRate.RATE_1_75 to "1.75x", PlaybackRate.RATE_2 to "2x",
)

private fun clock(sec: Float): String {
    val s = sec.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private enum class Phase { LOADING, PLAYING, PAUSED, ENDED }

/**
 * The video player. YouTube's own controls are switched off and replaced with ours, so nothing in
 * the player can lead back into YouTube: no "More videos" wall, no title link, no logo, no end screen.
 */
@Composable
fun PlayerScreen(video: Video, vertical: Boolean, queue: List<Video>, onPlayOther: (Video) -> Unit, onChannel: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context as Activity
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    var error by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<YouTubePlayer?>(null) }
    var phase by remember { mutableStateOf(Phase.LOADING) }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(0f) }
    var rate by remember { mutableIntStateOf(1) }
    var fullscreen by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val next = queue.getOrNull(queue.indexOfFirst { it.id == video.id } + 1)?.takeIf { queue.size > 1 }
    val resumeAt = remember { Resume.get(context, video.id) }
    var lastSaved by remember { mutableFloatStateOf(0f) }
    val orientation = androidx.compose.ui.platform.LocalConfiguration.current.orientation

    LaunchedEffect(video.id) { Store.update { it.copy(watched = it.watched + video.id) } }

    BackHandler { if (fullscreen) fullscreen = false else onBack() }

    val playerView = remember {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            keepScreenOn = true
            initialize(
                object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        player = youTubePlayer
                        youTubePlayer.loadVideo(video.id, resumeAt)
                    }

                    override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                        phase = when (state) {
                            PlayerConstants.PlayerState.PLAYING -> Phase.PLAYING
                            PlayerConstants.PlayerState.BUFFERING, PlayerConstants.PlayerState.UNSTARTED -> if (phase == Phase.PAUSED) Phase.PAUSED else Phase.LOADING
                            PlayerConstants.PlayerState.PAUSED, PlayerConstants.PlayerState.VIDEO_CUED -> Phase.PAUSED
                            PlayerConstants.PlayerState.ENDED -> Phase.ENDED
                            else -> phase
                        }
                    }

                    override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                        position = second
                        if (kotlin.math.abs(second - lastSaved) >= 5) {
                            lastSaved = second
                            Resume.set(context, video.id, second, duration)
                        }
                    }

                    override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration_: Float) {
                        duration = duration_
                    }

                    override fun onError(youTubePlayer: YouTubePlayer, e: PlayerConstants.PlayerError) {
                        error = when (e) {
                            PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ->
                                "This channel doesn't allow this video to play outside YouTube."
                            PlayerConstants.PlayerError.VIDEO_NOT_FOUND -> "This video is no longer available."
                            else -> "This video couldn't be played. Check your connection and try again."
                        }
                    }
                },
                // controls=0: YouTube draws nothing over the video; every control is ours.
                IFramePlayerOptions.Builder(context).controls(0).fullscreen(0).rel(0).ivLoadPolicy(3).build(),
            )
        }
    }

    // Belt and braces: even if something in the page is tapped, it can't navigate anywhere.
    remember(playerView) {
        playerView.findWebView()?.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame || request.hasGesture()
        }
    }

    DisposableEffect(Unit) {
        lifecycle.addObserver(playerView)
        onDispose {
            Resume.set(context, video.id, position, duration)
            PlayerBus.playing = false
            lifecycle.removeObserver(playerView)
            playerView.release()
        }
    }

    LaunchedEffect(phase) {
        PlayerBus.playing = phase == Phase.PLAYING
        if (phase == Phase.ENDED) Resume.set(context, video.id, 0f, duration)
    }

    // Turning the phone sideways goes full screen, like YouTube.
    LaunchedEffect(orientation) {
        if (orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && !vertical) fullscreen = true
    }

    // In a playlist, the next lesson starts by itself a few seconds after this one ends.
    var countdown by remember { mutableStateOf<Int?>(null) }
    var autoNextOff by remember { mutableStateOf(false) }
    LaunchedEffect(phase, next, autoNextOff) {
        countdown = null
        if (phase != Phase.ENDED || next == null || autoNextOff) return@LaunchedEffect
        for (s in 5 downTo 1) {
            countdown = s
            kotlinx.coroutines.delay(1000)
        }
        countdown = null
        onPlayOther(next)
    }

    // In picture-in-picture only the video is drawn, with no controls.
    if (PlayerBus.inPip) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { (playerView.parent as? ViewGroup)?.removeView(playerView); playerView }, modifier = Modifier.fillMaxSize())
        }
        return
    }

    DisposableEffect(fullscreen) {
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (fullscreen) {
            if (!vertical) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val avatar = Store.state.channels.firstOrNull { it.id == video.channelId }?.avatar.orEmpty()
    val watched = Store.state.watched

    fun seekBy(sec: Int) {
        val to = (position + sec).coerceIn(0f, if (duration > 0) duration - 1 else Float.MAX_VALUE)
        position = to
        player?.seekTo(to)
    }

    val controls: @Composable () -> Unit = {
        PlayerControls(
            video = video, vertical = vertical, phase = phase, position = position, duration = duration,
            rateLabel = RATES[rate].second, fullscreen = fullscreen, next = next,
            onPlayPause = { if (phase == Phase.PLAYING) player?.pause() else player?.play() },
            onReplay = { player?.seekTo(0f); player?.play() },
            onSeek = { position = it; player?.seekTo(it) },
            onSeekBy = ::seekBy,
            onRate = { rate = (rate + 1) % RATES.size; player?.setPlaybackRate(RATES[rate].first) },
            onFullscreen = { fullscreen = !fullscreen },
            onNext = { next?.let(onPlayOther) },
        )
    }

    Column(Modifier.fillMaxSize().then(if (fullscreen) Modifier.background(Color.Black) else Modifier.statusBarsPadding().navigationBarsPadding())) {
        if (!fullscreen) TopBar("", onBack)
        val box = when {
            fullscreen -> Modifier.fillMaxWidth().weight(1f)
            vertical -> Modifier.fillMaxWidth().weight(1f)
            else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        }
        Box(box.background(Color.Black), contentAlignment = Alignment.Center) {
            val frame = if (vertical) Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(if (fullscreen) 0.dp else 16.dp))
            else Modifier.fillMaxSize()
            Box(frame) {
                AndroidView(factory = { (playerView.parent as? ViewGroup)?.removeView(playerView); playerView }, modifier = Modifier.fillMaxSize())
                controls()
                countdown?.let { s ->
                    Text(
                        "Next in $s · tap to cancel", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.7f)).clickable { autoNextOff = true }.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
        if (!fullscreen) LazyColumn(if (vertical) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    Text(video.title, color = C.Text, fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, maxLines = if (vertical) 2 else 6, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.padding(top = 14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Open ${video.channelName}", onClick = onChannel), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(avatar, video.channelName, 36)
                            Column(Modifier.padding(start = 12.dp, end = 8.dp)) {
                                Text(video.channelName, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (video.published.isNotEmpty()) Text(video.published, color = C.Muted, fontSize = 13.sp)
                            }
                        }
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(C.GlassStrong).clickable { asking = true }.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = C.Accent, modifier = Modifier.size(18.dp))
                            Text("Ask", color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    error?.let { Card(Modifier.padding(top = 20.dp)) { Text(it, color = C.Danger, fontSize = 14.sp, lineHeight = 20.sp) } }
                }
            }
            // Opened from a playlist: the rest of that playlist, so a series can be followed in order.
            if (queue.size > 1) {
                item { SectionTitle("In this playlist", Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp)) }
                itemsIndexed(queue, key = { _, v -> v.id }) { i, v ->
                    Box(if (v.id == video.id) Modifier.background(C.Glass) else Modifier) {
                        VideoRow(v, v.id in watched && v.id != video.id, i + 1) { if (v.id != video.id) onPlayOther(v) }
                    }
                }
            }
        }
    }

    if (asking) AskSheet(video, onSeek = { s -> player?.seekTo(s.toFloat()); player?.play(); asking = false }, onDismiss = { asking = false })
}

@Composable
private fun PlayerControls(
    video: Video, vertical: Boolean, phase: Phase, position: Float, duration: Float, rateLabel: String, fullscreen: Boolean, next: Video?,
    onPlayPause: () -> Unit, onReplay: () -> Unit, onSeek: (Float) -> Unit, onSeekBy: (Int) -> Unit,
    onRate: () -> Unit, onFullscreen: () -> Unit, onNext: () -> Unit,
) {
    var shown by remember { mutableStateOf(true) }
    var poke by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    var flash by remember { mutableStateOf<String?>(null) }
    val paused = phase == Phase.PAUSED
    // While playing, the controls fade away after a few seconds; any touch brings them back.
    LaunchedEffect(shown, poke, phase, dragging) {
        if (shown && phase == Phase.PLAYING && dragging == null) {
            delay(3000)
            shown = false
        }
    }
    LaunchedEffect(flash) { if (flash != null) { delay(600); flash = null } }

    Box(
        Modifier.fillMaxSize().testTag("player-controls").pointerInput(Unit) {
            // Every touch on the video lands here, never on YouTube's page underneath.
            detectTapGestures(
                onTap = { shown = !shown; poke++ },
                onDoubleTap = { o ->
                    val forward = o.x > size.width / 2
                    onSeekBy(if (forward) 10 else -10)
                    flash = if (forward) "+10s" else "−10s"
                    poke++
                },
            )
        },
    ) {
        if (phase == Phase.ENDED) {
            // At the end YouTube would show its own suggestions; show the thumbnail and our own choices instead.
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                AsyncImage(video.thumb, null, Modifier.fillMaxSize(), contentScale = if (vertical) ContentScale.Crop else ContentScale.Fit)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.Rounded.Replay, "Watch again", 56, onReplay)
                    if (next != null) RoundButton(Icons.Rounded.SkipNext, "Next in playlist", 56, onNext)
                }
            }
            return@Box
        }
        // Paused: dim the picture so YouTube's paused overlay never reads, and keep our controls up.
        AnimatedVisibility(shown || paused || phase == Phase.LOADING, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (paused) 0.62f else 0.38f))) {
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.Rounded.Replay10, "Back 10 seconds", 44) { onSeekBy(-10); poke++ }
                    if (phase == Phase.LOADING) Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp) }
                    else RoundButton(if (phase == Phase.PLAYING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (phase == Phase.PLAYING) "Pause" else "Play", 64) { onPlayPause(); poke++ }
                    RoundButton(Icons.Rounded.Forward10, "Forward 10 seconds", 44) { onSeekBy(10); poke++ }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = if (fullscreen) 16.dp else 2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${clock(dragging ?: position)} / ${clock(duration)}", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(
                            rateLabel, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClickLabel = "Playback speed") { onRate(); poke++ }.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                        Icon(
                            if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fullscreen) "Exit full screen" else "Full screen", tint = Color.White,
                            modifier = Modifier.clip(CircleShape).clickable { onFullscreen(); poke++ }.padding(6.dp).size(24.dp),
                        )
                    }
                    Slider(
                        value = (dragging ?: position).coerceIn(0f, duration.coerceAtLeast(1f)),
                        valueRange = 0f..duration.coerceAtLeast(1f),
                        onValueChange = { dragging = it },
                        onValueChangeFinished = { dragging?.let(onSeek); dragging = null; poke++ },
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = C.Accent, inactiveTrackColor = Color.White.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth().height(28.dp),
                    )
                }
            }
        }
        flash?.let {
            Text(it, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, size: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size((size * 0.6f).dp)) }
}

private fun View.findWebView(): WebView? = when (this) {
    is WebView -> this
    is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findWebView() }
    else -> null
}

/** What the activity needs to know about the player: whether a video is playing (for picture-in-picture) and whether it is in PiP now. */
object PlayerBus {
    var playing by mutableStateOf(false)
    var inPip by mutableStateOf(false)
}

/** Where each video was left, so it carries on from there next time. Kept apart from the main state so saving it is cheap. */
object Resume {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("resume", android.content.Context.MODE_PRIVATE)

    fun get(c: android.content.Context, id: String): Float = prefs(c).getFloat(id, 0f)

    fun set(c: android.content.Context, id: String, sec: Float, duration: Float) {
        val p = prefs(c)
        // Near the start or the end there is nothing worth resuming.
        if (sec < 15 || (duration > 0 && sec > duration - 20)) p.edit().remove(id).apply()
        else p.edit().putFloat(id, sec).apply()
        // Keep only a few hundred videos' worth.
        if (p.all.size > 300) p.edit().clear().putFloat(id, sec).apply()
    }
}
