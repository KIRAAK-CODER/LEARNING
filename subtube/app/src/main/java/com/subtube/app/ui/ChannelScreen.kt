package com.subtube.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.subtube.app.Channel
import com.subtube.app.Playlist
import com.subtube.app.Store
import com.subtube.app.Video
import com.subtube.app.YouTubeRepo

/** A compact video row: thumbnail on the left, title and details on the right. */
@Composable
fun VideoRow(v: Video, watched: Boolean, number: Int? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (number != null) Text(number.toString(), color = C.Muted, fontSize = 13.sp, modifier = Modifier.width(26.dp))
        Box(Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(C.Glass)) {
            AsyncImage(v.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (v.duration.isNotEmpty()) Text(
                v.duration, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(v.title, color = if (watched) C.Muted else C.Text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(v.published.ifEmpty { null }, if (watched) "Watched" else null).joinToString(" · ")
            if (meta.isNotEmpty()) Text(meta, color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
        }
    }
}

@Composable
fun ChannelScreen(channel: Channel, onBack: () -> Unit, onPlay: (Video, Boolean, List<Video>) -> Unit, onPlaylist: (Playlist) -> Unit) {
    BackHandler(onBack = onBack)
    val state = Store.state
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var playlists by remember { mutableStateOf<List<Playlist>?>(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(channel.id) {
        runCatching { YouTubeRepo.playlists(channel) }.onSuccess { playlists = it }.onFailure { failed = true }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("", onBack)
        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(channel.avatar, channel.name, 64)
            Column(Modifier.padding(start = 16.dp)) {
                Text(channel.name, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (channel.handle.isNotEmpty()) Text(channel.handle, color = C.Muted, fontSize = 13.sp)
            }
        }
        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((i, label) in listOf("Videos", "Shorts", "Courses", "Playlists").withIndex()) {
                Text(
                    label, color = if (tab == i) C.OnAccent else C.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (tab == i) C.Text else C.GlassStrong)
                        .selectable(selected = tab == i, role = Role.Tab) { tab = i }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        val videos = state.videos.filter { it.channelId == channel.id }
        val shorts = state.shorts.filter { it.channelId == channel.id }
        when (tab) {
            0 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (videos.isEmpty()) item { Note(if (Feed.refreshing) "Loading videos…" else "No videos loaded yet. Pull down on the home screen to refresh.") }
                items(videos, key = { it.id }) { v -> VideoRow(v, v.id in state.watched) { onPlay(v, false, emptyList()) } }
                if (videos.isNotEmpty()) item { Note("These are the channel's latest videos. Older ones are in its playlists.") }
            }
            1 -> if (shorts.isEmpty()) Note("This channel has no Shorts.") else LazyVerticalGrid(
                GridCells.Fixed(3), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(shorts, key = { it.id }) { v ->
                    Box(Modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(10.dp)).background(C.Glass).clickable { onPlay(v, true, shorts) }) {
                        AsyncImage(v.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                }
            }
            else -> {
                val wantCourses = tab == 2
                val list = playlists?.filter { it.course == wantCourses }
                when {
                    failed -> Note("Couldn't load the playlists. Check your connection and open the channel again.")
                    list == null -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
                    list.isEmpty() -> Note(if (wantCourses) "This channel has no courses." else "This channel has no playlists.")
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(list, key = { it.id }) { p ->
                            Row(Modifier.fillMaxWidth().clickable { onPlaylist(p) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(C.Glass)) {
                                    AsyncImage(p.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(p.title, color = C.Text, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    Text(p.count.ifEmpty { if (p.course) "Course" else "Playlist" }, color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = C.Muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
}

@Composable
fun PlaylistScreen(channel: Channel, playlist: Playlist, onBack: () -> Unit, onPlay: (Video, List<Video>) -> Unit) {
    BackHandler(onBack = onBack)
    val state = Store.state
    var videos by remember { mutableStateOf<List<Video>?>(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(playlist.id) {
        runCatching { YouTubeRepo.playlistVideos(playlist, channel) }.onSuccess { videos = it }.onFailure { failed = true }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("", onBack)
        Text(playlist.title, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
        val list = videos
        Text(
            listOfNotNull(channel.name, list?.let { if (it.size == 1) "1 video" else "${it.size} videos" }).joinToString(" · "),
            color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 12.dp),
        )
        when {
            failed -> Note("Couldn't load this playlist. Check your connection and open it again.")
            list == null -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
            list.isEmpty() -> Note("This playlist has no videos that can be played here.")
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(list, key = { _, v -> v.id }) { i, v -> VideoRow(v, v.id in state.watched, i + 1) { onPlay(v, list) } }
            }
        }
    }
}
