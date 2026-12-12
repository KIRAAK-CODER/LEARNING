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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Flat dark: neutral greys, white for the main action, one blue accent for state and data. No gradients. */
object C {
    val Bg = Color(0xFF0F0F0F)
    /** Sheets and dialogs. */
    val Surface = Color(0xFF212121)
    val SurfaceHigh = Color(0xFF303030)
    /** Cards and fields on the page. */
    val Glass = Color(0xFF1C1C1C)
    val GlassStrong = Color(0xFF2A2A2A)
    val Outline = Color(0xFF303030)
    val Text = Color(0xFFF1F1F1)
    val Muted = Color(0xFFA6A6A6)
    val Accent = Color(0xFF4DA3FF)
    val OnAccent = Color(0xFF0F0F0F)
    val Danger = Color(0xFFFF5A52)
    val Ok = Color(0xFF3DBE6B)
}

val accentFill: Brush = SolidColor(C.Accent)
val Display = FontFamily.Default

/** Bumped every few seconds (and on resume) so countdowns and permission states redraw. */
val ticker = mutableLongStateOf(0L)

@Composable
fun SubTubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent, onPrimary = C.OnAccent,
            primaryContainer = Color(0xFF14324F), onPrimaryContainer = Color(0xFFD6E9FF),
            secondary = C.Accent, onSecondary = C.OnAccent,
            secondaryContainer = Color(0xFF2A2A2A), onSecondaryContainer = C.Text,
            background = C.Bg, onBackground = C.Text, surface = C.Bg, onSurface = C.Text,
            surfaceVariant = C.SurfaceHigh, onSurfaceVariant = C.Muted,
            outline = Color(0xFF5A5A5A), outlineVariant = C.Outline,
            error = C.Danger, onError = Color(0xFF3A0A0A),
            surfaceContainerLowest = C.Bg, surfaceContainerLow = C.Surface, surfaceContainer = C.Surface,
            surfaceContainerHigh = C.SurfaceHigh, surfaceContainerHighest = C.SurfaceHigh,
        ),
        shapes = Shapes(
            small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
            large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(20.dp),
        ),
        content = content,
    )
}

@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(C.Bg), content = content)
}

@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Glass).padding(padding), content = content)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = C.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        actions()
    }
}

/** The one main action on a screen: a white pill. */
@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val fill = when {
        !enabled -> C.GlassStrong
        danger -> C.Danger
        else -> C.Text
    }
    Box(
        modifier.heightIn(min = 48.dp).clip(shape).background(fill).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (!enabled) C.Muted else if (danger) Color.White else C.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun TonalButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, modifier = modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(50),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = C.GlassStrong, contentColor = C.Text),
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Small rounded square holding an icon, used at the start of list rows. */
@Composable
fun IconTile(icon: ImageVector, tint: Color = C.Text, size: Int = 40) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(C.GlassStrong), contentAlignment = Alignment.Center) {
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
fun Dial(values: List<Int>, value: Int, modifier: Modifier = Modifier, label: (Int) -> String = Int::toString, onChange: (Int) -> Unit) {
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
        Box(Modifier.size(itemWidth, 52.dp).clip(RoundedCornerShape(16.dp)).background(C.GlassStrong))
        LazyRow(
            state = state, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = side),
            flingBehavior = rememberSnapFlingBehavior(state), verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(values) { i, v ->
                val distance = kotlin.math.abs(i - centred)
                Box(Modifier.width(itemWidth).height(64.dp), contentAlignment = Alignment.Center) {
                    Text(
                        label(v), color = if (distance == 0) C.Text else C.Muted.copy(alpha = (1f - distance * 0.22f).coerceAtLeast(0.25f)),
                        fontSize = if (distance == 0) 24.sp else 18.sp, fontWeight = if (distance == 0) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
