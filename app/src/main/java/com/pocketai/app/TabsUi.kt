package com.pocketai.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DashboardTab(vm: MainViewModel, accentColor: Color, dynBorder: Color) {
    val ctx = LocalContext.current
    val events by vm.usageEvents.collectAsState()
    val ramTemp by vm.ramTemp.collectAsState()
    val cloudCfg by vm.cloudConfig.collectAsState()
    var keyTick by remember { mutableStateOf(0) }
    var showKeys by remember { mutableStateOf(false) }
    val (remKeys, totKeys) = remember(cloudCfg.apiKey, keyTick) { CloudHelper.keyStats(cloudCfg.apiKey) }
    val keyItems = remember(cloudCfg.apiKey, keyTick) { CloudHelper.keyListWithStatus(cloudCfg.apiKey) }
    val (remDaily, totDaily) = remember(cloudCfg.apiKey, cloudCfg.model, events.size, keyTick) { CloudHelper.remainingDailyQuota(cloudCfg.apiKey, cloudCfg.model) }
    val keyCap = remember(cloudCfg.model) { CloudHelper.dailyCap(cloudCfg.model) }
    val (rpmUsed, rpmMax, cdSec) = remember(cloudCfg.apiKey, cloudCfg.model, events.size, keyTick) { CloudHelper.rpmStatus(cloudCfg.apiKey, cloudCfg.model) }
    LaunchedEffect(remKeys, totKeys, rpmUsed, cdSec) { if (cdSec > 0 || rpmUsed > 0) { kotlinx.coroutines.delay(1000L); keyTick++ } }

    val (freeGb, usedPct) = remember(events.size, keyTick) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        val tot = mi.totalMem.coerceAtLeast(1L).toFloat()
        (mi.availMem / (1024f * 1024f * 1024f)) to (((tot - mi.availMem) * 100f) / tot).toInt().coerceIn(0, 100)
    }

    val total = events.size.coerceAtLeast(1)
    val okRate = if (events.isEmpty()) 100 else (events.count { it.success } * 100 / events.size)
    val localN = events.count { it.source == "Local" }
    val fastN = events.count { it.source == "Fast" }
    val cloudN = events.count { it.source in listOf("Gemini", "ChatGPT", "Claude") }
    val validDurs = events.map { it.durationMs }.filter { it in 1..600_000L }
    val avgMs = if (validDurs.isEmpty()) 0L else validDurs.average().toLong()
    val latSeries = remember(events.size) { events.take(10).reversed().map { it.durationMs.coerceAtLeast(10L).toFloat() } }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Stats & Telemetry", style = MaterialTheme.typography.titleLarge, color = ObsidianTheme.TextPrimary)
        ObsidianCard(glowColor = accentColor.copy(alpha = 0.6f)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("API Key Health • ${cloudCfg.provider.label}", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder)) {
                    Text("Resets 00:00 PT", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFFC4B5FD))
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularKeyGauge(remKeys, totKeys, accentColor)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val pctLeft = if (totDaily == 0) 0 else (remDaily * 100 / totDaily)
                    Text("Quota: $pctLeft% ($remDaily/$totDaily)", style = ObsidianTheme.Mono, color = ObsidianTheme.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(progress = { if (totDaily == 0) 0f else (remDaily.toFloat() / totDaily).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)), color = accentColor, trackColor = Color(0x22FFFFFF))
                    Text("Model: ${cloudCfg.model.removePrefix("gemini-")}", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (totKeys > 0) {
                        val rpmF = (rpmUsed.toFloat() / rpmMax).coerceIn(0f, 1f)
                        val rpmCol = if (cdSec > 0) Color(0xFFEF4444) else if (rpmF > 0.7f) Color(0xFFFACC15) else ObsidianTheme.Cyan
                        Text(if (cdSec > 0) "Cooldown: ${cdSec}s • $rpmUsed/$rpmMax RPM" else "$rpmUsed/$rpmMax RPM (60s)", style = ObsidianTheme.Mono, color = rpmCol)
                        LinearProgressIndicator(progress = { if (cdSec > 0) (cdSec / 60f).coerceIn(0f, 1f) else rpmF }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)), color = rpmCol, trackColor = Color(0x22FFFFFF))
                    }
                }
            }
            if (keyItems.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showKeys = !showKeys }, contentPadding = PaddingValues(0.dp)) { Text(if (showKeys) "Hide Keys (${keyItems.size})" else "Show Keys (${keyItems.size})", color = accentColor) }
                    if (remKeys < totKeys) TextButton(onClick = { CloudHelper.resetExhaustedKeys(); keyTick++ }, contentPadding = PaddingValues(0.dp)) { Text("Reset Cooldown", color = ObsidianTheme.Purple) }
                }
                AnimatedVisibility(visible = showKeys) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        keyItems.forEachIndexed { i, (k, ok) ->
                            val remK = (keyCap - CloudHelper.usedToday(k)).coerceAtLeast(0)
                            val kCd = if (ok) 0 else CloudHelper.keyCooldownSec(k)
                            Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Key ${i + 1} ••••${k.takeLast(4)}", style = ObsidianTheme.Mono, color = ObsidianTheme.TextPrimary)
                                    Text(if (ok) "$remK/$keyCap • Active" else "$remK/$keyCap • ${kCd}s", style = ObsidianTheme.Mono, color = if (ok) Color(0xFF4ADE80) else Color(0xFFFCA5A5))
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ObsidianCard(modifier = Modifier.weight(1f), radius = 18.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Latency", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                    Text(formatLatencyMs(avgMs), style = ObsidianTheme.Mono, color = ObsidianTheme.Purple)
                }
                MiniSparkline(latSeries, ObsidianTheme.Purple)
            }
            ObsidianCard(modifier = Modifier.weight(1f), radius = 18.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Memory", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                    Text("$usedPct%", style = ObsidianTheme.Mono, color = ObsidianTheme.Cyan)
                }
                MiniSparkline(listOf(usedPct * 0.85f, usedPct * 0.92f, usedPct * 0.88f, usedPct * 0.96f, usedPct.toFloat()), ObsidianTheme.Cyan)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Runs" to "${events.size}", "Success" to "$okRate%", "Avg Speed" to formatLatencyMs(avgMs)).forEach { (lbl, v) ->
                ObsidianCard(modifier = Modifier.weight(1f), radius = 16.dp) {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(v, style = ObsidianTheme.Mono.copy(fontWeight = FontWeight.Bold), color = accentColor, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        Text(lbl, style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted, maxLines = 1)
                    }
                }
            }
        }
        ObsidianCard(glowColor = ObsidianTheme.Purple) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Execution Mix", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                Text(ramTemp.ifBlank { "${"%.1f".format(freeGb)}GB free" }, style = ObsidianTheme.Mono, color = ObsidianTheme.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(modifier = Modifier.fillMaxWidth().height(10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(modifier = Modifier.weight((localN.toFloat() / total).coerceAtLeast(0.03f)).fillMaxHeight().background(Brush.horizontalGradient(listOf(ObsidianTheme.Cyan, Color(0xFF3B82F6))), RoundedCornerShape(5.dp)))
                Box(modifier = Modifier.weight((fastN.toFloat() / total).coerceAtLeast(0.03f)).fillMaxHeight().background(Brush.horizontalGradient(listOf(accentColor, ObsidianTheme.Purple)), RoundedCornerShape(5.dp)))
                Box(modifier = Modifier.weight((cloudN.toFloat() / total).coerceAtLeast(0.03f)).fillMaxHeight().background(Brush.horizontalGradient(listOf(ObsidianTheme.Pink, ObsidianTheme.Orange)), RoundedCornerShape(5.dp)))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("● Local ${localN * 100 / total}%", style = ObsidianTheme.Mono, color = ObsidianTheme.Cyan, maxLines = 1, softWrap = false)
                Text("● Fast ${fastN * 100 / total}%", style = ObsidianTheme.Mono, color = accentColor, maxLines = 1, softWrap = false)
                Text("● Cloud ${cloudN * 100 / total}%", style = ObsidianTheme.Mono, color = ObsidianTheme.Pink, maxLines = 1, softWrap = false)
            }
        }
        if (events.isNotEmpty()) {
            ObsidianCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent Activity", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                    TextButton(onClick = { vm.clearUsageStats() }, contentPadding = PaddingValues(0.dp)) { Text("Clear", color = Color(0xFFFF6B6B)) }
                }
                events.take(6).forEachIndexed { idx, e ->
                    if (idx > 0) HorizontalDivider(color = Color(0x14FFFFFF))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${if (e.success) "✓" else "✕"} [${e.source}] ${e.command.take(30)}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatLatencyMs(e.durationMs), style = ObsidianTheme.Mono, color = ObsidianTheme.Muted, maxLines = 1)
                    }
                }
            }
        }
        var qTick by remember { mutableStateOf(0) }
        val quizLog = remember(qTick, events.size) { QuizStateStore.loadLog(ctx) }
        if (quizLog.isNotEmpty()) {
            val avgQ = quizLog.map { (it.score * 100) / it.total.coerceAtLeast(1) }.average().toInt()
            ObsidianCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Quiz History (${quizLog.size}) • Avg $avgQ%", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                    TextButton(onClick = { QuizStateStore.clearLog(ctx); qTick++ }, contentPadding = PaddingValues(0.dp)) { Text("Clear", color = Color(0xFFFF6B6B)) }
                }
                quizLog.take(5).forEachIndexed { qi, q ->
                    if (qi > 0) HorizontalDivider(color = Color(0x14FFFFFF))
                    val pct = (q.score * 100) / q.total.coerceAtLeast(1)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("• ${q.topic}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${q.score}/${q.total} ($pct%)", style = ObsidianTheme.Mono, color = accentColor)
                    }
                }
            }
        }
    }
}

@Composable
fun ToolsManagerTab(vm: MainViewModel, accentColor: Color, dynBorder: Color, onPickKbDoc: () -> Unit = {}, onOpenVision: () -> Unit = {}, onSwitchToChat: () -> Unit = {}) {
    val ctx = LocalContext.current
    val activeProfile by vm.activeProfile.collectAsState()
    val toolToggles by vm.toolToggles.collectAsState()
    val kbDocs by vm.knowledgeDocs.collectAsState()
    val plugins by vm.plugins.collectAsState()
    val devMode by vm.devMode.collectAsState()
    val devLogs by vm.devLogs.collectAsState()
    val projs by vm.projects.collectAsState()
    val activeProj by vm.activeProjectId.collectAsState()
    val cCfg by vm.councilConfig.collectAsState()
    var pName by remember { mutableStateOf("") }
    var pTrig by remember { mutableStateOf("") }
    var pUrl by remember { mutableStateOf("") }
    var projName by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Tools, Projects & Council", style = MaterialTheme.typography.titleLarge, color = ObsidianTheme.TextPrimary)
        Text("Agent Profiles", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.Muted)
        vm.builtInProfiles.chunked(2).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p ->
                    val sel = activeProfile == p.name
                    ObsidianCard(modifier = Modifier.weight(1f).clickable { vm.selectProfile(p) }, radius = 16.dp, bg = if (sel) accentColor.copy(alpha = 0.16f) else ObsidianTheme.Card, glowColor = if (sel) accentColor else null) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = if (sel) accentColor else ObsidianTheme.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("ctx ${p.contextLength} • t=${p.temp}", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted)
                    }
                }
            }
        }
        Text("Built-in Tools", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.Muted)
        toolToggles.entries.toList().chunked(3).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (k, on) ->
                    Surface(color = if (on) accentColor.copy(alpha = 0.16f) else ObsidianTheme.Card, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.weight(1f).clickable { vm.toggleToolEnabled(k) }) {
                        Column(modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (on) "●" else "○", color = if (on) Color(0xFF4ADE80) else ObsidianTheme.Muted)
                            Text(k, style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        ObsidianCard {
            Text("Task & Project Chats", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
            Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.compose.foundation.text.BasicTextField(value = projName, onValueChange = { projName = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.copy(color = ObsidianTheme.TextPrimary), modifier = Modifier.weight(1f), decorationBox = { inner -> if (projName.isEmpty()) Text("New project or task...", color = ObsidianTheme.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() })
                    IconButton(onClick = { vm.newProject(projName); projName = "" }) { Icon(Icons.Rounded.Add, contentDescription = "New", tint = accentColor) }
                    IconButton(onClick = { vm.saveCurrentProject(projName.ifBlank { projs.firstOrNull { it.id == activeProj }?.name ?: "" }); projName = "" }) { Icon(Icons.Rounded.Check, contentDescription = "Save", tint = Color(0xFF4ADE80)) }
                }
            }
            projs.forEach { pr ->
                val isAct = pr.id == activeProj
                Surface(color = if (isAct) accentColor.copy(alpha = 0.14f) else ObsidianTheme.Pill, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${pr.name} (${pr.msgCount})", modifier = Modifier.weight(1f), color = if (isAct) accentColor else ObsidianTheme.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { vm.switchProject(pr.id); onSwitchToChat() }) { Text(if (isAct) "Active" else "Open", color = accentColor) }
                        IconButton(onClick = { vm.deleteProject(pr.id) }) { Icon(Icons.Rounded.Delete, contentDescription = "Del", tint = Color(0xFFFF6B6B)) }
                    }
                }
            }
        }
        var macroTick by remember { mutableStateOf(0) }
        val macros = remember(macroTick) { vm.getSavedMacros() }
        if (macros.isNotEmpty()) {
            ObsidianCard {
                Text("Saved Macros (1-Tap Replay)", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    macros.forEach { (nm, cmd) ->
                        GlassyPillButton(false, accentColor, { vm.sendMessage(cmd); onSwitchToChat() }) {
                            Text("⚡ $nm", color = ObsidianTheme.TextPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        var rTime by remember { mutableStateOf("08:00") }
        var rCmd by remember { mutableStateOf("summarise notifications") }
        var rTick by remember { mutableStateOf(0) }
        val routines = remember(rTick) { vm.getRoutines() }
        ObsidianCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Daily Routines (${routines.size})", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                if (routines.isNotEmpty()) TextButton(onClick = { vm.clearRoutines(); rTick++ }, contentPadding = PaddingValues(0.dp)) { Text("Clear", color = Color(0xFFFF6B6B)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = rTime, onValueChange = { rTime = it }, label = { Text("HH:mm") }, singleLine = true, modifier = Modifier.width(86.dp))
                OutlinedTextField(value = rCmd, onValueChange = { rCmd = it }, label = { Text("Command / Macro") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = { vm.addRoutine(rTime, rCmd); rTick++ }) { Text("Add") }
            }
            routines.forEach { (tm, cm) -> Text("• $tm -> $cm", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        ObsidianCard {
            Text("LLM Council (/council <question>)", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
            Text("1. Members", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CouncilHelper.allMembers.forEach { (id, lbl) -> val sel = id in cCfg.members; FilterChip(selected = sel, onClick = { val next = if (sel && cCfg.members.size > 1) cCfg.members - id else cCfg.members + id; vm.saveCouncilConfig(cCfg.copy(members = next)) }, label = { Text(lbl) }) }
            }
            Text("2. Chairman", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CouncilHelper.allMembers.forEach { (id, lbl) -> FilterChip(selected = cCfg.chairman == id, onClick = { vm.saveCouncilConfig(cCfg.copy(chairman = id)) }, label = { Text(lbl) }) }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Stage 2 Peer Critique", style = MaterialTheme.typography.bodySmall, color = Color(0xFFD1D5DB))
                NeonToggle(cCfg.peerReview, accentColor) { vm.saveCouncilConfig(cCfg.copy(peerReview = it)) }
            }
        }
        run {
            val dA by vm.debateModelA.collectAsState()
            val dB by vm.debateModelB.collectAsState()
            val dTurns by vm.debateTurns.collectAsState()
            val dActive by vm.isDebating.collectAsState()
            var dTopic by remember { mutableStateOf("") }
            val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            val fm = androidx.compose.ui.platform.LocalFocusManager.current
            ObsidianCard {
                Text("Autonomous Model Talk (/debate <topic>)", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                Text("Model A", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CouncilHelper.allMembers.forEach { (id, lbl) -> FilterChip(selected = dA == id, onClick = { vm.saveDebateConfig(id, dB, dTurns) }, label = { Text(lbl) }) }
                }
                Text("Model B", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CouncilHelper.allMembers.forEach { (id, lbl) -> FilterChip(selected = dB == id, onClick = { vm.saveDebateConfig(dA, id, dTurns) }, label = { Text(lbl) }) }
                }
                Text("Rounds (2 msgs each)", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                var dTurnsTxt by remember(dTurns) { mutableStateOf(if (dTurns == 0) "" else dTurns.toString()) }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 4, 8, 20, 50, 0).forEach { n -> FilterChip(selected = dTurns == n, onClick = { vm.saveDebateConfig(dA, dB, n) }, label = { Text(if (n == 0) "∞" else "$n") }) }
                }
                OutlinedTextField(
                    value = dTurnsTxt,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(3)
                        dTurnsTxt = digits
                        vm.saveDebateConfig(dA, dB, digits.toIntOrNull() ?: 0)
                    },
                    placeholder = { Text("Custom rounds (0 or blank = ∞)") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = dTopic, onValueChange = { dTopic = it }, placeholder = { Text("Topic (e.g. Is AGI possible by 2030?)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val smpSt by vm.smpStatus.collectAsState()
                var showSmpViewer by remember { mutableStateOf(false) }
                var smpViewRaw by remember { mutableStateOf(false) }
                if (smpSt != null && smpSt!!.lastSeq > 0) {
                    Text("Saved SMP v1 • R${smpSt!!.round} • ${smpSt!!.facts.size} facts • ${smpSt!!.lessons.size} lessons", style = ObsidianTheme.Mono.copy(fontSize = 11.sp), color = ObsidianTheme.Cyan)
                }
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = dActive || dTopic.isNotBlank(),
                        onClick = {
                            if (dActive) vm.stopModelTalk() else {
                                kb?.hide(); fm.clearFocus()
                                val tp = dTopic.trim()
                                onSwitchToChat()
                                vm.startModelTalk(tp)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (dActive) Color(0xFFEF4444) else accentColor)
                    ) { Text(if (dActive) "Stop Talk" else "Start Talk", color = Color.White) }
                    if (!dActive && smpSt != null && smpSt!!.lastSeq > 0) {
                        OutlinedButton(onClick = { vm.resumeModelTalk(dTurns); onSwitchToChat() }) { Text("Resume", color = accentColor, maxLines = 1) }
                        OutlinedButton(onClick = { vm.exportModelTalk() }) { Text("Export", color = ObsidianTheme.TextPrimary, maxLines = 1) }
                        OutlinedButton(onClick = { showSmpViewer = true }) { Text("View Log", color = ObsidianTheme.Cyan, maxLines = 1) }
                        OutlinedButton(onClick = { vm.clearModelTalk() }) { Text("Clear", color = Color(0xFFFF6B6B), maxLines = 1) }
                    }
                }
                if (showSmpViewer) {
                    val viewerTxt = remember(showSmpViewer, smpViewRaw, smpSt?.lastSeq) {
                        if (smpViewRaw) runCatching { SmpProtocol.stateFile(ctx).readText() }.getOrDefault("{}")
                        else SmpProtocol.exportTranscript(ctx)
                    }
                    AlertDialog(
                        onDismissRequest = { showSmpViewer = false },
                        containerColor = ObsidianTheme.Card,
                        title = {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("SMP Conversation File", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilterChip(selected = !smpViewRaw, onClick = { smpViewRaw = false }, label = { Text("Log") })
                                    FilterChip(selected = smpViewRaw, onClick = { smpViewRaw = true }, label = { Text("JSON") })
                                }
                            }
                        },
                        text = {
                            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                                Text(viewerTxt, style = ObsidianTheme.Mono.copy(fontSize = 11.sp), color = Color(0xFFE5E7EB))
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showSmpViewer = false }) { Text("Close", color = accentColor) }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                                    .setPrimaryClip(android.content.ClipData.newPlainText("SMP Log", viewerTxt))
                                android.widget.Toast.makeText(ctx, "Copied!", android.widget.Toast.LENGTH_SHORT).show()
                            }) { Text("Copy", color = ObsidianTheme.Cyan) }
                        }
                    )
                }
            }
        }
        ObsidianCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Knowledge Base (${kbDocs.size})", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { TextButton(onClick = onPickKbDoc, contentPadding = PaddingValues(0.dp)) { Text("+ Add Doc", color = accentColor) }; TextButton(onClick = onOpenVision, contentPadding = PaddingValues(0.dp)) { Text("Vision", color = ObsidianTheme.Cyan) } } }
            kbDocs.forEach { d -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("• $d", modifier = Modifier.weight(1f), color = Color(0xFFD1D5DB), maxLines = 1, overflow = TextOverflow.Ellipsis); TextButton(onClick = { vm.deleteKnowledgeDoc(d) }) { Text("Remove", color = Color(0xFFFF6B6B)) } } }
        }
        ObsidianCard {
            Text("Custom Plugins (${plugins.size})", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { OutlinedTextField(value = pName, onValueChange = { pName = it }, label = { Text("Name") }, modifier = Modifier.weight(1f), singleLine = true); OutlinedTextField(value = pTrig, onValueChange = { pTrig = it }, label = { Text("Trigger") }, modifier = Modifier.weight(1f), singleLine = true) }
            OutlinedTextField(value = pUrl, onValueChange = { pUrl = it }, label = { Text("URL with {QUERY}") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Button(onClick = { if (pName.isNotBlank() && pTrig.isNotBlank()) { vm.addPlugin(pName, pTrig, "OPEN_URL", pUrl); pName = ""; pTrig = ""; pUrl = "" } }) { Text("Add Plugin") }
        }
        ObsidianCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("Developer Inspector", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary); NeonToggle(devMode, accentColor) { vm.toggleDevMode() } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, modifier = Modifier.weight(1f)) { Text("Accessibility") }; OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.weight(1f)) { Text("Notif Access") } }
            if (devMode && devLogs.isNotEmpty()) { val d = devLogs.first(); Text("${formatLatencyMs(d.durationMs)} • ${d.prompt.take(90)}", style = ObsidianTheme.Mono, color = ObsidianTheme.Muted) }
        }
    }
}

@Composable
fun CommandPaletteDialog(vm: MainViewModel, onDismiss: () -> Unit, onRun: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    val suggestions by vm.autoSuggestions.collectAsState()
    val builtIns = listOf("/help", "/council ", "/research ", "call mamma", "summarise this pdf", "open yt and doomscroll") + suggestions
    val filtered = builtIns.distinct().filter { q.isBlank() || it.contains(q, true) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("AI Command Palette") }, text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Search commands or type...") }, singleLine = true); filtered.take(6).forEach { cmd -> OutlinedButton(onClick = { onRun(cmd); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text(cmd) } } } }, confirmButton = { if (q.isNotBlank()) Button(onClick = { onRun(q); onDismiss() }) { Text("Run") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

@Composable
fun VisionDialog(vm: MainViewModel, onPickVisionModel: () -> Unit, onPickMmproj: () -> Unit, onDismiss: () -> Unit) {
    val vc by vm.visionConfig.collectAsState()
    var ctx by remember { mutableStateOf(vc.contextLength.toString()) }; var imgSz by remember { mutableStateOf(vc.maxImageSize.toString()) }; var temp by remember { mutableStateOf(vc.temperature.toString()) }; var threads by remember { mutableStateOf(vc.threads.toString()) }; var swap by remember { mutableStateOf(vc.autoSwapRam) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Vision Model & Params") }, text = { Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("Model: ${vc.modelName.ifBlank { "None (uses Offline OCR / Gemini Vision)" }}", style = MaterialTheme.typography.bodySmall); Text("mmproj: ${if (vc.mmprojUri.isNotBlank()) "Loaded" else "Not set"}", style = MaterialTheme.typography.bodySmall); Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { OutlinedButton(onClick = onPickVisionModel, modifier = Modifier.weight(1f)) { Text("Pick VLM") }; OutlinedButton(onClick = onPickMmproj, modifier = Modifier.weight(1f)) { Text("Pick mmproj") } }; Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { OutlinedTextField(value = ctx, onValueChange = { ctx = it }, label = { Text("n_ctx") }, modifier = Modifier.weight(1f), singleLine = true); OutlinedTextField(value = imgSz, onValueChange = { imgSz = it }, label = { Text("Max px") }, modifier = Modifier.weight(1f), singleLine = true) }; Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { OutlinedTextField(value = temp, onValueChange = { temp = it }, label = { Text("Temp") }, modifier = Modifier.weight(1f), singleLine = true); OutlinedTextField(value = threads, onValueChange = { threads = it }, label = { Text("Threads") }, modifier = Modifier.weight(1f), singleLine = true) }; Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = swap, onCheckedChange = { swap = it }); Text("Auto-swap Text RAM before Vision") } } }, confirmButton = { Button(onClick = { vm.saveVisionConfig(vc.copy(contextLength = ctx.toIntOrNull() ?: 2048, maxImageSize = (imgSz.toIntOrNull() ?: 512).coerceIn(256, 1024), temperature = temp.toFloatOrNull() ?: 0.5f, threads = (threads.toIntOrNull() ?: 4).coerceIn(1, 8), autoSwapRam = swap)); onDismiss() }) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}
