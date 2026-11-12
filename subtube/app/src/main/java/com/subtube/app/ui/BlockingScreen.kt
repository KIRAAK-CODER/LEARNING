package com.subtube.app.ui

import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.subtube.app.AdminReceiver
import com.subtube.app.AppState
import com.subtube.app.BlockerService
import com.subtube.app.MAX_STRICT_DAYS
import com.subtube.app.Mode
import com.subtube.app.Rule
import com.subtube.app.Store
import com.subtube.app.fmtClock
import com.subtube.app.fmtMinutes
import com.subtube.app.fmtRemaining
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val LOCKED_MSG = "Strict Lock is on. You can add blocks, but not loosen them."

private fun toast(c: Context, msg: String) = Toast.makeText(c, msg, Toast.LENGTH_SHORT).show()

@Composable
fun BlockingScreen() {
    ticker.longValue
    val context = LocalContext.current
    val state = Store.state
    val strict = Store.strictActive()
    val serviceOn = BlockerService.isEnabled(context)

    var editing by remember { mutableStateOf<Rule?>(null) }
    var pickingApp by remember { mutableStateOf(false) }
    var addingSite by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Header("BLOCKING", if (serviceOn) "shield online" else "shield offline") }

        if (!serviceOn) item {
            Panel(Modifier.padding(horizontal = 16.dp), glow = C.Danger) {
                Label("Blocker is off", C.Danger)
                Text("Nothing is being blocked yet", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                Text(
                    "Turn on SubTube under Accessibility → Installed apps. If Android says the setting is restricted, " +
                        "open App info first, tap ⋮ at the top right and choose \"Allow restricted settings\".",
                    color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
                )
                NeonButton("Open Accessibility settings", Modifier.fillMaxWidth(), danger = true) {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                GhostButton("App info", Modifier.fillMaxWidth().padding(top = 8.dp), C.Dim) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }

        item { StrictPanel(strict) }

        item {
            Panel(Modifier.padding(horizontal = 16.dp)) {
                Label("Quick blocks")
                ToggleRow("YouTube Shorts", "In the YouTube app and in browsers", state.blockShorts) { on ->
                    if (!Store.setToggle(on) { s, v -> s.copy(blockShorts = v) }) toast(context, LOCKED_MSG)
                }
                ToggleRow("Instagram Reels", "In the Instagram app and in browsers", state.blockReels) { on ->
                    if (!Store.setToggle(on) { s, v -> s.copy(blockReels = v) }) toast(context, LOCKED_MSG)
                }
                ToggleRow("Adult websites", "In all supported browsers", state.blockAdult) { on ->
                    if (!Store.setToggle(on) { s, v -> s.copy(blockAdult = v) }) toast(context, LOCKED_MSG)
                }
            }
        }

        item {
            Row(Modifier.padding(horizontal = 16.dp).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NeonButton("+ Block an app", Modifier.weight(1f)) { pickingApp = true }
                NeonButton("+ Block a website", Modifier.weight(1f)) { addingSite = true }
            }
        }

        item { Label("Your rules (${state.rules.size})", modifier = Modifier.padding(start = 20.dp, top = 8.dp)) }
        if (state.rules.isEmpty()) item {
            Text("No rules yet. Block an app or a website above.", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
        items(state.rules, key = { it.id }) { r ->
            RuleRow(r) { if (strict) toast(context, LOCKED_MSG) else editing = r }
        }
    }

    if (pickingApp) AppPicker(
        onDismiss = { pickingApp = false },
        onPick = { pkg, label -> pickingApp = false; editing = Rule(isSite = false, target = pkg, label = label) },
    )
    if (addingSite) SiteDialog(
        onDismiss = { addingSite = false },
        onDone = { domain -> addingSite = false; editing = Rule(isSite = true, target = domain, label = domain) },
    )
    editing?.let { r -> RuleEditor(r, isNew = state.rules.none { it.id == r.id }, onClose = { editing = null }) }
}

@Composable
private fun StrictPanel(strict: Boolean) {
    val context = LocalContext.current
    var days by remember { mutableFloatStateOf(7f) }
    var confirm by remember { mutableStateOf(false) }
    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val admin = ComponentName(context, AdminReceiver::class.java)
    val adminOn = dpm.isAdminActive(admin)

    Panel(Modifier.padding(horizontal = 16.dp), glow = if (strict) C.Danger else C.Violet) {
        if (strict) {
            Label("Strict lock active", C.Danger)
            Text(fmtRemaining(Store.strictRemaining()) + " left", color = C.Text, fontSize = 30.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 6.dp))
            Text(
                "Rules cannot be removed, changed or switched off until the timer ends. " +
                    "Uninstalling SubTube and changing the phone's clock are blocked too.",
                color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
            )
        } else {
            Label("Strict lock", C.Violet)
            Text("Lock everything for ${days.roundToInt()} ${if (days.roundToInt() == 1) "day" else "days"}", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text("While locked, no rule can be removed or loosened. Maximum $MAX_STRICT_DAYS days.", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Slider(
                value = days, onValueChange = { days = it }, valueRange = 1f..MAX_STRICT_DAYS.toFloat(), steps = MAX_STRICT_DAYS - 2,
                colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent, inactiveTrackColor = C.Border),
            )
            NeonButton("Activate Strict Lock", Modifier.fillMaxWidth(), danger = true) { confirm = true }
        }
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Uninstall protection", color = C.Text, fontSize = 14.sp)
                Text(if (adminOn) "On" else "Off — recommended before locking", color = if (adminOn) C.Ok else C.Dim, fontSize = 12.sp)
            }
            Switch(checked = adminOn, onCheckedChange = { on ->
                when {
                    on -> context.startActivity(
                        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Stops SubTube from being uninstalled during Strict Lock.")
                    )
                    strict -> toast(context, LOCKED_MSG)
                    else -> { dpm.removeActiveAdmin(admin); ticker.longValue++ }
                }
            })
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Lock for ${days.roundToInt()} days?") },
        text = {
            Text(
                "For ${days.roundToInt()} days you will not be able to remove or loosen any block, " +
                    "uninstall SubTube, or change the phone's clock. There is no way to cancel this." +
                    if (!BlockerService.isEnabled(context)) "\n\nThe blocker is still off — turn it on first or nothing will be enforced." else ""
            )
        },
        confirmButton = { TextButton(onClick = { Store.startStrict(days.roundToInt()); confirm = false }) { Text("Lock it", color = C.Danger) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = C.Dim) } },
    )
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = C.Dim, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TargetIcon(rule: Rule, size: Int = 40) {
    val context = LocalContext.current
    val icon = remember(rule.target) {
        if (rule.isSite) null else runCatching { context.packageManager.getApplicationIcon(rule.target) }.getOrNull()
    }
    if (icon != null) AsyncImage(icon, null, Modifier.size(size.dp))
    else Box(Modifier.size(size.dp).background(C.Raised, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Language, null, tint = C.Cyan)
    }
}

@Composable
private fun RuleRow(r: Rule, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val blockedNow = Store.blockReason(r) != null
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(shape).background(C.Surface)
            .border(1.dp, if (blockedNow) C.Danger.copy(alpha = 0.5f) else C.Border, shape).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TargetIcon(r)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(r.label, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = when (r.mode) {
                Mode.BLOCK -> "Always blocked"
                Mode.LIMIT -> "${fmtMinutes(Store.usedSeconds(r.id) / 60)} of ${fmtMinutes(r.limitMin)} used today"
                Mode.SCHEDULE -> "Blocked ${fmtClock(r.startMin)} – ${fmtClock(r.endMin)}"
            }
            Text(detail, color = C.Dim, fontSize = 12.sp)
            if (r.mode == Mode.LIMIT) LinearProgressIndicator(
                progress = { (Store.usedSeconds(r.id) / (r.limitMin * 60f)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp),
                color = if (blockedNow) C.Danger else C.Cyan, trackColor = C.Border,
            )
        }
        Label(if (blockedNow) "Blocked" else "Open", if (blockedNow) C.Danger else C.Ok)
    }
}

@Composable
private fun RuleEditor(initial: Rule, isNew: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var rule by remember { mutableStateOf(initial) }

    fun pickTime(current: Int, set: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, current / 60, current % 60, false).show()

    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TargetIcon(rule, 32)
                Text(rule.label, Modifier.padding(start = 10.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModeChip("Block", rule.mode == Mode.BLOCK, Modifier.weight(1f)) { rule = rule.copy(mode = Mode.BLOCK) }
                    ModeChip("Daily limit", rule.mode == Mode.LIMIT, Modifier.weight(1f)) { rule = rule.copy(mode = Mode.LIMIT) }
                    ModeChip("Schedule", rule.mode == Mode.SCHEDULE, Modifier.weight(1f)) { rule = rule.copy(mode = Mode.SCHEDULE) }
                }
                when (rule.mode) {
                    Mode.BLOCK -> Text("It will not open at all.", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp))
                    Mode.LIMIT -> {
                        Text("${fmtMinutes(rule.limitMin)} per day", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                        Slider(
                            value = rule.limitMin.toFloat(),
                            onValueChange = { rule = rule.copy(limitMin = (it / 5).roundToInt() * 5) },
                            valueRange = 5f..180f,
                        )
                        Text("Once the time is used up it stays blocked until midnight.", color = C.Dim, fontSize = 13.sp)
                    }
                    Mode.SCHEDULE -> {
                        Text("Blocked every day between", color = C.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            GhostButton(fmtClock(rule.startMin), Modifier.weight(1f)) { pickTime(rule.startMin) { rule = rule.copy(startMin = it) } }
                            Text("to", color = C.Dim)
                            GhostButton(fmtClock(rule.endMin), Modifier.weight(1f)) { pickTime(rule.endMin) { rule = rule.copy(endMin = it) } }
                        }
                        if (rule.startMin == rule.endMin) Text("Start and end are the same, so this never blocks.", color = C.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (!Store.saveRule(rule)) toast(context, LOCKED_MSG)
                onClose()
            }) { Text(if (isNew) "Add block" else "Save") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = {
                    if (!Store.deleteRule(rule.id)) toast(context, LOCKED_MSG)
                    onClose()
                }) { Text("Delete", color = C.Danger) }
                TextButton(onClick = onClose) { Text("Cancel", color = C.Dim) }
            }
        },
    )
}

@Composable
private fun ModeChip(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.heightIn(min = 44.dp).clip(shape).background(if (selected) C.Cyan.copy(alpha = 0.15f) else Color.Transparent)
            .border(1.dp, if (selected) C.Cyan else C.Border, shape).clickable(onClick = onClick).padding(6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (selected) C.Cyan else C.Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

@Composable
private fun SiteDialog(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val domain = BlockerService.cleanDomain(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Block a website") },
        text = {
            Column {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, label = { Text("e.g. reddit.com") })
                Text(
                    "Works in Chrome, Brave, Firefox, Edge, Samsung Internet, Opera and DuckDuckGo. All pages and subdomains of the site are covered.",
                    color = C.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(enabled = domain != null, onClick = { domain?.let(onDone) }) { Text("Next") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.Dim) } },
    )
}

private class InstalledApp(val pkg: String, val label: String, val icon: android.graphics.drawable.Drawable?)

@Composable
private fun AppPicker(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo }
                .filter { it.packageName != context.packageName }
                .distinctBy { it.packageName }
                .map { InstalledApp(it.packageName, it.loadLabel(pm).toString(), runCatching { it.loadIcon(pm) }.getOrNull()) }
                .sortedBy { it.label.lowercase() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Block an app") },
        text = {
            Column {
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, label = { Text("Search apps") }, modifier = Modifier.fillMaxWidth())
                val list = apps
                if (list == null) Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    items(list.filter { it.label.contains(query.trim(), ignoreCase = true) }, key = { it.pkg }) { app ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(app.pkg, app.label) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(app.icon, null, Modifier.size(36.dp))
                            Text(app.label, color = C.Text, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.Dim) } },
    )
}
