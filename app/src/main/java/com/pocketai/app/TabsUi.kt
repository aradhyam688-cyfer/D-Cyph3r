package com.pocketai.app

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun DashboardTab(vm: MainViewModel, accentColor: Color, dynBorder: Color) {
    val events by vm.usageEvents.collectAsState()
    val ramTemp by vm.ramTemp.collectAsState()
    val cloudCfg by vm.cloudConfig.collectAsState()
    var keyTick by remember { mutableStateOf(0) }
    val (remKeys, totKeys) = remember(cloudCfg.apiKey, keyTick) { CloudHelper.keyStats(cloudCfg.apiKey) }
    val (remDaily, totDaily) = remember(cloudCfg.apiKey, cloudCfg.model, events.size, keyTick) { CloudHelper.remainingDailyQuota(cloudCfg.apiKey, cloudCfg.model) }
    val keyCap = remember(cloudCfg.model) { CloudHelper.dailyCap(cloudCfg.model) }
    val (rpmUsed, rpmMax, cdSec) = remember(cloudCfg.apiKey, cloudCfg.model, events.size, keyTick) { CloudHelper.rpmStatus(cloudCfg.apiKey, cloudCfg.model) }
    LaunchedEffect(remKeys, totKeys, rpmUsed, cdSec) { if (cdSec > 0 || rpmUsed > 0) { kotlinx.coroutines.delay(1000L); keyTick++ } }
    val keyItems = remember(cloudCfg.apiKey, keyTick) { CloudHelper.keyListWithStatus(cloudCfg.apiKey) }
    val total = events.size.coerceAtLeast(1)
    val okRate = if (events.isEmpty()) 100 else (events.count { it.success } * 100 / events.size)
    val localN = events.count { it.source == "Local" }
    val fastN = events.count { it.source == "Fast" }
    val geminiN = events.count { it.source == "Gemini" }
    val gptN = events.count { it.source == "ChatGPT" }
    val claudeN = events.count { it.source == "Claude" }
    val cloudN = geminiN + gptN + claudeN
    val avgMs = events.filter { it.durationMs > 0 }.map { it.durationMs }.average().let { if (it.isNaN()) 0L else it.toLong() }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Stats & Telemetry", style = MaterialTheme.typography.titleLarge, color = accentColor)

        Surface(color = Color(0xFF0D0F14), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Color(0x558B5CF6)), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("API Key Health • ${cloudCfg.provider.label}", style = MaterialTheme.typography.titleSmall, color = Color.White)
                    Surface(color = Color(0x228B5CF6), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Color(0x668B5CF6))) {
                        Text("Resets 00:00 PT", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFFC4B5FD))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val pctLeft = if (totDaily == 0) 0 else (remDaily * 100 / totDaily)
                    listOf(
                        "Active Keys" to "$remKeys/$totKeys",
                        "Quota Left" to "$pctLeft% ($remDaily)",
                        "Model" to cloudCfg.model.removePrefix("gemini-")
                    ).forEach { (k, v) ->
                        Column(modifier = Modifier.weight(1f)) {
                            Text(k, style = MaterialTheme.typography.labelSmall, color = Color(0xFF9CA3AF))
                            Text(v, style = MaterialTheme.typography.titleSmall, color = Color.White)
                        }
                    }
                }
                if (totDaily > 0) {
                    val activeF = (remDaily.toFloat() / totDaily).coerceIn(0f, 1f)
                    val usedF = (1f - activeF).coerceIn(0f, 1f)
                    val exhF = if (totKeys > 0) ((totKeys - remKeys).toFloat() / totKeys).coerceIn(0f, 1f) else 0f
                    Row(modifier = Modifier.fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (activeF > 0.01f) Box(modifier = Modifier.weight(activeF).fillMaxHeight().background(Color(0xFF8B5CF6), RoundedCornerShape(4.dp)))
                        if ((usedF - exhF) > 0.01f) Box(modifier = Modifier.weight((usedF - exhF).coerceAtLeast(0.01f)).fillMaxHeight().background(Color(0xFFFACC15), RoundedCornerShape(4.dp)))
                        if (exhF > 0.01f) Box(modifier = Modifier.weight(exhF).fillMaxHeight().background(Color(0xFFEF4444), RoundedCornerShape(4.dp)))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("● Active", style = MaterialTheme.typography.labelSmall, color = Color(0xFFA78BFA))
                        Text("● Used", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFDE047))
                        Text("● Exhausted", style = MaterialTheme.typography.labelSmall, color = Color(0xFFFCA5A5))
                    }
                }
                if (keyItems.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        keyItems.forEachIndexed { i, (k, ok) ->
                            val remK = (keyCap - CloudHelper.usedToday(k)).coerceAtLeast(0)
                            val kCd = if (ok) 0 else CloudHelper.keyCooldownSec(k)
                            Surface(color = Color(0x12FFFFFF), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Color(0x22FFFFFF)), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Key ${i + 1}  ••••${k.takeLast(4)}", style = MaterialTheme.typography.bodySmall, color = Color.White)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("$remK/$keyCap left", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9CA3AF))
                                        Surface(color = (if (ok) Color(0xFF4ADE80) else Color(0xFFEF4444)).copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                                            Text(if (ok) "Active" else "Cool ${kCd}s", modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = if (ok) Color(0xFF4ADE80) else Color(0xFFFCA5A5))
                                        }
                                    }
                                }
                            }
                        }
                    }
                if (totKeys > 0) {
                    val rpmF = (rpmUsed.toFloat() / rpmMax).coerceIn(0f, 1f)
                    val rpmCol = if (cdSec > 0) Color(0xFFEF4444) else if (rpmF > 0.7f) Color(0xFFFACC15) else Color(0xFF22D3EE)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (cdSec > 0) "RPM Cooldown (${cdSec}s left)" else "RPM Window (60s)", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9CA3AF))
                            Text("$rpmUsed / $rpmMax RPM", style = MaterialTheme.typography.labelSmall, color = rpmCol)
                        }
                        LinearProgressIndicator(progress = { if (cdSec > 0) (cdSec / 60f).coerceIn(0f, 1f) else rpmF }, modifier = Modifier.fillMaxWidth().height(6.dp), color = rpmCol, trackColor = Color(0x22FFFFFF))
                    }
                }
                if (remKeys < totKeys) {
                        TextButton(onClick = { CloudHelper.resetExhaustedKeys(); keyTick++ }, contentPadding = PaddingValues(0.dp)) { Text("Reset Cooldown Keys", color = Color(0xFFA78BFA)) }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Runs" to "${events.size}", "Success" to "$okRate%", "Avg Speed" to "${avgMs}ms").forEach { (lbl, v) ->
                Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(v, style = MaterialTheme.typography.titleMedium, color = accentColor)
                        Text(lbl, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB5B5C2))
                    }
                }
            }
        }

        Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Execution Mix • $ramTemp", style = MaterialTheme.typography.titleSmall, color = accentColor)
                UsageBarRow("Local GGUF", localN, total, Color(0xFF00E5FF))
                UsageBarRow("Fast Automation", fastN, total, accentColor)
                UsageBarRow("Cloud AI (All)", cloudN, total, Color(0xFFA855F7))
            }
        }

        Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cloud Provider Breakdown", style = MaterialTheme.typography.titleSmall, color = accentColor)
                val cTot = cloudN.coerceAtLeast(1)
                UsageBarRow("Gemini", geminiN, cTot, Color(0xFF4285F4))
                UsageBarRow("ChatGPT", gptN, cTot, Color(0xFF10B981))
                UsageBarRow("Claude", claudeN, cTot, Color(0xFFFFB300))
            }
        }

        if (events.isNotEmpty()) {
            Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Recent Activity", style = MaterialTheme.typography.titleSmall, color = accentColor)
                    events.take(5).forEach { ev ->
                        Text("${if (ev.success) "✓" else "✕"} [${ev.source}] ${ev.command.ifBlank { "task" }.take(38)} (${ev.durationMs}ms)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD0D0DC))
                    }
                }
            }
        }

        OutlinedButton(onClick = { vm.clearUsageStats() }, modifier = Modifier.fillMaxWidth()) { Text("Reset Analytics") }
        val ctx = LocalContext.current
        val crashPrefs = remember { ctx.getSharedPreferences("pocketai_crash", android.content.Context.MODE_PRIVATE) }
        var crashText by remember { mutableStateOf(crashPrefs.getString("last_crash", "") ?: "") }
        Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Crash Log", style = MaterialTheme.typography.titleSmall, color = accentColor)
                    if (crashText.isNotBlank()) TextButton(onClick = { crashPrefs.edit().remove("last_crash").apply(); crashText = "" }) { Text("Clear") }
                }
                Text(if (crashText.isBlank()) "No crashes recorded." else crashText.take(700), style = MaterialTheme.typography.bodySmall, color = Color(0xFFB5B5C2))
            }
        }
    }
}

@Composable
private fun UsageBarRow(label: String, count: Int, total: Int, barColor: Color) {
    val frac = (count.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFFF0F0F5), style = MaterialTheme.typography.bodySmall)
            Text("$count (${(frac * 100).toInt()}%)", color = Color(0xFFB5B5C2), style = MaterialTheme.typography.bodySmall)
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
            drawRoundRect(Color(0x22FFFFFF), size = size, cornerRadius = CornerRadius(8f, 8f))
            if (frac > 0f) drawRoundRect(barColor, size = Size(size.width * frac, size.height), cornerRadius = CornerRadius(8f, 8f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsManagerTab(
    vm: MainViewModel,
    accentColor: Color,
    dynBorder: Color,
    onPickKbDoc: () -> Unit,
    onOpenVision: () -> Unit,
    onSwitchToChat: () -> Unit
) {
    val context = LocalContext.current
    val offlineOnly by vm.offlineOnly.collectAsState()
    val confirmEveryTask by vm.confirmEveryTask.collectAsState()
    val devMode by vm.devMode.collectAsState()
    val stepDbg by vm.stepDebugger.collectAsState()
    val activeProf by vm.activeProfile.collectAsState()
    val toggles by vm.toolToggles.collectAsState()
    val plugins by vm.plugins.collectAsState()
    val kbDocs by vm.knowledgeDocs.collectAsState()
    val bench by vm.benchmarkResult.collectAsState()
    val devLogs by vm.devLogs.collectAsState()
    var showAddPlugin by remember { mutableStateOf(false) }

    if (showAddPlugin) {
        var pName by remember { mutableStateOf("") }; var pTrig by remember { mutableStateOf("") }
        var pType by remember { mutableStateOf("OPEN_URL") }; var pPay by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddPlugin = false },
            title = { Text("Add Custom Plugin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = pName, onValueChange = { pName = it }, label = { Text("Plugin Name") }, singleLine = true)
                    OutlinedTextField(value = pTrig, onValueChange = { pTrig = it }, label = { Text("Trigger prefix (e.g. wiki )") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("OPEN_URL", "PROMPT").forEach { t -> FilterChip(selected = pType == t, onClick = { pType = t }, label = { Text(t) }) }
                    }
                    OutlinedTextField(value = pPay, onValueChange = { pPay = it }, label = { Text("URL or Prompt ({QUERY})") })
                }
            },
            confirmButton = {
                Button(onClick = { if (pName.isNotBlank() && pTrig.isNotBlank()) vm.addPlugin(pName, pTrig, pType, pPay); showAddPlugin = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddPlugin = false }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Tools, Plugins & Dev", style = MaterialTheme.typography.titleLarge, color = accentColor)

        Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Agent Profiles", style = MaterialTheme.typography.titleSmall, color = accentColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.builtInProfiles.forEach { prof -> FilterChip(selected = activeProf == prof.name, onClick = { vm.selectProfile(prof) }, label = { Text(prof.name) }) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = offlineOnly, onClick = { vm.toggleOfflineOnly() }, label = { Text("Strict Offline") })
                    FilterChip(selected = confirmEveryTask, onClick = { vm.toggleConfirmEveryTask() }, label = { Text("Confirm Tasks") })
                    FilterChip(selected = devMode, onClick = { vm.toggleDevMode() }, label = { Text("Dev Mode") })
                    FilterChip(selected = stepDbg, onClick = { vm.toggleStepDebugger() }, label = { Text("Step Debugger") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenVision, modifier = Modifier.weight(1f)) { Text("Vision Model") }
                    OutlinedButton(onClick = { vm.runBenchmark(); onSwitchToChat() }, modifier = Modifier.weight(1f)) { Text("Benchmark") }
                }
                bench?.let { b -> Text("Last Benchmark (${b.modelName}): ${"%.1f".format(b.tokensPerSec)} tok/s • ${b.durationMs}ms • ${b.ramInfo}", style = MaterialTheme.typography.bodySmall, color = accentColor) }
            }
        }

        Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Built-in Tools & Notifications", style = MaterialTheme.typography.titleSmall, color = accentColor)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    toggles.forEach { (k, on) -> FilterChip(selected = on, onClick = { vm.toggleToolEnabled(k) }, label = { Text(k) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.summarizeNotifications(); onSwitchToChat() }, modifier = Modifier.weight(1f)) { Text("Summarize Notifs") }
                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.weight(1f)) { Text("Notif Access") }
                }
            }
        }

        Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Local Knowledge Base (${kbDocs.size})", style = MaterialTheme.typography.titleSmall, color = accentColor)
                    TextButton(onClick = onPickKbDoc) { Text("+ Add PDF/TXT") }
                }
                kbDocs.forEach { d ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(d, color = Color.White, style = MaterialTheme.typography.bodySmall)
                        IconButton(onClick = { vm.deleteKnowledgeDoc(d) }) { Icon(Icons.Rounded.DeleteOutline, null) }
                    }
                }
            }
        }

        Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Custom Plugins (${plugins.size})", style = MaterialTheme.typography.titleSmall, color = accentColor)
                    TextButton(onClick = { showAddPlugin = true }) { Text("+ Add Plugin") }
                }
                plugins.forEach { pl ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${pl.name} (${pl.trigger})", color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Checkbox(checked = pl.enabled, onCheckedChange = { vm.togglePlugin(pl) })
                        IconButton(onClick = { vm.deletePlugin(pl) }) { Icon(Icons.Rounded.DeleteOutline, null) }
                    }
                }
            }
        }

        val projs by vm.projects.collectAsState()
        val activeProj by vm.activeProjectId.collectAsState()
        var projName by remember { mutableStateOf("") }
        Surface(color = Color(0x18FFFFFF), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Task & Project Chats", style = MaterialTheme.typography.titleMedium, color = accentColor)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = projName, onValueChange = { projName = it }, label = { Text("Project / Task name") }, modifier = Modifier.weight(1f), singleLine = true)
                    Button(onClick = { vm.newProject(projName); projName = "" }) { Text("+ New") }
                    OutlinedButton(onClick = { vm.saveCurrentProject(projName.ifBlank { projs.firstOrNull { it.id == activeProj }?.name ?: "" }); projName = "" }) { Text("Save") }
                }
                projs.forEach { pr ->
                    val isAct = pr.id == activeProj
                    Surface(color = if (isAct) accentColor.copy(alpha = 0.16f) else Color(0x10FFFFFF), shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, if (isAct) accentColor else dynBorder), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${pr.name} (${pr.msgCount} msgs)", color = if (isAct) accentColor else Color.White, style = MaterialTheme.typography.bodyMedium)
                            }
                            TextButton(onClick = { vm.switchProject(pr.id) }) { Text(if (isAct) "Active" else "Open", color = accentColor) }
                            IconButton(onClick = { vm.deleteProject(pr.id) }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Color(0xFFFF6B6B)) }
                        }
                    }
                }
            }
        }
        val cCfg by vm.councilConfig.collectAsState()
        Surface(color = Color(0x18FFFFFF), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("LLM Council (/council <question>)", style = MaterialTheme.typography.titleMedium, color = accentColor)
                Text("Members:", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB5B5C2))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CouncilHelper.allMembers.forEach { (id, lbl) ->
                        val sel = id in cCfg.members
                        FilterChip(selected = sel, onClick = {
                            val next = if (sel && cCfg.members.size > 1) cCfg.members - id else cCfg.members + id
                            vm.saveCouncilConfig(cCfg.copy(members = next))
                        }, label = { Text(lbl) })
                    }
                }
                Text("Chairman:", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB5B5C2))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CouncilHelper.allMembers.forEach { (id, lbl) ->
                        FilterChip(selected = cCfg.chairman == id, onClick = { vm.saveCouncilConfig(cCfg.copy(chairman = id)) }, label = { Text(lbl) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = cCfg.peerReview, onCheckedChange = { vm.saveCouncilConfig(cCfg.copy(peerReview = it)) })
                    Text("Stage 2 Peer Critique (uses extra quota)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD0D0DA))
                }
            }
        }
        if (devMode && devLogs.isNotEmpty()) {
            Surface(color = Color(0x1AFFFFFF), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Dev Inspector (Latest)", style = MaterialTheme.typography.titleSmall, color = accentColor)
                    val d = devLogs.first()
                    Text("Duration: ${d.durationMs}ms\nPrompt: ${d.prompt}\nOutput: ${d.output}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFB5B5C2))
                }
            }
        }
    }
}

@Composable
fun CommandPaletteDialog(vm: MainViewModel, onDismiss: () -> Unit, onRun: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val suggestions by vm.autoSuggestions.collectAsState()
    val builtIns = listOf("/help", "call mamma", "summarise notifications", "summarise this pdf", "open yt and doomscroll", "turn on flashlight") + suggestions
    val filtered = builtIns.distinct().filter { q.isBlank() || it.contains(q, true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI Command Palette") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Search commands or type...") }, singleLine = true)
                filtered.take(6).forEach { cmd -> OutlinedButton(onClick = { onRun(cmd); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text(cmd) } }
            }
        },
        confirmButton = { if (q.isNotBlank()) Button(onClick = { onRun(q); onDismiss() }) { Text("Run") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun VisionDialog(vm: MainViewModel, onPickVisionModel: () -> Unit, onPickMmproj: () -> Unit, onDismiss: () -> Unit) {
    val vc by vm.visionConfig.collectAsState()
    var ctx by remember { mutableStateOf(vc.contextLength.toString()) }
    var imgSz by remember { mutableStateOf(vc.maxImageSize.toString()) }
    var temp by remember { mutableStateOf(vc.temperature.toString()) }
    var threads by remember { mutableStateOf(vc.threads.toString()) }
    var swap by remember { mutableStateOf(vc.autoSwapRam) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vision Model & Params") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Model: ${vc.modelName.ifBlank { "None (uses Offline OCR fallback)" }}", style = MaterialTheme.typography.bodySmall)
                Text("mmproj: ${if (vc.mmprojUri.isNotBlank()) "Loaded" else "Not set"}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onPickVisionModel, modifier = Modifier.weight(1f)) { Text("Pick VLM") }
                    OutlinedButton(onClick = onPickMmproj, modifier = Modifier.weight(1f)) { Text("Pick mmproj") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = ctx, onValueChange = { ctx = it }, label = { Text("n_ctx") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = imgSz, onValueChange = { imgSz = it }, label = { Text("Max px") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = temp, onValueChange = { temp = it }, label = { Text("Temp") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = threads, onValueChange = { threads = it }, label = { Text("Threads") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = swap, onCheckedChange = { swap = it }); Text("Auto-swap Text RAM before Vision") }
            }
        },
        confirmButton = {
            Button(onClick = {
                vm.saveVisionConfig(vc.copy(contextLength = ctx.toIntOrNull() ?: 2048, maxImageSize = (imgSz.toIntOrNull() ?: 512).coerceIn(256, 1024), temperature = temp.toFloatOrNull() ?: 0.5f, threads = (threads.toIntOrNull() ?: 4).coerceIn(1, 8), autoSwapRam = swap))
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
