package com.pocketai.app

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private data class CatalogModel(val name: String, val desc: String, val tier: String, val quantSize: String, val sizeGb: Float, val accent: Color, val fileName: String, val url: String)

@Composable
private fun ModelHeroCard(
    title: String, desc: String, accent: Color, active: Boolean,
    col1: Pair<String, String>, col2: Pair<String, String>, col3: Pair<String, String>,
    onToggle: (Boolean) -> Unit
) {
    val border = Brush.verticalGradient(listOf((if (active) accent else Color.White).copy(alpha = if (active) 0.72f else 0.22f), Color(0x0AFFFFFF)))
    ObsidianCard(radius = 20.dp, borderBrush = border, glowColor = if (active) accent else null) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = accent.copy(alpha = 0.18f), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)), modifier = Modifier.size(38.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Memory, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp)) }
            }
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = ObsidianTheme.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            NeonToggle(active, accent, onToggle)
        }
        Text(desc, style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        HorizontalDivider(color = Color(0x16FFFFFF))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(col1, col2, col3).forEach { (k, v) ->
                Column(modifier = Modifier.weight(1f)) {
                    Text(k, style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                    Text(v, style = ObsidianTheme.Mono.copy(fontWeight = FontWeight.SemiBold), color = if (active) accent else ObsidianTheme.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsSheet(
    vm: MainViewModel,
    accentColor: Color,
    onBrowseGguf: () -> Unit,
    onOpenParams: () -> Unit,
    onOpenCloud: () -> Unit,
    onOpenVision: () -> Unit,
    onOpenVoice: () -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val status by vm.status.collectAsState()
    val modelCfg by vm.modelConfig.collectAsState()
    val recentModels by vm.recentModels.collectAsState()
    val dlStatus by vm.downloadStatus.collectAsState()
    val bench by vm.benchmarkResult.collectAsState()
    val cloudCfg by vm.cloudConfig.collectAsState()
    val visionCfg by vm.visionConfig.collectAsState()
    val voiceCfg by vm.voiceConfig.collectAsState()
    val autoLoad by vm.autoLoadLast.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var customUrl by remember { mutableStateOf("") }

    val (freeGb, totalGb) = remember(status) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        (mi.availMem / (1024f * 1024f * 1024f)) to (mi.totalMem / (1024f * 1024f * 1024f)).coerceAtLeast(1f)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = ObsidianTheme.Bg, dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x55FFFFFF)) }) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f).padding(horizontal = 16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Model Selection", style = MaterialTheme.typography.titleLarge, color = ObsidianTheme.TextPrimary)
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ObsidianTheme.Muted) }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Local GGUF", "Cloud AI", "Vision & Voice").forEachIndexed { idx, lbl ->
                    val sel = tab == idx
                    Column(modifier = Modifier.weight(1f).clickable { tab = idx }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(lbl, modifier = Modifier.padding(vertical = 8.dp), color = if (sel) ObsidianTheme.TextPrimary else ObsidianTheme.Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(if (sel) accentColor else Color(0x22FFFFFF)))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab == 0) {
                    val isReady = status.startsWith("Ready")
                    val activeName = if (isReady) status.removePrefix("Ready (").removeSuffix(")") else "No Model Loaded"
                    ObsidianCard(glowColor = if (isReady) Color(0xFF4ADE80) else accentColor) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(activeName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = ObsidianTheme.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("n_ctx ${modelCfg.contextLength} • ${modelCfg.threads} threads • ${bench?.tokensPerSec?.let { "%.1f".format(it) } ?: "--"} tok/s", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
                            }
                            IconButton(onClick = onOpenParams, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.Tune, contentDescription = "Params", tint = accentColor) }
                        }
                        LinearProgressIndicator(progress = { ((totalGb - freeGb) / totalGb).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(6.dp), color = accentColor, trackColor = Color(0x22FFFFFF))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${"%.1f".format(totalGb)} GB RAM", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
                            Text("${"%.1f".format(freeGb)} GB Free", style = ObsidianTheme.Mono, color = Color(0xFF4ADE80))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onDismiss(); onBrowseGguf() }, modifier = Modifier.weight(1f)) { Text("Browse .gguf") }
                            if (isReady) OutlinedButton(onClick = { vm.unloadModel() }, modifier = Modifier.weight(1f)) { Text("Unload") }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-load last model", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB))
                        NeonToggle(autoLoad, accentColor) { vm.setAutoLoadLast(it) }
                    }
                    if (recentModels.isNotEmpty()) {
                        Text("Loaded & Recent", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                        recentModels.forEachIndexed { idx, m ->
                            val isAct = isReady && activeName.contains(m.name, true)
                            val col = listOf(ObsidianTheme.Orange, ObsidianTheme.Purple, ObsidianTheme.Cyan, ObsidianTheme.Pink)[idx % 4]
                            ModelHeroCard(
                                title = m.name, desc = if (isAct) "Active on-device neural engine." else "Tap toggle to load into local RAM.",
                                accent = col, active = isAct,
                                col1 = "Tier" to if (isAct) "Active" else "Standby",
                                col2 = "Context" to "${modelCfg.contextLength}",
                                col3 = "RAM" to "${"%.1f".format(freeGb)} GB",
                                onToggle = { on -> if (on) { vm.loadModel(m.uri, m.name); onDismiss() } else if (isAct) vm.unloadModel() }
                            )
                        }
                    }
                    Text("Available Local Models", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                    dlStatus?.let { (lbl, prog) ->
                        ObsidianCard(radius = 16.dp) { Text(lbl, style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.TextPrimary); LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth()); TextButton(onClick = { vm.cancelDownload() }) { Text("Cancel", color = Color(0xFFFF6B6B)) } }
                    }
                    listOf(
                        CatalogModel("Qwen 2.5 0.5B", "Ultra-light edge inference with minimal RAM usage.", "Light", "0.4 GB", 0.4f, ObsidianTheme.Cyan, "qwen2.5-0.5b-instruct-q4_k_m.gguf", "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"),
                        CatalogModel("Llama 3.2 1B", "Balanced mobile instruction following and speed.", "Fast", "0.8 GB", 0.8f, ObsidianTheme.Orange, "Llama-3.2-1B-Instruct-Q4_K_M.gguf", "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf"),
                        CatalogModel("Qwen 2.5 1.5B", "High-precision reasoning, coding, and Ultron base.", "Pro", "1.0 GB", 1.0f, ObsidianTheme.Purple, "qwen2.5-1.5b-instruct-q4_k_m.gguf", "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"),
                        CatalogModel("Gemma 2 2B", "Strong conversational nuance and summarization.", "Heavy", "1.6 GB", 1.6f, ObsidianTheme.Pink, "gemma-2-2b-it-Q4_K_M.gguf", "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf"),
                        CatalogModel("Phi-3.5 Mini", "STEM-focused compact reasoning architecture.", "Max", "2.4 GB", 2.4f, Color(0xFF3B82F6), "Phi-3.5-mini-instruct-Q4_K_M.gguf", "https://huggingface.co/bartowski/Phi-3.5-mini-instruct-GGUF/resolve/main/Phi-3.5-mini-instruct-Q4_K_M.gguf")
                    ).forEach { m ->
                        val fit = when { m.sizeGb + 0.4f <= freeGb -> "Fits RAM"; m.sizeGb <= freeGb -> "Tight"; else -> "Too Big" }
                        ModelHeroCard(
                            title = m.name, desc = m.desc, accent = m.accent, active = isReady && activeName.contains(m.name, true),
                            col1 = "Tier" to m.tier, col2 = "Status" to fit, col3 = "Size" to m.quantSize,
                            onToggle = { vm.downloadModel(m.fileName, m.url) }
                        )
                    }
                    OutlinedTextField(value = customUrl, onValueChange = { customUrl = it }, label = { Text("Custom .gguf URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (customUrl.isNotBlank()) Button(onClick = { vm.downloadModel(customUrl.substringAfterLast("/").substringBefore("?").ifBlank { "custom.gguf" }, customUrl) }, modifier = Modifier.fillMaxWidth()) { Text("Download Custom GGUF") }
                } else if (tab == 1) {
                    val (remD, totD) = CloudHelper.remainingDailyQuota(cloudCfg.apiKey, cloudCfg.model)
                    listOf(
                        Triple("gemini-3.5-flash-lite", "Fastest daily driver • 15 RPM / 500 RPD", ObsidianTheme.Cyan),
                        Triple("gemini-3.6-flash", "Balanced reasoning & vision • 5 RPM / 20 RPD", ObsidianTheme.Purple),
                        Triple("gemini-4-hydrogen", "Next-gen flagship intelligence • 5 RPM / 20 RPD", ObsidianTheme.Orange)
                    ).forEach { (id, desc, col) ->
                        val act = cloudCfg.model == id
                        ModelHeroCard(
                            title = id.removePrefix("gemini-"), desc = desc, accent = col, active = act,
                            col1 = "Provider" to cloudCfg.provider.label, col2 = "Quota" to "$remD/$totD", col3 = "Tier" to if (act) "Active" else "Ready",
                            onToggle = { vm.saveCloudConfig(CloudProvider.GEMINI, vm.getProviderKey(CloudProvider.GEMINI), id, cloudCfg.autoHelp) }
                        )
                    }
                    Button(onClick = { onDismiss(); onOpenCloud() }, modifier = Modifier.fillMaxWidth()) { Text("Manage API Keys") }
                } else {
                    ObsidianCard(glowColor = ObsidianTheme.Cyan) {
                        Text("Vision Model", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                        Text(visionCfg.modelName.ifBlank { "Uses Gemini Vision (Online) or OCR (Offline)" }, style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.Muted)
                        OutlinedButton(onClick = { onDismiss(); onOpenVision() }, modifier = Modifier.fillMaxWidth()) { Text("Configure Vision & mmproj") }
                    }
                    ObsidianCard(glowColor = ObsidianTheme.Pink) {
                        Text("Voice & Wake Word", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                        Text("Agent: ${voiceCfg.agentName} • Wake: ${if (voiceCfg.wakeMode) "ON" else "OFF"}", style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.Muted)
                        OutlinedButton(onClick = { onDismiss(); onOpenVoice() }, modifier = Modifier.fillMaxWidth()) { Text("Configure Voice & Wake") }
                    }
                }
            }
            Surface(color = ObsidianTheme.Card, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Fallback to Cloud AI", style = MaterialTheme.typography.bodyMedium, color = ObsidianTheme.TextPrimary)
                    NeonToggle(cloudCfg.autoHelp, accentColor) { vm.saveCloudConfig(cloudCfg.provider, cloudCfg.apiKey, cloudCfg.model, it) }
                }
            }
        }
    }
}
