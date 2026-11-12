package com.subtube.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.subtube.app.Channel
import com.subtube.app.CHANNEL_LOCK_DAYS
import com.subtube.app.Store
import com.subtube.app.Video
import com.subtube.app.YouTubeRepo
import com.subtube.app.fmtRemaining
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** Feed loading state, kept outside the screen so it survives tab switches. */
object Feed {
    var refreshing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private val scope = MainScope()

    fun refresh() {
        if (refreshing || Store.state.channels.isEmpty()) return
        refreshing = true
        error = null
        scope.launch {
            val failed = runCatching { YouTubeRepo.refreshAll() }.getOrElse { listOf("everything") }
            error = if (failed.isEmpty()) null else "Could not load: ${failed.joinToString()}. Check your internet and try again."
            refreshing = false
        }
    }
}

@Composable
fun Header(title: String, subtitle: String, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp, fontFamily = FontFamily.Monospace)
            Label(subtitle, C.Cyan)
        }
        actions()
    }
}

@Composable
fun SubTubeScreen(onPlay: (Video) -> Unit, onManage: () -> Unit) {
    val state = Store.state
    var filter by remember { mutableStateOf<String?>(null) }
    if (filter != null && state.channels.none { it.id == filter }) filter = null

    LaunchedEffect(state.channels.map { it.id }) {
        val stale = System.currentTimeMillis() - state.lastRefresh > 20 * 60_000
        val missing = state.channels.any { c -> state.videos.none { it.channelId == c.id } }
        if (stale || missing) Feed.refresh()
    }

    Column(Modifier.fillMaxSize()) {
        Header("SUBTUBE", "${state.channels.size} channels · no shorts · no feed") {
            IconButton(onClick = { Feed.refresh() }) { Icon(Icons.Rounded.Refresh, "Refresh", tint = C.Cyan) }
            IconButton(onClick = onManage) { Icon(Icons.Rounded.Tune, "Channels", tint = C.Cyan) }
        }
        if (Feed.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = C.Cyan, trackColor = C.Border)

        if (state.channels.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Panel {
                    Label("Step 1", C.Cyan)
                    Text("Pick your channels", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                    Text(
                        "Add only the channels that are worth your time. SubTube shows their videos and nothing else. " +
                            "Once you lock the list it stays fixed for $CHANNEL_LOCK_DAYS days.",
                        color = C.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
                    )
                    NeonButton("Add channels", Modifier.fillMaxWidth(), onClick = onManage)
                }
            }
            return@Column
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip("All", null, filter == null) { filter = null } }
            items(state.channels, key = { it.id }) { c -> FilterChip(c.name, c.avatar, filter == c.id) { filter = c.id } }
        }

        val videos = if (filter == null) state.videos else state.videos.filter { it.channelId == filter }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxSize()) {
            Feed.error?.let { msg -> item { Text(msg, color = C.Danger, fontSize = 13.sp) } }
            if (videos.isEmpty() && !Feed.refreshing) item { Text("No videos yet. Tap refresh.", color = C.Dim) }
            items(videos, key = { it.id }) { v -> VideoCard(v, v.id in state.watched) { onPlay(v) } }
        }
    }
}

@Composable
private fun FilterChip(name: String, avatar: String?, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.clip(shape).background(if (selected) C.Cyan.copy(alpha = 0.15f) else C.Surface)
            .border(1.dp, if (selected) C.Cyan else C.Border, shape).clickable(onClick = onClick)
            .padding(start = if (avatar != null) 4.dp else 14.dp, end = 14.dp, top = 4.dp, bottom = 4.dp).height(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (avatar != null) {
            AsyncImage(avatar, null, Modifier.size(28.dp).clip(CircleShape).background(C.Raised), contentScale = ContentScale.Crop)
            Spacer(Modifier.width(8.dp))
        }
        Text(name, color = if (selected) C.Cyan else C.Text, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun VideoCard(v: Video, watched: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().alpha(if (watched) 0.5f else 1f).clip(shape).background(C.Surface).border(1.dp, C.Border, shape).clickable(onClick = onClick)) {
        Box {
            AsyncImage(v.thumb, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(C.Raised), contentScale = ContentScale.Crop)
            if (v.duration.isNotEmpty()) Text(
                v.duration, color = C.Text, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (watched) Label("Watched", C.Text, Modifier.align(Alignment.TopStart).padding(8.dp).background(Color.Black.copy(alpha = 0.8f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp))
        }
        Column(Modifier.padding(14.dp)) {
            Text(v.title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(v.channelName, v.published).filter { it.isNotEmpty() }.joinToString("  ·  "), color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ChannelsScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    ticker.longValue
    val state = Store.state
    val lockLeft = Store.channelLockRemaining()
    val locked = lockLeft > 0
    val windowLeft = Store.editWindowRemaining()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmLock by remember { mutableStateOf(false) }

    fun search() {
        if (query.isBlank() || searching) return
        keyboard?.hide()
        searching = true
        message = null
        scope.launch {
            runCatching { YouTubeRepo.searchChannels(query) }
                .onSuccess { results = it; if (it.isEmpty()) message = "No channel found. Try the @handle or paste the channel link." }
                .onFailure { message = "Search failed. Check your internet and try again." }
            searching = false
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = C.Text) }
                Text("CHANNELS", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp, fontFamily = FontFamily.Monospace)
            }
        }
        item {
            if (locked) Panel(glow = C.Violet) {
                Label("List locked", C.Violet)
                Text("Opens for changes in ${fmtRemaining(lockLeft)}", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                Text("Until then you cannot add or remove channels.", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            } else Panel {
                Label("Edit window open", C.Ok)
                Text(
                    if (windowLeft > 0) "Locks by itself in ${fmtRemaining(windowLeft)}, then stays fixed for $CHANNEL_LOCK_DAYS days."
                    else "Add or remove channels, then lock the list for $CHANNEL_LOCK_DAYS days.",
                    color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                )
                NeonButton("Lock list for $CHANNEL_LOCK_DAYS days", Modifier.fillMaxWidth(), enabled = state.channels.isNotEmpty()) { confirmLock = true }
            }
        }
        if (!locked) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Channel name, @handle or link") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    trailingIcon = {
                        if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else TextButton(onClick = { search() }) { Text("Search") }
                    },
                )
            }
            message?.let { m -> item { Text(m, color = C.Dim, fontSize = 13.sp) } }
            items(results, key = { "r" + it.id }) { c ->
                val added = state.channels.any { it.id == c.id }
                ChannelRow(c) {
                    if (added) Label("Added", C.Ok, Modifier.padding(end = 8.dp))
                    else TextButton(onClick = { Store.addChannel(c); Feed.refresh() }) { Text("Add") }
                }
            }
        }
        item { Label("Your channels (${state.channels.size})", modifier = Modifier.padding(top = 8.dp)) }
        if (state.channels.isEmpty()) item { Text("None yet.", color = C.Dim, fontSize = 13.sp) }
        items(state.channels, key = { it.id }) { c ->
            ChannelRow(c) {
                if (!locked) IconButton(onClick = { Store.removeChannel(c.id) }) { Icon(Icons.Rounded.Close, "Remove", tint = C.Danger) }
            }
        }
    }

    if (confirmLock) AlertDialog(
        onDismissRequest = { confirmLock = false },
        title = { Text("Lock for $CHANNEL_LOCK_DAYS days?") },
        text = { Text("You will not be able to add or remove channels for $CHANNEL_LOCK_DAYS days. There is no undo.") },
        confirmButton = { TextButton(onClick = { Store.lockChannels(); confirmLock = false }) { Text("Lock") } },
        dismissButton = { TextButton(onClick = { confirmLock = false }) { Text("Not yet", color = C.Dim) } },
    )
}

@Composable
private fun ChannelRow(c: Channel, trailing: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(C.Surface).border(1.dp, C.Border, shape).padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(c.avatar, null, Modifier.size(44.dp).clip(CircleShape).background(C.Raised), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(c.name, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (c.handle.isNotEmpty()) Text(c.handle, color = C.Dim, fontSize = 12.sp, maxLines = 1)
        }
        trailing()
    }
}
