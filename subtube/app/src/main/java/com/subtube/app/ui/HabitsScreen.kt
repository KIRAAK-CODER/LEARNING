@file:OptIn(ExperimentalMaterial3Api::class)

package com.subtube.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtube.app.AppState
import com.subtube.app.Habit
import com.subtube.app.HabitPlan
import com.subtube.app.Habits
import com.subtube.app.Store
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

private fun percent(rate: Float) = "${(rate * 100).roundToInt()}%"

@Composable
fun HabitsScreen() {
    ticker.longValue
    val state = Store.state
    val plan = state.habitPlan
    if (plan == null) return PlanChooser()

    val today = LocalDate.now()
    val monthly = plan == HabitPlan.MONTHLY
    // How many weeks / months back from the current one the tracker is showing.
    var back by rememberSaveable(monthly) { mutableIntStateOf(0) }
    val anchor = if (monthly) today.minusMonths(back.toLong()) else today.minusWeeks(back.toLong())
    val days = if (monthly) Habits.monthOf(anchor) else Habits.weekOf(anchor)

    var editing by remember { mutableStateOf<Habit?>(null) }
    var adding by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().testTag("habits-list"), contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            ScreenTitle("Habits") {
                TextButton(onClick = { adding = true }, modifier = Modifier.padding(end = 8.dp)) {
                    Icon(Icons.Rounded.Add, null, Modifier.padding(end = 6.dp).size(18.dp), tint = C.Accent)
                    Text("Add task", color = C.Accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Glass).padding(4.dp)) {
                for ((p, label) in listOf(HabitPlan.WEEKLY to "Weekly", HabitPlan.MONTHLY to "Monthly", HabitPlan.CUSTOM to "Custom")) {
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (plan == p) C.GlassStrong else Color.Transparent)
                            .selectable(selected = plan == p, role = Role.Tab) { Store.update { it.copy(habitPlan = p) } },
                        contentAlignment = Alignment.Center,
                    ) { Text(label, color = if (plan == p) C.Text else C.Muted, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                }
            }
        }

        if (state.habits.isEmpty()) {
            item {
                EmptyState(
                    Icons.Rounded.TaskAlt, "Add your first task",
                    if (plan == HabitPlan.CUSTOM) "Give it a name, how much you want to do, and the days you want to do it on."
                    else "Give it a name and how much you want to do. Tick it off each day.",
                ) { PrimaryButton("Add task") { adding = true } }
            }
            return@LazyColumn
        }

        item { TodayCard(state, today) }
        item { SectionTitle("Tracker", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp)) }
        item {
            TrackerCard(
                state, days, today, monthly,
                title = if (monthly) anchor.format(DateTimeFormatter.ofPattern("MMMM yyyy"))
                else "${days.first().format(DateTimeFormatter.ofPattern("d MMM"))} – ${days.last().format(DateTimeFormatter.ofPattern("d MMM"))}",
                onPrev = { back++ }, onNext = if (back > 0) ({ back-- }) else null, onEdit = { editing = it },
            )
        }
        item { SectionTitle(if (monthly) "This month" else "This week", Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp)) }
        item { StatTiles(state, days, today) }
        item { LineCard(state, days, today, monthly) }
        item { BarCard(state, days, today) }
    }

    if (adding) HabitSheet(null, plan) { adding = false }
    editing?.let { h -> HabitSheet(h, plan) { editing = null } }
}

@Composable
private fun PlanChooser() {
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Habits")
        Text("How do you want to plan?", color = C.Muted, fontSize = 15.sp, modifier = Modifier.padding(start = 20.dp, bottom = 16.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PlanOption(Icons.Rounded.DateRange, "Weekly", "The same tasks every day, tracked one week at a time") { Store.update { it.copy(habitPlan = HabitPlan.WEEKLY) } }
            PlanOption(Icons.Rounded.CalendarMonth, "Monthly", "The same tasks every day, tracked across the whole month") { Store.update { it.copy(habitPlan = HabitPlan.MONTHLY) } }
            PlanOption(Icons.Rounded.Tune, "Custom", "Choose the days for each task, like weekdays and weekends") { Store.update { it.copy(habitPlan = HabitPlan.CUSTOM) } }
        }
        Text("You can switch between these at any time.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 20.dp, top = 16.dp))
    }
}

@Composable
private fun PlanOption(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    Card(Modifier.clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, size = 46)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(title, color = C.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(body, color = C.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = C.Muted)
        }
    }
}

@Composable
private fun TodayCard(state: AppState, today: LocalDate) {
    val due = state.habits.filter { Habits.planned(it, today) }
    val done = due.count { Habits.done(state, it, today) }
    Card(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                val rate = if (due.isEmpty()) 0f else done.toFloat() / due.size
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
                    val inset = 3.dp.toPx()
                    val box = Size(size.width - inset * 2, size.height - inset * 2)
                    drawArc(C.SurfaceHigh, 0f, 360f, false, Offset(inset, inset), box, style = stroke)
                    if (rate > 0f) drawArc(C.Accent, -90f, 360f * rate, false, Offset(inset, inset), box, style = stroke)
                }
                Text("$done/${due.size}", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text("Today", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Medium, fontFamily = Display)
                Text(
                    when {
                        due.isEmpty() -> "Nothing planned for today"
                        done == due.size -> "All done. Well kept."
                        else -> "${due.size - done} left · ${today.format(DateTimeFormatter.ofPattern("EEEE d MMM"))}"
                    },
                    color = C.Muted, fontSize = 13.sp,
                )
            }
        }
        due.forEach { h ->
            val ticked = Habits.done(state, h, today)
            Row(
                Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Glass)
                    .clickable(role = Role.Checkbox) { Store.toggleHabit(h.id, today) }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tick(ticked, 26)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(h.name, color = if (ticked) C.Muted else C.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (h.target.isNotEmpty()) Text(h.target, color = C.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Tick(done: Boolean, size: Int, faint: Boolean = false) {
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .then(if (done) Modifier.background(goldFill) else Modifier.border(1.5.dp, if (faint) C.Outline else C.Muted.copy(alpha = 0.7f), CircleShape)),
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(Icons.Rounded.Check, null, tint = C.OnAccent, modifier = Modifier.size((size * 0.65f).dp)) }
}

@Composable
private fun TrackerCard(
    state: AppState, days: List<LocalDate>, today: LocalDate, monthly: Boolean, title: String,
    onPrev: () -> Unit, onNext: (() -> Unit)?, onEdit: (Habit) -> Unit,
) {
    val cell = if (monthly) 36.dp else 38.dp
    Card(Modifier.padding(horizontal = 16.dp), PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Earlier", tint = C.Text) }
            IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Later", tint = if (onNext != null) C.Text else C.Outline)
            }
        }
        Row {
            // Task names stay put; only the day columns scroll (a month does not fit across).
            Column(Modifier.width(if (monthly) 96.dp else 84.dp)) {
                Box(Modifier.height(50.dp))
                state.habits.forEach { h ->
                    Column(Modifier.height(50.dp).fillMaxWidth().clickable { onEdit(h) }, verticalArrangement = Arrangement.Center) {
                        Text(h.name, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (h.target.isNotEmpty()) Text(h.target, color = C.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val scroll = rememberScrollState()
            Column(if (monthly) Modifier.weight(1f).horizontalScroll(scroll) else Modifier.weight(1f)) {
                Row(Modifier.height(50.dp).then(if (monthly) Modifier else Modifier.fillMaxWidth()), horizontalArrangement = if (monthly) Arrangement.Start else Arrangement.SpaceBetween) {
                    days.forEach { d ->
                        Column(Modifier.width(cell), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(DAY_LETTERS[d.dayOfWeek.value - 1], color = C.Muted, fontSize = 11.sp)
                            Text(d.dayOfMonth.toString(), color = if (d == today) C.Accent else C.Text, fontSize = 13.sp, fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                state.habits.forEach { h ->
                    Row(Modifier.height(50.dp).then(if (monthly) Modifier else Modifier.fillMaxWidth()), horizontalArrangement = if (monthly) Arrangement.Start else Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        days.forEach { d ->
                            val planned = Habits.planned(h, d)
                            val done = Habits.done(state, h, d)
                            val open = planned && !d.isAfter(today)
                            Box(
                                Modifier.size(cell, 50.dp).clip(CircleShape)
                                    .then(if (open) Modifier.clickable(role = Role.Checkbox) { Store.toggleHabit(h.id, d) } else Modifier)
                                    .semantics { contentDescription = "${h.name} ${d.dayOfMonth} ${if (done) "done" else if (planned) "not done" else "not planned"}" },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (planned) Tick(done, 26, faint = d.isAfter(today))
                                else Box(Modifier.size(4.dp).background(C.Outline, CircleShape))
                            }
                        }
                    }
                }
            }
        }
        Text("Tap a circle to tick it. Tap a task name to change it.", color = C.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun StatTiles(state: AppState, days: List<LocalDate>, today: LocalDate) {
    val all = Habits.overall(state, days, today)
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatTile(percent(all.rate), "Completed", Modifier.weight(1f))
        StatTile("${all.done}/${all.planned}", "Ticks", Modifier.weight(1f))
        val streak = Habits.streak(state, today)
        StatTile(if (streak == 1) "1 day" else "$streak days", "Streak", Modifier.weight(1f))
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Card(modifier, PaddingValues(horizontal = 14.dp, vertical = 14.dp)) {
        Text(value, color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Medium, fontFamily = Display, maxLines = 1)
        Text(label, color = C.Muted, fontSize = 12.sp)
    }
}

/** Share of each day's planned tasks that got done. Tap or drag across it to read a day. */
@Composable
private fun LineCard(state: AppState, days: List<LocalDate>, today: LocalDate, monthly: Boolean) {
    val shown = days.filter { !it.isAfter(today) }
    val rates = days.map { if (it.isAfter(today)) null else Habits.dayRate(state, it) }
    val lastWithData = rates.indexOfLast { it != null }
    var picked by remember(days) { mutableIntStateOf(-1) }
    val sel = if (picked in rates.indices && rates[picked] != null) picked else lastWithData

    Card(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Daily completion", Modifier.weight(1f), color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (sel >= 0) Text(
                "${days[sel].format(DateTimeFormatter.ofPattern("EEE d"))} · ${percent(rates[sel]!!)}",
                color = C.Muted, fontSize = 13.sp,
            )
        }
        if (shown.isEmpty() || lastWithData < 0) {
            Text("Nothing to show for these days yet.", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp))
            return@Card
        }
        Row(Modifier.padding(top = 14.dp)) {
            Column(Modifier.height(140.dp).padding(end = 8.dp), verticalArrangement = Arrangement.SpaceBetween) {
                for (l in listOf("100%", "50%", "0%")) Text(l, color = C.Muted, fontSize = 10.sp)
            }
            Canvas(
                Modifier.weight(1f).height(140.dp)
                    .pointerInput(days) {
                        fun pick(x: Float) { picked = (x / size.width * (days.size - 1)).roundToInt().coerceIn(0, days.lastIndex) }
                        detectTapGestures { pick(it.x) }
                    }
                    .pointerInput(days) {
                        detectDragGestures { change, _ -> picked = (change.position.x / size.width * (days.size - 1)).roundToInt().coerceIn(0, days.lastIndex) }
                    },
            ) {
                val pad = 6.dp.toPx()
                val h = size.height - pad * 2
                fun x(i: Int) = if (days.size == 1) size.width / 2 else size.width * i / (days.size - 1)
                fun y(r: Float) = pad + h * (1f - r)
                // Recessive grid: three hairlines, nothing else.
                for (r in listOf(0f, 0.5f, 1f)) drawLine(C.Outline, Offset(0f, y(r)), Offset(size.width, y(r)), 1.dp.toPx())

                // Days with nothing planned leave a gap rather than a made-up point.
                val runs = ArrayList<List<Int>>()
                var run = ArrayList<Int>()
                rates.forEachIndexed { i, r -> if (r != null) run.add(i) else if (run.isNotEmpty()) { runs.add(run); run = ArrayList() } }
                if (run.isNotEmpty()) runs.add(run)
                for (seg in runs) {
                    val line = Path().apply { seg.forEachIndexed { k, i -> if (k == 0) moveTo(x(i), y(rates[i]!!)) else lineTo(x(i), y(rates[i]!!)) } }
                    if (seg.size > 1) {
                        val area = Path().apply { addPath(line); lineTo(x(seg.last()), y(0f)); lineTo(x(seg.first()), y(0f)); close() }
                        drawPath(area, Brush.verticalGradient(listOf(C.Accent.copy(alpha = 0.22f), Color.Transparent), pad, pad + h))
                    }
                    drawPath(line, C.Accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    if (!monthly || seg.size == 1) for (i in seg) {
                        drawCircle(C.Bg, 5.dp.toPx(), Offset(x(i), y(rates[i]!!)))
                        drawCircle(C.Accent, 3.5.dp.toPx(), Offset(x(i), y(rates[i]!!)))
                    }
                }
                if (sel >= 0) {
                    val p = Offset(x(sel), y(rates[sel]!!))
                    drawLine(C.Muted.copy(alpha = 0.5f), Offset(p.x, pad), Offset(p.x, pad + h), 1.dp.toPx())
                    drawCircle(C.Bg, 7.dp.toPx(), p)
                    drawCircle(C.Accent, 5.dp.toPx(), p)
                }
            }
        }
        Row(Modifier.padding(start = 34.dp, top = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (monthly) for (d in listOf(1, 8, 15, 22, days.size)) Text(d.toString(), color = C.Muted, fontSize = 11.sp)
            else days.forEach { Text(DAY_LETTERS[it.dayOfWeek.value - 1], color = if (it == today) C.Accent else C.Muted, fontSize = 11.sp) }
        }
    }
}

/** How each task did over the period: one bar per task, all the same colour because they measure the same thing. */
@Composable
private fun BarCard(state: AppState, days: List<LocalDate>, today: LocalDate) {
    Card(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
        Text("By task", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        state.habits.forEach { h ->
            val t = Habits.tally(state, h, days, today)
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(h.name, Modifier.weight(1f), color = C.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (t.planned == 0) "Not planned" else "${t.done}/${t.planned} · ${percent(t.rate)}", color = C.Muted, fontSize = 13.sp)
            }
            Canvas(Modifier.padding(top = 6.dp).fillMaxWidth().height(10.dp)) {
                val r = CornerRadius(4.dp.toPx())
                drawRoundRect(C.SurfaceHigh, size = size, cornerRadius = r)
                if (t.rate > 0f) drawRoundRect(C.Accent, size = Size(size.width * t.rate, size.height), cornerRadius = r)
            }
        }
    }
}

@Composable
private fun HabitSheet(existing: Habit?, plan: HabitPlan, onClose: () -> Unit) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var target by remember { mutableStateOf(existing?.target.orEmpty()) }
    var days by remember { mutableStateOf(existing?.days ?: (1..7).toSet()) }
    // Weekly and monthly plans mean every day; only a custom plan asks which days.
    val chooseDays = plan == HabitPlan.CUSTOM || (existing != null && existing.days.size < 7)

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Text(if (existing == null) "New task" else "Edit task", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Medium, fontFamily = Display)
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Task") }, placeholder = { Text("Read", color = C.Muted) },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
            OutlinedTextField(
                value = target, onValueChange = { target = it }, singleLine = true, label = { Text("How much") }, placeholder = { Text("20 pages", color = C.Muted) },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            if (chooseDays) {
                Text("On which days?", color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp, bottom = 10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    DAY_NAMES.forEachIndexed { i, label ->
                        val on = (i + 1) in days
                        Box(
                            Modifier.size(42.dp).clip(CircleShape).then(if (on) Modifier.background(goldFill) else Modifier.border(1.dp, C.Outline, CircleShape))
                                .selectable(selected = on, role = Role.Checkbox) { days = if (on) days - (i + 1) else days + (i + 1) },
                            contentAlignment = Alignment.Center,
                        ) { Text(label, color = if (on) C.OnAccent else C.Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, set) in listOf("Every day" to (1..7).toSet(), "Weekdays" to (1..5).toSet(), "Weekend" to setOf(6, 7))) {
                        Text(
                            label, color = if (days == set) C.Accent else C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(CircleShape).background(C.Glass).clickable { days = set }.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            PrimaryButton(if (existing == null) "Add task" else "Save", Modifier.fillMaxWidth().padding(top = 20.dp), enabled = name.isNotBlank() && days.isNotEmpty()) {
                Store.saveHabit(
                    existing?.copy(name = name.trim(), target = target.trim(), days = days)
                        ?: Habit(name = name.trim(), target = target.trim(), days = days, createdDay = LocalDate.now().toEpochDay())
                )
                onClose()
            }
            if (existing != null) TextButton(onClick = { Store.deleteHabit(existing.id); onClose() }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp)) {
                Text("Delete task", color = C.Danger)
            }
        }
    }
}
