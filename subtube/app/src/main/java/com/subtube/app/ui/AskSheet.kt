@file:OptIn(ExperimentalMaterial3Api::class)

package com.subtube.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtube.app.Ai
import com.subtube.app.Video
import kotlinx.coroutines.launch

/** Conversations stay while the app is open, one per video, so closing the sheet loses nothing. */
private val chats = HashMap<String, MutableList<Ai.Message>>()

private val SUGGESTIONS = listOf(
    "Summarize this video",
    "Make short study notes",
    "Explain it simply in Hinglish",
    "What are the key points with timestamps?",
    "Quiz me with 5 questions",
)

/** Answer text with **bold** shown bold and every [m:ss] tappable to jump the video there. */
private fun styled(text: String, onSeek: (Int) -> Unit): AnnotatedString = buildAnnotatedString {
    val clean = text.replace(Regex("^#+\\s*", RegexOption.MULTILINE), "").replace(Regex("^\\s*[*-]\\s+", RegexOption.MULTILINE), "• ")
    val stamps = Ai.timestamps(clean)
    var i = 0
    var bold = false
    while (i < clean.length) {
        val stamp = stamps.firstOrNull { it.first.first == i }
        when {
            stamp != null -> {
                val secs = stamp.second
                withLink(LinkAnnotation.Clickable("t$i", TextLinkStyles(SpanStyle(color = C.Accent, fontWeight = FontWeight.SemiBold))) { onSeek(secs) }) {
                    append(clean.substring(stamp.first))
                }
                i = stamp.first.last + 1
            }
            clean.startsWith("**", i) -> { bold = !bold; i += 2 }
            else -> {
                if (bold) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = C.Text)) { append(clean[i]) } else append(clean[i])
                i++
            }
        }
    }
}

@Composable
fun AskSheet(video: Video, onSeek: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(Ai.key(context)) }
    var keyDraft by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<Ai.Message>().apply { addAll(chats[video.id].orEmpty()) } }
    var question by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()

    LaunchedEffect(messages.size, thinking) { if (messages.isNotEmpty()) list.animateScrollToItem(messages.size + (if (thinking) 1 else 0)) }

    fun send(q: String) {
        if (q.isBlank() || thinking) return
        error = null
        messages += Ai.Message(true, q.trim())
        question = ""
        thinking = true
        scope.launch {
            try {
                messages += Ai.Message(false, Ai.ask(key, video.id, messages.toList()))
            } catch (e: Ai.AiError) {
                error = e.message
                messages.removeAt(messages.lastIndex)
                question = q
            } finally {
                thinking = false
                chats[video.id] = messages.toMutableList()
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f).navigationBarsPadding().imePadding()) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = C.Accent)
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Ask about this video", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(video.title, color = C.Muted, fontSize = 13.sp, maxLines = 1)
                }
            }

            if (key.isBlank()) {
                // One-time setup: the user's own free key, so answers need no account with us.
                Column(Modifier.padding(20.dp)) {
                    Text("Uses Google Gemini, free", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "1.  Open Google AI Studio and sign in with any Google account\n2.  Tap \"Create API key\" and copy it\n3.  Paste it below. It stays on this phone.",
                        color = C.Muted, fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp),
                    )
                    TonalButton("Open Google AI Studio", Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    OutlinedTextField(
                        value = keyDraft, onValueChange = { keyDraft = it.trim() }, singleLine = true, label = { Text("API key") },
                        visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    )
                    PrimaryButton("Save key", Modifier.fillMaxWidth().padding(top = 14.dp), enabled = keyDraft.length > 20) {
                        Ai.saveKey(context, keyDraft)
                        key = keyDraft
                    }
                }
                return@Column
            }

            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (messages.isEmpty()) item {
                    Text("Ask anything about the video, or pick one:", color = C.Muted, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                }
                items(messages.size) { i ->
                    val m = messages[i]
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                        if (m.fromUser) Text(
                            m.text, color = C.OnAccent, fontSize = 15.sp, lineHeight = 21.sp,
                            modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(C.Text).padding(horizontal = 14.dp, vertical = 10.dp),
                        ) else Text(
                            styled(m.text, onSeek), color = C.Text.copy(alpha = 0.92f), fontSize = 15.sp, lineHeight = 23.sp,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.Glass).padding(14.dp),
                        )
                    }
                }
                if (thinking) item {
                    Row(Modifier.padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = C.Accent)
                        Text("Watching the video…", color = C.Muted, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                    }
                }
                error?.let { e -> item { Text(e, color = C.Danger, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 4.dp)) } }
            }

            if (!thinking) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SUGGESTIONS) { s ->
                    Text(
                        s, color = C.Text, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(C.GlassStrong).clickable { send(s) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = question, onValueChange = { question = it }, placeholder = { Text("Ask a question", color = C.Muted) },
                    shape = RoundedCornerShape(24.dp), maxLines = 4, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                )
                IconButton(onClick = { send(question) }, enabled = question.isNotBlank() && !thinking) {
                    Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = if (question.isNotBlank()) C.Accent else C.Muted)
                }
            }
            TextButton(onClick = { Ai.saveKey(context, ""); key = "" }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Change API key", color = C.Muted, fontSize = 12.sp)
            }
        }
    }
}
