package com.pocketai.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ObsidianTheme {
    val Bg = Color(0xFF0B0B0F)
    val Card = Color(0xFF14141A)
    val Pill = Color(0xFF1D1D26)
    val Muted = Color(0xFF9CA3AF)
    val TopLitBorder = Brush.verticalGradient(listOf(Color(0x22FFFFFF), Color(0x07FFFFFF)))
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
}

fun formatLatencyMs(ms: Long): String = when {
    ms <= 0L -> "0ms"
    ms < 1000L -> "${ms}ms"
    ms < 60_000L -> String.format("%.1fs", ms / 1000f)
    else -> "${ms / 1000L}s"
}

@Composable
fun ObsidianCard(
    modifier: Modifier = Modifier,
    radius: Dp = 18.dp,
    bg: Color = ObsidianTheme.Card,
    borderBrush: Brush = ObsidianTheme.TopLitBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(radius),
        border = BorderStroke(1.dp, borderBrush),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun CircularKeyGauge(active: Int, total: Int, accent: Color, size: Dp = 92.dp) {
    val frac = if (total <= 0) 0f else (active.toFloat() / total).coerceIn(0f, 1f)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val st = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            drawArc(color = Color(0x22FFFFFF), startAngle = -90f, sweepAngle = 360f, useCenter = false, style = st)
            if (frac > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(listOf(accent, Color(0xFF22D3EE), accent)),
                    startAngle = -90f, sweepAngle = 360f * frac, useCenter = false, style = st
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$active/$total", style = ObsidianTheme.Mono.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = Color.White)
            Text("active", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
        }
    }
}

@Composable
fun TimelineVersionCard(version: String, subtitle: String, items: List<String>, accent: Color, defaultOpen: Boolean = false) {
    var open by remember { mutableStateOf(defaultOpen) }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(18.dp)) {
            Box(modifier = Modifier.size(12.dp).background(accent, CircleShape))
            Box(modifier = Modifier.width(2.dp).height(if (open) 120.dp else 44.dp).background(Color(0x28FFFFFF)))
        }
        ObsidianCard(modifier = Modifier.weight(1f).clickable { open = !open }, radius = 14.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(version, style = ObsidianTheme.Mono.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = Color.White)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                }
                Text(if (open) "Hide" else "View", style = MaterialTheme.typography.labelSmall, color = accent)
            }
            AnimatedVisibility(visible = open) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items.forEach { line -> Text("• $line", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB)) }
                }
            }
        }
    }
}

@Composable
fun HorizonGlowBackground(primary: Color, glowIntensity: Float) {
    val inf = androidx.compose.animation.core.rememberInfiniteTransition(label = "horizon")
    val angle by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(18000, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart
        ),
        label = "drift"
    )
    val intensity = (glowIntensity * 2.6f).coerceIn(0.38f, 0.85f)
    val secondary = Color(0xFF8B5CF6)
    Canvas(modifier = Modifier.fillMaxSize().clipToBounds()) {
        val w = size.width; val h = size.height
        scale(scaleX = 1.45f, scaleY = 1.45f, pivot = androidx.compose.ui.geometry.Offset(w * 0.5f, h)) {
            val pCenter = androidx.compose.ui.geometry.Offset(w * (0.45f + 0.08f * kotlin.math.cos(angle)), h * 0.78f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to primary.copy(alpha = 0.55f * intensity),
                    0.45f to primary.copy(alpha = 0.22f * intensity),
                    1.0f to Color.Transparent,
                    center = pCenter, radius = h * 0.68f
                ),
                radius = h * 0.68f, center = pCenter
            )
            val coreCenter = androidx.compose.ui.geometry.Offset(w * (0.58f + 0.10f * kotlin.math.sin(angle)), h * 1.03f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to Color.White.copy(alpha = 0.85f * intensity),
                    0.22f to secondary.copy(alpha = 0.55f * intensity),
                    0.55f to primary.copy(alpha = 0.18f * intensity),
                    1.0f to Color.Transparent,
                    center = coreCenter, radius = w * 0.72f
                ),
                radius = w * 0.72f, center = coreCenter
            )
        }
    }
}
@Composable
fun GlassyPillButton(selected: Boolean, accentColor: Color, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (selected) accentColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f), label = "gbg")
    val br = Brush.verticalGradient(if (selected) listOf(accentColor.copy(alpha = 0.72f), accentColor.copy(alpha = 0.20f)) else listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f)))
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50), color = bg, border = BorderStroke(1.dp, br)) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp), content = content)
    }
}

@Composable
fun GlassyComposerBar(text: String, onTextChange: (String) -> Unit, accentColor: Color, hint: String, isListening: Boolean, onAttach: () -> Unit, onMic: () -> Unit, onSend: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xAA14161D),
        border = BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            androidx.compose.foundation.text.BasicTextField(
                value = text, onValueChange = onTextChange,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(accentColor), maxLines = 4, modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner -> if (text.isEmpty()) Text(hint, color = Color.White.copy(alpha = 0.45f), fontSize = 15.sp); inner() }
            )
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onAttach, modifier = Modifier.size(32.dp)) { Icon(androidx.compose.material.icons.Icons.Rounded.Add, contentDescription = "Attach", tint = Color.White.copy(0.85f)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onMic, modifier = Modifier.size(32.dp)) { Icon(if (isListening) androidx.compose.material.icons.Icons.Rounded.GraphicEq else androidx.compose.material.icons.Icons.Rounded.Mic, contentDescription = "Voice", tint = if (isListening) accentColor else Color.White.copy(0.85f)) }
                    Surface(onClick = onSend, shape = CircleShape, color = accentColor, modifier = Modifier.size(34.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = Color.Black, modifier = Modifier.size(17.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
fun ParamStepperCard(label: String, valueText: String, accentColor: Color, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    ObsidianCard(modifier = modifier, radius = 14.dp) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            Text(valueText, style = ObsidianTheme.Mono.copy(fontWeight = FontWeight.Bold), color = accentColor)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Surface(onClick = onMinus, shape = CircleShape, color = ObsidianTheme.Pill, modifier = Modifier.size(28.dp)) { Box(contentAlignment = Alignment.Center) { Text("−", color = Color.White) } }
            Box(modifier = Modifier.weight(1f).padding(horizontal = 8.dp).height(3.dp).background(accentColor.copy(alpha = 0.45f), RoundedCornerShape(2.dp)))
            Surface(onClick = onPlus, shape = CircleShape, color = ObsidianTheme.Pill, modifier = Modifier.size(28.dp)) { Box(contentAlignment = Alignment.Center) { Text("+", color = Color.White) } }
        }
    }
}
