@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.subtube.app.Channel
import com.subtube.app.CHANNEL_LOCK_DAYS
import com.subtube.app.Store
import com.subtube.app.TrustedClock
import com.subtube.app.Video
import com.subtube.app.YouTubeRepo
import com.subtube.app.fmtRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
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
            val failed = runCatching { YouTubeRepo.refreshAll() }.getOrElse { listOf("your channels") }
            error = if (failed.isEmpty()) null else "Couldn't load ${failed.joinToString()}. Check your connection and pull down to retry."
            refreshing = false
        }
    }
}

@Composable
fun Avatar(url: String, name: String, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(C.GlassStrong), contentAlignment = Alignment.Center) {
        // The initial shows through until (or unless) the picture loads.
        Text(name.take(1).uppercase(), color = C.Muted, fontSize = (size * 0.42f).sp, fontWeight = FontWeight.Medium)
        if (url.isNotEmpty()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun SubTubeScreen(onPlay: (Video, Boolean) -> Unit, onManage: () -> Unit, onChannel: (String) -> Unit, onImport: () -> Unit = {}, onFixBlocker: () -> Unit = {}, onShorts: (Video, List<Video>) -> Unit = { v, _ -> onPlay(v, true) }) {
    ticker.longValue
    val state = Store.state
    val context = androidx.compose.ui.platform.LocalContext.current
    var filter by remember { mutableStateOf<String?>(null) }
    var showShorts by rememberSaveable { mutableStateOf(false) }
    if (filter != null && state.channels.none { it.id == filter }) filter = null

    LaunchedEffect(state.channels.map { it.id }) {
        val stale = System.currentTimeMillis() - state.lastRefresh > 20 * 60_000
        val missing = state.channels.any { c -> state.videos.none { it.channelId == c.id } }
        if (stale || missing) Feed.refresh()
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("My Tube") {
            if (state.channels.isNotEmpty()) TextButton(onClick = onManage, modifier = Modifier.padding(end = 8.dp)) {
                Icon(Icons.Rounded.Subscriptions, null, Modifier.padding(end = 8.dp).size(18.dp), tint = C.Accent)
                Text("Channels", color = C.Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Blocks are set up but nothing enforces them: say so where it's seen every day.
        val blocks = state.rules.isNotEmpty() || state.blockShorts || state.blockReels || state.blockAdult || state.safeSearch
        if (blocks && !(com.subtube.app.BlockerService.isEnabled(context) && com.subtube.app.BlockerService.running)) Row(
            Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(C.Danger.copy(alpha = 0.14f)).clickable(onClick = onFixBlocker).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Lock, null, tint = C.Danger, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Blocking is off", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Android switched the blocker off. Tap to turn it back on.", color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Text("Fix", color = C.Danger, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }

        if (state.channels.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    Icons.Rounded.SmartDisplay, "Choose your channels",
                    "My Tube shows videos from the channels you pick and nothing else. No recommendations, no endless feed.",
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PrimaryButton("Import my subscriptions", onClick = onImport)
                        TextButton(onClick = onManage, modifier = Modifier.padding(top = 6.dp)) { Text("Add one by one", color = C.Muted) }
                    }
                }
            }
            return@Column
        }

        Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Glass).padding(4.dp)) {
            Segment("Videos", !showShorts, Modifier.weight(1f)) { showShorts = false }
            Segment("Shorts", showShorts, Modifier.weight(1f)) { showShorts = true }
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { ChannelChip("All", null, filter == null) { filter = null } }
            items(state.channels, key = { it.id }) { c -> ChannelChip(c.name, c, filter == c.id) { filter = c.id } }
        }

        val source = if (showShorts) state.shorts else state.videos
        val list = if (filter == null) source else source.filter { it.channelId == filter }
        val avatars = remember(state.channels) { state.channels.associate { it.id to it.avatar } }
        PullToRefreshBox(isRefreshing = Feed.refreshing, onRefresh = { Feed.refresh() }, modifier = Modifier.fillMaxSize()) {
            val empty = list.isEmpty() && !Feed.refreshing && Feed.error == null
            if (showShorts) LazyVerticalGrid(
                GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Feed.error?.let { msg -> item(span = { GridItemSpan(2) }) { ErrorCard(msg) } }
                if (empty) item(span = { GridItemSpan(2) }) {
                    Text("Your channels haven't posted any Shorts. Pull down to check again.", color = C.Muted, fontSize = 15.sp, lineHeight = 22.sp)
                }
                items(list, key = { it.id }) { v -> ShortItem(v, v.id in state.watched) { onShorts(v, list) } }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Feed.error?.let { msg -> item { ErrorCard(msg, Modifier.padding(horizontal = 16.dp)) } }
                if (empty) item { Text("No videos yet. Pull down to refresh.", color = C.Muted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 20.dp)) }
                items(list, key = { it.id }) { v -> VideoItem(v, avatars[v.channelId].orEmpty(), v.id in state.watched, onChannel = { onChannel(v.channelId) }) { onPlay(v, false) } }
            }
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) C.GlassStrong else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (selected) C.Text else C.Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

@Composable
private fun ErrorCard(msg: String, modifier: Modifier = Modifier) {
    Card(modifier) { Text(msg, color = C.Danger, fontSize = 14.sp, lineHeight = 20.sp) }
}

@Composable
private fun ShortItem(v: Video, watched: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(9f / 16f).clip(RoundedCornerShape(16.dp)).background(C.Glass).clickable(onClick = onClick).alpha(if (watched) 0.55f else 1f)) {
        AsyncImage(v.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)))).padding(start = 10.dp, end = 10.dp, top = 28.dp, bottom = 10.dp),
        ) {
            Text(v.title, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(v.channelName, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        if (watched) Badge("Watched", Modifier.align(Alignment.TopStart))
    }
}

@Composable
private fun ChannelChip(name: String, channel: Channel?, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, shape = CircleShape,
        label = { Text(name, maxLines = 1, fontSize = 14.sp) },
        leadingIcon = channel?.let { { Avatar(it.avatar, it.name, 22) } },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = C.Glass, labelColor = C.Text,
            selectedContainerColor = C.Text, selectedLabelColor = C.OnAccent,
        ),
        border = null,
    )
}

@Composable
private fun VideoItem(v: Video, avatar: String, watched: Boolean, onChannel: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp).alpha(if (watched) 0.55f else 1f)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(C.Glass)) {
            AsyncImage(v.thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (v.duration.isNotEmpty()) Badge(v.duration, Modifier.align(Alignment.BottomEnd))
            if (watched) Badge("Watched", Modifier.align(Alignment.TopStart))
        }
        Row(Modifier.padding(top = 12.dp)) {
            // The channel picture opens the channel's own page, as it does on YouTube.
            Box(Modifier.clip(CircleShape).clickable(onClickLabel = "Open ${v.channelName}", onClick = onChannel)) { Avatar(avatar, v.channelName, 36) }
            Column(Modifier.padding(start = 12.dp)) {
                Text(v.title, color = C.Text, fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(v.channelName, v.published).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier) {
    Text(
        text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = C.Text) }
        Text(title, color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, busy: Boolean = false, onSearch: (() -> Unit)? = null) {
    TextField(
        value = value, onValueChange = onChange, modifier = modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(placeholder, color = C.Muted) }, shape = RoundedCornerShape(14.dp),
        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = C.Muted) },
        trailingIcon = if (busy) ({ CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }) else null,
        keyboardOptions = KeyboardOptions(imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Done),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = C.GlassStrong, unfocusedContainerColor = C.Glass,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
fun ChannelsScreen(onBack: () -> Unit, onChannel: (Channel) -> Unit, onImport: () -> Unit = {}) {
    BackHandler(onBack = onBack)
    ticker.longValue
    val state = Store.state
    val lockLeft = Store.channelLockRemaining()
    val locked = lockLeft > 0
    val windowLeft = Store.editWindowRemaining()
    val keyboard = LocalSoftwareKeyboardController.current

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmLock by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf<Channel?>(null) }

    // Search as you type: wait for a short pause, and drop the answer if the text has moved on.
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            results = emptyList()
            message = null
            searching = false
            return@LaunchedEffect
        }
        delay(450)
        searching = true
        message = null
        try {
            val found = YouTubeRepo.searchChannels(q)
            results = found
            if (found.isEmpty()) message = "No channel found. Try the @handle or paste the channel link."
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Search failed. Check your connection and try again."
        }
        searching = false
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Channels", onBack)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
            item {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, if (locked) C.Accent else C.Ok)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(
                                if (locked) "Locked for ${fmtRemaining(lockLeft)}" else "Open for changes",
                                color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                when {
                                    locked -> "You can change your channels again after that."
                                    windowLeft > 0 -> "Locks itself in ${fmtRemaining(windowLeft)}, then stays fixed for $CHANNEL_LOCK_DAYS days."
                                    else -> "Once locked, the list stays fixed for $CHANNEL_LOCK_DAYS days."
                                },
                                color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    if (!locked && state.channels.isNotEmpty()) PrimaryButton("Lock for $CHANNEL_LOCK_DAYS days", Modifier.fillMaxWidth().padding(top = 16.dp)) { confirmLock = true }
                }
            }
            if (!locked) {
                item {
                    Row(
                        Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Glass)
                            .clickable(onClick = onImport).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconTile(Icons.Rounded.Subscriptions, C.Accent)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text("Import all at once", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("From screenshots, a pasted list or Google Takeout", color = C.Muted, fontSize = 13.sp)
                        }
                        Text("Import", color = C.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                item { SearchField(query, { query = it }, "Search by name, @handle or link", Modifier.padding(top = 16.dp), searching) { keyboard?.hide() } }
                message?.let { m -> item { Text(m, color = C.Muted, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, start = 4.dp)) } }
                items(results, key = { "r" + it.id }) { c ->
                    val added = state.channels.any { it.id == c.id }
                    ChannelRow(c) {
                        if (added) Icon(Icons.Rounded.Check, "Added", tint = C.Ok, modifier = Modifier.padding(end = 12.dp))
                        else FilledTonalButton(
                            onClick = { keyboard?.hide(); adding = c }, shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = C.Text, contentColor = C.OnAccent),
                        ) { Text("Add", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            item { SectionTitle("Your channels · ${state.channels.size}", Modifier.padding(top = 24.dp, bottom = 4.dp, start = 4.dp)) }
            if (state.channels.isEmpty()) item { Text("You haven't added any channels yet.", color = C.Muted, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp)) }
            items(state.channels, key = { it.id }) { c ->
                ChannelRow(c, onClick = { onChannel(c) }) {
                    if (!locked) IconButton(onClick = { Store.removeChannel(c.id) }) { Icon(Icons.Rounded.Close, "Remove ${c.name}", tint = C.Muted) }
                }
            }
        }
    }

    adding?.let { c ->
        ModalBottomSheet(onDismissRequest = { adding = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.avatar, c.name, 44)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(c.name, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("How long do you want this channel?", color = C.Muted, fontSize = 13.sp)
                    }
                }
                fun add(days: Int?) {
                    Store.addChannel(c, days)
                    Feed.refresh()
                    adding = null
                }
                Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DurationOption("Keep it", "Stays until you remove it") { add(null) }
                    for (d in listOf(3, 7, 14)) DurationOption("For $d days", "Removes itself after $d days") { add(d) }
                }
            }
        }
    }

    if (confirmLock) AlertDialog(
        onDismissRequest = { confirmLock = false },
        containerColor = C.Surface,
        title = { Text("Lock your channels?") },
        text = { Text("You won't be able to add or remove channels for $CHANNEL_LOCK_DAYS days. This can't be undone.") },
        confirmButton = { TextButton(onClick = { Store.lockChannels(); confirmLock = false }) { Text("Lock") } },
        dismissButton = { TextButton(onClick = { confirmLock = false }) { Text("Not now", color = C.Muted) } },
    )
}

@Composable
private fun DurationOption(title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Glass).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(subtitle, color = C.Muted, fontSize = 13.sp)
    }
}

@Composable
internal fun ChannelRow(c: Channel, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.avatar, c.name, 44)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(c.name, color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val leaves = if (c.expiresAt != 0L) "Leaves in ${fmtRemaining((c.expiresAt - TrustedClock.now()).coerceAtLeast(0))}" else null
                val sub = listOfNotNull(c.handle.ifEmpty { null }, leaves).joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, color = if (leaves != null) C.Accent else C.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            trailing()
        }
        HorizontalDivider(color = C.Outline, modifier = Modifier.padding(start = 58.dp))
    }
}
