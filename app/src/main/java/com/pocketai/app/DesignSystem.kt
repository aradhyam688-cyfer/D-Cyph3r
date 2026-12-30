package com.pocketai.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ObsidianTheme {
    val Bg = Color(0xFF08070D)
    val Card = Color(0xD9121019)
    val Pill = Color(0xFF1A1726)
    val TextPrimary = Color(0xFFF5F3FA)
    val Muted = Color(0xFFA6A1B2)
    val Purple = Color(0xFFA855F7)
    val Cyan = Color(0xFF22D3EE)
    val Pink = Color(0xFFEC4899)
    val Orange = Color(0xFFF97316)
    val TopLitBorder = Brush.verticalGradient(listOf(Color(0x30FFFFFF), Color(0x08FFFFFF)))
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")
    var driftSpeed by mutableStateOf(1f)
    var glassAlpha by mutableStateOf(0.85f)
    var borderAlpha by mutableStateOf(0.20f)
    var secondaryHex by mutableStateOf(0xFF22D3EEL)
    var ambientCardGlow by mutableStateOf(true)
    var hudAlpha by mutableStateOf(0.92f)
    var hudGlow by mutableStateOf(0.65f)
    var hudBorder by mutableStateOf(0.35f)
    var hudC1 by mutableStateOf(0xFFA855F7L)
    var hudC2 by mutableStateOf(0xFFEC4899L)
    private var loaded = false
    fun loadPrefs(ctx: android.content.Context) {
        if (loaded) return; loaded = true
        val sp = ctx.getSharedPreferences("pocketai_ui", 0)
        driftSpeed = sp.getFloat("drift", 1f)
        glassAlpha = sp.getFloat("glass", 0.85f)
        borderAlpha = sp.getFloat("border", 0.20f)
        secondaryHex = sp.getLong("secHex", 0xFF22D3EEL)
        ambientCardGlow = sp.getBoolean("cardGlow", true)
        hudAlpha = sp.getFloat("hudAlpha", 0.92f); hudGlow = sp.getFloat("hudGlow", 0.65f)
        hudBorder = sp.getFloat("hudBorder", 0.35f); hudC1 = sp.getLong("hudC1", 0xFFA855F7L); hudC2 = sp.getLong("hudC2", 0xFFEC4899L)
    }
    fun savePrefs(ctx: android.content.Context) {
        ctx.getSharedPreferences("pocketai_ui", 0).edit()
            .putFloat("drift", driftSpeed).putFloat("glass", glassAlpha)
            .putFloat("border", borderAlpha).putLong("secHex", secondaryHex)
            .putBoolean("cardGlow", ambientCardGlow).putFloat("hudAlpha", hudAlpha).putFloat("hudGlow", hudGlow).putFloat("hudBorder", hudBorder).putLong("hudC1", hudC1).putLong("hudC2", hudC2).apply()
    }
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
    radius: Dp = 20.dp,
    bg: Color = ObsidianTheme.Card,
    borderBrush: Brush = ObsidianTheme.TopLitBorder,
    glowColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val effBg = if (bg == ObsidianTheme.Card) bg.copy(alpha = ObsidianTheme.glassAlpha) else bg
    val effBorder = if (borderBrush == ObsidianTheme.TopLitBorder) Brush.verticalGradient(listOf(Color.White.copy(alpha = ObsidianTheme.borderAlpha), Color.White.copy(alpha = 0.04f))) else borderBrush
    val glowMod = if (glowColor != null && ObsidianTheme.ambientCardGlow) modifier.drawBehind {
        drawRect(Brush.radialGradient(listOf(glowColor.copy(alpha = 0.22f), Color.Transparent), center = Offset(size.width * 0.5f, size.height * 0.95f), radius = size.maxDimension * 0.85f))
    } else modifier
    Surface(color = effBg, shape = RoundedCornerShape(radius), border = BorderStroke(1.dp, effBorder), modifier = glowMod.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun MiniSparkline(values: List<Float>, lineColor: Color, modifier: Modifier = Modifier) {
    val pts = if (values.size >= 2) values else listOf(0.35f, 0.52f, 0.44f, 0.68f, 0.58f, 0.72f)
    Canvas(modifier = modifier.fillMaxWidth().height(42.dp)) {
        val maxV = (pts.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val minV = pts.minOrNull() ?: 0f
        val span = (maxV - minV).coerceAtLeast(1f)
        val stepX = size.width / (pts.size - 1).coerceAtLeast(1)
        val path = Path(); val fill = Path()
        pts.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - ((v - minV) / span) * (size.height * 0.78f) - size.height * 0.1f
            if (i == 0) { path.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y) }
            else {
                val px = (i - 1) * stepX
                val py = size.height - ((pts[i - 1] - minV) / span) * (size.height * 0.78f) - size.height * 0.1f
                val cx = (px + x) * 0.5f
                path.cubicTo(cx, py, cx, y, x, y); fill.cubicTo(cx, py, cx, y, x, y)
            }
        }
        fill.lineTo(size.width, size.height); fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.36f), Color.Transparent)))
        drawPath(path, lineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun NeonToggle(checked: Boolean, accentColor: Color, onCheckedChange: (Boolean) -> Unit) {
    val track by animateColorAsState(if (checked) accentColor else Color(0xFF2B2838), label = "nt")
    val off by animateDpAsState(if (checked) 20.dp else 2.dp, label = "no")
    Box(
        modifier = Modifier.width(44.dp).height(26.dp).clip(CircleShape).background(track)
            .border(1.dp, if (checked) Color.White.copy(alpha = 0.35f) else Color(0x22FFFFFF), CircleShape)
            .clickable { onCheckedChange(!checked) }.padding(2.dp)
    ) {
        Box(modifier = Modifier.offset(x = off).size(20.dp).background(Color.White, CircleShape))
    }
}

@Composable
fun CircularKeyGauge(active: Int, total: Int, accent: Color, size: Dp = 92.dp, label: String = "active") {
    val frac = if (total <= 0) 0f else (active.toFloat() / total).coerceIn(0f, 1f)
    val animFrac by animateFloatAsState(frac, tween(700), label = "gauge")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(size)) {
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val st = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            drawArc(color = Color(0x22FFFFFF), startAngle = -90f, sweepAngle = 360f, useCenter = false, style = st)
            if (animFrac > 0f) {
                drawArc(Brush.sweepGradient(listOf(accent, ObsidianTheme.Cyan, ObsidianTheme.Pink, accent)), startAngle = -90f, sweepAngle = 360f * animFrac, useCenter = false, style = st)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$active/$total", style = ObsidianTheme.Mono.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = ObsidianTheme.TextPrimary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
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
        ObsidianCard(modifier = Modifier.weight(1f).clickable { open = !open }, radius = 16.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(version, style = ObsidianTheme.Mono.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = ObsidianTheme.TextPrimary)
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
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { ObsidianTheme.loadPrefs(ctx) }
    val dur = (18000 / ObsidianTheme.driftSpeed.coerceIn(0.5f, 2.5f)).toInt()
    val angle by key(dur) {
        val inf = rememberInfiniteTransition(label = "horizon")
        inf.animateFloat(0f, (2.0 * Math.PI).toFloat(), infiniteRepeatable(tween(dur, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    }
    val intensity = (glowIntensity * 2.4f).coerceIn(0.32f, 0.88f)
    Canvas(modifier = Modifier.fillMaxSize().clipToBounds()) {
        val w = size.width; val h = size.height
        scale(scaleX = 1.45f, scaleY = 1.45f, pivot = Offset(w * 0.5f, h)) {
            val pCenter = Offset(w * (0.42f + 0.09f * kotlin.math.cos(angle)), h * 0.78f)
            drawCircle(Brush.radialGradient(0f to primary.copy(alpha = 0.52f * intensity), 0.48f to ObsidianTheme.Pink.copy(alpha = 0.20f * intensity), 1f to Color.Transparent, center = pCenter, radius = h * 0.68f), radius = h * 0.68f, center = pCenter)
            val coreCenter = Offset(w * (0.60f + 0.11f * kotlin.math.sin(angle)), h * 1.02f)
            drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.75f * intensity), 0.24f to Color(ObsidianTheme.secondaryHex).copy(alpha = 0.44f * intensity), 0.55f to ObsidianTheme.Purple.copy(alpha = 0.22f * intensity), 1f to Color.Transparent, center = coreCenter, radius = w * 0.74f), radius = w * 0.74f, center = coreCenter)
        }
    }
}

@Composable
fun GlassyPillButton(selected: Boolean, accentColor: Color, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val bg by animateColorAsState(if (selected) accentColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f), label = "gbg")
    val br = Brush.verticalGradient(if (selected) listOf(accentColor.copy(alpha = 0.72f), accentColor.copy(alpha = 0.20f)) else listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f)))
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50), color = bg, border = BorderStroke(1.dp, br)) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp), content = content)
    }
}

@Composable
fun GlassyComposerBar(text: String, onTextChange: (String) -> Unit, accentColor: Color, hint: String, isListening: Boolean, onAttach: () -> Unit, onMic: () -> Unit, onSend: () -> Unit, hasAttachment: Boolean = false) {
    val canSend = text.isNotBlank() || hasAttachment
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(modifier = Modifier.weight(1f), shape = RoundedCornerShape(28.dp), color = ObsidianTheme.Card, border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder)) {
            Row(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onAttach, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Add, contentDescription = "Attach", tint = Color.White.copy(0.85f), modifier = Modifier.size(20.dp)) }
                androidx.compose.foundation.text.BasicTextField(
                    value = text, onValueChange = onTextChange, textStyle = TextStyle(color = ObsidianTheme.TextPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(accentColor), maxLines = 4, modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    decorationBox = { inner -> if (text.isEmpty()) Text(hint, color = ObsidianTheme.Muted.copy(alpha = 0.7f), fontSize = 15.sp, maxLines = 1); inner() }
                )
                IconButton(onClick = onMic, modifier = Modifier.size(36.dp)) { Icon(Icons.Rounded.Mic, contentDescription = "Mic", tint = if (isListening) accentColor else Color.White.copy(0.8f), modifier = Modifier.size(20.dp)) }
            }
        }
        Surface(
            onClick = { if (canSend) onSend() else onMic() },
            shape = CircleShape,
            color = if (canSend || isListening) accentColor else ObsidianTheme.Pill,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (canSend) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.GraphicEq,
                    contentDescription = if (canSend) "Send" else "Voice",
                    tint = if (canSend || isListening) Color.Black else Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}


@Composable
fun ParamStepperCard(label: String, valueText: String, accentColor: Color, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier) {
    ObsidianCard(modifier = modifier, radius = 16.dp) {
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

private fun normalizeCodeFences(raw: String): String {
    if (raw.contains("```")) return raw
    val lines = raw.lines()
    val out = mutableListOf<String>()
    val buf = mutableListOf<String>()
    fun flush() {
        val nonBlank = buf.count { it.isNotBlank() }
        val looksCode = buf.any { l -> listOf("{", "}", ";", "import ", "package ", "fun ", "def ", "class ").any { l.contains(it) } }
        if (nonBlank >= 2 && looksCode) {
            out.add("```code")
            buf.forEach { out.add(it.removePrefix("    ").removePrefix("\t")) }
            out.add("```")
        } else out.addAll(buf)
        buf.clear()
    }
    for (ln in lines) {
        if (ln.startsWith("    ") || ln.startsWith("\t") || (ln.isBlank() && buf.isNotEmpty())) buf.add(ln)
        else { if (buf.isNotEmpty()) flush(); out.add(ln) }
    }
    if (buf.isNotEmpty()) flush()
    return out.joinToString("\n")
}


data class QuizProg(
    val idx: Int = 0,
    val pickedMap: Map<Int, Int> = emptyMap(),
    val done: Boolean = false,
    val startMs: Long = System.currentTimeMillis(),
    val elapsedSec: Int = 0
)
data class QuizLogItem(val topic: String, val score: Int, val total: Int)

object QuizStateStore {
    val state = mutableStateMapOf<Int, QuizProg>()
    private var loaded = false
    fun ensureLoaded(ctx: android.content.Context) {
        if (loaded) return; loaded = true
        runCatching {
            val jo = org.json.JSONObject(ctx.getSharedPreferences("pocketai_quiz", 0).getString("prog_map", "{}") ?: "{}")
            jo.keys().forEach { k ->
                val o = jo.getJSONObject(k)
                val pm = mutableMapOf<Int, Int>()
                o.optJSONObject("pm")?.let { pjo -> pjo.keys().forEach { pk -> pm[pk.toInt()] = pjo.getInt(pk) } }
                state[k.toInt()] = QuizProg(o.optInt("i", 0), pm, o.optBoolean("d", false), o.optLong("st", System.currentTimeMillis()), o.optInt("el", 0))
            }
        }
    }
    fun saveState(ctx: android.content.Context) {
        runCatching {
            val jo = org.json.JSONObject()
            state.forEach { (k, v) ->
                val pm = org.json.JSONObject(); v.pickedMap.forEach { (qi, pi) -> pm.put(qi.toString(), pi) }
                jo.put(k.toString(), org.json.JSONObject().put("i", v.idx).put("pm", pm).put("d", v.done).put("st", v.startMs).put("el", v.elapsedSec))
            }
            ctx.getSharedPreferences("pocketai_quiz", 0).edit().putString("prog_map", jo.toString()).apply()
        }
    }
    fun record(ctx: android.content.Context, topic: String, score: Int, total: Int) {
        runCatching {
            val sp = ctx.getSharedPreferences("pocketai_quiz", 0)
            val arr = org.json.JSONArray(sp.getString("log", "[]") ?: "[]")
            val next = org.json.JSONArray().put(org.json.JSONObject().put("t", topic).put("s", score).put("n", total))
            for (i in 0 until minOf(arr.length(), 14)) next.put(arr.getJSONObject(i))
            sp.edit().putString("log", next.toString()).apply()
        }
    }
    fun loadLog(ctx: android.content.Context): List<QuizLogItem> = runCatching {
        val arr = org.json.JSONArray(ctx.getSharedPreferences("pocketai_quiz", 0).getString("log", "[]") ?: "[]")
        (0 until arr.length()).map { i -> val o = arr.getJSONObject(i); QuizLogItem(o.optString("t", "Quiz"), o.optInt("s", 0), o.optInt("n", 5)) }
    }.getOrDefault(emptyList())
    fun clearLog(ctx: android.content.Context) { ctx.getSharedPreferences("pocketai_quiz", 0).edit().remove("log").apply() }
}

@Composable
fun AuroraShimmerCard(
    accentColor: Color,
    label: String = "",
    height: Dp = 165.dp,
    shape: Shape = RoundedCornerShape(18.dp),
    headerContent: (@Composable () -> Unit)? = null
) {
    val inf = rememberInfiniteTransition(label = "shimmer")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween((2200 / ObsidianTheme.driftSpeed.coerceAtLeast(0.4f)).toInt(), easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val sec = Color(ObsidianTheme.secondaryHex)
    val rimBorder = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.72f),
            accentColor.copy(alpha = 0.55f),
            Color.White.copy(alpha = 0.14f),
            accentColor.copy(alpha = 0.58f)
        )
    )
    Surface(
        color = Color(0xF2050508),
        shape = shape,
        border = BorderStroke(1.25.dp, rimBorder),
        modifier = Modifier.fillMaxWidth().height(height)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                drawRect(Brush.radialGradient(listOf(accentColor.copy(alpha = 0.44f + 0.12f * pulse), Color.Transparent), center = Offset(w * 0.02f, h * 0.02f), radius = w * 0.38f))
                drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.24f + 0.08f * pulse), accentColor.copy(alpha = 0.22f), Color.Transparent), center = Offset(w * (0.08f + 0.08f * pulse), h * 1.05f), radius = w * 0.42f))
                drawRect(Brush.radialGradient(listOf(sec.copy(alpha = 0.16f), accentColor.copy(alpha = 0.26f + 0.08f * (1f - pulse)), Color.Transparent), center = Offset(w * (0.88f - 0.08f * pulse), h * 1.08f), radius = w * 0.40f))
            }
            if (headerContent != null) Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp)) { headerContent() }
            if (label.isNotBlank()) Text(label, modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = ObsidianTheme.TextPrimary.copy(alpha = 0.94f))
        }
    }
}

private fun cleanQuizMath(t: String): String = t
    .replace("**", "").replace("$", "")
    .replace("^2", "²").replace("^3", "³")
    .replace(" * ", " · ")
    .replace(Regex("(?i)\\bomega\\b"), "ω").replace(Regex("(?i)\\balpha\\b"), "α")
    .replace(Regex("(?i)\\btau\\b"), "τ").replace(Regex("(?i)\\btheta\\b"), "θ")
    .replace(Regex("(?i)\\bpi\\b"), "π").trim()

@Composable
fun InteractiveFlashcardsCard(rawText: String, accentColor: Color) {
    if (rawText.trim().startsWith("[FILE_CARD]")) {
        val parts = rawText.trim().removePrefix("[FILE_CARD]").split("|", limit = 3)
        if (parts.size == 3) { InlineFileDownloadCard(parts[0], parts[1], parts[2], accentColor); return }
    }
    if (rawText.trim().startsWith("[IMG_CARD]")) {
        val u = rawText.trim().removePrefix("[IMG_CARD]").trim()
        if (u.isNotBlank()) { InlineImagePreviewCard(u, accentColor); return }
    }
    if (rawText.trim() == "[CARDS_LOADING]") { AuroraShimmerCard(accentColor, "Building Flashcards..."); return }
    val jsonStr = remember(rawText) { Regex("\\[CARDS_DATA\\]([\\s\\S]*?)\\[/CARDS_DATA\\]").find(rawText)?.groupValues?.get(1)?.trim().orEmpty() }
    val cards = remember(jsonStr) {
        runCatching {
            val arr = org.json.JSONArray(jsonStr)
            (0 until arr.length()).map { i -> val o = arr.getJSONObject(i); o.getString("f") to o.getString("b") }
        }.getOrDefault(emptyList())
    }
    if (cards.isEmpty()) { RichProseBlock(rawText, accentColor, 14); return }
    var idx by remember(jsonStr) { mutableStateOf(0) }
    var flipped by remember(jsonStr, idx) { mutableStateOf(false) }
    val (front, back) = cards[idx]
    ObsidianCard(radius = 20.dp, bg = Color(0x550C0C12), glowColor = accentColor) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Card ${idx + 1} of ${cards.size}", style = MaterialTheme.typography.labelSmall, color = accentColor)
            Text(if (flipped) "ANSWER" else "TAP TO FLIP", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
        }
        Surface(color = if (flipped) accentColor.copy(alpha = 0.14f) else ObsidianTheme.Pill, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, if (flipped) SolidColor(accentColor.copy(alpha = 0.55f)) else ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp).clickable { flipped = !flipped }) {
            Box(modifier = Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
                Text(cleanQuizMath(if (flipped) back else front), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (flipped) FontWeight.Normal else FontWeight.SemiBold), color = ObsidianTheme.TextPrimary)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = idx > 0, onClick = { idx--; flipped = false }, modifier = Modifier.weight(1f)) { Text("Prev") }
            Button(enabled = idx + 1 < cards.size, onClick = { idx++; flipped = false }, modifier = Modifier.weight(1f)) { Text("Next") }
        }
    }
}

@Composable
fun InteractiveQuizCard(rawText: String, accentColor: Color) {
    if (rawText.trim() == "[QUIZ_LOADING]") {
        AuroraShimmerCard(accentColor, "Building AI Quiz...")
        return
    }
    val jsonStr = remember(rawText) { Regex("\\[QUIZ_DATA\\]([\\s\\S]*?)\\[/QUIZ_DATA\\]").find(rawText)?.groupValues?.get(1)?.trim().orEmpty() }
    val items = remember(jsonStr) {
        runCatching {
            val arr = org.json.JSONArray(jsonStr)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val optsArr = o.getJSONArray("opts")
                val opts = (0 until optsArr.length()).map { j -> optsArr.getString(j) }
                listOf(o.getString("q"), o.optInt("ans", 0).toString(), o.optString("exp", ""), o.optString("hint", "")) to opts
            }
        }.getOrDefault(emptyList())
    }
    if (items.isEmpty()) { RichProseBlock(rawText, accentColor, 14); return }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val key = remember(jsonStr) { jsonStr.hashCode() }
    val topic = remember(rawText) {
        Regex("quiz on \\*\\*(.+?)\\*\\*").find(rawText)?.groupValues?.get(1)
            ?.replace(Regex("(?i)^(?:numericals\\s+(?:on|of|about)\\s+)"), "")
            ?.replaceFirstChar { it.uppercase() } ?: "AI Quiz"
    }
    LaunchedEffect(Unit) { QuizStateStore.ensureLoaded(ctx) }
    val prog = QuizStateStore.state[key] ?: QuizProg()
    val idx = prog.idx.coerceIn(0, items.lastIndex)
    val picked = prog.pickedMap[idx]
    val done = prog.done
    val score = items.indices.count { qi -> prog.pickedMap[qi] == (items[qi].first[1].toIntOrNull() ?: 0) }
    var showFormula by remember(idx) { mutableStateOf(false) }
    fun upd(fn: (QuizProg) -> QuizProg) { QuizStateStore.state[key] = fn(QuizStateStore.state[key] ?: QuizProg()); QuizStateStore.saveState(ctx) }

    val glassBg = Color(0x550C0C12).copy(alpha = (ObsidianTheme.glassAlpha * 0.55f).coerceIn(0.28f, 0.72f))
    val glassBorder = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), accentColor.copy(alpha = 0.28f)))

    ObsidianCard(radius = 20.dp, bg = glassBg, borderBrush = glassBorder, glowColor = accentColor) {
        if (done) {
            val pct = (score * 100) / items.size.coerceAtLeast(1)
            val wrong = items.size - score
            val el = prog.elapsedSec.coerceAtLeast(1)
            val elTxt = if (el >= 60) "${el / 60}m ${el % 60}s" else "${el}s"
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Quiz Complete", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = ObsidianTheme.TextPrimary)
                    Text("${items.size} Questions Complete", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                }
                CircularKeyGauge(score, items.size, accentColor, size = 108.dp, label = "$pct% SCORE")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Triple("✓ $score Correct", Color(0xFF4ADE80), Color(0x224ADE80)), Triple("✕ $wrong Wrong", Color(0xFFEF4444), Color(0x22EF4444)), Triple("⏱ $elTxt", ObsidianTheme.TextPrimary, Color(0x22FFFFFF))).forEach { (t, tc, bc) ->
                        Surface(color = bc, shape = RoundedCornerShape(50), border = BorderStroke(1.dp, tc.copy(alpha = 0.35f)), modifier = Modifier.weight(1f)) {
                            Text(t, modifier = Modifier.padding(vertical = 6.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = tc, maxLines = 1)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    items.indices.forEach { qi ->
                        val ansI = items[qi].first[1].toIntOrNull() ?: 0
                        val pkI = prog.pickedMap[qi]
                        val ok = pkI != null && pkI == ansI
                        val dotCol = if (pkI == null) ObsidianTheme.Muted else if (ok) Color(0xFF4ADE80) else Color(0xFFEF4444)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { upd { it.copy(done = false, idx = qi) } }) {
                            Box(modifier = Modifier.size(26.dp).background(dotCol.copy(alpha = 0.22f), CircleShape).border(1.dp, dotCol, CircleShape), contentAlignment = Alignment.Center) {
                                Text(if (pkI == null) "•" else if (ok) "✓" else "✕", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = dotCol)
                            }
                            Text("${qi + 1}", style = ObsidianTheme.Mono.copy(fontSize = 10.sp), color = ObsidianTheme.Muted)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(onClick = { upd { it.copy(done = false, idx = 0) } }, shape = RoundedCornerShape(14.dp), color = Color(0x24FFFFFF), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.weight(1f).height(42.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("Review", style = MaterialTheme.typography.labelLarge, color = ObsidianTheme.TextPrimary) }
                    }
                    Surface(onClick = { upd { QuizProg() } }, shape = RoundedCornerShape(14.dp), color = accentColor, modifier = Modifier.weight(1f).height(42.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("Retry Quiz", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = Color.White) }
                    }
                }
            }
        } else {
            val (meta, opts) = items[idx]
            val qText = cleanQuizMath(meta[0]); val ansIdx = meta[1].toIntOrNull() ?: 0; val expText = meta[2]; val hintText = meta.getOrNull(3).orEmpty()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Surface(color = Color(0x28FFFFFF), shape = RoundedCornerShape(50), border = BorderStroke(1.dp, Color(0x28FFFFFF))) {
                    Text(topic.take(28), modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.TextPrimary, maxLines = 1)
                }
                Row(modifier = Modifier.weight(1f).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    items.indices.forEach { si ->
                        Box(modifier = Modifier.weight(1f).height(4.dp).background(if (si <= idx) accentColor else Color(0x28FFFFFF), RoundedCornerShape(2.dp)))
                    }
                }
                Text("Q ${idx + 1}/${items.size}", style = ObsidianTheme.Mono.copy(fontSize = 11.sp), color = ObsidianTheme.Muted)
            }
            Text(qText, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = ObsidianTheme.TextPrimary)
            val shownExp = expText.ifBlank { "Correct answer: ${'A' + ansIdx}. ${opts.getOrNull(ansIdx).orEmpty()}" }
            if (picked == null && hintText.isNotBlank()) {
                Surface(onClick = { showFormula = !showFormula }, shape = RoundedCornerShape(10.dp), color = Color(0x20FFFFFF), border = BorderStroke(1.dp, Color(0x26FFFFFF))) {
                    Text(if (showFormula) "▾ Hide Formula / Hint" else "▸ Show Formula / Hint", modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                }
                if (showFormula) {
                    Surface(color = Color(0x361A1726), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth()) {
                        Text(cleanQuizMath(hintText), modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1D5DB))
                    }
                }
            }
            if (picked != null) {
                Surface(color = Color(0x361A1726), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth()) {
                    Text(cleanQuizMath(shownExp), modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1D5DB))
                }
            }
            opts.forEachIndexed { oi, opt ->
                val isPick = picked == oi; val isAns = oi == ansIdx
                val bg = when { picked == null -> Color(0x381A1726); isAns -> Color(0x2E4ADE80); isPick -> Color(0x2EEF4444); else -> Color(0x281A1726) }
                val badgeCol = when { picked == null -> ObsidianTheme.Muted; isAns -> Color(0xFF4ADE80); isPick -> Color(0xFFEF4444); else -> ObsidianTheme.Muted }
                val br = when { picked == null -> ObsidianTheme.TopLitBorder; isAns -> SolidColor(Color(0xFF4ADE80)); isPick -> SolidColor(Color(0xFFEF4444)); else -> ObsidianTheme.TopLitBorder }
                Surface(color = bg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, br), modifier = Modifier.fillMaxWidth().clickable(enabled = picked == null) { upd { it.copy(pickedMap = it.pickedMap + (idx to oi)) } }) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(modifier = Modifier.size(24.dp).background(badgeCol.copy(alpha = 0.22f), CircleShape).border(1.dp, badgeCol.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) {
                            Text("${'A' + oi}", style = ObsidianTheme.Mono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = if (picked != null && isAns) Color(0xFF4ADE80) else ObsidianTheme.TextPrimary)
                        }
                        Text(cleanQuizMath(opt), style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.TextPrimary, modifier = Modifier.weight(1f))
                        if (picked != null && isAns) Text("✓", color = Color(0xFF4ADE80), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(onClick = { if (idx > 0) upd { it.copy(idx = it.idx - 1) } }, shape = RoundedCornerShape(12.dp), color = Color(0x20FFFFFF), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.weight(1f).height(38.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("Previous", style = MaterialTheme.typography.labelMedium, color = if (idx > 0) ObsidianTheme.TextPrimary else ObsidianTheme.Muted) }
                }
                Surface(onClick = {
                    if (idx + 1 < items.size) upd { it.copy(idx = it.idx + 1) }
                    else {
                        val elSec = ((System.currentTimeMillis() - prog.startMs) / 1000L).toInt().coerceAtLeast(1)
                        upd { it.copy(done = true, elapsedSec = elSec) }
                        QuizStateStore.record(ctx, topic, score, items.size)
                    }
                }, shape = RoundedCornerShape(12.dp), color = accentColor, modifier = Modifier.weight(1f).height(38.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text(if (idx + 1 < items.size) "Next Question" else "View Score", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White) }
                }
            }
        }
    }
}

@Composable
fun InlineFileDownloadCard(name: String, mime: String, uriStr: String, accentColor: Color) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ext = name.substringAfterLast('.', "file").uppercase()
    val badgeColor = when (ext) {
        "PDF" -> Color(0xFFEF4444)
        "CSV" -> Color(0xFF4ADE80)
        "HTML", "PPT", "PPTX" -> Color(0xFFF97316)
        "MD", "TXT" -> ObsidianTheme.Cyan
        else -> accentColor
    }
    Surface(
        color = Color(0xD813101C),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(color = badgeColor.copy(alpha = 0.2f), shape = RoundedCornerShape(10.dp)) {
                Text(ext.take(4), modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), style = ObsidianTheme.Mono.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp), color = badgeColor)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold), color = ObsidianTheme.TextPrimary, maxLines = 1)
                Text("Saved in Downloads/D-Cyph3r", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            }
            TextButton(onClick = {
                runCatching {
                    val u = android.net.Uri.parse(uriStr)
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(android.content.Intent.createChooser(intent, "Open $name"))
                }
            }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Open", color = accentColor) }
            IconButton(onClick = {
                runCatching {
                    val u = android.net.Uri.parse(uriStr)
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType(mime).putExtra(android.content.Intent.EXTRA_STREAM, u).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    ctx.startActivity(android.content.Intent.createChooser(share, "Share $name"))
                }
            }, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(16.dp)) }
        }
    }
}

@Composable
fun InlineImagePreviewCard(uriStr: String, accentColor: Color) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uriStr) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val u = android.net.Uri.parse(uriStr)
                ctx.contentResolver.openInputStream(u)?.use { st ->
                    android.graphics.BitmapFactory.decodeStream(st)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianTheme.Card,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (bmp != null) {
                androidx.compose.foundation.Image(
                    bitmap = bmp!!,
                    contentDescription = "Attachment",
                    contentScale = androidx.compose.ui.layout.ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    runCatching {
                        val u = android.net.Uri.parse(uriStr)
                        val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType("image/*").putExtra(android.content.Intent.EXTRA_STREAM, u).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(android.content.Intent.createChooser(share, "Share Image"))
                    }
                }) { Text("Share Image", color = accentColor) }
            }
        }
    }
}

@Composable
fun FormattedMessageView(rawText: String, accentColor: Color, fontSizeSp: Int) {
    if (rawText.trim() == "[CARDS_LOADING]" || rawText.contains("[CARDS_DATA]")) { InteractiveFlashcardsCard(rawText, accentColor); return }
    if (rawText.trim() == "[QUIZ_LOADING]" || rawText.contains("[QUIZ_DATA]")) {
        val intro = rawText.substringBefore("[QUIZ_DATA]").trim()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (intro.isNotBlank() && intro != "[QUIZ_LOADING]") RichProseBlock(intro, accentColor, fontSizeSp)
            InteractiveQuizCard(rawText, accentColor)
        }
        return
    }
    val normText = remember(rawText) {
        val base = if (rawText.contains("    ") && !rawText.contains("```")) normalizeCodeFences(rawText) else rawText
        if (Regex("```").findAll(base).count() % 2 == 1) "$base\n```" else base
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val fenceRe = remember { Regex("```([a-zA-Z0-9_+.-]*)\\s*\\n([\\s\\S]*?)```") }
    val matches = remember(rawText) { fenceRe.findAll(normText).toList() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        var cursor = 0
        for (m in matches) {
            val prose = normText.substring(cursor, m.range.first).trim()
            if (prose.isNotBlank()) RichProseBlock(prose, accentColor, fontSizeSp)
            val lang = m.groupValues[1].removePrefix("lang-").ifBlank { "code" }
            val code = m.groupValues[2].trimEnd()
            Surface(color = ObsidianTheme.Bg, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(modifier = Modifier.fillMaxWidth().background(ObsidianTheme.Pill).padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(lang, style = ObsidianTheme.Mono.copy(fontSize = 11.sp), color = accentColor)
                        TextButton(onClick = {
                            (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                                .setPrimaryClip(android.content.ClipData.newPlainText("D-Cyph3r Code", code))
                            android.widget.Toast.makeText(ctx, "Code copied!", android.widget.Toast.LENGTH_SHORT).show()
                        }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(24.dp)) {
                            Text("Copy", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                    SelectionContainer {
                        Text(code, style = ObsidianTheme.Mono.copy(fontSize = 12.sp), color = Color(0xFFE2E8F0), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp))
                    }
                }
            }
            cursor = m.range.last + 1
        }
        val tail = normText.substring(cursor).trim()
        if (tail.isNotBlank()) RichProseBlock(tail, accentColor, fontSizeSp)
    }
}

@Composable
private fun RichProseBlock(text: String, accentColor: Color, fontSizeSp: Int) {
    val styled = remember(text, accentColor) {
        buildAnnotatedString {
            var cleanT = text.replace("\\[", "").replace("\\]", "").replace("\\(", "").replace("\\)", "").replace("\\times", "×").replace("\\cdot", "·"); repeat(2) { cleanT = cleanT.replace(Regex("\\frac\\{([^}]*)\\}\\{([^}]*)\\}"), "($1)/($2)") }; val lines = cleanT.lines()
            lines.forEachIndexed { li, rawLine ->
                val line = when {
                    rawLine.startsWith("### ") -> rawLine.drop(4)
                    rawLine.startsWith("## ") -> rawLine.drop(3)
                    rawLine.startsWith("# ") -> rawLine.drop(2)
                    rawLine.startsWith("- ") || rawLine.startsWith("* ") -> "• " + rawLine.drop(2)
                    else -> rawLine
                }
                val isHead = rawLine.startsWith("#")
                if (isHead) withStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Bold)) { append(line) }
                else {
                    val tokRe = Regex("(\\*\\*[^*]+\\*\\*|\\*[^*\\n]+\\*|`[^`]+`)")
                    var idx = 0
                    for (t in tokRe.findAll(line)) {
                        if (t.range.first > idx) append(line.substring(idx, t.range.first))
                        val v = t.value
                        if (v.startsWith("**")) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) { append(v.drop(2).dropLast(2)) }
                        else if (v.startsWith("*")) withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, color = Color.White)) { append(v.drop(1).dropLast(1)) }
                        else withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x28FFFFFF), color = ObsidianTheme.Cyan)) { append(v.drop(1).dropLast(1)) }
                        idx = t.range.last + 1
                    }
                    if (idx < line.length) append(line.substring(idx))
                }
                if (li < lines.lastIndex) append("\n")
            }
        }
    }
    SelectionContainer {
        Text(styled, color = ObsidianTheme.TextPrimary, fontSize = fontSizeSp.sp)
    }
}

@Composable
fun ClaudeSparkSymbol(
    accentColor: Color,
    active: Boolean = true,
    size: Dp = 20.dp
) {
    val inf = rememberInfiniteTransition(label = "claude_spark")
    val rot by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "spark_rot"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "spark_pulse"
    )
    val sec = Color(ObsidianTheme.secondaryHex)
    val warm = Color(0xFFFF8F6B)
    Canvas(modifier = Modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val maxR = this.size.minDimension * 0.46f * (if (active) pulse else 0.92f)
        val angleOff = if (active) rot else 0f
        val brush = Brush.sweepGradient(
            colors = listOf(accentColor, warm, sec, Color.White.copy(alpha = 0.92f), accentColor),
            center = Offset(cx, cy)
        )
        val rays = 8
        for (i in 0 until rays) {
            val rad = Math.toRadians((angleOff + i * (360f / rays)).toDouble())
            val r = if (i % 2 == 0) maxR else maxR * 0.66f
            val ex = cx + (kotlin.math.cos(rad) * r).toFloat()
            val ey = cy + (kotlin.math.sin(rad) * r).toFloat()
            drawLine(
                brush = brush,
                start = Offset(cx, cy),
                end = Offset(ex, ey),
                strokeWidth = (this.size.minDimension * (if (i % 2 == 0) 0.14f else 0.10f)).coerceAtLeast(1.8f),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
        drawCircle(color = Color.White.copy(alpha = if (active) 0.95f else 0.6f), radius = this.size.minDimension * 0.11f, center = Offset(cx, cy))
    }
}

@Composable
fun ModelGoalCard(
    task: AgentTask,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    var expanded by remember(task.id) { mutableStateOf(true) }
    val isRunning = task.status == TaskStatus.RUNNING
    val isDone = task.status == TaskStatus.COMPLETED
    val isPaused = task.status == TaskStatus.PAUSED
    val isFail = task.status == TaskStatus.FAILED || task.status == TaskStatus.CANCELLED
    val total = task.plan.size.coerceAtLeast(1)
    val doneCount = if (isDone) total else task.currentStepIndex.coerceIn(0, total)
    val progress = (doneCount.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val animProg by animateFloatAsState(progress, tween(380, easing = FastOutSlowInEasing), label = "goal_prog")
    val borderBrush = if (isRunning) {
        Brush.linearGradient(listOf(accentColor.copy(alpha = 0.7f), Color.White.copy(alpha = 0.25f), Color(ObsidianTheme.secondaryHex).copy(alpha = 0.55f)))
    } else {
        ObsidianTheme.TopLitBorder
    }

    Surface(
        color = Color(0xD80D0B14),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderBrush),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    isRunning -> ClaudeSparkSymbol(accentColor = accentColor, active = true, size = 22.dp)
                    isDone -> Icon(Icons.Rounded.CheckCircle, contentDescription = "Done", tint = Color(0xFF4ADE80), modifier = Modifier.size(20.dp))
                    isPaused -> Icon(Icons.Rounded.PauseCircle, contentDescription = "Paused", tint = Color(0xFFFBBF24), modifier = Modifier.size(20.dp))
                    isFail -> Icon(Icons.Rounded.Cancel, contentDescription = "Stopped", tint = Color(0xFFEF4444), modifier = Modifier.size(20.dp))
                    else -> ClaudeSparkSymbol(accentColor = accentColor, active = false, size = 20.dp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.objective.ifBlank { task.originalInstruction },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = ObsidianTheme.TextPrimary,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isDone -> "Completed all $total steps"
                            isPaused -> "Paused at step ${(task.currentStepIndex + 1).coerceAtMost(total)}"
                            isFail -> "Stopped • $doneCount/$total done"
                            else -> "Working • Step ${(task.currentStepIndex + 1).coerceAtMost(total)} of $total"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ObsidianTheme.Muted
                    )
                }
                Surface(color = Color(0x1FFFFFFF), shape = RoundedCornerShape(50)) {
                    Text("$doneCount/$total", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = ObsidianTheme.Mono.copy(fontSize = 11.sp), color = if (isDone) Color(0xFF4ADE80) else ObsidianTheme.TextPrimary)
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle steps",
                    tint = ObsidianTheme.Muted,
                    modifier = Modifier.size(18.dp)
                )
            }
            Box(modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x22FFFFFF))) {
                Box(modifier = Modifier.fillMaxWidth(animProg).fillMaxHeight().background(Brush.horizontalGradient(listOf(accentColor, Color(ObsidianTheme.secondaryHex))), RoundedCornerShape(2.dp)))
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
                    task.plan.forEachIndexed { idx, step ->
                        val stepDone = isDone || idx < task.currentStepIndex
                        val stepActive = isRunning && idx == task.currentStepIndex
                        val actionName = step.action.name.lowercase().replace("_", " ").replaceFirstChar { it.uppercase() }
                        val stepLabel = if (step.target.isNotBlank()) "$actionName · ${step.target}" else actionName
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                                when {
                                    stepDone -> Icon(Icons.Rounded.Check, contentDescription = null, tint = Color(0xFF4ADE80), modifier = Modifier.size(14.dp))
                                    stepActive -> ClaudeSparkSymbol(accentColor = accentColor, active = true, size = 14.dp)
                                    else -> Box(modifier = Modifier.size(6.dp).background(Color(0x45FFFFFF), CircleShape))
                                }
                            }
                            Text(
                                text = stepLabel,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (stepActive) FontWeight.SemiBold else FontWeight.Normal),
                                color = when {
                                    stepActive -> ObsidianTheme.TextPrimary
                                    stepDone -> Color(0xFFB5B5C2)
                                    else -> ObsidianTheme.Muted
                                },
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
