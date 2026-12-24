@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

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
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.subtube.app.PlayerBridge
import com.subtube.app.PlayerInfo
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
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
    PlaybackRate.RATE_0_5 to "0.5x", PlaybackRate.RATE_0_75 to "0.75x", PlaybackRate.RATE_1 to "Normal", PlaybackRate.RATE_1_25 to "1.25x",
    PlaybackRate.RATE_1_5 to "1.5x", PlaybackRate.RATE_1_75 to "1.75x", PlaybackRate.RATE_2 to "2x",
)
private const val NORMAL = 2

private fun clock(sec: Float): String {
    val s = sec.toInt().coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

internal enum class Phase { LOADING, PLAYING, PAUSED, ENDED }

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
    // Changes ten times a second, so it is only ever read inside the seek bar; reading it here would
    // redraw the whole screen each time.
    val position = remember { mutableFloatStateOf(0f) }
    val loaded = remember { mutableFloatStateOf(0f) }
    var started by remember { mutableStateOf(false) }
    val bridge = remember { PlayerBridge(context) }
    var settings by remember { mutableStateOf<Page?>(null) }
    var duration by remember { mutableFloatStateOf(0f) }
    var rate by remember { mutableIntStateOf(NORMAL) }
    var fullscreen by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val next = queue.getOrNull(queue.indexOfFirst { it.id == video.id } + 1)?.takeIf { queue.size > 1 }
    val previous = queue.getOrNull(queue.indexOfFirst { it.id == video.id } - 1)
    val resumeAt = remember { Resume.get(context, video.id) }
    var lastSaved by remember { mutableFloatStateOf(0f) }
    val orientation = androidx.compose.ui.platform.LocalConfiguration.current.orientation

    LaunchedEffect(video.id) { Store.update { it.copy(watched = it.watched + video.id) } }

    BackHandler { if (fullscreen) fullscreen = false else onBack() }

    val playerView = remember {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            keepScreenOn = true
            findWebView()?.let(bridge::attach)
            initialize(
                object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        player = youTubePlayer
                        youTubePlayer.loadVideo(video.id, resumeAt)
                    }

                    override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                        phase = when (state) {
                            PlayerConstants.PlayerState.PLAYING -> { started = true; Phase.PLAYING }
                            PlayerConstants.PlayerState.BUFFERING, PlayerConstants.PlayerState.UNSTARTED -> if (phase == Phase.PAUSED) Phase.PAUSED else Phase.LOADING
                            PlayerConstants.PlayerState.PAUSED, PlayerConstants.PlayerState.VIDEO_CUED -> Phase.PAUSED
                            PlayerConstants.PlayerState.ENDED -> Phase.ENDED
                            else -> phase
                        }
                    }

                    override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) {
                        position.floatValue = second
                        if (kotlin.math.abs(second - lastSaved) >= 5) {
                            lastSaved = second
                            Resume.set(context, video.id, second, duration)
                        }
                    }

                    override fun onVideoLoadedFraction(youTubePlayer: YouTubePlayer, loadedFraction: Float) {
                        loaded.floatValue = loadedFraction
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
            Resume.set(context, video.id, position.floatValue, duration)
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

    fun seekTo(sec: Float) {
        position.floatValue = sec
        player?.seekTo(sec)
    }

    val controls: @Composable () -> Unit = {
        PlayerControls(
            video = video, phase = phase, started = started, position = { position.floatValue }, loaded = { loaded.floatValue }, duration = duration,
            fullscreen = fullscreen, next = next, previous = previous,
            hasCaptions = bridge.info.captions.isNotEmpty(), captionsOn = bridge.info.captionNow.isNotEmpty(),
            onPlayPause = { if (phase == Phase.PLAYING) player?.pause() else player?.play() },
            onReplay = { seekTo(0f); player?.play() },
            onSeek = ::seekTo,
            onSeekBy = { seekTo((position.floatValue + it).coerceIn(0f, if (duration > 0) duration - 1 else Float.MAX_VALUE)) },
            onBoost = { player?.setPlaybackRate(if (it) PlaybackRate.RATE_2 else RATES[rate].first) },
            onCaptions = bridge::toggleCaptions,
            onSettings = { settings = Page.MAIN },
            onFullscreen = { fullscreen = it },
            onNext = { next?.let(onPlayOther) },
            onPrevious = { previous?.let(onPlayOther) },
            onBack = { if (fullscreen) fullscreen = false else onBack() },
        )
    }

    Column(Modifier.fillMaxSize().then(if (fullscreen) Modifier.background(Color.Black) else Modifier.statusBarsPadding().navigationBarsPadding())) {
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
                // During an ad every touch must reach YouTube, so its Skip button works.
                if (bridge.info.ad) IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = Color.White)
                } else controls()
                countdown?.let { s ->
                    Text(
                        "Next in $s · tap to cancel", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).clip(RoundedCornerShape(50))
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
                    }
                    Row(Modifier.padding(top = 14.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionChip(Icons.Rounded.AutoAwesome, "Ask", C.Accent) { asking = true }
                        val track = bridge.info.audioTrack
                        if (bridge.info.audio.size > 1 && track != null) ActionChip(Icons.Rounded.Language, "Audio: ${track.name}") { settings = Page.AUDIO }
                        ActionChip(Icons.Rounded.Speed, if (rate == NORMAL) "Speed" else RATES[rate].second) { settings = Page.SPEED }
                        if (bridge.info.quality.isNotEmpty()) ActionChip(Icons.Rounded.Tune, "Quality") { settings = Page.QUALITY }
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

    settings?.let { page ->
        PlayerSettings(
            page, bridge.info, bridge.quality, rate, onPage = { settings = it },
            onAudio = { bridge.chooseAudio(it) }, onCaptions = { bridge.chooseCaptions(it) }, onQuality = { bridge.chooseQuality(it) },
            onRate = { rate = it; player?.setPlaybackRate(RATES[it].first) }, onDismiss = { settings = null },
        )
    }
}

@Composable
private fun ActionChip(icon: ImageVector, label: String, tint: Color = C.Text, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(C.GlassStrong).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Text(label, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
    }
}

/** YouTube's red, used only for the progress line. */
private val Played = Color(0xFFFF0033)

/**
 * The controls over the picture, laid out and behaving like YouTube's: tap to show, double-tap a
 * side to skip, hold for 2x, swipe up for full screen and down to leave it.
 */
@Composable
internal fun PlayerControls(
    video: Video, phase: Phase, started: Boolean, position: () -> Float, loaded: () -> Float, duration: Float, fullscreen: Boolean,
    next: Video?, previous: Video?, hasCaptions: Boolean, captionsOn: Boolean,
    onPlayPause: () -> Unit, onReplay: () -> Unit, onSeek: (Float) -> Unit, onSeekBy: (Int) -> Unit, onBoost: (Boolean) -> Unit,
    onCaptions: () -> Unit, onSettings: () -> Unit, onFullscreen: (Boolean) -> Unit, onNext: () -> Unit, onPrevious: () -> Unit, onBack: () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    var poke by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    /** Seconds skipped by the double-taps still being counted; the sign is the side. */
    var skipped by remember { mutableIntStateOf(0) }
    var skipTaps by remember { mutableIntStateOf(0) }
    var boosting by remember { mutableStateOf(false) }
    val nowPlaying by rememberUpdatedState(phase == Phase.PLAYING)
    val isFull by rememberUpdatedState(fullscreen)
    LaunchedEffect(shown, poke, phase, dragging) {
        if (shown && phase == Phase.PLAYING && dragging == null) {
            delay(3000)
            shown = false
        }
    }
    LaunchedEffect(skipTaps) { if (skipped != 0) { delay(800); skipped = 0 } }

    fun skip(forward: Boolean) {
        val by = if (forward) 10 else -10
        onSeekBy(by)
        skipped = if ((skipped > 0) == forward) skipped + by else by
        skipTaps++
        shown = false
    }

    Box(
        Modifier.fillMaxSize().testTag("player-controls")
            .pointerInput(Unit) {
                // Every touch on the video lands here, never on YouTube's page underneath.
                detectTapGestures(
                    onPress = {
                        tryAwaitRelease()
                        if (boosting) { boosting = false; onBoost(false) }
                    },
                    onLongPress = { if (nowPlaying) { boosting = true; shown = false; onBoost(true) } },
                    onTap = { o ->
                        // While a skip is still on screen, one more tap on that side skips again.
                        val forward = o.x > size.width / 2
                        if (skipped != 0 && (skipped > 0) == forward) skip(forward) else { shown = !shown; poke++ }
                    },
                    onDoubleTap = { o -> skip(o.x > size.width / 2) },
                )
            }
            .pointerInput(Unit) {
                var moved = 0f
                detectVerticalDragGestures(onDragStart = { moved = 0f }, onDragEnd = {
                    if (moved < -60.dp.toPx() && !isFull) onFullscreen(true)
                    if (moved > 60.dp.toPx() && isFull) onFullscreen(false)
                }) { _, dy -> moved += dy }
            },
    ) {
        if (phase == Phase.ENDED) {
            // At the end YouTube would show its own suggestions; show the thumbnail and our own choices instead.
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                AsyncImage(video.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.Rounded.Replay, "Watch again", 56, onClick = onReplay)
                    if (next != null) RoundButton(Icons.Rounded.SkipNext, "Next in playlist", 56, onClick = onNext)
                }
                ControlIcon(Icons.Rounded.KeyboardArrowDown, "Close", Modifier.align(Alignment.TopStart).padding(4.dp), onBack)
            }
            return@Box
        }
        // Until the first frame, the thumbnail stands in, so opening a video never shows a black box.
        if (!started) AsyncImage(video.thumb, null, Modifier.fillMaxSize().background(Color.Black), contentScale = ContentScale.Fit)

        val visible = shown || phase == Phase.PAUSED || !started
        AnimatedVisibility(visible, enter = fadeIn(tween(150)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                val edge = if (fullscreen) 20.dp else 4.dp
                Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = edge, vertical = if (fullscreen) 10.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    ControlIcon(Icons.Rounded.KeyboardArrowDown, if (fullscreen) "Exit full screen" else "Close", onClick = onBack)
                    Text(if (fullscreen) video.title else "", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 6.dp))
                    if (hasCaptions) ControlIcon(if (captionsOn) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff, if (captionsOn) "Turn captions off" else "Turn captions on") { onCaptions(); poke++ }
                    ControlIcon(Icons.Rounded.Settings, "Video settings") { onSettings(); poke++ }
                }
                if (skipped == 0) Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(if (fullscreen) 56.dp else 36.dp), verticalAlignment = Alignment.CenterVertically) {
                    val list = next != null || previous != null
                    if (list) RoundButton(Icons.Rounded.SkipPrevious, "Previous video", 46, previous != null, onPrevious)
                    if (phase == Phase.LOADING) Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp) }
                    else RoundButton(if (phase == Phase.PLAYING) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (phase == Phase.PLAYING) "Pause" else "Play", 62) { onPlayPause(); poke++ }
                    if (list) RoundButton(Icons.Rounded.SkipNext, "Next video", 46, next != null, onNext)
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = edge + 8.dp, end = edge, bottom = if (fullscreen) 34.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TimeText(dragging, position, duration, Modifier.weight(1f))
                    ControlIcon(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fullscreen) "Leave full screen" else "Full screen") { onFullscreen(!fullscreen); poke++ }
                }
            }
        }
        if (phase == Phase.LOADING && started && !visible) CircularProgressIndicator(Modifier.align(Alignment.Center).size(44.dp), color = Color.White, strokeWidth = 3.dp)
        // The progress line stays on the video's bottom edge, as in YouTube; in full screen it goes with the controls.
        if (visible || !fullscreen) SeekBar(
            position, loaded, duration, active = visible, dragging = dragging,
            onDrag = { dragging = it }, onDone = { onSeek(it); dragging = null; poke++ },
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = if (fullscreen) 28.dp else 0.dp).padding(bottom = if (fullscreen) 14.dp else 0.dp),
        )
        if (skipped != 0) Column(
            Modifier.align(if (skipped > 0) Alignment.CenterEnd else Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.36f)
                .clip(if (skipped > 0) RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50) else RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50))
                .background(Color.White.copy(alpha = 0.18f)),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(if (skipped > 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind, null, tint = Color.White, modifier = Modifier.size(28.dp))
            Text("${kotlin.math.abs(skipped)} seconds", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        }
        if (boosting) Row(
            Modifier.align(Alignment.TopCenter).padding(top = 12.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("2x", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.padding(start = 4.dp).size(18.dp))
        }
    }
}

@Composable
private fun TimeText(dragging: Float?, position: () -> Float, duration: Float, modifier: Modifier) {
    Text("${clock(dragging ?: position())} / ${clock(duration)}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = modifier)
}

/** A thin red line that grows a handle when touched. Position is read while drawing, so playing costs no recomposition. */
@Composable
private fun SeekBar(
    position: () -> Float, loaded: () -> Float, duration: Float, active: Boolean, dragging: Float?,
    onDrag: (Float) -> Unit, onDone: (Float) -> Unit, modifier: Modifier,
) {
    val total = duration.coerceAtLeast(1f)
    val latest by rememberUpdatedState(dragging)
    val touch = if (!active || duration <= 0) Modifier else Modifier
        .pointerInput(total) { detectTapGestures { onDone((it.x / size.width).coerceIn(0f, 1f) * total) } }
        .pointerInput(total) {
            detectHorizontalDragGestures(
                onDragStart = { onDrag((it.x / size.width).coerceIn(0f, 1f) * total) },
                onDragEnd = { latest?.let(onDone) },
                onDragCancel = { latest?.let(onDone) },
            ) { change, _ -> change.consume(); onDrag((change.position.x / size.width).coerceIn(0f, 1f) * total) }
        }
    Canvas(modifier.fillMaxWidth().height(if (active) 22.dp else 3.dp).testTag("seek-bar").then(touch)) {
        val h = (if (dragging != null) 5.dp else 3.dp).toPx()
        val y = size.height - h - (if (active) 4.dp.toPx() else 0f)
        val at = ((dragging ?: position()) / total).coerceIn(0f, 1f) * size.width
        drawRect(Color.White.copy(alpha = 0.28f), Offset(0f, y), Size(size.width, h))
        drawRect(Color.White.copy(alpha = 0.35f), Offset(0f, y), Size(size.width * loaded().coerceIn(0f, 1f), h))
        drawRect(Played, Offset(0f, y), Size(at, h))
        val r = (if (dragging != null) 9.dp else 6.dp).toPx()
        if (active) drawCircle(Played, r, Offset(at.coerceIn(r, size.width - r), (y + h / 2).coerceAtMost(size.height - r)))
    }
}

@Composable
private fun ControlIcon(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.size(44.dp)) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(25.dp)) }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, size: Int, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(enabled = enabled, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size((size * 0.62f).dp)) }
}

internal enum class Page { MAIN, QUALITY, AUDIO, CAPTIONS, SPEED }

/** The gear menu, as in YouTube: quality, audio track, captions, speed. */
@Composable
internal fun PlayerSettings(
    page: Page, info: PlayerInfo, quality: String, rate: Int, onPage: (Page) -> Unit,
    onAudio: (PlayerInfo.Option) -> Unit, onCaptions: (PlayerInfo.Option?) -> Unit, onQuality: (String) -> Unit, onRate: (Int) -> Unit, onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
        PlayerSettingsList(page, info, quality, rate, onPage, onAudio, onCaptions, onQuality, onRate, onDismiss)
    }
}

@Composable
internal fun PlayerSettingsList(
    page: Page, info: PlayerInfo, quality: String, rate: Int, onPage: (Page) -> Unit,
    onAudio: (PlayerInfo.Option) -> Unit, onCaptions: (PlayerInfo.Option?) -> Unit, onQuality: (String) -> Unit, onRate: (Int) -> Unit, onDismiss: () -> Unit,
) {
    val now = info.quality.firstOrNull { it.id == info.qualityNow }?.name
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 28.dp)) {
        when (page) {
            Page.MAIN -> {
                if (info.quality.isNotEmpty()) item {
                    val q = if (quality == "auto") "Auto" + (now?.let { " ($it)" } ?: "") else PlayerInfo.qualityFor(info.quality, quality)?.name ?: "Auto"
                    SettingRow(Icons.Rounded.Tune, "Quality", q) { onPage(Page.QUALITY) }
                }
                if (info.audio.size > 1) item { SettingRow(Icons.Rounded.Language, "Audio track", info.audioTrack?.name.orEmpty()) { onPage(Page.AUDIO) } }
                if (info.captions.isNotEmpty()) item {
                    SettingRow(Icons.Rounded.ClosedCaption, "Captions", info.captions.firstOrNull { it.id == info.captionNow }?.name ?: "Off") { onPage(Page.CAPTIONS) }
                }
                item { SettingRow(Icons.Rounded.Speed, "Playback speed", RATES[rate].second) { onPage(Page.SPEED) } }
            }
            Page.QUALITY -> {
                item { SheetTitle("Quality") }
                item { ChoiceRow("Auto", quality == "auto") { onQuality("auto"); onDismiss() } }
                val picked = PlayerInfo.qualityFor(info.quality, quality)?.id
                items(info.quality.size) { i -> info.quality[i].let { q -> ChoiceRow(q.name, picked == q.id) { onQuality(q.id); onDismiss() } } }
            }
            Page.AUDIO -> {
                item { SheetTitle("Audio track") }
                // The original first, then the rest as YouTube orders them.
                val tracks = info.audio.sortedByDescending { it.original }
                items(tracks.size) { i -> tracks[i].let { t -> ChoiceRow(t.name, info.audioTrack?.id == t.id) { onAudio(t); onDismiss() } } }
            }
            Page.CAPTIONS -> {
                item { SheetTitle("Captions") }
                item { ChoiceRow("Off", info.captionNow.isEmpty()) { onCaptions(null); onDismiss() } }
                items(info.captions.size) { i -> info.captions[i].let { t -> ChoiceRow(t.name, info.captionNow == t.id) { onCaptions(t); onDismiss() } } }
            }
            Page.SPEED -> {
                item { SheetTitle("Playback speed") }
                items(RATES.size) { i -> ChoiceRow(RATES[i].second, rate == i) { onRate(i); onDismiss() } }
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) = Text(text, color = C.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp))

@Composable
private fun SettingRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = C.Text, modifier = Modifier.size(23.dp))
        Text(title, color = C.Text, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(horizontal = 18.dp))
        Text(value, color = C.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Muted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun ChoiceRow(label: String, picked: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(23.dp)) { if (picked) Icon(Icons.Rounded.Check, "Selected", tint = C.Text) }
        Text(label, color = C.Text, fontSize = 15.sp, fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.padding(start = 18.dp))
    }
}

internal fun View.findWebView(): WebView? = when (this) {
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
