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
fun CircularKeyGauge(active: Int, total: Int, accent: Color, size: Dp = 92.dp) {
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
fun GlassyComposerBar(text: String, onTextChange: (String) -> Unit, accentColor: Color, hint: String, isListening: Boolean, onAttach: () -> Unit, onMic: () -> Unit, onSend: () -> Unit) {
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
            onClick = { if (text.isNotBlank()) onSend() else onMic() },
            shape = CircleShape,
            color = if (text.isNotBlank() || isListening) accentColor else ObsidianTheme.Pill,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (text.isNotBlank()) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.GraphicEq,
                    contentDescription = if (text.isNotBlank()) "Send" else "Voice",
                    tint = if (text.isNotBlank() || isListening) Color.Black else Color.White,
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


data class QuizProg(val idx: Int = 0, val picked: Int? = null, val score: Int = 0, val done: Boolean = false)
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
                val pk = if (o.has("p") && !o.isNull("p")) o.getInt("p") else null
                state[k.toInt()] = QuizProg(o.optInt("i", 0), pk, o.optInt("s", 0), o.optBoolean("d", false))
            }
        }
    }
    fun saveState(ctx: android.content.Context) {
        runCatching {
            val jo = org.json.JSONObject()
            state.forEach { (k, v) ->
                val o = org.json.JSONObject().put("i", v.idx).put("s", v.score).put("d", v.done)
                if (v.picked != null) o.put("p", v.picked)
                jo.put(k.toString(), o)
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
fun AuroraShimmerCard(accentColor: Color, label: String = "", height: Dp = 165.dp) {
    val inf = rememberInfiniteTransition(label = "shimmer")
    val shift by inf.animateFloat(-0.15f, 1.15f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sx")
    val sec = Color(ObsidianTheme.secondaryHex)
    Surface(color = ObsidianTheme.Bg, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth().height(height)) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width; val h = size.height
                drawRect(Brush.radialGradient(listOf(ObsidianTheme.Cyan.copy(alpha = 0.45f), Color.Transparent), center = Offset(w * (0.15f + 0.35f * shift), h * 0.85f), radius = w * 0.72f))
                drawRect(Brush.radialGradient(listOf(ObsidianTheme.Purple.copy(alpha = 0.52f), Color.Transparent), center = Offset(w * (0.55f - 0.25f * shift), h * 0.65f), radius = w * 0.75f))
                drawRect(Brush.radialGradient(listOf(accentColor.copy(alpha = 0.55f), sec.copy(alpha = 0.28f), Color.Transparent), center = Offset(w * (0.85f - 0.4f * shift), h * 0.90f), radius = w * 0.78f))
                drawRect(Brush.radialGradient(listOf(ObsidianTheme.Pink.copy(alpha = 0.32f), Color.Transparent), center = Offset(w * shift, h * 0.20f), radius = w * 0.58f))
            }
            if (label.isNotBlank()) Text(label, modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = ObsidianTheme.TextPrimary.copy(alpha = 0.92f))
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
    ObsidianCard(radius = 20.dp, bg = ObsidianTheme.Bg, glowColor = accentColor) {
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
                listOf(o.getString("q"), o.optInt("ans", 0).toString(), o.optString("exp", "")) to opts
            }
        }.getOrDefault(emptyList())
    }
    if (items.isEmpty()) { RichProseBlock(rawText, accentColor, 14); return }

    val ctx = androidx.compose.ui.platform.LocalContext.current
    val key = remember(jsonStr) { jsonStr.hashCode() }
    val topic = remember(rawText) { Regex("quiz on \\*\\*(.+?)\\*\\*").find(rawText)?.groupValues?.get(1) ?: "AI Quiz" }
    LaunchedEffect(Unit) { QuizStateStore.ensureLoaded(ctx) }
    val prog = QuizStateStore.state[key] ?: QuizProg()
    val idx = prog.idx; val picked = prog.picked; val score = prog.score; val done = prog.done
    fun upd(fn: (QuizProg) -> QuizProg) { QuizStateStore.state[key] = fn(QuizStateStore.state[key] ?: QuizProg()); QuizStateStore.saveState(ctx) }

    ObsidianCard(radius = 20.dp, bg = ObsidianTheme.Bg, glowColor = accentColor) {
        if (done) {
            val pct = (score * 100) / items.size.coerceAtLeast(1)
            val badge = when { pct >= 80 -> "Mastered"; pct >= 50 -> "Good Run"; else -> "Keep Practicing" }
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quiz Complete", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = ObsidianTheme.TextPrimary)
                CircularKeyGauge(score, items.size, accentColor, size = 84.dp)
                Surface(color = accentColor.copy(alpha = 0.16f), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))) {
                    Text("$pct% • $badge", modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = accentColor)
                }
                Button(onClick = { upd { QuizProg() } }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) { Text("Retry Quiz") }
            }
        } else {
            val (meta, opts) = items[idx]
            val qText = meta[0]; val ansIdx = meta[1].toIntOrNull() ?: 0; val expText = meta[2]
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Question ${idx + 1} of ${items.size}", style = MaterialTheme.typography.labelSmall, color = accentColor)
                Text("$score pts", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
            }
            LinearProgressIndicator(progress = { (idx + 1f) / items.size }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)), color = accentColor, trackColor = Color(0x22FFFFFF))
            Text(qText, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = ObsidianTheme.TextPrimary)
            opts.forEachIndexed { oi, opt ->
                val isPick = picked == oi; val isAns = oi == ansIdx
                val bg = when { picked == null -> ObsidianTheme.Pill; isAns -> Color(0x2B4ADE80); isPick -> Color(0x2BEF4444); else -> ObsidianTheme.Pill }
                val badgeCol = when { picked == null -> accentColor; isAns -> Color(0xFF4ADE80); isPick -> Color(0xFFEF4444); else -> ObsidianTheme.Muted }
                val br = when { picked == null -> ObsidianTheme.TopLitBorder; isAns -> Brush.linearGradient(listOf(Color(0xFF4ADE80), Color(0xFF4ADE80))); isPick -> Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFEF4444))); else -> ObsidianTheme.TopLitBorder }
                Surface(color = bg, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, br), modifier = Modifier.fillMaxWidth().clickable(enabled = picked == null) { upd { it.copy(picked = oi, score = if (oi == ansIdx) it.score + 1 else it.score) } }) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(modifier = Modifier.size(24.dp).background(badgeCol.copy(alpha = 0.20f), CircleShape).border(1.dp, badgeCol.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                            Text("${'A' + oi}", style = ObsidianTheme.Mono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold), color = badgeCol)
                        }
                        Text(cleanQuizMath(opt), style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.TextPrimary, modifier = Modifier.weight(1f))
                    }
                }
            }
            if (picked != null) {
                val shownExp = expText.ifBlank { "Correct answer: ${'A' + ansIdx}. ${opts.getOrNull(ansIdx).orEmpty()}" }
                Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth()) { Text(cleanQuizMath(shownExp), modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1D5DB)) }
                Button(onClick = { if (idx + 1 < items.size) upd { it.copy(idx = it.idx + 1, picked = null) } else { upd { it.copy(done = true) }; QuizStateStore.record(ctx, topic, score, items.size) } }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(if (idx + 1 < items.size) "Next Question" else "View Score")
                }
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
