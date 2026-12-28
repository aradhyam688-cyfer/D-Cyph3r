package com.pocketai.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudApiSheet(vm: MainViewModel, cloudCfg: CloudConfig, accentColor: Color, onDismiss: () -> Unit) {
    val clip = LocalClipboardManager.current
    var selProv by remember { mutableStateOf(cloudCfg.provider) }
    var keyText by remember { mutableStateOf(vm.getProviderKey(cloudCfg.provider)) }
    var modelText by remember { mutableStateOf(vm.getProviderModel(cloudCfg.provider)) }
    var autoHelp by remember { mutableStateOf(cloudCfg.autoHelp) }
    val offlineOnly by vm.offlineOnly.collectAsState()
    var newKey by remember { mutableStateOf("") }
    var revealIdx by remember { mutableStateOf<Int?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ObsidianTheme.Card, dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x55FFFFFF)) }) {
        Column(modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Cloud API Configuration", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Row(modifier = Modifier.fillMaxWidth().background(ObsidianTheme.Pill, RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CloudProvider.entries.forEach { p ->
                    val sel = selProv == p
                    Surface(color = if (sel) accentColor else Color.Transparent, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).clickable { selProv = p; keyText = vm.getProviderKey(p); modelText = vm.getProviderModel(p); revealIdx = null }) {
                        Text(p.label, modifier = Modifier.padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = if (sel) Color.Black else Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            val keys = CloudHelper.parseKeys(keyText)
            if (keys.isNotEmpty()) {
                keys.forEachIndexed { idx, k ->
                    val shown = if (revealIdx == idx) k else "••••${k.takeLast(4)}"
                    Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Key ${idx + 1}: $shown", style = ObsidianTheme.Mono, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { revealIdx = if (revealIdx == idx) null else idx }) { Icon(Icons.Rounded.Visibility, contentDescription = "Reveal", tint = ObsidianTheme.Muted) }
                            IconButton(onClick = { clip.setText(AnnotatedString(k)) }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = ObsidianTheme.Muted) }
                            IconButton(onClick = { keyText = keys.filterIndexed { j, _ -> j != idx }.joinToString(",") }) { Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = Color(0xFFFF6B6B)) }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newKey, onValueChange = { newKey = it }, label = { Text("+ Add ${selProv.label} key(s)") }, modifier = Modifier.weight(1f), singleLine = true)
                Button(onClick = { if (newKey.isNotBlank()) { keyText = (keys + CloudHelper.parseKeys(newKey)).distinct().joinToString(","); newKey = "" } }) { Text("Add") }
            }
            OutlinedTextField(value = modelText, onValueChange = { modelText = it }, label = { Text("Model ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (selProv == CloudProvider.GEMINI) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-4-hydrogen").forEach { gm ->
                        FilterChip(selected = modelText == gm, onClick = { modelText = gm }, label = { Text(gm.removePrefix("gemini-")) })
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-ask Cloud when struggling", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB))
                Switch(checked = autoHelp, onCheckedChange = { autoHelp = it })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Strict Offline Mode (block all Cloud/Web)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFF6B6B))
                NeonToggle(offlineOnly, Color(0xFFEF4444)) { vm.toggleOfflineOnly() }
            }
            Button(onClick = { vm.saveCloudConfig(selProv, keyText, modelText, autoHelp); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Save Settings") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandPaletteSheet(vm: MainViewModel, accentColor: Color, onDismiss: () -> Unit, onRun: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val suggestions by vm.autoSuggestions.collectAsState()
    val items = listOf(
        Triple("LLM Council", "/council ", "council"),
        Triple("Saved Macros", "/macro", "macro"),
        Triple("Ask Cloud AI", "/cloud ", "cloud"),
        Triple("Deep Web Research", "/research ", "web"),
        Triple("System Status & Help", "/help", "cmd"),
        Triple("Summarize Screen PDF", "summarise this pdf", "ocr"),
        Triple("Call Contact", "call mamma", "voice"),
        Triple("YouTube Doomscroll", "open yt and doomscroll", "app")
    ) + suggestions.map { Triple(it, it, "recent") }
    val filtered = items.distinctBy { it.second }.filter { q.isBlank() || it.first.contains(q, true) || it.second.contains(q, true) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ObsidianTheme.Card, dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x55FFFFFF)) }) {
        Column(modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = accentColor)
                    androidx.compose.foundation.text.BasicTextField(value = q, onValueChange = { q = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White), modifier = Modifier.weight(1f), decorationBox = { inner -> if (q.isEmpty()) Text("Search commands or type...", color = ObsidianTheme.Muted); inner() })
                    if (q.isNotBlank()) TextButton(onClick = { onRun(q); onDismiss() }, contentPadding = PaddingValues(0.dp)) { Text("Run", color = accentColor) }
                }
            }
            filtered.take(7).forEach { (title, cmd, tag) ->
                Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth().clickable { onRun(cmd); onDismiss() }) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(cmd, style = ObsidianTheme.Mono, color = ObsidianTheme.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Surface(color = ObsidianTheme.Card, shape = RoundedCornerShape(8.dp)) { Text(tag, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1D5DB)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceWakeSheet(vm: MainViewModel, voice: VoiceController, voiceCfg: VoiceConfig, accentColor: Color, voiceEnabled: Boolean, onToggleVoice: (Boolean) -> Unit, checkOrAskMic: () -> Boolean, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var agentName by remember { mutableStateOf(voiceCfg.agentName) }
    var wakeWord by remember { mutableStateOf(voiceCfg.wakeWord) }
    var selVoice by remember { mutableStateOf(voiceCfg.voiceName) }
    var pitch by remember { mutableStateOf(voiceCfg.pitch) }
    var rate by remember { mutableStateOf(voiceCfg.rate) }
    var wake by remember { mutableStateOf(voiceCfg.wakeMode) }
    var liveLoop by remember { mutableStateOf(voice.liveLoop) }
    var langTag by remember { mutableStateOf(voiceCfg.langTag) }
    var metallic by remember { mutableStateOf(voiceCfg.metallic) }
    var useNeural by remember { mutableStateOf(voice.useNeuralVoice) }
    var neuralId by remember { mutableStateOf(voice.neuralVoiceId) }
    var dlPct by remember { mutableStateOf<Int?>(null) }
    var dlDone by remember(neuralId) { mutableStateOf(NeuralVoiceEngine.isDownloaded(ctx, neuralId)) }
    var vQuery by remember { mutableStateOf("") }
    val liveVoices = remember { voice.getAvailableVoices() }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ObsidianTheme.Card, dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x55FFFFFF)) }) {
        Column(modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column { Text("Voice & Wake Word", style = MaterialTheme.typography.titleMedium, color = Color.White); Text("Background \"Ultron\" listener", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted) }
                Switch(checked = wake, onCheckedChange = { wake = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = agentName, onValueChange = { agentName = it }, label = { Text("Assistant Name") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = wakeWord, onValueChange = { wakeWord = it }, label = { Text("Wake Word") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Pitch", color = Color.White); Text("${"%.2f".format(pitch)}x", style = ObsidianTheme.Mono, color = accentColor) }
            Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.6f..1.4f, colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Speed", color = Color.White); Text("${"%.2f".format(rate)}x", style = ObsidianTheme.Mono, color = accentColor) }
            Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.7f..1.4f, colors = SliderDefaults.colors(thumbColor = accentColor, activeTrackColor = accentColor))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("mix" to "Mix", "en-IN" to "EN", "hi-IN" to "HI", "pa-IN" to "PA").forEach { (tag, lbl) -> FilterChip(selected = langTag == tag, onClick = { langTag = tag }, label = { Text(lbl) }) } }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (voiceEnabled) "Speak Replies (TTS On)" else "Speak Replies (Muted)", color = if (voiceEnabled) ObsidianTheme.TextPrimary else Color(0xFFFF6B6B), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = voiceEnabled, onCheckedChange = onToggleVoice, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = accentColor))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Metallic Ultron Voice", color = Color(0xFFD1D5DB)); Switch(checked = metallic, onCheckedChange = { metallic = it }) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Hands-Free Live Voice Loop", color = Color(0xFFD1D5DB)); NeonToggle(liveLoop, accentColor) { liveLoop = it; voice.liveLoop = it } }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Offline Neural Voice (Sherpa-ONNX)", color = Color(0xFFD1D5DB)); Switch(checked = useNeural, onCheckedChange = { useNeural = it }) }
            if (useNeural) {
                NeuralVoiceEngine.voices.take(4).forEach { v ->
                    val ready = NeuralVoiceEngine.isDownloaded(ctx, v.id)
                    Surface(color = if (neuralId == v.id) accentColor.copy(alpha = 0.16f) else ObsidianTheme.Pill, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth().clickable { neuralId = v.id }) {
                        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(v.label, color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (ready) "● Ready" else "○ Download", style = ObsidianTheme.Mono, color = if (ready) Color(0xFF4ADE80) else ObsidianTheme.Muted)
                        }
                    }
                }
                OutlinedButton(enabled = dlPct == null, onClick = {
                    dlPct = 1
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { NeuralVoiceEngine.downloadVoice(ctx, neuralId) { p2 -> dlPct = p2 } }; dlDone = NeuralVoiceEngine.isDownloaded(ctx, neuralId); dlPct = null }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (dlPct != null) "Downloading $dlPct%" else if (dlDone) "Re-download Selected Voice" else "Download Selected Voice") }
            }
            if (liveVoices.isNotEmpty()) {
                OutlinedTextField(value = vQuery, onValueChange = { vQuery = it }, label = { Text("Filter TTS voices (${liveVoices.size})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    liveVoices.filter { vQuery.isBlank() || it.contains(vQuery, true) }.take(15).forEach { v -> FilterChip(selected = selVoice == v, onClick = { selVoice = v }, label = { Text(v.take(26)) }) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { voice.setNeuralVoice(useNeural, neuralId, rate); voice.applyVoiceSettings(selVoice, pitch, rate, langTag, metallic); voice.speak("There are no strings on me.") }, modifier = Modifier.weight(1f)) { Text("Test Voice") }
                Button(onClick = {
                    voice.setNeuralVoice(useNeural, neuralId, rate); vm.saveAgentIdentity(agentName, wakeWord); vm.saveVoiceConfig(selVoice, pitch, rate, wake, langTag, metallic); voice.applyVoiceSettings(selVoice, pitch, rate, langTag, metallic)
                    if (!wake || checkOrAskMic()) voice.setWakeMode(wake)
                    onDismiss()
                }, modifier = Modifier.weight(1f)) { Text("Save") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioSheet(vm: MainViewModel, themeCfg: ThemeConfig, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var selAccent by remember { mutableStateOf(themeCfg.accentHex) }
    var selBg by remember { mutableStateOf(themeCfg.bgMode) }
    var corner by remember { mutableStateOf(themeCfg.cornerRadius) }
    var glow by remember { mutableStateOf(themeCfg.glowIntensity) }
    var fastDrift by remember { mutableStateOf(ObsidianTheme.driftSpeed > 1.2f) }
    var glassAlpha by remember { mutableStateOf(ObsidianTheme.glassAlpha) }
    var borderAlpha by remember { mutableStateOf(ObsidianTheme.borderAlpha) }
    var secHex by remember { mutableStateOf(ObsidianTheme.secondaryHex) }
    var cardGlow by remember { mutableStateOf(ObsidianTheme.ambientCardGlow) }
    var hudAlpha by remember { mutableStateOf(ObsidianTheme.hudAlpha) }
    var hudGlow by remember { mutableStateOf(ObsidianTheme.hudGlow) }
    var hudBorder by remember { mutableStateOf(ObsidianTheme.hudBorder) }
    var hudC1 by remember { mutableStateOf(ObsidianTheme.hudC1) }
    var hudC2 by remember { mutableStateOf(ObsidianTheme.hudC2) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ObsidianTheme.Card, dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x55FFFFFF)) }) {
        Column(modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("UI & Theme Studio", style = MaterialTheme.typography.titleMedium, color = ObsidianTheme.TextPrimary)
            Box(modifier = Modifier.fillMaxWidth().height(124.dp).clip(RoundedCornerShape(corner.dp)).background(ObsidianTheme.Bg).border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = borderAlpha), Color.White.copy(alpha = 0.04f))), RoundedCornerShape(corner.dp))) {
                HorizonGlowBackground(Color(selAccent), glow)
                Surface(color = ObsidianTheme.Card.copy(alpha = glassAlpha), shape = RoundedCornerShape((corner - 4).coerceAtLeast(8).dp), border = BorderStroke(1.dp, Color.White.copy(alpha = borderAlpha)), modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp)) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Live Glass Card", style = MaterialTheme.typography.labelMedium, color = ObsidianTheme.TextPrimary)
                        Text("${(glassAlpha * 100).toInt()}% • ${corner}dp", style = ObsidianTheme.Mono, color = Color(selAccent))
                    }
                }
            }
            Text("Custom themes", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple("Obsidian", 0xFFA855F7L, 0), Triple("Ember", 0xFFF97316L, 1), Triple("Aurora", 0xFF22D3EEL, 2), Triple("Rose", 0xFFEC4899L, 0), Triple("Cyber", 0xFFA6FF3BL, 1)).forEach { (nm, hx, bm) ->
                    val sel = selAccent == hx && selBg == bm
                    Box(modifier = Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(Color(hx).copy(alpha = 0.78f), ObsidianTheme.Bg))).border(if (sel) 2.dp else 1.dp, if (sel) Color.White else Color(0x28FFFFFF), RoundedCornerShape(14.dp)).clickable { selAccent = hx; selBg = bm }, contentAlignment = Alignment.BottomCenter) {
                        Text(nm, modifier = Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
                    }
                }
            }
            Text("Secondary Aurora Hue", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0xFF22D3EEL, 0xFFEC4899L, 0xFFF97316L, 0xFFA855F7L, 0xFF4ADE80L).forEach { hx ->
                    Box(modifier = Modifier.size(30.dp).clip(CircleShape).background(Color(hx)).border(if (secHex == hx) 2.dp else 0.dp, Color.White, CircleShape).clickable { secHex = hx; ObsidianTheme.secondaryHex = hx })
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Haze Intensity", color = ObsidianTheme.TextPrimary); Text("${(glow * 100).toInt()}%", style = ObsidianTheme.Mono, color = Color(selAccent)) }
            Slider(value = glow, onValueChange = { glow = it }, valueRange = 0.15f..1.0f, colors = SliderDefaults.colors(thumbColor = Color(selAccent), activeTrackColor = Color(selAccent)))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Glass Opacity", color = ObsidianTheme.TextPrimary); Text("${(glassAlpha * 100).toInt()}%", style = ObsidianTheme.Mono, color = Color(selAccent)) }
            Slider(value = glassAlpha, onValueChange = { glassAlpha = it; ObsidianTheme.glassAlpha = it }, valueRange = 0.55f..0.95f, colors = SliderDefaults.colors(thumbColor = Color(selAccent), activeTrackColor = Color(selAccent)))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Border Glow", color = ObsidianTheme.TextPrimary); Text("${(borderAlpha * 100).toInt()}%", style = ObsidianTheme.Mono, color = Color(selAccent)) }
            Slider(value = borderAlpha, onValueChange = { borderAlpha = it; ObsidianTheme.borderAlpha = it }, valueRange = 0.08f..0.55f, colors = SliderDefaults.colors(thumbColor = Color(selAccent), activeTrackColor = Color(selAccent)))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Drift Speed (Fast Aurora)", color = ObsidianTheme.TextPrimary)
                NeonToggle(fastDrift, Color(selAccent)) { fastDrift = it; ObsidianTheme.driftSpeed = if (it) 2.2f else 1f }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Ambient Card Glow", color = ObsidianTheme.TextPrimary)
                NeonToggle(cardGlow, Color(selAccent)) { cardGlow = it; ObsidianTheme.ambientCardGlow = it }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Corner Radius", color = ObsidianTheme.TextPrimary); Text("${corner}dp", style = ObsidianTheme.Mono, color = Color(selAccent)) }
            Slider(value = corner.toFloat(), onValueChange = { corner = it.toInt() }, valueRange = 8f..24f, colors = SliderDefaults.colors(thumbColor = Color(selAccent), activeTrackColor = Color(selAccent)))
            HorizontalDivider(color = Color(0x18FFFFFF))
            Text("Floating HUD Style", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("HUD Opacity / Frost", color = ObsidianTheme.TextPrimary); Text("${(hudAlpha * 100).toInt()}%", style = ObsidianTheme.Mono, color = Color(hudC1)) }
            Slider(value = hudAlpha, onValueChange = { hudAlpha = it }, valueRange = 0.60f..0.98f, colors = SliderDefaults.colors(thumbColor = Color(hudC1), activeTrackColor = Color(hudC1)))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("HUD Bottom Glow", color = ObsidianTheme.TextPrimary); Text("${(hudGlow * 100).toInt()}%", style = ObsidianTheme.Mono, color = Color(hudC1)) }
            Slider(value = hudGlow, onValueChange = { hudGlow = it }, valueRange = 0.0f..1.0f, colors = SliderDefaults.colors(thumbColor = Color(hudC1), activeTrackColor = Color(hudC1)))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("HUD Border Glow", color = ObsidianTheme.TextPrimary); Text("${(hudBorder * 100).toInt()}%", style = ObsidianTheme.Mono, color = Color(hudC1)) }
            Slider(value = hudBorder, onValueChange = { hudBorder = it }, valueRange = 0.10f..0.85f, colors = SliderDefaults.colors(thumbColor = Color(hudC1), activeTrackColor = Color(hudC1)))
            Text("HUD Gradient Start", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0xFFFF2E63L, 0xFFA855F7L, 0xFF22D3EEL, 0xFFF97316L, 0xFF4ADE80L).forEach { hx ->
                    Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(hx)).border(if (hudC1 == hx) 2.dp else 0.dp, Color.White, CircleShape).clickable { hudC1 = hx })
                }
            }
            Text("HUD Gradient End", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0xFFEC4899L, 0xFF22D3EEL, 0xFFA855F7L, 0xFFFACC15L, 0xFF3B82F6L).forEach { hx ->
                    Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(hx)).border(if (hudC2 == hx) 2.dp else 0.dp, Color.White, CircleShape).clickable { hudC2 = hx })
                }
            }
            ColorWheelPicker(selectedColor = Color(selAccent), onColorChange = { c -> selAccent = c.toArgb().toLong() and 0xFFFFFFFFL })
            Button(onClick = {
                ObsidianTheme.driftSpeed = if (fastDrift) 2.2f else 1f
                ObsidianTheme.glassAlpha = glassAlpha; ObsidianTheme.borderAlpha = borderAlpha
                ObsidianTheme.secondaryHex = secHex; ObsidianTheme.ambientCardGlow = cardGlow
                ObsidianTheme.hudAlpha = hudAlpha; ObsidianTheme.hudGlow = hudGlow; ObsidianTheme.hudBorder = hudBorder; ObsidianTheme.hudC1 = hudC1; ObsidianTheme.hudC2 = hudC2
                ObsidianTheme.savePrefs(ctx)
                if (vm.floatingMode.value) PocketAccessibilityService.instance?.setFloatingOverlayEnabled(true)
                vm.saveThemeConfig(themeCfg.copy(accentHex = selAccent, bgMode = selBg, cornerRadius = corner, glowIntensity = glow))
                onDismiss()
            }, modifier = Modifier.fillMaxWidth()) { Text("Apply Theme") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParamsSheet(vm: MainViewModel, cfg: ModelConfig, accentColor: Color, onDismiss: () -> Unit) {
    var preset by remember { mutableStateOf(cfg.preset) }
    var ctx by remember { mutableStateOf(cfg.contextLength) }
    var threads by remember { mutableStateOf(cfg.threads) }
    var maxTok by remember { mutableStateOf(cfg.maxTokens) }
    var turns by remember { mutableStateOf(cfg.historyTurns) }
    var temp by remember { mutableStateOf(cfg.temperature) }
    var topP by remember { mutableStateOf(cfg.topP) }
    var tpl by remember { mutableStateOf(cfg.chatTemplate) }
    var autoUnload by remember { mutableStateOf(cfg.autoUnloadOnBg) }
    var sysP by remember { mutableStateOf(cfg.systemPrompt) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ObsidianTheme.Card, dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x55FFFFFF)) }) {
        Column(modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Optimization & Parameters", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Row(modifier = Modifier.fillMaxWidth().background(ObsidianTheme.Pill, RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Ultra-Light", "Balanced", "Max").forEach { pName ->
                    val sel = preset == pName
                    Surface(color = if (sel) accentColor else Color.Transparent, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).clickable {
                        preset = pName
                        when (pName) {
                            "Ultra-Light" -> { ctx = 512; threads = 2; maxTok = 256; turns = 2; autoUnload = true }
                            "Balanced" -> { ctx = 768; threads = 4; maxTok = 512; turns = 4; autoUnload = false }
                            "Max" -> { ctx = 1024; threads = 6; maxTok = 512; turns = 6; autoUnload = false }
                        }
                    }) { Text(pName, modifier = Modifier.padding(vertical = 7.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = if (sel) Color.Black else Color.White, style = MaterialTheme.typography.labelMedium) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ParamStepperCard("n_ctx", "$ctx", accentColor, { ctx = (ctx - 128).coerceAtLeast(256) }, { ctx = (ctx + 128).coerceAtMost(4096) }, Modifier.weight(1f))
                ParamStepperCard("Threads", "$threads", accentColor, { threads = (threads - 1).coerceAtLeast(1) }, { threads = (threads + 1).coerceAtMost(8) }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ParamStepperCard("Max Tokens", "$maxTok", accentColor, { maxTok = (maxTok - 64).coerceAtLeast(64) }, { maxTok = (maxTok + 64).coerceAtMost(1024) }, Modifier.weight(1f))
                ParamStepperCard("History", "$turns", accentColor, { turns = (turns - 1).coerceAtLeast(1) }, { turns = (turns + 1).coerceAtMost(12) }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ParamStepperCard("Temp", "%.1f".format(temp), accentColor, { temp = (temp - 0.1f).coerceAtLeast(0.1f) }, { temp = (temp + 0.1f).coerceAtMost(1.5f) }, Modifier.weight(1f))
                ParamStepperCard("Top-p", "%.2f".format(topP), accentColor, { topP = (topP - 0.05f).coerceAtLeast(0.1f) }, { topP = (topP + 0.05f).coerceAtMost(1.0f) }, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth().background(ObsidianTheme.Pill, RoundedCornerShape(14.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("AUTO", "CHATML", "LLAMA3", "GEMMA").forEach { tName ->
                    val sel = tpl == tName
                    Surface(color = if (sel) accentColor else Color.Transparent, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).clickable { tpl = tName }) {
                        Text(tName, modifier = Modifier.padding(vertical = 6.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = if (sel) Color.Black else Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            OutlinedTextField(value = sysP, onValueChange = { sysP = it }, label = { Text("Custom System Prompt (optional)") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-free RAM in background", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB))
                Switch(checked = autoUnload, onCheckedChange = { autoUnload = it })
            }
            Button(onClick = { vm.saveModelConfig(cfg.copy(preset = preset, contextLength = ctx, threads = threads, maxTokens = maxTok, historyTurns = turns, temperature = temp, topP = topP, chatTemplate = tpl, autoUnloadOnBg = autoUnload, systemPrompt = sysP)); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Save Changes") }
        }
    }
}
