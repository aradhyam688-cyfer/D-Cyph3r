package com.pocketai.app

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel

private val GlassColors = darkColorScheme(
    primary = Color(0xFFA6FF3B),
    onPrimary = Color(0xFF0A0F05),
    secondary = Color(0xFFA6FF3B),
    secondaryContainer = Color(0x33A6FF3B),
    onSecondaryContainer = Color(0xFFD8FF9C),
    background = Color(0xFF060608),
    onBackground = Color(0xFFF0F0F5),
    surface = Color(0xFF121216),
    onSurface = Color(0xFFF0F0F5),
    surfaceVariant = Color(0xFF1A1A20),
    onSurfaceVariant = Color(0xFF9C9CA8),
    error = Color(0xFFFF5252)
)

private val GlassBorder = Brush.linearGradient(listOf(Color(0x48FFFFFF), Color(0x12FFFFFF)))
private val GlassFill = Color(0x1AFFFFFF)

class MainActivity : ComponentActivity() {
    private var onSchedResume: (() -> Unit)? = null
    private var onTrimMemCb: (() -> Unit)? = null
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) onTrimMemCb?.invoke() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); onSchedResume?.invoke() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("pocketai_crash", MODE_PRIVATE)
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            prefs.edit().putString("last_crash", android.util.Log.getStackTraceString(e)).apply()
            prevHandler?.uncaughtException(t, e)
        }
        val crash = prefs.getString("last_crash", null)
        val shared = intent?.getStringExtra(Intent.EXTRA_PROCESS_TEXT) ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
        val sharedStream = if (android.os.Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java) else @Suppress("DEPRECATION") intent?.getParcelableExtra(Intent.EXTRA_STREAM)
        val sharedMime = intent?.type.orEmpty()
        val openPal = intent?.getBooleanExtra("open_palette", false) == true
        setContent {
            val rootVm: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
            val rootTc by rootVm.themeConfig.collectAsState()
            val rootAcc = Color(rootTc.accentHex)
            val permMulti = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
            LaunchedEffect(Unit) {
                onSchedResume = { rootVm.checkDueScheduledMessages() }
                onTrimMemCb = { rootVm.onLowMemoryTrim() }
                rootVm.checkDueScheduledMessages()
                val req = mutableListOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
                if (android.os.Build.VERSION.SDK_INT >= 33) req.add(Manifest.permission.POST_NOTIFICATIONS)
                val miss = req.filter { ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED }
                if (miss.isNotEmpty()) permMulti.launch(miss.toTypedArray())
            }
            MaterialTheme(colorScheme = GlassColors.copy(primary = rootAcc, secondary = rootAcc, secondaryContainer = rootAcc.copy(alpha = 0.22f), onSecondaryContainer = rootAcc)) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    var showCrash by remember { mutableStateOf(crash) }
                    if (showCrash != null) {
                        Column(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(12.dp)) {
                            Button(onClick = {
                                prefs.edit().remove("last_crash").apply()
                                showCrash = null
                            }) { Text("Clear & Retry") }
                            Spacer(Modifier.height(8.dp))
                            LazyColumn { item { Text(showCrash ?: "") } }
                        }
                    } else {
                        PocketAIScreen(sharedText = shared, initialStream = sharedStream, initialMime = sharedMime, openPal = openPal, vm = rootVm)
                    }
                }
            }
        }
    }
}

private fun formatRichText(raw: String): AnnotatedString {
    var t = raw
        .replace("\\[", "").replace("\\]", "")
        .replace("\\(", "").replace("\\)", "")
        .replace("\\gamma", "γ").replace("\\sigma", "σ").replace("\\theta", "θ")
        .replace("\\alpha", "α").replace("\\beta", "β").replace("\\pi", "π")
        .replace("\\Delta", "Δ").replace("\\lambda", "λ").replace("\\omega", "ω").replace("\\mu", "μ")
        .replace("\\times", "×").replace("\\cdot", "·").replace("\\leq", "≤").replace("\\geq", "≥")
        .replace("\\neq", "≠").replace("\\approx", "≈").replace("\\sqrt", "√")
        .replace("\\cos", "cos").replace("\\sin", "sin").replace("\\tan", "tan")
    t = Regex("""\\frac\{([^}]+)\}\{([^}]+)\}""").replace(t) { "(${it.groupValues[1]}/${it.groupValues[2]})" }
    val parts = t.split("**")
    return buildAnnotatedString {
        parts.forEachIndexed { idx, part ->
            if (idx % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
            else append(part)
        }
    }
}

@Composable
private fun GlassPillNavBar(activeTab: Int, accentColor: Color, borderColor: Color, labelMode: Int = 0, onSelect: (Int) -> Unit) {
    Surface(
        color = Color(0xD9101016),
        shape = RoundedCornerShape(32.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).height(54.dp)
    ) {
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 5.dp)) {
            val slotW = maxWidth / 4f
            val indicatorX by animateDpAsState(targetValue = slotW * activeTab, animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f), label = "pillX")
            Box(
                modifier = Modifier.offset(x = indicatorX).width(slotW).fillMaxHeight().padding(horizontal = 2.dp)
                    .background(accentColor.copy(alpha = 0.24f), RoundedCornerShape(24.dp))
                    .border(1.dp, accentColor.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
            )
            Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                listOf(
                    Triple(0, Icons.Rounded.SmartToy, "Chat"),
                    Triple(1, Icons.Rounded.Build, "Tools"),
                    Triple(2, Icons.Rounded.BarChart, "Stats"),
                    Triple(3, Icons.Rounded.Info, "Updates")
                ).forEach { (idx, icon, lbl) ->
                    val sel = activeTab == idx
                    val iconTint by animateColorAsState(if (sel) accentColor else Color(0xFF9C9CA8), tween(220), label = "ntint")
                    val sc by animateFloatAsState(if (sel) 1.05f else 0.96f, spring(dampingRatio = 0.82f, stiffness = 420f), label = "nsc")
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(1f).fillMaxHeight().graphicsLayer { scaleX = sc; scaleY = sc }
                            .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onSelect(idx)
                            }
                    ) {
                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp).animateContentSize(spring(stiffness = 420f))) {
                        Icon(icon, contentDescription = lbl, tint = iconTint, modifier = Modifier.size(18.dp))
                        if (labelMode == 1 || (labelMode == 0 && sel)) {
                            Spacer(Modifier.width(4.dp))
                            Text(lbl, color = iconTint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
fun ColorWheelPicker(selectedColor: Color, onColorChange: (Color) -> Unit) {
    var valBright by remember { mutableStateOf(1f) }
    var lastHue by remember { mutableStateOf(0f) }
    var lastSat by remember { mutableStateOf(0.8f) }
    fun pickAt(x: Float, y: Float, sizePx: Float) {
        val r = sizePx / 2f
        val dx = x - r; val dy = y - r
        val dist = kotlin.math.hypot(dx, dy)
        if (dist <= r) {
            val angle = ((Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())) + 360.0) % 360.0).toFloat()
            val sat = (dist / r).coerceIn(0f, 1f)
            lastHue = angle; lastSat = sat
            onColorChange(Color.hsv(angle, sat, valBright))
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(modifier = Modifier.size(160.dp)) {
            androidx.compose.foundation.Canvas(
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures { off -> pickAt(off.x, off.y, size.width.toFloat()) } }
                    .pointerInput(Unit) { detectDragGestures { ch, _ -> ch.consume(); pickAt(ch.position.x, ch.position.y, size.width.toFloat()) } }
            ) {
                val r = size.minDimension / 2f
                val hues = (0..360 step 15).map { Color.hsv(it.toFloat(), 1f, valBright) }
                drawCircle(Brush.sweepGradient(hues), radius = r)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = valBright), Color.Transparent), radius = r), radius = r)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(selectedColor).border(1.dp, Color.White, CircleShape))
            Slider(value = valBright, onValueChange = { valBright = it; onColorChange(Color.hsv(lastHue, lastSat, it)) }, valueRange = 0.25f..1f, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PocketAIScreen(sharedText: String? = null, initialStream: android.net.Uri? = null, initialMime: String = "", openPal: Boolean = false, vm: MainViewModel = viewModel()) {
    LaunchedEffect(sharedText) { if (!sharedText.isNullOrBlank()) vm.sendMessage("Explain this: $sharedText") }
    val context = LocalContext.current
    val messages by vm.messages.collectAsState()
    val status by vm.status.collectAsState()
    val memoryCount by vm.memoryCount.collectAsState()
    val fastAuto by vm.fastAuto.collectAsState()
    val liveWeb by vm.liveWeb.collectAsState()
    val cloudCfg by vm.cloudConfig.collectAsState()
    val voiceCfg by vm.voiceConfig.collectAsState()
    val modelCfg by vm.modelConfig.collectAsState()
    val recentModels by vm.recentModels.collectAsState()
    val autoLoadLast by vm.autoLoadLast.collectAsState()
    val isGenerating by vm.isGenerating.collectAsState()
    val isNavigating by vm.isNavigating.collectAsState()
    val pending by vm.pendingConfirmation.collectAsState()
    val activeTask by vm.activeTask.collectAsState()
    val choices by vm.choicePrompt.collectAsState()
    val themeCfg by vm.themeConfig.collectAsState()
    val pendingCall by vm.pendingCallContact.collectAsState()
    val ramTemp by vm.ramTemp.collectAsState()
    val dlStatus by vm.downloadStatus.collectAsState()
    var activeTab by remember { mutableStateOf(0) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showPalette by remember { mutableStateOf(openPal) }
    var showVisionDialog by remember { mutableStateOf(false) }
    val dbgWait by vm.debugWaiting.collectAsState()
    val floatMode by vm.floatingMode.collectAsState()
    var showAttachMenu by remember { mutableStateOf(false) }
    val stagedImages = remember { mutableStateListOf<android.net.Uri>() }
    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            val f = java.io.File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
            f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
            stagedImages.add(android.net.Uri.fromFile(f))
        }
    }
    val attachPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { it ->
            val mt = context.contentResolver.getType(it).orEmpty()
            if (mt.startsWith("image/")) {
                if (it !in stagedImages) stagedImages.add(it)
            } else {
                vm.attachDocumentUri(it)
            }
        }
    }
    val kbPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importKnowledgeDoc(it, it.lastPathSegment ?: "doc") } }
    val vlmPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION); vm.saveVisionConfig(vm.visionConfig.value.copy(modelUri = it.toString(), modelName = it.lastPathSegment ?: "VLM")) } }
    val mmprojPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION); vm.saveVisionConfig(vm.visionConfig.value.copy(mmprojUri = it.toString())) } }
    LaunchedEffect(initialStream) {
        if (initialStream != null) {
            if (initialMime.startsWith("image/")) { if (initialStream !in stagedImages) stagedImages.add(initialStream) }
            else if (initialMime == "application/pdf") vm.importKnowledgeDoc(initialStream, "shared.pdf")
        }
    }
    LaunchedEffect(Unit) { vm.refreshRamTemp() }

    var input by remember { mutableStateOf("") }
    var voiceEnabled by remember { mutableStateOf(context.getSharedPreferences("ui_flags", android.content.Context.MODE_PRIVATE).getBoolean("voiceEnabled", true)) }
    var isListening by remember { mutableStateOf(false) }
    var voiceStatus by remember { mutableStateOf<String?>(null) }
    var showCloudDialog by remember { mutableStateOf(false) }
    var showModelsDialog by remember { mutableStateOf(false) }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var showParamsDialog by remember { mutableStateOf(false) }
    var showSmpDialog by remember { mutableStateOf(false) }
    val uiPrefs = remember { context.getSharedPreferences("ui_flags", android.content.Context.MODE_PRIVATE) }
    var showOverlayPrompt by remember { mutableStateOf(!android.provider.Settings.canDrawOverlays(context) && !uiPrefs.getBoolean("seenOverlay", false)) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) runCatching { listState.scrollToItem(messages.lastIndex) }
    }

    val voice = remember {
        VoiceController(
            context = context,
            onListeningChanged = { isListening = it },
            onResult = { spoken -> voiceStatus = null; vm.sendMessage(spoken) },
            onError = { err -> voiceStatus = err }
        )
    }

    LaunchedEffect(voiceCfg) { voice.applyVoiceSettings(voiceCfg.voiceName, voiceCfg.pitch, voiceCfg.rate, voiceCfg.langTag, voiceCfg.metallic, voiceCfg.wakeWord) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP) vm.onAppBackgrounded()
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs); voice.release() }
    }

    var allowAutoSpeak by remember { mutableStateOf(false) }
    var lastSpokenKey by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1800L); allowAutoSpeak = true }
    LaunchedEffect(isGenerating, messages.size, messages.lastOrNull()?.text, allowAutoSpeak) {
        val last = messages.lastOrNull()
        val key = "${messages.size}:${last?.role}:${last?.text?.hashCode()}"
        if (!allowAutoSpeak) { lastSpokenKey = key; return@LaunchedEffect }
        if (!isGenerating && voiceEnabled && last != null && (last.role == "Assistant" || last.role.startsWith("Cloud")) && last.text.isNotBlank() && key != lastSpokenKey) {
            lastSpokenKey = key
            voice.speak(last.text)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voice.startListening() else voiceStatus = "Microphone permission denied"
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            vm.loadModel(it.toString())
        }
    }
    if (showParamsDialog) ParamsSheet(vm, modelCfg, Color(themeCfg.accentHex)) { showParamsDialog = false }

    if (showModelsDialog) ModelsSheet(vm, Color(themeCfg.accentHex), { picker.launch(arrayOf("*/*")) }, { showParamsDialog = true }, { showCloudDialog = true }, { showVisionDialog = true }, { showVoiceDialog = true }) { showModelsDialog = false }

    if (showVoiceDialog) VoiceWakeSheet(vm, voice, voiceCfg, Color(themeCfg.accentHex), voiceEnabled, { en -> voiceEnabled = en; uiPrefs.edit().putBoolean("voiceEnabled", en).apply(); if (!en) voice.stopSpeaking() }, { val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; if (!ok) micPermLauncher.launch(Manifest.permission.RECORD_AUDIO); ok }) { showVoiceDialog = false }

    LaunchedEffect(choices) {
        if (choices.isNotEmpty() && voiceEnabled) {
            val opts = choices.take(4).mapIndexed { idx, el -> "${idx + 1}. ${el.displayLabel.take(28)}" }.joinToString(", ")
            voice.speak("Multiple contacts found: $opts. Say a number or name.")
            kotlinx.coroutines.delay(2400L)
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voice.startListening()
        }
    }
    if (showOverlayPrompt) {
        AlertDialog(
            onDismissRequest = { uiPrefs.edit().putBoolean("seenOverlay", true).apply(); showOverlayPrompt = false },
            title = { Text("Enable Floating & Pop-up Window") },
            text = { Text("To show the Floating Assistant and automatically return to D-Cyph3r after opening WhatsApp/PDFs, enable 'Display over other apps' and (on HyperOS) 'Display pop-up windows while running in the background'.") },
            confirmButton = {
                Button(onClick = {
                    uiPrefs.edit().putBoolean("seenOverlay", true).apply(); showOverlayPrompt = false
                    runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))) }
                }) { Text("Overlay Settings") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        uiPrefs.edit().putBoolean("seenOverlay", true).apply(); showOverlayPrompt = false
                        runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))) }
                    }) { Text("App Perms") }
                    TextButton(onClick = { uiPrefs.edit().putBoolean("seenOverlay", true).apply(); showOverlayPrompt = false }) { Text("Later") }
                }
            }
        )
    }
    if (showSmpDialog) {
        val dA by vm.debateModelA.collectAsState()
        val dB by vm.debateModelB.collectAsState()
        val dTurns by vm.debateTurns.collectAsState()
        val dActive by vm.isDebating.collectAsState()
        val smpSt by vm.smpStatus.collectAsState()
        var dTopic by remember { mutableStateOf("") }
        var dTurnsTxt by remember(dTurns) { mutableStateOf(if (dTurns == 0) "" else dTurns.toString()) }
        var showRawLog by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showSmpDialog = false },
            containerColor = ObsidianTheme.Card,
            title = { Text("Autonomous Model Talk (SMP v1)", style = MaterialTheme.typography.titleSmall, color = ObsidianTheme.TextPrimary) },
            text = {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showRawLog) {
                        val txt = remember(smpSt?.lastSeq) { SmpProtocol.exportTranscript(context) }
                        Text(txt, style = ObsidianTheme.Mono.copy(fontSize = 11.sp), color = Color(0xFFE5E7EB))
                    } else {
                        Text("Model A", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CouncilHelper.allMembers.forEach { (id, lbl) -> FilterChip(selected = dA == id, onClick = { vm.saveDebateConfig(id, dB, dTurns) }, label = { Text(lbl) }) }
                        }
                        Text("Model B", style = MaterialTheme.typography.labelSmall, color = ObsidianTheme.Muted)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CouncilHelper.allMembers.forEach { (id, lbl) -> FilterChip(selected = dB == id, onClick = { vm.saveDebateConfig(dA, id, dTurns) }, label = { Text(lbl) }) }
                        }
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(2, 4, 8, 20, 50, 0).forEach { n -> FilterChip(selected = dTurns == n, onClick = { vm.saveDebateConfig(dA, dB, n) }, label = { Text(if (n == 0) "∞" else "$n") }) }
                        }
                        OutlinedTextField(
                            value = dTurnsTxt,
                            onValueChange = { raw -> val dg = raw.filter { it.isDigit() }.take(3); dTurnsTxt = dg; vm.saveDebateConfig(dA, dB, dg.toIntOrNull() ?: 0) },
                            placeholder = { Text("Custom rounds (0/blank = ∞)") },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(value = dTopic, onValueChange = { dTopic = it }, placeholder = { Text("Topic...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (smpSt != null && smpSt!!.lastSeq > 0) {
                            Text("Saved: R${smpSt!!.round} • ${smpSt!!.facts.size} facts • ${smpSt!!.lessons.size} lessons", style = ObsidianTheme.Mono.copy(fontSize = 11.sp), color = ObsidianTheme.Cyan)
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!showRawLog && !dActive && smpSt != null && smpSt!!.lastSeq > 0) {
                        TextButton(onClick = { showSmpDialog = false; vm.resumeModelTalk(dTurns) }) { Text("Resume", color = ObsidianTheme.Cyan) }
                    }
                    Button(
                        enabled = showRawLog || dActive || dTopic.isNotBlank(),
                        onClick = {
                            if (showRawLog) showRawLog = false
                            else if (dActive) { vm.stopModelTalk(); showSmpDialog = false }
                            else { vm.startModelTalk(dTopic.trim()); showSmpDialog = false }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (dActive && !showRawLog) Color(0xFFEF4444) else Color(themeCfg.accentHex))
                    ) { Text(if (showRawLog) "Back" else if (dActive) "Stop" else "Start", color = Color.White) }
                }
            },
            dismissButton = {
                Row {
                    if (!showRawLog && smpSt != null && smpSt!!.lastSeq > 0) {
                        TextButton(onClick = { showRawLog = true }) { Text("Log", color = ObsidianTheme.Cyan) }
                        TextButton(onClick = { vm.clearModelTalk() }) { Text("Clear", color = Color(0xFFFF6B6B)) }
                    }
                    TextButton(onClick = { showSmpDialog = false }) { Text("Close", color = ObsidianTheme.Muted) }
                }
            }
        )
    }
    if (showCloudDialog) CloudApiSheet(vm, cloudCfg, Color(themeCfg.accentHex)) { showCloudDialog = false }

    LaunchedEffect(choices) {
        if (choices.isNotEmpty() && voiceEnabled) {
            val opts = choices.mapIndexed { idx, el -> "${idx + 1}, ${el.displayLabel.take(28)}" }.joinToString(". ")
            voice.speak("Multiple matches found. $opts. Say the number or name.") {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) voice.startListening()
            }
        }
    }
    if (choices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { vm.dismissChoices() },
            title = { Text("Multiple Matches Found") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    choices.forEach { el ->
                        OutlinedButton(onClick = { vm.selectChoice(el) }, modifier = Modifier.fillMaxWidth()) { Text(el.displayLabel.take(45)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { vm.dismissChoices() }) { Text("Cancel") } }
        )
    }

    pending?.let { action ->
        AlertDialog(
            onDismissRequest = { vm.confirmPendingAction(false) },
            title = { Text("Confirm Action") },
            text = { Text(action.description) },
            confirmButton = { Button(onClick = { vm.confirmPendingAction(true) }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { vm.confirmPendingAction(false) }) { Text("Deny") } }
        )
    }

    val accentColor = Color(themeCfg.accentHex)
    val bgColor = when (themeCfg.bgMode) { 1 -> Color(0xFF000000); 2 -> Color(0xFF0B1020); else -> Color(0xFF060608) }
    val dynBorder = Color.White.copy(alpha = themeCfg.borderAlpha)
    val dynGlass = Color.White.copy(alpha = themeCfg.glassAlpha)
    val dynCorner = themeCfg.cornerRadius.dp

    pendingCall?.let { person ->
        AlertDialog(
            onDismissRequest = { vm.dismissCallPrompt() },
            title = { Text("Call $person") },
            text = { Text("Choose how you want to place the call:") },
            confirmButton = { Button(onClick = { vm.confirmCallMethod(true) }) { Text("WhatsApp") } },
            dismissButton = { OutlinedButton(onClick = { vm.confirmCallMethod(false) }) { Text("Phone") } }
        )
    }

    if (showPalette) CommandPaletteSheet(vm, accentColor, onDismiss = { showPalette = false }, onRun = { vm.sendMessage(it) })
    if (showVisionDialog) VisionDialog(vm, onPickVisionModel = { vlmPicker.launch(arrayOf("*/*")) }, onPickMmproj = { mmprojPicker.launch(arrayOf("*/*")) }, onDismiss = { showVisionDialog = false })
    if (showThemeDialog) ThemeStudioSheet(vm, themeCfg) { showThemeDialog = false }

    val bgBrush = when (themeCfg.bgMode) {
        3 -> Brush.verticalGradient(listOf(Color(0xFF280710), Color(0xFF0A0408), Color(0xFF000000)))
        4 -> Brush.verticalGradient(listOf(Color(0xFF052420), Color(0xFF0D0824), Color(0xFF050508)))
        5 -> Brush.verticalGradient(listOf(Color(0xFF071B36), Color(0xFF060B18), Color(0xFF020408)))
        6 -> Brush.verticalGradient(listOf(Color(0xFF2E1205), Color(0xFF12060A), Color(0xFF050304)))
        else -> Brush.verticalGradient(listOf(bgColor, bgColor))
    }
    Box(modifier = Modifier.fillMaxSize().background(bgBrush)) {
        HorizonGlowBackground(accentColor, themeCfg.glowIntensity)

        Column(modifier = Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
            AnimatedContent(
                targetState = activeTab,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val fwd = targetState > initialState
                    (fadeIn(tween(260, delayMillis = 50, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { if (fwd) it / 4 else -it / 4 } +
                        androidx.compose.animation.scaleIn(initialScale = 0.96f, animationSpec = tween(320, easing = FastOutSlowInEasing))) togetherWith
                        (fadeOut(tween(180, easing = LinearOutSlowInEasing)) +
                        slideOutHorizontally(tween(220, easing = LinearOutSlowInEasing)) { if (fwd) -it / 6 else it / 6 }) using SizeTransform(clip = false)
                },
                label = "tab_anim"
            ) { tabIdx ->
                when (tabIdx) {
                    1 -> Box(modifier = Modifier.fillMaxSize()) { ToolsManagerTab(vm, accentColor, dynBorder, onPickKbDoc = { kbPicker.launch(arrayOf("*/*")) }, onOpenVision = { showVisionDialog = true }, onSwitchToChat = { activeTab = 0 }) }
                    2 -> Box(modifier = Modifier.fillMaxSize()) { DashboardTab(vm, accentColor, dynBorder) }
                    3 -> Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Updates & Credits", style = MaterialTheme.typography.titleLarge, color = Color.White)
                        ObsidianCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(modifier = Modifier.size(40.dp).background(accentColor.copy(alpha = 0.18f), CircleShape).border(1.dp, accentColor, CircleShape), contentAlignment = Alignment.Center) {
                                    Text("DC", style = ObsidianTheme.Mono.copy(fontWeight = FontWeight.Bold), color = accentColor)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("aradhyam688-cyfer", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                    Text("Creator & Lead Developer • D-Cyph3r", style = MaterialTheme.typography.labelSmall, color = Color(0xFF4ADE80))
                                }
                            }
                            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("llamacpp-kotlin", "Qwen2.5", "Gemini Vision", "Jetpack Compose", "Room").forEach { st ->
                                    Surface(color = ObsidianTheme.Pill, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder)) {
                                        Text(st, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFFD1D5DB))
                                    }
                                }
                            }
                        }
                                            TimelineVersionCard(
                        "Quick Guide",
                        "How Local, Cloud, HUD & Automation work",
                        listOf(
                            "Routing: Fast rules run first (0ms) -> Local Ultron GGUF offline -> Cloud (Gemini/OpenAI/Claude) for /cloud, /council, or Vision when online.",
                            "Floating HUD: Drag ✦ D-Cyph3r anywhere; use Summarize / Reply / Extract, 'solve question N' (auto-scrolls up/down), Paste into any app, or + Project to save.",
                            "Hybrid Automation: Uses Accessibility + loop guard + paste fallback, escalating to Gemini Vision (online) or ML Kit OCR (offline) with persistent coordinate caching.",
                            "Macros & System: Save commands with '/macro save <name>' for <1s 1-tap replay in Tools. Say 'turn on wifi/bluetooth/hotspot/dnd' to toggle Quick Settings."
                        ),
                        Color(0xFF22D3EE)
                    )
                    Text("Changelog", style = MaterialTheme.typography.titleMedium, color = ObsidianTheme.Muted)
                        TimelineVersionCard("v3.6", "Phase 4: Files, Live Voice, Flashcards & Routines", listOf("DeviceFileHelper: /export pdf/csv/md/txt + Downloads search/read", "Interactive /cards tap-to-flip study flashcards", "Hands-Free Live Voice Loop in Voice Settings", "Daily Routines scheduler in Tools tab"), accentColor, defaultOpen = true)
                        TimelineVersionCard("v3.5", "Phase 3: Cloud Planner, Quizzes & VIP Rules", listOf("1-Call Cloud Planner -> Local Accessibility execution", "Interactive /quiz cards (custom count + 2-line explanations + Quiz History)", "Gemini-style composer pill, HUD Paste/+ Project & Quick Settings toggles", "VIP notification alerts (/vip <name>) + Low-RAM Ultra-Light Health Guard"), Color(0xFFF97316))
                        TimelineVersionCard("v3.4", "Hybrid Automation, Macros & Glass Studio", listOf("3-tier fallback: Cache -> Gemini Vision -> Offline OCR + Local", "Instant /macro save, list, del & 1-word replay (<1s)", "1st-10th cross-scroll ordinal tapping", "Theme Studio: Glass Opacity, Border Glow & Dual Aurora"), Color(0xFF22D3EE))
                        TimelineVersionCard("v3.3", "LLM Council, Gemini Vision & Obsidian UI", listOf("3-stage /council across Local + Gemini + OpenAI + Claude", "Gemini Vision direct PDF/screen/camera reading", "Live 60s RPM Cooldown Bar + Pacific Time daily quota"), Color(0xFFEC4899))
                        TimelineVersionCard("v3.2", "Task Projects, STEM Engine & Wake Service", listOf("Multi-project chat switcher in Tools tab", "StemHelper exact math & molar mass solver", "Background WakeWordService + voice contact selection"), Color(0xFF22D3EE))
                        TimelineVersionCard("v3.1", "Ultron Voice DSP, /research & Live Web", listOf("Ultron metallic DSP + Mix (EN/HI/PA) normalizer", "WhatsApp PDF/link automation & Call router", "Live Web facts & categorized /help"), Color(0xFFA78BFA))
                    }
                    else -> Column(modifier = Modifier.fillMaxSize()) {
            val header = buildString {
                append("$status • Mem:$memoryCount • ${if (fastAuto) "Fast" else "LLM"} • $ramTemp")
                if (cloudCfg.apiKey.isNotBlank()) append(" • ${cloudCfg.provider.label}")
                if (voiceCfg.wakeMode) append(" • Wake")
                if (isListening) append(" • Listening...")
                activeTask?.let { t -> if (t.status == TaskStatus.RUNNING || t.status == TaskStatus.PAUSED) append(" • ${t.currentStepIndex + 1}/${t.plan.size}") }
                voiceStatus?.let { append(" • $it") }
            }
            var showToolbar by remember { mutableStateOf(true) }
            val dotColor = when { isListening -> Color(0xFFFFB300); status.startsWith("Ready") -> Color(0xFF4ADE80); else -> Color(0xFFFF5252) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = { showModelsDialog = true }, color = ObsidianTheme.Pill, shape = RoundedCornerShape(50), border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder)) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                        Text(if (themeCfg.hideTelemetry) voiceCfg.agentName else "${status.substringBefore(" (")} • $ramTemp", style = ObsidianTheme.Mono, color = Color.White, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                TextButton(onClick = { showToolbar = !showToolbar }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(if (showToolbar) "▲" else "▼", color = accentColor) }
            }
            AnimatedVisibility(visible = showToolbar, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassyPillButton(status.startsWith("Ready"), accentColor, { showModelsDialog = true }) { Icon(Icons.Rounded.Memory, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text("Local", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(cloudCfg.apiKey.isNotBlank(), accentColor, { showCloudDialog = true }) { Icon(Icons.Rounded.Cloud, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text("Cloud", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(voiceCfg.wakeMode, accentColor, { showVoiceDialog = true }) { Icon(Icons.Rounded.RecordVoiceOver, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text("Voice", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(fastAuto, accentColor, { vm.toggleFastAuto() }) { Icon(Icons.Rounded.Bolt, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text("Fast", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(liveWeb, accentColor, { vm.toggleLiveWeb() }) { Icon(Icons.Rounded.Public, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text("Web", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    val smpActivePill by vm.isDebating.collectAsState()
                    GlassyPillButton(smpActivePill, accentColor, { showSmpDialog = true }) { Icon(Icons.Rounded.Forum, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text(if (smpActivePill) "Stop Talk" else "Talk", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(floatMode, accentColor, { vm.toggleFloatingMode() }) { Icon(Icons.Rounded.PictureInPictureAlt, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text("Float", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(voiceEnabled, accentColor, { voiceEnabled = !voiceEnabled; uiPrefs.edit().putBoolean("voiceEnabled", voiceEnabled).apply(); if (!voiceEnabled) voice.stopSpeaking() }) { Icon(if (voiceEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text(if (voiceEnabled) "TTS" else "Mute", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(false, accentColor, { showThemeDialog = true }) { Icon(Icons.Rounded.Palette, null, tint = accentColor, modifier = Modifier.size(16.dp)); Text("Theme", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                    GlassyPillButton(false, accentColor, { showPalette = true }) { Icon(Icons.Rounded.Search, null, tint = accentColor, modifier = Modifier.size(16.dp)) }
                    GlassyPillButton(false, accentColor, { attachPicker.launch(arrayOf("image/*")) }) { Icon(Icons.Rounded.Image, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                    GlassyPillButton(false, accentColor, { vm.clearChat() }) { Icon(Icons.Rounded.DeleteOutline, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp)) }
                    if (isGenerating || isNavigating) GlassyPillButton(true, Color(0xFFEF4444), { voice.stopSpeaking(); vm.stopNavigation() }) { Icon(Icons.Rounded.Stop, null, tint = Color.White, modifier = Modifier.size(16.dp)); Text("Stop", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                }
            }
            AnimatedVisibility(
                visible = activeTask != null,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 360f)) + fadeIn(tween(260, easing = FastOutSlowInEasing)),
                exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 400f)) + fadeOut(tween(180, easing = LinearOutSlowInEasing))
            ) {
                activeTask?.let { task ->
                    Column {
                        Spacer(Modifier.height(6.dp))
                        ModelGoalCard(task = task, accentColor = accentColor)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages) { msg ->
                    when (msg.role) {
                        "You" -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("D-Cyph3r", msg.text))
                                android.widget.Toast.makeText(context, "Copied!", android.widget.Toast.LENGTH_SHORT).show()
                            }, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = Color(0xFF7A7A88), modifier = Modifier.size(14.dp)) }
                            IconButton(enabled = !isGenerating && !isNavigating, onClick = { vm.sendMessage(msg.text) }, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate", tint = accentColor.copy(alpha = 0.85f), modifier = Modifier.size(15.dp)) }
                            Spacer(Modifier.width(4.dp))
                            Surface(color = accentColor.copy(alpha = (themeCfg.glassAlpha + 0.06f).coerceAtMost(0.35f)), shape = RoundedCornerShape(dynCorner, dynCorner, 4.dp, dynCorner), border = BorderStroke(1.dp, Brush.linearGradient(listOf(accentColor.copy(alpha = 0.45f), Color(0x18FFFFFF)))), modifier = Modifier.widthIn(max = 260.dp)) {
                                Text(msg.text, modifier = Modifier.padding(12.dp), color = Color(0xFFF4FFE8), fontSize = androidx.compose.ui.unit.TextUnit(themeCfg.fontSizeSp.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp))
                            }
                        }
                        "Tool" -> Surface(color = Color(0x12FFFFFF), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Color(0x1EFFFFFF)), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(14.dp), tint = accentColor)
                                Text(msg.text, style = MaterialTheme.typography.bodySmall, color = Color(0xFFB5B5C2))
                            }
                        }
                        else -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                            val isLoadCard = msg.text == "[QUIZ_LOADING]" || msg.text == "[CARDS_LOADING]" || (msg.text.isBlank() && isGenerating)
                            AnimatedContent(
                                targetState = isLoadCard,
                                modifier = Modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = 0.86f, stiffness = 340f)),
                                transitionSpec = {
                                    (fadeIn(tween(280, easing = FastOutSlowInEasing)) +
                                        slideInVertically(tween(300, easing = FastOutSlowInEasing)) { if (!targetState) 14 else -10 } +
                                        androidx.compose.animation.scaleIn(initialScale = 0.975f, animationSpec = tween(280, easing = FastOutSlowInEasing))) togetherWith
                                        (fadeOut(tween(180, easing = LinearOutSlowInEasing)) +
                                        androidx.compose.animation.scaleOut(targetScale = 0.985f, animationSpec = tween(180, easing = LinearOutSlowInEasing))) using SizeTransform(clip = false)
                                },
                                label = "card_to_response"
                            ) { loading ->
                            if (loading) {
                                val loadTxt = when (msg.text) {
                                    "[QUIZ_LOADING]" -> "Building AI Quiz..."
                                    "[CARDS_LOADING]" -> "Building Flashcards..."
                                    else -> ""
                                }
                                AuroraShimmerCard(
                                    accentColor = accentColor,
                                    label = loadTxt,
                                    height = 176.dp,
                                    shape = RoundedCornerShape(dynCorner, dynCorner, dynCorner, 4.dp),
                                    headerContent = {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(if (msg.role == "Assistant") voiceCfg.agentName else msg.role, style = MaterialTheme.typography.labelSmall, color = accentColor)
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = Color(0xFF9C9CA8), modifier = Modifier.size(15.dp))
                                        }
                                    }
                                )
                            } else Surface(color = dynGlass, shape = RoundedCornerShape(dynCorner, dynCorner, dynCorner, 4.dp), border = BorderStroke(1.dp, dynBorder), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(if (msg.role == "Assistant") voiceCfg.agentName else msg.role, style = MaterialTheme.typography.labelSmall, color = accentColor)
                                        if (msg.text.isNotBlank()) { Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (msg.text.contains("```") || msg.text.length > 220) {
                                                IconButton(onClick = {
                                                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, msg.text) }, "Share / Save"))
                                                }, modifier = Modifier.size(24.dp)) {
                                                    Icon(Icons.Rounded.Share, contentDescription = "Share", tint = Color(0xFF9C9CA8), modifier = Modifier.size(14.dp))
                                                }
                                            }
                                            IconButton(onClick = {
                                                (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                                                    .setPrimaryClip(android.content.ClipData.newPlainText("D-Cyph3r", msg.text))
                                                android.widget.Toast.makeText(context, "Copied!", android.widget.Toast.LENGTH_SHORT).show()
                                            }, modifier = Modifier.size(24.dp)) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = Color(0xFF9C9CA8), modifier = Modifier.size(15.dp))
                                            }
                                        } }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    if (msg.text.isBlank() && isGenerating) {
                                        AuroraShimmerCard(accentColor, height = 150.dp)
                                    } else {
                                        if (isGenerating && msg === messages.lastOrNull() && msg.text != "[QUIZ_LOADING]") Text(msg.text, color = Color(0xFFF0F0F5), fontSize = androidx.compose.ui.unit.TextUnit(themeCfg.fontSizeSp.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)) else FormattedMessageView(msg.text, accentColor, themeCfg.fontSizeSp)
                                    }
                                }
                            }
                            }
                        }
                    }
                }
            }

            if (dbgWait) { Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Button(onClick = { vm.debugStepContinue(true) }) { Text("Step") }; OutlinedButton(onClick = { vm.debugStepContinue(false) }) { Text("Skip") } } }
            Box {
                DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }, containerColor = ObsidianTheme.Card) {
                    DropdownMenuItem(text = { Text("Camera (Photo)", color = Color.White) }, leadingIcon = { Icon(Icons.Rounded.CameraAlt, null, tint = accentColor) }, onClick = { showAttachMenu = false; camLauncher.launch(null) })
                    DropdownMenuItem(text = { Text("Gallery Image", color = Color.White) }, leadingIcon = { Icon(Icons.Rounded.Image, null, tint = Color(0xFF22D3EE)) }, onClick = { showAttachMenu = false; attachPicker.launch(arrayOf("image/*")) })
                    DropdownMenuItem(text = { Text("PDF / Document", color = Color.White) }, leadingIcon = { Icon(Icons.Rounded.Description, null, tint = Color(0xFFA78BFA)) }, onClick = { showAttachMenu = false; kbPicker.launch(arrayOf("*/*")) })
                }
            }
            if (stagedImages.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    stagedImages.forEach { uri ->
                        val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    context.contentResolver.openInputStream(uri)?.use { stream ->
                                        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 }
                                        android.graphics.BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                                    }
                                }.getOrNull()
                            }
                        }
                        Box(modifier = Modifier.size(58.dp)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = ObsidianTheme.Card,
                                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                if (thumb != null) {
                                    androidx.compose.foundation.Image(
                                        bitmap = thumb!!,
                                        contentDescription = "Attached image",
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Image, null, tint = accentColor, modifier = Modifier.size(20.dp)) }
                                }
                            }
                            Box(
                                modifier = Modifier.align(Alignment.TopEnd).size(18.dp).background(Color(0xCC000000), CircleShape).clickable { stagedImages.remove(uri) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        }
                    }
                    Surface(
                        onClick = { attachPicker.launch(arrayOf("image/*")) },
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0x20FFFFFF),
                        border = BorderStroke(1.dp, ObsidianTheme.TopLitBorder),
                        modifier = Modifier.size(58.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, contentDescription = "Add image", tint = accentColor, modifier = Modifier.size(22.dp)) }
                    }
                }
            }
            GlassyComposerBar(
                text = input, onTextChange = { input = it }, accentColor = accentColor,
                hint = if (stagedImages.isNotEmpty()) "Command for ${stagedImages.size} image${if (stagedImages.size > 1) "s" else ""}..." else "Ask ${voiceCfg.agentName} or /command...",
                isListening = isListening,
                hasAttachment = stagedImages.isNotEmpty(),
                onAttach = { showAttachMenu = true },
                onMic = { if (isListening) voice.stopListening() else { val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; if (ok) voice.startListening() else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) } },
                onSend = {
                    if (!isGenerating && !isNavigating && (input.isNotBlank() || stagedImages.isNotEmpty())) {
                        if (stagedImages.isNotEmpty()) {
                            val imgs = stagedImages.toList()
                            stagedImages.clear()
                            val pTxt = input.trim().ifBlank { "Describe and extract all important text/details from ${if (imgs.size == 1) "this image" else "these images"}." }
                            vm.analyzeImagesUris(imgs, pTxt)
                            input = ""
                        } else {
                            vm.sendMessage(input)
                            input = ""
                        }
                    }
                }
            )
        }
    }
}
            Spacer(Modifier.height(4.dp))
            GlassPillNavBar(activeTab = activeTab, accentColor = accentColor, borderColor = dynBorder, labelMode = themeCfg.navLabelMode, onSelect = { activeTab = it })
}
}
}
