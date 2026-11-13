package com.subtube.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One neutral dark palette with a single accent. */
object C {
    val Bg = Color(0xFF0B0B0E)
    /** Solid surface for sheets and dialogs, which sit above everything. */
    val Surface = Color(0xFF17171F)
    val SurfaceHigh = Color(0xFF23232D)
    /** Frosted panel: a faint white wash that lets the background glow through. */
    val Glass = Color(0x12FFFFFF)
    val GlassStrong = Color(0x1FFFFFFF)
    val Outline = Color(0x1FFFFFFF)
    val Text = Color(0xFFF4F4F6)
    val Muted = Color(0xFF9D9DAA)
    val Accent = Color(0xFF8FA6FF)
    val OnAccent = Color(0xFF0A1030)
    val Danger = Color(0xFFFF6B6B)
    val Ok = Color(0xFF4CC38A)
}

/** Bumped every few seconds (and on resume) so countdowns and permission states redraw. */
val ticker = mutableLongStateOf(0L)

@Composable
fun SubTubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent, onPrimary = C.OnAccent,
            primaryContainer = Color(0xFF232B52), onPrimaryContainer = Color(0xFFDCE3FF),
            secondary = C.Accent, onSecondary = C.OnAccent,
            secondaryContainer = Color(0xFF232B52), onSecondaryContainer = Color(0xFFDCE3FF),
            background = C.Bg, onBackground = C.Text, surface = C.Bg, onSurface = C.Text,
            surfaceVariant = C.SurfaceHigh, onSurfaceVariant = C.Muted,
            outline = Color(0xFF4A4A57), outlineVariant = C.Outline,
            error = C.Danger, onError = Color(0xFF3A0A0A),
            surfaceContainerLowest = C.Bg, surfaceContainerLow = C.Surface, surfaceContainer = C.Surface,
            surfaceContainerHigh = C.SurfaceHigh, surfaceContainerHighest = C.SurfaceHigh,
        ),
        shapes = Shapes(
            small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}

val glassBorder = Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x0DFFFFFF)))

/** Dark backdrop with three soft colour glows; the glass panels pick these up. */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(C.Bg).drawBehind {
            fun glow(color: Color, x: Float, y: Float, r: Float) {
                val c = Offset(size.width * x, size.height * y)
                drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, size.width * r), size.width * r, c)
            }
            glow(Color(0x665B6CFF), 0.05f, 0.02f, 0.95f)
            glow(Color(0x332DD4BF), 1.05f, 0.42f, 0.75f)
            glow(Color(0x3DA855F7), 0.15f, 1.0f, 0.85f)
        },
        content = content,
    )
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(C.Glass).border(1.dp, glassBorder, shape).padding(padding), content = content)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = C.Text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        actions()
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp),
        colors = if (danger) ButtonDefaults.buttonColors(containerColor = C.Danger, contentColor = Color(0xFF2B0606)) else ButtonDefaults.buttonColors(),
    ) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun TonalButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, modifier = modifier.heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = C.GlassStrong, contentColor = C.Text),
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Small rounded square holding an icon, used at the start of list rows. */
@Composable
fun IconTile(icon: ImageVector, tint: Color = C.Accent, size: Int = 40) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size((size * 0.5f).dp))
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Row(
        Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(icon, size = 64)
        Text(title, color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp))
        Text(body, color = C.Muted, fontSize = 15.sp, lineHeight = 22.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        action()
    }
}

/**
 * A horizontal dial: drag or flick the strip and the value under the centre marker is the choice.
 * [onChange] fires as each value settles under the marker.
 */
@Composable
fun Dial(values: List<Int>, value: Int, modifier: Modifier = Modifier, onChange: (Int) -> Unit) {
    val itemWidth = 56.dp
    val state = rememberLazyListState(initialFirstVisibleItemIndex = values.indexOf(value).coerceAtLeast(0))
    // With side padding of half the strip, item N sits under the marker when it is the first visible one.
    val centred by remember {
        derivedStateOf {
            val first = state.firstVisibleItemIndex
            val width = state.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 1
            (if (state.firstVisibleItemScrollOffset > width / 2) first + 1 else first).coerceIn(0, values.lastIndex)
        }
    }
    LaunchedEffect(centred) { if (values[centred] != value) onChange(values[centred]) }

    BoxWithConstraints(modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
        val side = (maxWidth - itemWidth) / 2
        Box(Modifier.size(itemWidth, 52.dp).clip(RoundedCornerShape(16.dp)).background(C.Accent.copy(alpha = 0.18f)).border(1.dp, C.Accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp)))
        LazyRow(
            state = state, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = side),
            flingBehavior = rememberSnapFlingBehavior(state), verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(values) { i, v ->
                val distance = kotlin.math.abs(i - centred)
                Box(Modifier.width(itemWidth).height(64.dp), contentAlignment = Alignment.Center) {
                    Text(
                        v.toString(), color = if (distance == 0) C.Text else C.Muted.copy(alpha = (1f - distance * 0.22f).coerceAtLeast(0.25f)),
                        fontSize = if (distance == 0) 24.sp else 18.sp, fontWeight = if (distance == 0) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
