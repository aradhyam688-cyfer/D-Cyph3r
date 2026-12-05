package com.pocketai.app

import android.app.ActivityManager
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private data class CatalogModel(val name: String, val quantSize: String, val sizeGb: Float, val fileName: String, val url: String)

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
                Text("Models", style = MaterialTheme.typography.titleLarge, color = Color.White)
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = ObsidianTheme.Muted) }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Local GGUF", "Cloud AI", "Vision & Voice").forEachIndexed { idx, lbl ->
                    val sel = tab == idx
                    Column(modifier = Modifier.weight(1f).clickable { tab = idx }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(lbl, modifier = Modifier.padding(vertical = 8.dp), color = if (sel) Color.White else ObsidianTheme.Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(if (sel) accentColor else Color(0x22FFFFFF)))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab == 0) {
                    val isReady = status.startsWith("Ready")
                    val activeName = if (isReady) status.removePrefix("Ready (").removeSuffix(")") else "No Model Loaded"
                    ObsidianCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(activeName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("n_ctx ${modelCfg.contextLength} • ${modelCfg.threads} threads", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Surface(color = (if (isReady) Color(0xFF4ADE80) else Color(0xFF9CA3AF)).copy(alpha = 0.16f), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, if (isReady) Color(0xFF4ADE80) else Color(0x44FFFFFF))) {
                                    Text(if (isReady) "ACTIVE" else "IDLE", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = ObsidianTheme.Mono, color = if (isReady) Color(0xFF4ADE80) else ObsidianTheme.Muted)
                                }
                                Text("${bench?.tokensPerSec?.let { "%.1f".format(it) } ?: "--"} tok/s", style = ObsidianTheme.Mono, color = Color.White)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Live RAM Meter", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                            IconButton(onClick = onOpenParams, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.Settings, contentDescription = "Params", tint = ObsidianTheme.Muted) }
                        }
                        LinearProgressIndicator(progress = { ((totalGb - freeGb) / totalGb).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(7.dp), color = accentColor, trackColor = Color(0x22FFFFFF))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${"%.1f".format(totalGb)} GB total", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
                            Text("${"%.1f".format(freeGb)} GB Free", style = ObsidianTheme.Mono, color = Color(0xFF4ADE80))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onDismiss(); onBrowseGguf() }, modifier = Modifier.weight(1f)) { Text("Browse .gguf") }
                            if (isReady) OutlinedButton(onClick = { vm.unloadModel() }, modifier = Modifier.weight(1f)) { Text("Unload") }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-load last model", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB))
                        Switch(checked = autoLoad, onCheckedChange = { vm.setAutoLoadLast(it) })
                    }
                    if (recentModels.isNotEmpty()) {
                        Text("Recent Models", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        recentModels.forEach { m ->
                            val isAct = isReady && activeName.contains(m.name, true)
                            ObsidianCard(radius = 14.dp) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(m.name, modifier = Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Button(onClick = { vm.loadModel(m.uri, m.name); onDismiss() }, enabled = !isAct) { Text(if (isAct) "Active" else "Load") }
                                }
                            }
                        }
                    }
                    Text("Available Local Models", style = MaterialTheme.typography.titleSmall, color = Color.White)
                    dlStatus?.let { (lbl, prog) ->
                        ObsidianCard(radius = 14.dp) { Text(lbl, style = MaterialTheme.typography.bodySmall, color = Color.White); LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth()); TextButton(onClick = { vm.cancelDownload() }) { Text("Cancel", color = Color(0xFFFF6B6B)) } }
                    }
                    listOf(
                        CatalogModel("Qwen 2.5 0.5B", "Q4_K_M • 0.4 GB", 0.4f, "qwen2.5-0.5b-instruct-q4_k_m.gguf", "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"),
                        CatalogModel("Llama 3.2 1B", "Q4_K_M • 0.8 GB", 0.8f, "Llama-3.2-1B-Instruct-Q4_K_M.gguf", "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf"),
                        CatalogModel("Qwen 2.5 1.5B", "Q4_K_M • 1.0 GB", 1.0f, "qwen2.5-1.5b-instruct-q4_k_m.gguf", "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf"),
                        CatalogModel("Gemma 2 2B", "Q4_K_M • 1.6 GB", 1.6f, "gemma-2-2b-it-Q4_K_M.gguf", "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf"),
                        CatalogModel("Phi-3.5 Mini", "Q4_K_M • 2.4 GB", 2.4f, "Phi-3.5-mini-instruct-Q4_K_M.gguf", "https://huggingface.co/bartowski/Phi-3.5-mini-instruct-GGUF/resolve/main/Phi-3.5-mini-instruct-Q4_K_M.gguf")
                    ).forEach { m ->
                        val fit = when { m.sizeGb + 0.4f <= freeGb -> Color(0xFF4ADE80) to "Fits RAM"; m.sizeGb <= freeGb -> Color(0xFFFACC15) to "Tight RAM"; else -> Color(0xFFEF4444) to "Exceeds RAM" }
                        ObsidianCard(radius = 14.dp) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(m.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                                    Text(m.quantSize, style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Box(modifier = Modifier.size(8.dp).background(fit.first, CircleShape))
                                        Text(fit.second, style = MaterialTheme.typography.labelSmall, color = fit.first)
                                    }
                                }
                                Button(onClick = { vm.downloadModel(m.fileName, m.url) }) { Text("Get") }
                            }
                        }
                    }
                    OutlinedTextField(value = customUrl, onValueChange = { customUrl = it }, label = { Text("Custom .gguf URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (customUrl.isNotBlank()) Button(onClick = { vm.downloadModel(customUrl.substringAfterLast("/").substringBefore("?").ifBlank { "custom.gguf" }, customUrl) }, modifier = Modifier.fillMaxWidth()) { Text("Download Custom GGUF") }
                } else if (tab == 1) {
                    val (remD, totD) = CloudHelper.remainingDailyQuota(cloudCfg.apiKey, cloudCfg.model)
                    ObsidianCard {
                        Text("Active Provider: ${cloudCfg.provider.label}", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text("Model: ${cloudCfg.model}", style = ObsidianTheme.Mono, color = accentColor)
                        Text("Daily Quota: $remD / $totD left (PT)", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
                        Button(onClick = { onDismiss(); onOpenCloud() }, modifier = Modifier.fillMaxWidth()) { Text("Manage Keys & Models") }
                    }
                } else {
                    ObsidianCard {
                        Text("Vision Model", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        Text(visionCfg.modelName.ifBlank { "Uses Gemini Vision (Online) or OCR (Offline)" }, style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.Muted)
                        OutlinedButton(onClick = { onDismiss(); onOpenVision() }, modifier = Modifier.fillMaxWidth()) { Text("Configure Vision & mmproj") }
                    }
                    ObsidianCard {
                        Text("Voice & Wake Word", style = MaterialTheme.typography.titleSmall, color = Color.White)
                        Text("Agent: ${voiceCfg.agentName} • Wake: ${if (voiceCfg.wakeMode) "ON" else "OFF"}", style = MaterialTheme.typography.bodySmall, color = ObsidianTheme.Muted)
                        OutlinedButton(onClick = { onDismiss(); onOpenVoice() }, modifier = Modifier.fillMaxWidth()) { Text("Configure Voice & Wake") }
                    }
                }
            }
            Surface(color = ObsidianTheme.Card, shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Fallback to Cloud AI", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                    Switch(checked = cloudCfg.autoHelp, onCheckedChange = { vm.saveCloudConfig(cloudCfg.provider, cloudCfg.apiKey, cloudCfg.model, it) })
                }
            }
        }
    }
}
