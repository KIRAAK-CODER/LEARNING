package com.subtube.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text as ReadText
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.subtube.app.Channel
import com.subtube.app.Import
import com.subtube.app.Store
import com.subtube.app.YouTubeRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One line of an import while it is being looked up, and what YouTube said. */
private class Found(val entry: Import.Entry) {
    var channel by mutableStateOf<Channel?>(null)
    var done by mutableStateOf(false)
    var picked by mutableStateOf(false)
}

/**
 * Reads the text in a screenshot on the phone itself; nothing is uploaded. Small pictures (sent
 * through WhatsApp, say) are enlarged first, and long scrolling ones are read in pieces, because
 * the reader misses small text in both.
 */
private suspend fun readScreenshot(context: Context, uri: Uri): List<Import.Line> = withContext(Dispatchers.Default) {
    val full = context.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it) } ?: return@withContext emptyList()
    val w = full.width
    val tall = (w * 2.4f).toInt()
    val overlap = w / 6
    val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val hindi = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    try {
        val out = ArrayList<Import.Line>()
        var top = 0
        while (true) {
            val h = minOf(tall, full.height - top)
            val piece = android.graphics.Bitmap.createBitmap(full, 0, top, w, h)
            val scale = if (w < 1000) 1440f / w else 1f
            val sharp = if (scale > 1f) android.graphics.Bitmap.createScaledBitmap(piece, (w * scale).toInt(), (h * scale).toInt(), true) else piece
            val image = InputImage.fromBitmap(sharp, 0)
            fun lines(t: ReadText?) = t?.textBlocks.orEmpty().flatMap { it.lines }.mapNotNull { l ->
                l.boundingBox?.let { r ->
                    Import.Line(l.text, r.left / scale / w, (r.top / scale + top) / w, (r.bottom / scale + top) / w)
                }
            }
            val found = Import.mergeReadings(lines(latin.read(image)), lines(runCatching { hindi.read(image) }.getOrNull()))
            // Lines in the overlap of two pieces are read twice; keep the first reading.
            out += found.filter { f -> out.none { kotlin.math.abs(it.top - f.top) < f.height * 0.6f && kotlin.math.abs(it.left - f.left) < 0.03f } }
            if (top + h >= full.height) break
            top += tall - overlap
        }
        out
    } finally {
        latin.close()
        hindi.close()
    }
}

private suspend fun TextRecognizer.read(image: InputImage): ReadText = suspendCancellableCoroutine { cont ->
    process(image).addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resumeWithException(it) }
}

/**
 * Adds many channels at once: from screenshots of YouTube's subscriptions list, a pasted list of
 * names or links, or the subscriptions file from Google Takeout. Everything found is shown for a
 * check before it is added.
 */
@Composable
fun ImportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows = remember { mutableStateListOf<Found>() }
    var reading by remember { mutableStateOf<String?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    BackHandler { if (pasting) pasting = false else onBack() }

    fun lookUp(entries: List<Import.Entry>) {
        val known = Store.state.channels.map { it.id }.toSet()
        val fresh = entries.filter { e -> rows.none { it.entry.query.equals(e.query, true) } }.map(::Found)
        if (fresh.isEmpty()) {
            message = "Nothing new found there."
            return
        }
        message = null
        rows.addAll(fresh)
        scope.launch {
            val gate = Semaphore(4)
            fresh.map { f ->
                async {
                    gate.withPermit {
                        val c = YouTubeRepo.resolve(f.entry.query, f.entry.label)
                        f.channel = c
                        // A takeout id is exact; a name is a guess, so it starts ticked only if the names agree.
                        f.picked = c != null && c.id !in known && (f.entry.query.startsWith("UC") || Import.sameName(f.entry.label, c.name))
                        f.done = true
                    }
                }
            }.awaitAll()
            // The same channel read twice (overlapping screenshots, or a misread name) is listed once.
            val seen = HashSet<String>()
            rows.removeAll { f -> f.channel?.let { !seen.add(it.id) } == true }
        }
    }

    val screenshots = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val names = ArrayList<Import.Entry>()
            var unread = 0
            uris.forEachIndexed { i, uri ->
                reading = "Reading screenshot ${i + 1} of ${uris.size}…"
                val found = runCatching { Import.namesFromLayout(readScreenshot(context, uri)) }.getOrDefault(emptyList())
                if (found.isEmpty()) unread++
                names += found
            }
            reading = null
            if (names.isEmpty()) message = "No channel names could be read. Use a clear screenshot of Subscriptions → All."
            else {
                lookUp(names.distinctBy { it.label.lowercase() })
                if (unread > 0) message = "$unread of ${uris.size} screenshots had no readable channel names. Take those again."
            }
        }
    }

    val takeout = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            reading = "Reading the file…"
            val entries = withContext(Dispatchers.IO) {
                runCatching {
                    val name = uri.lastPathSegment.orEmpty().lowercase()
                    val type = context.contentResolver.getType(uri).orEmpty()
                    context.contentResolver.openInputStream(uri)!!.use { Import.fromTakeout(it, name.endsWith(".zip") || type.contains("zip")) }
                }.getOrDefault(emptyList())
            }
            reading = null
            if (entries.isEmpty()) message = "That file has no subscriptions in it. Pick subscriptions.csv from Google Takeout." else lookUp(entries)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar("Import subscriptions", onBack)
        val ready = rows.filter { it.picked && it.channel != null }
        val busy = rows.any { !it.done }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)) {
            item {
                Text(
                    "Bring all your YouTube subscriptions in one go. No Google sign-in.",
                    color = C.Muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp),
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Source(Icons.Rounded.Image, "From screenshots", "In YouTube open Subscriptions → All, take screenshots while scrolling, pick them all here") {
                        screenshots.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    Source(Icons.Rounded.ContentPaste, "Paste a list", "Channel names, @handles or links, one per line") { pasting = true }
                    Source(Icons.Rounded.Description, "Google Takeout file", "subscriptions.csv (or the whole Takeout .zip) from takeout.google.com → YouTube") {
                        takeout.launch(arrayOf("text/*", "application/zip", "application/octet-stream", "*/*"))
                    }
                }
            }
            reading?.let { r ->
                item {
                    Row(Modifier.padding(top = 18.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(r, color = C.Muted, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
            message?.let { m -> item { Text(m, color = C.Danger, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 16.dp, start = 4.dp)) } }
            if (rows.isNotEmpty()) {
                item {
                    Row(Modifier.padding(top = 24.dp, bottom = 4.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Found ${rows.count { it.channel != null }} of ${rows.size}", Modifier.weight(1f))
                        if (!busy) TextButton(onClick = {
                            val all = rows.filter { it.channel != null }.all { it.picked }
                            rows.forEach { if (it.channel != null) it.picked = !all }
                        }) { Text("Tick all", color = C.Accent) }
                    }
                    if (busy) LinearProgressIndicator(
                        progress = { rows.count { it.done } / rows.size.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), color = C.Accent, trackColor = C.SurfaceHigh, drawStopIndicator = {},
                    )
                }
                itemsIndexed(rows, key = { _, f -> f.entry.query }) { _, f -> FoundRow(f) }
            }
        }
        if (rows.isNotEmpty()) Box(Modifier.fillMaxWidth().background(C.Bg).padding(16.dp).navigationBarsPadding()) {
            PrimaryButton(
                if (ready.isEmpty()) "Tick the channels to add" else "Add ${ready.size} channel${if (ready.size == 1) "" else "s"}",
                Modifier.fillMaxWidth(), enabled = ready.isNotEmpty(),
            ) {
                val added = Store.addChannels(ready.mapNotNull { it.channel })
                if (added > 0) Feed.refresh()
                android.widget.Toast.makeText(
                    context,
                    if (Store.channelLockRemaining() > 0 && added == 0) "Your channel list is locked right now." else "Added $added channels",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
                onBack()
            }
        }
    }

    if (pasting) androidx.compose.material3.AlertDialog(
        onDismissRequest = { pasting = false },
        containerColor = C.Surface,
        title = { Text("Paste your channels") },
        text = {
            OutlinedTextField(
                value = pasted, onValueChange = { pasted = it }, placeholder = { Text("Venom Tech\n@mkbhd\nyoutube.com/@veritasium", color = C.Muted) },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
            )
        },
        confirmButton = {
            TextButton(onClick = { pasting = false; lookUp(Import.fromPaste(pasted)); pasted = "" }, enabled = pasted.isNotBlank()) { Text("Find them") }
        },
        dismissButton = { TextButton(onClick = { pasting = false }) { Text("Cancel", color = C.Muted) } },
    )
}

@Composable
private fun Source(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Glass).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Muted)
    }
}

@Composable
private fun FoundRow(f: Found) {
    val c = f.channel
    val already = c != null && Store.state.channels.any { it.id == c.id }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = c != null && !already) { f.picked = !f.picked }.padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (c != null) Avatar(c.avatar, c.name, 40) else Box(Modifier.size(40.dp).clip(RoundedCornerShape(50)).background(C.GlassStrong))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(c?.name ?: f.entry.label, color = if (c != null) C.Text else C.Muted, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    !f.done -> "Looking up…"
                    c == null -> "Not found"
                    already -> "Already in your channels"
                    !f.entry.query.startsWith("UC") && !Import.sameName(f.entry.label, c.name) -> "Read as \"${f.entry.label}\" — check it's right"
                    else -> c.handle.ifEmpty { "Found" }
                },
                color = C.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!f.done) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else if (c != null && !already) Checkbox(
            checked = f.picked, onCheckedChange = { f.picked = it },
            colors = CheckboxDefaults.colors(checkedColor = C.Accent, checkmarkColor = C.OnAccent, uncheckedColor = C.Muted),
        )
    }
}
