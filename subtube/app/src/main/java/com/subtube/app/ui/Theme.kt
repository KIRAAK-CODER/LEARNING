package com.subtube.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Black and champagne gold: one warm accent on near-black, hairline borders, serif headings. */
object C {
    val Bg = Color(0xFF070707)
    /** Solid surface for sheets and dialogs, which sit above everything. */
    val Surface = Color(0xFF131211)
    val SurfaceHigh = Color(0xFF1E1C19)
    /** Panel: a faint warm wash over the black. */
    val Glass = Color(0x0FFFF6E0)
    val GlassStrong = Color(0x1CFFF6E0)
    val Outline = Color(0x1FFFF6E0)
    val Text = Color(0xFFF6F1E7)
    val Muted = Color(0xFF9C968B)
    val Accent = Color(0xFFDDBD72)
    val AccentDeep = Color(0xFFB8913F)
    val OnAccent = Color(0xFF1A1305)
    val Danger = Color(0xFFE8695D)
    val Ok = Color(0xFF86C7A0)
}

val goldFill = Brush.horizontalGradient(listOf(Color(0xFFEFD794), Color(0xFFC9A24B)))
val Display = FontFamily.Serif

/** Bumped every few seconds (and on resume) so countdowns and permission states redraw. */
val ticker = mutableLongStateOf(0L)

@Composable
fun SubTubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent, onPrimary = C.OnAccent,
            primaryContainer = Color(0xFF2B2310), onPrimaryContainer = Color(0xFFF3E3B5),
            secondary = C.Accent, onSecondary = C.OnAccent,
            secondaryContainer = Color(0xFF2B2310), onSecondaryContainer = Color(0xFFF3E3B5),
            background = C.Bg, onBackground = C.Text, surface = C.Bg, onSurface = C.Text,
            surfaceVariant = C.SurfaceHigh, onSurfaceVariant = C.Muted,
            outline = Color(0xFF57514A), outlineVariant = C.Outline,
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

val glassBorder = Brush.verticalGradient(listOf(Color(0x47DDBD72), Color(0x12FFF6E0)))

/** Black backdrop with a soft gold glow from the top, like light falling on dark lacquer. */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(C.Bg).drawBehind {
            fun glow(color: Color, x: Float, y: Float, r: Float) {
                val c = Offset(size.width * x, size.height * y)
                drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, size.width * r), size.width * r, c)
            }
            glow(Color(0x2EDDBD72), 0.5f, -0.05f, 1.05f)
            glow(Color(0x14DDBD72), 1.0f, 1.0f, 0.8f)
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
    Text(text.uppercase(), modifier = modifier, color = C.Accent.copy(alpha = 0.75f), fontSize = 11.5.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp)
}

@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = C.Text, fontSize = 30.sp, fontWeight = FontWeight.Medium, fontFamily = Display)
        actions()
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val fill = when {
        !enabled -> Brush.horizontalGradient(listOf(C.SurfaceHigh, C.SurfaceHigh))
        danger -> Brush.horizontalGradient(listOf(Color(0xFFF08A7E), C.Danger))
        else -> goldFill
    }
    Box(
        modifier.heightIn(min = 52.dp).clip(shape).background(fill).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) C.OnAccent else C.Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp) }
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
        Text(title, color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.Medium, fontFamily = Display, modifier = Modifier.padding(top = 20.dp))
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
        Box(Modifier.size(itemWidth, 52.dp).clip(RoundedCornerShape(16.dp)).background(C.Accent.copy(alpha = 0.14f)).border(1.dp, C.Accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)))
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
