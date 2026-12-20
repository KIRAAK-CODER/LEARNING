package com.subtube.app.ui

import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import com.subtube.app.Store
import com.subtube.app.Video
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Shorts from the subscribed channels only, swiped up and down one at a time. The list ends where
 * the subscriptions end: there is nothing after the last one.
 *
 * One player sits behind the pager and is pointed at whichever Short has settled on screen, so
 * swiping never builds a new web player.
 */
@Composable
fun ShortsScreen(shorts: List<Video>, start: Video, onChannel: (Video) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pager = rememberPagerState(initialPage = shorts.indexOfFirst { it.id == start.id }.coerceAtLeast(0)) { shorts.size }
    var player by remember { mutableStateOf<YouTubePlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    val playerView = remember {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            keepScreenOn = true
            initialize(
                object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        // The first Short is loaded by the settled-page watcher below.
                        player = youTubePlayer
                    }

                    override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                        when (state) {
                            PlayerConstants.PlayerState.PLAYING -> { playing = true; paused = false }
                            PlayerConstants.PlayerState.PAUSED -> paused = true
                            // Shorts loop, like they do in YouTube.
                            PlayerConstants.PlayerState.ENDED -> { youTubePlayer.seekTo(0f); youTubePlayer.play() }
                            else -> {}
                        }
                    }
                },
                IFramePlayerOptions.Builder(context).controls(0).fullscreen(0).rel(0).ivLoadPolicy(3).build(),
            )
        }
    }
    remember(playerView) {
        playerView.findWebViewIn()?.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame || request.hasGesture()
        }
    }
    DisposableEffect(Unit) {
        lifecycle.addObserver(playerView)
        onDispose {
            lifecycle.removeObserver(playerView)
            playerView.release()
        }
    }

    // A new Short settled on screen: play it, and count it as watched.
    LaunchedEffect(pager, player) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { page ->
            val v = shorts[page]
            playing = false
            paused = false
            player?.loadVideo(v.id, 0f)
            Store.update { it.copy(watched = it.watched + v.id) }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { (playerView.parent as? ViewGroup)?.removeView(playerView); playerView }, modifier = Modifier.fillMaxSize().navigationBarsPadding())
        VerticalPager(pager, Modifier.fillMaxSize().testTag("shorts-pager"), beyondViewportPageCount = 1) { page ->
            val v = shorts[page]
            // The settled page is see-through so the player behind it shows; every other page, and
            // the current one while a swipe is under way, shows its thumbnail instead.
            val live = page == pager.settledPage && !pager.isScrollInProgress && playing
            Box(
                Modifier.fillMaxSize().clickable(onClickLabel = if (paused) "Play" else "Pause") {
                    if (paused) player?.play() else player?.pause()
                },
            ) {
                if (!live) {
                    AsyncImage(v.thumb, null, Modifier.fillMaxSize().background(Color.Black), contentScale = ContentScale.Crop)
                    if (page == pager.settledPage) CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White, strokeWidth = 3.dp)
                }
                if (live && paused) Box(Modifier.align(Alignment.Center).size(72.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(44.dp))
                }
                Column(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                        .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 20.dp),
                ) {
                    Row(Modifier.clip(CircleShape).clickable { onChannel(v) }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(Store.state.channels.firstOrNull { it.id == v.channelId }?.avatar.orEmpty(), v.channelName, 30)
                        Text(v.channelName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp, end = 8.dp))
                    }
                    Text(v.title, color = Color.White, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                    Text("${page + 1} of ${shorts.size}", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
        }
    }
}

private fun android.view.View.findWebViewIn(): WebView? = when (this) {
    is WebView -> this
    is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findWebViewIn() }
    else -> null
}
