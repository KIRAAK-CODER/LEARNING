@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.subtube.app.ui

import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoAdultContent
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.subtube.app.AdminReceiver
import com.subtube.app.Blocker
import com.subtube.app.BlockerService
import com.subtube.app.DAY_MS
import com.subtube.app.MAX_STRICT_DAYS
import com.subtube.app.Mode
import com.subtube.app.PRESET_SITES
import com.subtube.app.Rule
import com.subtube.app.Store
import com.subtube.app.fmtClock
import com.subtube.app.fmtMinutes
import com.subtube.app.fmtRemaining
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val LOCKED_MSG = "Strict Lock is on. You can add blocks, but not remove or loosen them."

private fun toast(c: Context, msg: String) = Toast.makeText(c, msg, Toast.LENGTH_LONG).show()

private fun days(n: Int) = when {
    n == 1 -> "1 day"
    n == 365 -> "1 year"
    n >= 60 && n % 30 == 0 -> "${n / 30} months"
    else -> "$n days"
}

/** Lock lengths offered for Strict Lock and for each block: up to a year, never forever. */
private val LOCK_DAYS = (1..30).toList() + listOf(45, 60, 90, 120, 180, 270, 365)

/** Quick lock choices in the block editor; -1 = type your own number of days. */
private val LOCK_CHOICES = listOf(0 to "No lock", 1 to "1 day", 7 to "1 week", 30 to "1 month", 90 to "3 months", 180 to "6 months", 365 to "1 year", -1 to "Custom")

@Composable
fun BlockingScreen() {
    ticker.longValue
    val context = LocalContext.current
    val state = Store.state
    val strict = Store.strictActive()
    val enabled = BlockerService.isEnabled(context)
    // Switched on in settings is not enough: some phones quietly stop the service afterwards.
    val serviceOn = enabled && BlockerService.running

    var editing by remember { mutableStateOf<Rule?>(null) }
    var pickingApp by remember { mutableStateOf(false) }
    var addingSite by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().testTag("blocking-list"), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            ScreenTitle("Blocking") {
                Box(Modifier.padding(end = 12.dp)) {
                    when {
                        serviceOn -> Pill("Active", C.Ok)
                        enabled -> Pill("Stopped", C.Danger)
                        else -> Pill("Off", C.Danger)
                    }
                }
            }
        }

        item {
            when {
                serviceOn -> ActiveCard(state.rules.size + listOf(state.blockShorts, state.blockReels, state.blockAdult, state.safeSearch).count { it })
                enabled -> StoppedCard()
                else -> SetupCard()
            }
        }

        if (enabled) item { KeepAliveCard() }

        item { StrictCard(strict) }

        item { SectionTitle("Quick blocks", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp)) }
        item {
            Card(Modifier.padding(horizontal = 16.dp), PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                ToggleRow(Icons.Rounded.SearchOff, "Safe Search", "Adult searches, on any site or app", state.safeSearch) { on ->
                    if (!Store.setToggle(on) { s, v -> s.copy(safeSearch = v) }) toast(context, LOCKED_MSG)
                }
                HorizontalDivider(color = C.Outline)
                ToggleRow(Icons.Rounded.SlowMotionVideo, "YouTube Shorts", "App and browser", state.blockShorts) { on ->
                    if (!Store.setToggle(on) { s, v -> s.copy(blockShorts = v) }) toast(context, LOCKED_MSG)
                }
                HorizontalDivider(color = C.Outline)
                ToggleRow(Icons.Rounded.VideoLibrary, "Instagram Reels", "App and browser", state.blockReels) { on ->
                    if (!Store.setToggle(on) { s, v -> s.copy(blockReels = v) }) toast(context, LOCKED_MSG)
                }
            }
        }

        val sites = state.rules.filter { it.isSite }
        val apps = state.rules.filter { !it.isSite }
        fun open(r: Rule) { editing = r }

        item { SectionTitle("Websites", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp)) }
        if (sites.isNotEmpty()) item {
            Card(Modifier.padding(horizontal = 16.dp), PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                sites.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = C.Outline)
                    RuleRow(r) { open(r) }
                }
            }
        }
        item {
            TonalButton("Add website", Modifier.padding(horizontal = 16.dp).padding(top = if (sites.isNotEmpty()) 12.dp else 0.dp).fillMaxWidth(), Icons.Rounded.Add) { addingSite = true }
        }

        item { SectionTitle("Apps", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp)) }
        if (apps.isNotEmpty()) item {
            Card(Modifier.padding(horizontal = 16.dp), PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                apps.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = C.Outline)
                    RuleRow(r) { open(r) }
                }
            }
        }
        item { TonalButton("Add app", Modifier.padding(horizontal = 16.dp).padding(top = if (apps.isEmpty()) 0.dp else 12.dp).fillMaxWidth(), Icons.Rounded.Add) { pickingApp = true } }

        if (serviceOn) item { TroubleshootCard() }
    }

    if (pickingApp) AppPicker(
        onDismiss = { pickingApp = false },
        onPick = { pkg, label -> pickingApp = false; editing = Rule(isSite = false, target = pkg, label = label) },
    )
    if (addingSite) SiteSheet(
        onDismiss = { addingSite = false },
        onDone = { domain -> addingSite = false; editing = Rule(isSite = true, target = domain, label = domain) },
    )
    editing?.let { r -> RuleEditor(r, isNew = state.rules.none { it.id == r.id }, onClose = { editing = null }) }
}

private fun openAccessibility(context: Context) =
    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

private fun openAppInfo(context: Context) = context.startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
)

@Composable
private fun ActiveCard(count: Int) {
    val context = LocalContext.current
    Card(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Shield, C.Ok)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Protection is on", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(if (count == 0) "No blocks set up yet" else if (count == 1) "1 block active" else "$count blocks active", color = C.Muted, fontSize = 13.sp)
            }
        }
        TonalButton("Test the blocker", Modifier.fillMaxWidth().padding(top = 14.dp)) {
            BlockerService.instance?.showTest() ?: toast(context, "The blocker isn't running. Switch it off and on again in Accessibility settings.")
        }
    }
}

/** What the blocker last saw. When something is not blocked, this shows which half is failing. */
@Composable
private fun TroubleshootCard() {
    val context = LocalContext.current
    val pkg = BlockerService.lastApp
    val appName = remember(pkg) {
        runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
    }
    SectionTitle("Troubleshooting", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp))
    Card(Modifier.padding(horizontal = 16.dp)) {
        Text("If a website isn't blocked, open it, come straight back here and check these two lines.", color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        Text("Last app checked", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
        Text(if (pkg.isEmpty()) "None yet" else listOfNotNull(appName, pkg).joinToString(" · "), color = C.Text, fontSize = 14.sp)
        Text("Address read from it", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        Text(BlockerService.lastAddress?.take(80) ?: "None — no address bar was found", color = C.Text, fontSize = 14.sp)
    }
}

/** Known screens where phone makers hide "let this app run in the background". Tried in order. */
private val AUTOSTART = listOf(
    "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
    "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
    "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity",
    "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
    "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
    "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
    "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
    "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
    "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
    "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
)

private fun openAutostart(context: Context) {
    for ((pkg, cls) in AUTOSTART) {
        val i = Intent().setComponent(ComponentName(pkg, cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(i) }.isSuccess) return
    }
    openAppInfo(context)
}

/**
 * Phones close apps in the background to save battery, and when they close My Tube, Android
 * switches the blocker off. These are the switches that stop that.
 */
@Composable
private fun KeepAliveCard() {
    val context = LocalContext.current
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val battery = power.isIgnoringBatteryOptimizations(context.packageName)
    val notifyOk = android.os.Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
    val askNotify = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ticker.longValue++ }
    var expanded by remember { mutableStateOf(!battery || !notifyOk) }

    Card(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Stop it turning off", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (battery && notifyOk) "Do steps 3 and 4 once, then it stays on" else "Your phone may switch the blocker off. Fix it here.",
                    color = if (battery && notifyOk) C.Muted else C.Danger, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Muted)
        }
        if (expanded) {
            KeepStep(1, "Allow the notification", "Keeps the blocker in the foreground", notifyOk) {
                if (android.os.Build.VERSION.SDK_INT >= 33) askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            KeepStep(2, "Battery: Unrestricted", "Android won't close it to save battery", battery) {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { openAppInfo(context) }
            }
            KeepStep(3, "Allow Auto-start / background activity", "Realme, Oppo, Vivo, Xiaomi: switch My Tube on in the list that opens", null) { openAutostart(context) }
            KeepStep(4, "Lock it in Recents", "Open Recents, hold (or swipe down on) My Tube and tap the lock", null, null)
        }
    }
}

@Composable
private fun KeepStep(n: Int, title: String, subtitle: String, done: Boolean?, onClick: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$n", color = C.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 15.sp)
            Text(subtitle, color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp)
        }
        when {
            done == true -> Icon(Icons.Rounded.Check, "Done", tint = C.Ok)
            onClick != null -> TextButton(onClick = onClick) { Text("Open", color = C.Accent) }
        }
    }
}

@Composable
private fun StoppedCard() {
    val context = LocalContext.current
    Card(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Shield, C.Danger)
            Column(Modifier.padding(start = 14.dp)) {
                Text("Android stopped the blocker", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Nothing is being blocked right now.", color = C.Muted, fontSize = 13.sp)
            }
        }
        Text(
            "1.  Open Accessibility settings\n2.  Switch My Tube off, then on again\n3.  In App info, set Battery to Unrestricted and allow Autostart if your phone has it",
            color = C.Text, fontSize = 14.sp, lineHeight = 24.sp, modifier = Modifier.padding(top = 14.dp, bottom = 16.dp),
        )
        PrimaryButton("Open Accessibility settings", Modifier.fillMaxWidth()) { openAccessibility(context) }
        TextButton(onClick = { openAppInfo(context) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Open App info", color = C.Muted) }
    }
}

@Composable
private fun SetupCard() {
    val context = LocalContext.current
    Card(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Shield, C.Danger)
            Column(Modifier.padding(start = 14.dp)) {
                Text("Turn on the blocker", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Nothing is blocked until you do this.", color = C.Muted, fontSize = 13.sp)
            }
        }
        Text(
            "1.  Open Accessibility settings\n2.  Tap My Tube under Installed apps\n3.  Switch it on",
            color = C.Text, fontSize = 14.sp, lineHeight = 24.sp, modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            "If Android says the setting is restricted, open App info, tap ⋮ at the top right and choose \"Allow restricted settings\", then try again.",
            color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )
        PrimaryButton("Open Accessibility settings", Modifier.fillMaxWidth()) { openAccessibility(context) }
        TextButton(onClick = { openAppInfo(context) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Open App info", color = C.Muted) }
    }
}

@Composable
private fun StrictCard(strict: Boolean) {
    val context = LocalContext.current
    var days by remember { mutableFloatStateOf(7f) }
    var confirm by remember { mutableStateOf(false) }
    val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
    val admin = ComponentName(context, AdminReceiver::class.java)
    val adminOn = dpm.isAdminActive(admin)
    val n = days.roundToInt()

    Card(Modifier.padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Lock, if (strict) C.Danger else C.Text)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Strict Lock", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (strict) "${fmtRemaining(Store.strictRemaining())} left" else "Make your blocks impossible to undo",
                    color = if (strict) C.Danger else C.Muted, fontSize = 13.sp,
                )
            }
            if (strict) Pill("On", C.Danger)
        }
        if (strict) {
            Text(
                "Until the timer ends you can't remove, change or switch off any block, uninstall My Tube, or change the phone's clock.",
                color = C.Muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 14.dp),
            )
        } else {
            Text(days(n), color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp).align(Alignment.CenterHorizontally))
            Dial(LOCK_DAYS, n, Modifier.padding(top = 8.dp, bottom = 12.dp), label = ::dialLabel) { days = it.toFloat() }
            PrimaryButton("Start Strict Lock", Modifier.fillMaxWidth().padding(top = 4.dp)) { confirm = true }
        }
        HorizontalDivider(color = C.Outline, modifier = Modifier.padding(top = 16.dp))
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Uninstall protection", color = C.Text, fontSize = 15.sp)
                Text("Stops My Tube from being removed", color = C.Muted, fontSize = 13.sp)
            }
            Switch(checked = adminOn, onCheckedChange = { on ->
                when {
                    on -> context.startActivity(
                        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Stops My Tube from being uninstalled during Strict Lock.")
                    )
                    Store.guardActive() -> toast(context, "Something is locked. Uninstall protection stays on until the lock ends.")
                    else -> { dpm.removeActiveAdmin(admin); ticker.longValue++ }
                }
            })
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        containerColor = C.Surface,
        title = { Text("Lock for ${days(n)}?") },
        text = {
            Text(
                "For ${days(n)} you won't be able to remove or loosen any block, uninstall My Tube, or change the phone's clock. This can't be cancelled." +
                    if (!(BlockerService.isEnabled(context) && BlockerService.running)) "\n\nThe blocker isn't running. Turn it on first, or nothing will be enforced." else ""
            )
        },
        confirmButton = { TextButton(onClick = { Store.startStrict(n); confirm = false }) { Text("Start lock", color = C.Danger) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel", color = C.Muted) } },
    )
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = C.Muted, fontSize = 13.sp)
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
    else IconTile(if (rule.isSite) Icons.Rounded.Language else Icons.Rounded.Apps, C.Muted, size)
}

private fun dialLabel(n: Int) = when {
    n == 365 -> "1y"
    n >= 60 && n % 30 == 0 -> "${n / 30}m"
    else -> "$n"
}

private fun ruleSummary(r: Rule) = when (r.mode) {
    Mode.BLOCK -> if (r.isSite && Blocker.SITE_APPS.containsKey(r.target)) "Always blocked · website and app" else "Always blocked"
    Mode.LIMIT -> "${fmtMinutes(Store.usedSeconds(r.id) / 60)} of ${fmtMinutes(r.limitMin)} used today"
    Mode.SCHEDULE -> "Blocked ${fmtClock(r.startMin)} – ${fmtClock(r.endMin)}"
}

@Composable
private fun RuleRow(r: Rule, onClick: () -> Unit) {
    val blockedNow = Store.blockReason(r) != null
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TargetIcon(r)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(r.label, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(ruleSummary(r), color = if (blockedNow && r.mode != Mode.BLOCK) C.Danger else C.Muted, fontSize = 13.sp)
            val locked = Store.ruleLockRemaining(r)
            if (locked > 0) Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, tint = C.Danger, modifier = Modifier.size(13.dp))
                Text("Locked · ${fmtRemaining(locked)} left", color = C.Danger, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
            }
            if (r.mode == Mode.LIMIT) LinearProgressIndicator(
                progress = { (Store.usedSeconds(r.id) / (r.limitMin * 60f)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp),
                color = if (blockedNow) C.Danger else C.Accent, trackColor = C.SurfaceHigh, drawStopIndicator = {},
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Muted)
    }
}

@Composable
private fun RuleEditor(initial: Rule, isNew: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var rule by remember { mutableStateOf(initial) }
    // Under Strict Lock or its own lock a block can't be loosened; the only thing left to do is lock it longer.
    val frozen = !isNew && Store.ruleFrozen(initial)
    val lockedFor = Store.ruleLockRemaining(initial)
    var lockChoice by remember { mutableStateOf(0) }
    var customDays by remember { mutableStateOf("") }
    var confirmLock by remember { mutableStateOf(false) }
    val chosenDays = if (lockChoice == -1) (customDays.toIntOrNull() ?: 0).coerceIn(0, MAX_STRICT_DAYS) else lockChoice
    val extends = chosenDays > 0 && chosenDays * DAY_MS > lockedFor

    fun commit() {
        val toSave = if (extends) rule.copy(lockUntil = Store.lockEnd(chosenDays)) else rule.copy(lockUntil = initial.lockUntil)
        if (!Store.saveRule(toSave)) toast(context, LOCKED_MSG)
        onClose()
    }

    fun pickTime(current: Int, set: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, current / 60, current % 60, false).show()

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TargetIcon(rule, 44)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(rule.label, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (rule.isSite) "Website" else "App", color = C.Muted, fontSize = 13.sp)
                }
            }

            if (frozen) Row(
                Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(12.dp)).background(C.GlassStrong).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Lock, null, tint = C.Danger, modifier = Modifier.size(18.dp))
                Text(
                    (if (lockedFor > 0) "Locked for ${fmtRemaining(lockedFor)} more." else "Strict Lock is on.") + " You can't loosen or remove this block, only lock it for longer.",
                    color = C.Text, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(start = 10.dp),
                )
            }

            val modes = listOf(Mode.BLOCK to "Block", Mode.LIMIT to "Daily limit", Mode.SCHEDULE to "Schedule")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 20.dp)) {
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(
                        selected = rule.mode == mode, onClick = { rule = rule.copy(mode = mode) }, enabled = !frozen,
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size), icon = {},
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = C.Text, activeContentColor = C.OnAccent,
                            inactiveContainerColor = Color.Transparent, inactiveContentColor = C.Muted,
                            activeBorderColor = C.Outline, inactiveBorderColor = C.Outline,
                        ),
                    ) { Text(label, fontSize = 14.sp, maxLines = 1) }
                }
            }

            Column(Modifier.fillMaxWidth().heightIn(min = 132.dp).padding(top = 20.dp)) {
                when (rule.mode) {
                    Mode.BLOCK -> Text("It won't open at all, at any time of day.", color = C.Muted, fontSize = 15.sp, lineHeight = 22.sp)
                    Mode.LIMIT -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Time allowed per day", color = C.Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(fmtMinutes(rule.limitMin), color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Dial((5..180 step 5).toList(), rule.limitMin, Modifier.padding(vertical = 10.dp)) { if (!frozen) rule = rule.copy(limitMin = it) }
                        Text("When the time is used up it stays blocked until midnight.", color = C.Muted, fontSize = 13.sp)
                    }
                    Mode.SCHEDULE -> {
                        Text("Blocked every day between", color = C.Muted, fontSize = 14.sp)
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            TimeButton(fmtClock(rule.startMin), Modifier.weight(1f)) { if (!frozen) pickTime(rule.startMin) { rule = rule.copy(startMin = it) } }
                            Text("and", color = C.Muted, fontSize = 14.sp)
                            TimeButton(fmtClock(rule.endMin), Modifier.weight(1f)) { if (!frozen) pickTime(rule.endMin) { rule = rule.copy(endMin = it) } }
                        }
                        if (rule.startMin == rule.endMin) Text("Start and end are the same, so this would never block.", color = C.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }

            // Lock: makes this one block impossible to remove or loosen for a while, up to a year.
            Text(if (frozen) "Lock it for longer" else "Lock this block", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            Text("Until the lock ends you can't remove or loosen it, or switch My Tube off.", color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            // All choices visible at once, wrapping onto a second line.
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LOCK_CHOICES.filter { !frozen || it.first != 0 }.forEach { (d, label) ->
                    val sel = lockChoice == d
                    Text(
                        label, color = if (sel) C.OnAccent else C.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) C.Text else C.GlassStrong)
                            .clickable(role = Role.RadioButton) { lockChoice = d }.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
            if (lockChoice == -1) OutlinedTextField(
                value = customDays, onValueChange = { v -> customDays = v.filter(Char::isDigit).take(3) }, singleLine = true,
                label = { Text("Number of days (1 – $MAX_STRICT_DAYS)") }, shape = RoundedCornerShape(14.dp),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
            if (chosenDays > 0) Text(
                "Locked until ${java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(System.currentTimeMillis() + chosenDays * DAY_MS))}",
                color = C.Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
            )

            PrimaryButton(
                when { frozen -> "Extend lock"; isNew -> "Add block"; else -> "Save" },
                Modifier.fillMaxWidth().padding(top = 16.dp), enabled = !frozen || extends,
            ) { if (extends) confirmLock = true else commit() }
            if (!isNew && !frozen) TextButton(
                onClick = {
                    if (!Store.deleteRule(rule.id)) toast(context, LOCKED_MSG)
                    onClose()
                },
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
            ) { Text("Remove block", color = C.Danger) }
        }
    }

    if (confirmLock) AlertDialog(
        onDismissRequest = { confirmLock = false },
        containerColor = C.Surface,
        title = { Text("Lock ${rule.label} for ${days(chosenDays)}?") },
        text = {
            Text(
                "For ${days(chosenDays)} you won't be able to remove or loosen this block, uninstall My Tube, or switch it off in Accessibility settings. This can't be cancelled." +
                    if (!(BlockerService.isEnabled(context) && BlockerService.running)) "\n\nThe blocker isn't running. Turn it on first, or nothing will be enforced." else ""
            )
        },
        confirmButton = { TextButton(onClick = { confirmLock = false; commit() }) { Text("Lock it", color = C.Danger) } },
        dismissButton = { TextButton(onClick = { confirmLock = false }) { Text("Cancel", color = C.Muted) } },
    )
}

@Composable
private fun TimeButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp)) {
        Text(text, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SiteSheet(onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val state = Store.state
    var text by remember { mutableStateOf("") }
    val domain = Blocker.cleanDomain(text)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
            Text("Block a website", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Adult websites lives only here, so it is not spelled out on the main screen.
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.GlassStrong).padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.NoAdultContent, null, tint = C.Text)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("Adult websites", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("Blocked in every browser", color = C.Muted, fontSize = 13.sp)
                    }
                    Switch(checked = state.blockAdult, onCheckedChange = { on ->
                        if (!Store.setToggle(on) { s, v -> s.copy(blockAdult = v) }) toast(context, LOCKED_MSG)
                    })
                }
                for (site in PRESET_SITES) QuickSite(Icons.Rounded.Language, site, "Every page of the site", added = state.rules.any { it.isSite && it.target == site }) { onDone(site) }
            }
            Text("Want to add more?", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 22.dp))
            Text("Add any website that distracts you.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, placeholder = { Text("reddit.com", color = C.Muted) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            PrimaryButton("Next", Modifier.fillMaxWidth().padding(top = 14.dp), enabled = domain != null) { domain?.let(onDone) }
        }
    }
}

@Composable
private fun QuickSite(icon: ImageVector, title: String, subtitle: String, added: Boolean, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.GlassStrong).clickable(enabled = !added, role = Role.Button, onClick = onAdd).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (added) C.Muted else C.Text)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = C.Muted, fontSize = 13.sp)
        }
        Text(if (added) "Added" else "Add", color = if (added) C.Muted else C.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text("Choose an app", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            SearchField(query, { query = it }, "Search apps", Modifier.padding(top = 14.dp, bottom = 8.dp))
            val list = apps
            if (list == null) Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else LazyColumn(Modifier.fillMaxWidth().heightIn(min = 240.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list.filter { it.label.contains(query.trim(), ignoreCase = true) }, key = { it.pkg }) { app ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(app.pkg, app.label) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(app.icon, null, Modifier.size(40.dp))
                        Text(app.label, color = C.Text, fontSize = 16.sp, modifier = Modifier.padding(start = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
