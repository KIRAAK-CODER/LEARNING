package com.subtube.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val Bg = Color(0xFF05070D)
    val Surface = Color(0xFF0B101B)
    val Raised = Color(0xFF121A2A)
    val Border = Color(0xFF1C2A40)
    val Cyan = Color(0xFF00E5FF)
    val Violet = Color(0xFF8B5CFF)
    val Danger = Color(0xFFFF2E7E)
    val Ok = Color(0xFF2BFFB0)
    val Text = Color(0xFFE6F1FF)
    val Dim = Color(0xFF7C8DA9)
}

/** Bumped every few seconds (and on resume) so countdowns and permission states redraw. */
val ticker = mutableLongStateOf(0L)

@Composable
fun SubTubeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Cyan, onPrimary = C.Bg, secondary = C.Violet, onSecondary = C.Text,
            background = C.Bg, onBackground = C.Text, surface = C.Surface, onSurface = C.Text,
            surfaceVariant = C.Raised, onSurfaceVariant = C.Dim, outline = C.Border, error = C.Danger,
            surfaceContainer = C.Surface, surfaceContainerHigh = C.Raised, surfaceContainerHighest = C.Raised,
        ),
        content = content,
    )
}

val screenGlow = Brush.verticalGradient(listOf(Color(0xFF0C1230), C.Bg, C.Bg))

@Composable
fun Panel(modifier: Modifier = Modifier, glow: Color = C.Cyan, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(C.Raised, C.Surface)))
            .border(BorderStroke(1.dp, Brush.linearGradient(listOf(glow.copy(alpha = 0.7f), C.Border, C.Violet.copy(alpha = 0.35f)))), shape)
            .padding(16.dp),
        content = content,
    )
}

@Composable
fun Label(text: String, color: Color = C.Dim, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier = modifier, color = color, fontSize = 11.sp, letterSpacing = 2.sp,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
}

@Composable
fun NeonButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val brush = when {
        !enabled -> Brush.horizontalGradient(listOf(C.Border, C.Border))
        danger -> Brush.horizontalGradient(listOf(C.Danger, C.Violet))
        else -> Brush.horizontalGradient(listOf(C.Cyan, C.Violet))
    }
    Box(
        modifier.heightIn(min = 46.dp).clip(shape).background(brush).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) C.Bg else C.Dim, fontWeight = FontWeight.Bold, fontSize = 14.sp, letterSpacing = 0.5.sp)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, color: Color = C.Cyan, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.heightIn(min = 46.dp).clip(shape).border(1.dp, color.copy(alpha = 0.6f), shape).clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}
