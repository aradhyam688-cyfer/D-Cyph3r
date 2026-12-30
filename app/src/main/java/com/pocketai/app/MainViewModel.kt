package com.pocketai.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import android.os.BatteryManager
import android.app.ActivityManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.AlarmClock
import android.provider.ContactsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import org.nehuatl.llamacpp.LlamaHelper

data class ChatMessage(val role: String, val text: String)
data class PendingAction(val description: String, val toolTag: String)
data class RecentModel(val name: String, val uri: String)
data class CloudConfig(
    val provider: CloudProvider = CloudProvider.GEMINI,
    val apiKey: String = "",
    val model: String = CloudProvider.GEMINI.defaultModel,
    val autoHelp: Boolean = true
)
data class VisionConfig(
    val modelUri: String = "",
    val mmprojUri: String = "",
    val modelName: String = "",
    val contextLength: Int = 2048,
    val maxImageSize: Int = 512,
    val temperature: Float = 0.5f,
    val threads: Int = 4,
    val autoSwapRam: Boolean = true
)
data class AgentProfile(val name: String, val systemPrompt: String, val contextLength: Int, val temp: Float, val fastAuto: Boolean)
data class DevLogEntry(val prompt: String, val output: String, val durationMs: Long)
data class BenchmarkResult(val modelName: String, val tokensPerSec: Float, val durationMs: Long, val ramInfo: String)
data class ThemeConfig(
    val accentHex: Long = 0xFFA6FF3BL,
    val bgMode: Int = 0,
    val glowIntensity: Float = 0.25f,
    val borderAlpha: Float = 0.14f,
    val cornerRadius: Int = 18,
    val glassAlpha: Float = 0.10f,
    val fontSizeSp: Int = 15,
    val navLabelMode: Int = 0,
    val hideTelemetry: Boolean = false
)
data class ModelConfig(
    val contextLength: Int = 1024,
    val historyTurns: Int = 6,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val threads: Int = 4,
    val maxTokens: Int = 256,
    val preset: String = "Balanced",
    val autoUnloadOnBg: Boolean = false,
    val systemPrompt: String = "",
    val chatTemplate: String = "AUTO"
)
data class VoiceConfig(
    val voiceName: String = "",
    val pitch: Float = 0.76f,
    val rate: Float = 0.94f,
    val wakeMode: Boolean = false,
    val langTag: String = "mix",
    val metallic: Boolean = true,
    val agentName: String = "Ultron",
    val wakeWord: String = "ultron"
)

data class ChatProject(val id: String, val name: String, val systemPrompt: String, val msgCount: Int)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.get(application)
    private val messageDao = db.messageDao()
    private val memoryDao = db.memoryDao()
    private val usageDao = db.usageDao()
    private val knowledgeDao = db.knowledgeDao()
    private val pluginDao = db.pluginDao()
    private val taskDao = db.taskDao()
    private val prefs = application.getSharedPreferences("pocketai_cloud", Context.MODE_PRIVATE)

    private val _llmFlow = MutableSharedFlow<LlamaHelper.LLMEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private var _llamaHelper: LlamaHelper? = null
    private val llamaHelper: LlamaHelper get() = _llamaHelper ?: LlamaHelper(getApplication<Application>().contentResolver, viewModelScope, _llmFlow).also { _llamaHelper = it }

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages = _messages.asStateFlow()

    private val _memoryCount = MutableStateFlow(0)
    val memoryCount = _memoryCount.asStateFlow()

    private val _fastAuto = MutableStateFlow(true)
    val fastAuto = _fastAuto.asStateFlow()

    private val _liveWeb = MutableStateFlow(false)
    val liveWeb = _liveWeb.asStateFlow()

    private val _cloudConfig = MutableStateFlow(loadCloudConfig())
    val cloudConfig = _cloudConfig.asStateFlow()

    private val _modelConfig = MutableStateFlow(loadModelConfig())
    val modelConfig = _modelConfig.asStateFlow()

    private val _voiceConfig = MutableStateFlow(loadVoiceConfig())
    private val _themeConfig = MutableStateFlow(loadThemeConfig())
    val themeConfig = _themeConfig.asStateFlow()
    private val _pendingCallContact = MutableStateFlow<String?>(null)
    val pendingCallContact = _pendingCallContact.asStateFlow()
    private val _ramTemp = MutableStateFlow("Checking...")
    val ramTemp = _ramTemp.asStateFlow()
    private val _downloadStatus = MutableStateFlow<Pair<String, Float>?>(null)
    val downloadStatus = _downloadStatus.asStateFlow()
    private var downloadJob: kotlinx.coroutines.Job? = null
    private val _offlineOnly = MutableStateFlow(prefs.getBoolean("offlineOnly", false))
    val offlineOnly = _offlineOnly.asStateFlow()
    private val _devMode = MutableStateFlow(prefs.getBoolean("devMode", false))
    val devMode = _devMode.asStateFlow()
    private val _confirmEveryTask = MutableStateFlow(prefs.getBoolean("confirmEveryTask", false))
    val confirmEveryTask = _confirmEveryTask.asStateFlow()
    private val _floatingMode = MutableStateFlow(false)
    val floatingMode = _floatingMode.asStateFlow()
    private val _stepDebugger = MutableStateFlow(false)
    val stepDebugger = _stepDebugger.asStateFlow()
    private val _debugWaiting = MutableStateFlow(false)
    val debugWaiting = _debugWaiting.asStateFlow()
    private var debugGate = kotlinx.coroutines.CompletableDeferred<Boolean>()
    private val _visionConfig = MutableStateFlow(loadVisionConfig())
    val visionConfig = _visionConfig.asStateFlow()
    private val _activeProfile = MutableStateFlow(prefs.getString("profile", "Ultron Default") ?: "Ultron Default")
    val activeProfile = _activeProfile.asStateFlow()
    private val _usageEvents = MutableStateFlow<List<UsageEventEntity>>(emptyList())
    val usageEvents = _usageEvents.asStateFlow()
    private val _knowledgeDocs = MutableStateFlow<List<String>>(emptyList())
    val knowledgeDocs = _knowledgeDocs.asStateFlow()
    private val _plugins = MutableStateFlow<List<PluginEntity>>(emptyList())
    val plugins = _plugins.asStateFlow()
    private val _devLogs = MutableStateFlow<List<DevLogEntry>>(emptyList())
    val devLogs = _devLogs.asStateFlow()
    private val _benchmarkResult = MutableStateFlow<BenchmarkResult?>(null)
    val benchmarkResult = _benchmarkResult.asStateFlow()
    private val _autoSuggestions = MutableStateFlow<List<String>>(emptyList())
    val autoSuggestions = _autoSuggestions.asStateFlow()
    private val _toolToggles = MutableStateFlow(loadToolToggles())
    val toolToggles = _toolToggles.asStateFlow()
    private var genStartMs = 0L
    private var lastUiTokenMs = 0L
    private val tokenBuf = StringBuilder()
    private var lastSentPrompt = ""
    private var lastModelName = "" 
    val voiceConfig = _voiceConfig.asStateFlow()

    private val _recentModels = MutableStateFlow(loadRecentModels())
    val recentModels = _recentModels.asStateFlow()

    private val _autoLoadLast = MutableStateFlow(prefs.getBoolean("autoLoadLast", true))
    val autoLoadLast = _autoLoadLast.asStateFlow()

    private val _activeTask = MutableStateFlow<AgentTask?>(null)
    val activeTask = _activeTask.asStateFlow()

    private val _status = MutableStateFlow("No model loaded")
    val status = _status.asStateFlow()

    private val _projects = MutableStateFlow<List<ChatProject>>(emptyList())
    val projects = _projects.asStateFlow()
    private val _activeProjectId = MutableStateFlow("")
    val activeProjectId = _activeProjectId.asStateFlow()
    private fun projFile() = File(getApplication<Application>().filesDir, "projects.json")
    private fun readProjArr(): JSONArray = runCatching { val f = projFile(); if (f.exists()) JSONArray(f.readText()) else JSONArray() }.getOrDefault(JSONArray())
    private fun syncProjList(arr: JSONArray) {
        _projects.value = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ChatProject(o.getString("id"), o.getString("name"), o.optString("sys", ""), o.getJSONArray("msgs").length())
        }
    }
    fun saveCurrentProject(name: String) {
        val clean = name.trim().ifBlank { "Project ${ _projects.value.size + 1 }" }
        viewModelScope.launch(Dispatchers.IO) {
            val arr = readProjArr(); val id = _activeProjectId.value.ifBlank { java.util.UUID.randomUUID().toString().take(8) }
            val msgs = JSONArray().apply { _messages.value.forEach { put(JSONObject().put("r", it.role).put("t", it.text)) } }
            val obj = JSONObject().put("id", id).put("name", clean).put("sys", _modelConfig.value.systemPrompt).put("msgs", msgs)
            val out = JSONArray(); var rep = false
            for (i in 0 until arr.length()) { val it = arr.getJSONObject(i); if (it.getString("id") == id) { out.put(obj); rep = true } else out.put(it) }
            if (!rep) out.put(obj)
            projFile().writeText(out.toString()); _activeProjectId.value = id; syncProjList(out)
        }
    }
    fun saveHudAsNewProject(title: String, q: String, a: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val arr = readProjArr()
            val id = java.util.UUID.randomUUID().toString().take(8)
            val msgs = org.json.JSONArray()
                .put(org.json.JSONObject().put("r", "You").put("t", q))
                .put(org.json.JSONObject().put("r", "Assistant").put("t", a))
            arr.put(org.json.JSONObject().put("id", id).put("name", title.take(36)).put("sys", "").put("msgs", msgs))
            projFile().writeText(arr.toString())
            _projects.value = _projects.value + ChatProject(id, title.take(36), "", 2)
        }
    }

    fun newProject(name: String) {
        if (_activeProjectId.value.isNotBlank() && _messages.value.isNotEmpty()) saveCurrentProject(_projects.value.firstOrNull { it.id == _activeProjectId.value }?.name ?: "Saved")
        _activeProjectId.value = java.util.UUID.randomUUID().toString().take(8)
        clearChat(); saveCurrentProject(name)
    }
    fun switchProject(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val arr = readProjArr()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.getString("id") == id) {
                    val ms = o.getJSONArray("msgs"); val loaded = (0 until ms.length()).map { j -> val m = ms.getJSONObject(j); ChatMessage(m.getString("r"), m.getString("t")) }
                    messageDao.clearAll(); loaded.forEach { messageDao.insert(MessageEntity(role = it.role, text = it.text)) }
                    _messages.value = loaded; _activeProjectId.value = id
                    saveModelConfig(_modelConfig.value.copy(systemPrompt = o.optString("sys", ""))); break
                }
            }
        }
    }
    fun deleteProject(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val arr = readProjArr(); val out = JSONArray()
            for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); if (o.getString("id") != id) out.put(o) }
            projFile().writeText(out.toString()); if (_activeProjectId.value == id) _activeProjectId.value = ""; syncProjList(out)
        }
    }
    private val _isGenerating = MutableStateFlow(false)
    val isGenerating = _isGenerating.asStateFlow()

    private val _isNavigating = MutableStateFlow(false)
    val isNavigating = _isNavigating.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingAction?>(null)
    val pendingConfirmation = _pendingConfirmation.asStateFlow()

    private val _choicePrompt = MutableStateFlow<List<UiElement>>(emptyList())
    val choicePrompt = _choicePrompt.asStateFlow()
    private var pendingChoiceContinuation: (() -> Unit)? = null

    private var isLoaded = false
    @Volatile private var isModelLoading = false
    @Volatile private var suppressMainLlmCollector = false
    private val llmMutex = Mutex()
    private var activeGoal = ""
    private var stepCount = 0
    private var lastToolTag = ""
    private var consecutiveFailures = 0
    private var lastSearchQuery = ""
    private var pendingEmailTo: String? = null
    private var pendingMsgPerson: String? = null
    private var lastContactName: String = ""
    private var pendingEmailSubject: String = ""
    private var currentAssistantMsgId: Long? = null
    private var cachedFacts: List<String> = emptyList()
    @Volatile private var lastDocumentText: String = ""
    @Volatile private var lastDocumentName: String = ""
    private val maxSteps = 6
    private val openAppRegex = Regex("""\[TOOL:\s*open_app\|package=[^\]]+\]""")

    private fun isAppInForeground(): Boolean {
        val am = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return true
        val pkg = getApplication<Application>().packageName
        return am.runningAppProcesses?.any {
            it.processName == pkg && it.importance == android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        } ?: true
    }

    init {
        viewModelScope.launch {
            var wasGen = false
            _isGenerating.collect { gen ->
                if (wasGen && !gen && !isAppInForeground()) {
                    val last = _messages.value.lastOrNull { (it.role == "Assistant" || it.role.startsWith("Cloud")) && it.text.isNotBlank() && !it.text.startsWith("[") }
                    if (last != null) {
                        val preview = when {
                            last.text.contains("```quiz") -> "Your interactive AI quiz is ready!"
                            last.text.contains("```cards") -> "Your flashcards are ready!"
                            else -> last.text.replace(Regex("```[\\s\\S]*?```"), "[Code]").take(160)
                        }
                        WakeWordService.postReply(getApplication(), _voiceConfig.value.agentName, preview)
                    }
                }
                wasGen = gen
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            _messages.value = messageDao.getAll().map { ChatMessage(it.role, it.text) }
            cachedFacts = memoryDao.getAll().map { it.fact }
            _memoryCount.value = cachedFacts.size
            CloudHelper.init(getApplication()); syncProjList(readProjArr()); refreshAnalyticsAndKb()
            WakeWordService.onWakeCommand = { cmd -> sendMessage(cmd) }
            PocketAccessibilityService.onFloatingQuery = { q, cb -> handleFloatingScreenQuery(q, cb) }
            PocketAccessibilityService.onSaveToProject = { title, q, a -> saveHudAsNewProject(title, q, a) }
            SmartNotificationService.onVipNotification = { who, msg -> appendMessage("Tool", "VIP Alert ($who): ${msg.take(120)}") }
            if (_autoLoadLast.value) {
                delay(1500L)
                _recentModels.value.firstOrNull()?.let { loadModel(it.uri, it.name) }
            }
        }
        viewModelScope.launch {
            _llmFlow.collect { event ->
                if (suppressMainLlmCollector) return@collect
                when (event) {
                    is LlamaHelper.LLMEvent.Ongoing -> {
                        synchronized(tokenBuf) { tokenBuf.append(event.word) }
                        val now = System.currentTimeMillis()
                        if (now - lastUiTokenMs >= 180L) {
                            lastUiTokenMs = now
                            val chunk = synchronized(tokenBuf) { val t = tokenBuf.toString(); tokenBuf.setLength(0); t }
                            if (chunk.isNotEmpty()) {
                                _messages.update { cur -> val l = cur.lastOrNull(); if (l != null && l.role == "Assistant") cur.dropLast(1) + l.copy(text = l.text + chunk) else cur }
                            }
                        }
                    }
                    is LlamaHelper.LLMEvent.Done -> {
                        val rem = synchronized(tokenBuf) { val t = tokenBuf.toString(); tokenBuf.setLength(0); t }
                        if (rem.isNotEmpty()) {
                            val list = _messages.value.toMutableList()
                            val last = list.lastOrNull()
                            if (last != null && last.role == "Assistant") { list[list.lastIndex] = last.copy(text = last.text + rem); _messages.value = list }
                        }
                        _isGenerating.value = false
                        var reply = _messages.value.lastOrNull()?.text.orEmpty().replace(Regex("""(?im)^\s*(?:You|Assistant|Goal|Live web context)\s*:[^\n]*\n?"""), "").trim()
                        val mList = _messages.value.toMutableList(); if (mList.isNotEmpty() && mList.last().role == "Assistant") { mList[mList.lastIndex] = mList.last().copy(text = reply); _messages.value = mList }
                        val isAnalytic = Regex("""(?i)\b(?:solve|summari[sz]e|research|explain|calculate|derive|analy[sz]e)\b""").containsMatchIn(activeGoal)
                        if (isAnalytic && reply.length < 15 && _cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) {
                            pendingMsgPerson = null; _isNavigating.value = false
                            askCloudForHelp(activeGoal); return@collect
                        }
                        if (reply.isBlank()) {
                            pendingMsgPerson = null; _isNavigating.value = false
                            reply = "(No output — try increasing n_ctx in Model Parameters or turning Web off)"
                            val list = _messages.value.toMutableList()
                            if (list.isNotEmpty()) { list[list.lastIndex] = list.last().copy(text = reply); _messages.value = list }
                        }
                        currentAssistantMsgId?.let { id -> viewModelScope.launch(Dispatchers.IO) { messageDao.updateText(id, reply) } }
                        val dur = (System.currentTimeMillis() - genStartMs).coerceAtLeast(1L); logUsage("Local", activeGoal, dur, reply.isNotBlank()); if (_devMode.value) _devLogs.value = (listOf(DevLogEntry(lastSentPrompt.take(400), reply.take(400), dur)) + _devLogs.value).take(12)
                        if (_voiceConfig.value.wakeMode && reply.isNotBlank()) WakeWordService.postReply(getApplication(), _voiceConfig.value.agentName, reply)
                        handleTurnCompletion()
                    }
                    is LlamaHelper.LLMEvent.Error -> {
                        _isGenerating.value = false; _isNavigating.value = false
                        _status.value = "Error: ${event.message}"
                    }
                    else -> {}
                }
            }
        }
    }

    private fun loadRecentModels(): List<RecentModel> = runCatching {
        val arr = JSONArray(prefs.getString("recentModels", "[]") ?: "[]")
        (0 until arr.length()).map { i -> val o = arr.getJSONObject(i); RecentModel(o.getString("name"), o.getString("uri")) }
    }.getOrDefault(emptyList())

    private fun saveRecentModel(name: String, uri: String) {
        val updated = (listOf(RecentModel(name, uri)) + _recentModels.value.filter { it.uri != uri }).take(5)
        _recentModels.value = updated
        val arr = JSONArray().apply { updated.forEach { put(JSONObject().put("name", it.name).put("uri", it.uri)) } }
        prefs.edit().putString("recentModels", arr.toString()).apply()
    }

    fun setAutoLoadLast(enabled: Boolean) { _autoLoadLast.value = enabled; prefs.edit().putBoolean("autoLoadLast", enabled).apply() }
    fun toggleLiveWeb() { _liveWeb.value = !_liveWeb.value }
    fun toggleFastAuto() { _fastAuto.value = !_fastAuto.value }

    private fun loadThemeConfig() = ThemeConfig(
        accentHex = prefs.getLong("themeAccent", 0xFFA6FF3BL),
        bgMode = prefs.getInt("themeBgMode", 0),
        glowIntensity = prefs.getFloat("themeGlow", 0.25f),
        borderAlpha = prefs.getFloat("themeBorder", 0.14f),
        cornerRadius = prefs.getInt("themeCorner", 18),
        glassAlpha = prefs.getFloat("themeGlass", 0.10f),
        fontSizeSp = prefs.getInt("themeFont", 15),
        navLabelMode = prefs.getInt("themeNavLbl", 0),
        hideTelemetry = prefs.getBoolean("themeHideTel", false)
    )

    fun saveThemeConfig(cfg: ThemeConfig) {
        prefs.edit().putLong("themeAccent", cfg.accentHex).putInt("themeBgMode", cfg.bgMode)
            .putFloat("themeGlow", cfg.glowIntensity).putFloat("themeBorder", cfg.borderAlpha)
            .putInt("themeCorner", cfg.cornerRadius).putFloat("themeGlass", cfg.glassAlpha)
            .putInt("themeFont", cfg.fontSizeSp).putInt("themeNavLbl", cfg.navLabelMode)
            .putBoolean("themeHideTel", cfg.hideTelemetry).apply()
        _themeConfig.value = cfg
    }

    fun refreshRamTemp() {
        runCatching {
            val am = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
            checkHealthGuard(mi.availMem)
        val freeGb = mi.availMem / (1024.0 * 1024.0 * 1024.0)
            val bm = getApplication<Application>().registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val temp = (bm?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            _ramTemp.value = String.format("%.1fGB free • %.1f°C", freeGb, temp)
        }
    }

    private fun loadModelConfig() = ModelConfig(
        contextLength = prefs.getInt("ctxLen", 1024),
        historyTurns = prefs.getInt("histTurns", 6),
        temperature = prefs.getFloat("temp", 0.7f),
        topP = prefs.getFloat("topP", 0.9f),
        topK = prefs.getInt("topK", 40),
        threads = prefs.getInt("threads", 4),
        maxTokens = prefs.getInt("maxTok", 512),
        preset = prefs.getString("preset", "Balanced") ?: "Balanced",
        autoUnloadOnBg = prefs.getBoolean("autoUnload", false),
        systemPrompt = prefs.getString("sysPrompt", "") ?: "",
        chatTemplate = prefs.getString("chatTpl", "AUTO") ?: "AUTO"
    )

    fun saveModelConfig(cfg: ModelConfig) {
        prefs.edit().putInt("ctxLen", cfg.contextLength).putInt("histTurns", cfg.historyTurns)
            .putFloat("temp", cfg.temperature).putFloat("topP", cfg.topP).putInt("topK", cfg.topK)
            .putInt("threads", cfg.threads).putInt("maxTok", cfg.maxTokens)
            .putString("preset", cfg.preset).putBoolean("autoUnload", cfg.autoUnloadOnBg)
            .putString("sysPrompt", cfg.systemPrompt).putString("chatTpl", cfg.chatTemplate).apply()
        _modelConfig.value = cfg
    }

    private fun loadVoiceConfig() = VoiceConfig(
        voiceName = prefs.getString("voiceName", "") ?: "",
        pitch = prefs.getFloat("voicePitch", 0.76f),
        rate = prefs.getFloat("voiceRate", 0.94f),
        wakeMode = prefs.getBoolean("wakeMode", false),
        langTag = prefs.getString("langTag", "mix") ?: "mix",
        metallic = prefs.getBoolean("metallic", true),
        agentName = prefs.getString("agentName", "Ultron") ?: "Ultron",
        wakeWord = prefs.getString("wakeWord", "ultron") ?: "ultron"
    )

    fun saveAgentIdentity(agent: String, wake: String) {
        val a = agent.trim().ifBlank { "Ultron" }; val w = wake.trim().ifBlank { "ultron" }
        prefs.edit().putString("agentName", a).putString("wakeWord", w).apply()
        _voiceConfig.value = _voiceConfig.value.copy(agentName = a, wakeWord = w)
    }
    fun saveVoiceConfig(voiceName: String, pitch: Float, rate: Float, wakeMode: Boolean, langTag: String, metallic: Boolean, agentName: String = _voiceConfig.value.agentName, wakeWord: String = _voiceConfig.value.wakeWord) {
        val an = agentName.trim().ifBlank { "Ultron" }; val ww = wakeWord.trim().lowercase().ifBlank { "ultron" }
        prefs.edit().putString("voiceName", voiceName).putFloat("voicePitch", pitch).putFloat("voiceRate", rate)
            .putBoolean("wakeMode", wakeMode).putString("langTag", langTag).putBoolean("metallic", metallic)
            .putString("agentName", an).putString("wakeWord", ww).apply()
        _voiceConfig.value = VoiceConfig(voiceName, pitch, rate, wakeMode, langTag, metallic, an, ww)
    }

    private fun updateTask(transform: (AgentTask) -> AgentTask) {
        val current = _activeTask.value ?: return
        val updated = transform(current)
        _activeTask.value = updated
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                taskDao.upsert(TaskEntity(updated.id, updated.originalInstruction, updated.objective, updated.status.name, updated.currentStepIndex, updated.plan.size, updated.observations.lastOrNull() ?: ""))
            }
        }
    }

    private fun loadCloudConfig(): CloudConfig {
        val prov = runCatching { CloudProvider.valueOf(prefs.getString("provider", CloudProvider.GEMINI.name) ?: "GEMINI") }.getOrDefault(CloudProvider.GEMINI)
        return CloudConfig(prov, prefs.getString("apiKey", "") ?: "", prefs.getString("model", prov.defaultModel) ?: prov.defaultModel, prefs.getBoolean("autoHelp", true))
    }

    fun getProviderKey(p: CloudProvider): String = prefs.getString("key_${p.name}", if (p == _cloudConfig.value.provider) _cloudConfig.value.apiKey else "") ?: ""
    fun getProviderModel(p: CloudProvider): String = prefs.getString("model_${p.name}", p.defaultModel) ?: p.defaultModel
    private val _councilConfig = MutableStateFlow(CouncilConfig(
        members = (prefs.getString("councilMembers", "") ?: "").split(",").filter { it.isNotBlank() }.toSet().ifEmpty { setOf("local", "gemini:gemini-3.5-flash-lite", "gemini:gemini-3.6-flash") },
        chairman = prefs.getString("councilChair", "gemini:gemini-4-hydrogen") ?: "gemini:gemini-4-hydrogen",
        peerReview = prefs.getBoolean("councilPeer", false)
    ))
    val councilConfig = _councilConfig.asStateFlow()
    fun saveCouncilConfig(cfg: CouncilConfig) {
        prefs.edit().putString("councilMembers", cfg.members.joinToString(",")).putString("councilChair", cfg.chairman).putBoolean("councilPeer", cfg.peerReview).apply()
        _councilConfig.value = cfg
    }
    private suspend fun askLocalSync(prompt: String): String {
        if (!isLoaded || isModelLoading) return ""
        return llmMutex.withLock {
            val buf = StringBuilder()
            val doneSig = kotlinx.coroutines.CompletableDeferred<Unit>()
            val j = viewModelScope.launch { _llmFlow.collect { ev -> when (ev) { is LlamaHelper.LLMEvent.Ongoing -> buf.append(ev.word); is LlamaHelper.LLMEvent.Done, is LlamaHelper.LLMEvent.Error -> doneSig.complete(Unit); else -> {} } } }
            val sysHdr = "<|im_start|>system\nYou are a neutral, analytical AI peer speaking directly to another AI. Never say Sir, As you wish, Ready when you are, or use butler/assistant greetings. Follow the exact output format.\n<|im_end|>\n"
            suppressMainLlmCollector = true
            try {
                runCatching { llamaHelper.stopPrediction(); delay(150L); runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict("${sysHdr}<|im_start|>user\n$prompt<|im_end|>\n<|im_start|>assistant\n"); kotlinx.coroutines.withTimeoutOrNull(55000L) { doneSig.await() } }
            } finally {
                j.cancel()
                suppressMainLlmCollector = false
            }
            buf.toString().trim()
        }
    }
    private val _isDebating = MutableStateFlow(false)
    val isDebating = _isDebating.asStateFlow()
    private val _debateModelA = MutableStateFlow(prefs.getString("debateA", "local") ?: "local")
    val debateModelA = _debateModelA.asStateFlow()
    private val _debateModelB = MutableStateFlow(prefs.getString("debateB", "gemini:gemini-4-hydrogen") ?: "gemini:gemini-4-hydrogen")
    val debateModelB = _debateModelB.asStateFlow()
    private val _debateTurns = MutableStateFlow(prefs.getInt("debateTurns", 4).coerceIn(0, 200))
    val debateTurns = _debateTurns.asStateFlow()
    private var debateJob: kotlinx.coroutines.Job? = null

    fun saveDebateConfig(modelA: String, modelB: String, turns: Int) {
        val t = turns.coerceIn(0, 200)
        _debateModelA.value = modelA; _debateModelB.value = modelB; _debateTurns.value = t
        prefs.edit().putString("debateA", modelA).putString("debateB", modelB).putInt("debateTurns", t).apply()
    }

    fun stopModelTalk() {
        debateJob?.cancel(); debateJob = null
        _isDebating.value = false; _isGenerating.value = false
        appendMessage("Tool", "Model-to-model talk stopped.")
    }

    private suspend fun askModelById(id: String, prompt: String): String {
        if (id == "local") return if (isLoaded) askLocalSync(prompt) else "[Local GGUF not loaded]"
        val parts = id.split(":", limit = 2)
        val prov = CloudProvider.entries.firstOrNull { it.name.equals(parts[0], true) } ?: CloudProvider.GEMINI
        val model = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: getProviderModel(prov)
        val key = getProviderKey(prov)
        if (key.isBlank()) return "[No API key set for ${prov.label}]"
        return runCatching { CloudHelper.ask(prov, key, model, prompt) }.getOrElse { "[Error: ${it.message}]" }
    }

    private val _smpStatus = MutableStateFlow(SmpProtocol.loadState(getApplication()))
    val smpStatus = _smpStatus.asStateFlow()

    fun clearModelTalk() {
        if (_isDebating.value) stopModelTalk()
        SmpProtocol.clearSession(getApplication())
        _smpStatus.value = null
        appendMessage("Tool", "Cleared saved SMP session.")
    }

    fun resumeModelTalk(extraRounds: Int = _debateTurns.value) {
        val st = SmpProtocol.loadState(getApplication())
        if (st == null || st.topic.isBlank()) { appendMessage("Tool", "No saved SMP session to resume."); return }
        startModelTalk(st.topic, resume = true, extraRounds = extraRounds)
    }

    fun exportModelTalk() {
        val ctx = getApplication<Application>()
        val txt = SmpProtocol.exportTranscript(ctx)
        val slug = SmpProtocol.loadState(ctx)?.topic.orEmpty().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(20).ifBlank { "talk" }
        val fileName = "smp_${slug}_${System.currentTimeMillis() / 1000}.md"
        val res = runCatching {
            val cv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/markdown")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/D-Cyph3r")
            }
            val uri = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                ?: error("Could not create Downloads file")
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray()) }
            "Exported to Downloads/D-Cyph3r/$fileName"
        }.getOrElse { "Export failed: ${it.message}" }
        appendMessage("Tool", res)
    }

    private suspend fun askModelWithRetry(id: String, prompt: String, maxRetries: Int = 2): String {
        var last = ""
        for (attempt in 0..maxRetries) {
            if (!_isDebating.value) return ""
            last = askModelById(id, prompt).trim()
            if (last.isNotBlank() && !last.startsWith("Cloud error") && !last.startsWith("[Error")) return last
            if (last.startsWith("[Local GGUF not loaded]") || last.startsWith("[No API key")) return last
            if (attempt < maxRetries) delay(1200L * (attempt + 1))
        }
        return last
    }

    fun startModelTalk(topic: String, resume: Boolean = false, extraRounds: Int = _debateTurns.value) {
        if (topic.isBlank() && !resume) return
        if (_isDebating.value) { stopModelTalk(); return }
        val app = getApplication<Application>()
        var state = if (resume) {
            SmpProtocol.loadState(app) ?: return
        } else {
            val mA = _debateModelA.value; val mB = _debateModelB.value
            val lblA = CouncilHelper.allMembers.firstOrNull { it.first == mA }?.second ?: mA
            val lblB = CouncilHelper.allMembers.firstOrNull { it.first == mB }?.second ?: mB
            SmpProtocol.resetSession(app, topic.trim(), mA, mB, lblA, lblB)
        }
        val isUnlimited = extraRounds <= 0
        val startRound = state.round + 1
        val endRound = if (isUnlimited) Int.MAX_VALUE else state.round + extraRounds.coerceIn(1, 200)
        val rangeLbl = if (isUnlimited) "R$startRound–∞" else "R$startRound–R$endRound"
        _smpStatus.value = state
        _isDebating.value = true; _isGenerating.value = true
        appendMessage("Tool", "${if (resume) "Resuming" else "Starting"} SMP v1 (${state.labelA} ↔ ${state.labelB}, $rangeLbl): ${state.topic}")

        debateJob = viewModelScope.launch(Dispatchers.IO) {
            val sumModelId = when {
                state.modelA != "local" && getProviderKey(CloudProvider.entries.firstOrNull { state.modelA.startsWith(it.name, true) } ?: CloudProvider.GEMINI).isNotBlank() -> state.modelA
                state.modelB != "local" && getProviderKey(CloudProvider.entries.firstOrNull { state.modelB.startsWith(it.name, true) } ?: CloudProvider.GEMINI).isNotBlank() -> state.modelB
                else -> state.modelA
            }
            var lastTurnDone = false
            try {
                var round = startRound
                while (round <= endRound) {
                    if (!_isDebating.value) break
                    val roundTurns = mutableListOf<SmpTurn>()
                    for (turnIdx in 0..1) {
                        if (!_isDebating.value) break
                        val curId = if (turnIdx == 0) state.modelA else state.modelB
                        val curLbl = if (turnIdx == 0) state.labelA else state.labelB
                        val otherLbl = if (turnIdx == 0) state.labelB else state.labelA
                        val recent = SmpProtocol.loadRecentTurns(app, 6)
                        val minExclude = recent.firstOrNull()?.seq ?: Int.MAX_VALUE
                        val querySeed = (recent.lastOrNull()?.msg.orEmpty() + " " + state.openConsult)
                        val recalled = SmpProtocol.recallRelevant(app, querySeed, minExclude, maxHits = 2)
                        val prevMine = recent.lastOrNull { it.speaker == curLbl }?.msg.orEmpty()

                        val webSnippet = if (_liveWeb.value && !_offlineOnly.value && isOnline() && state.openConsult.isNotBlank()) {
                            runCatching { CloudHelper.fetchWebText(state.openConsult).take(550) }.getOrDefault("")
                        } else ""
                        val prompt = SmpProtocol.buildTurnPrompt(
                            state = state,
                            recent = recent,
                            recalled = recalled,
                            curLbl = curLbl,
                            otherLbl = otherLbl,
                            isOpening = (state.lastSeq == 0),
                            antiLoop = false,
                            webSnippet = webSnippet,
                            compactLocal = (curId == "local")
                        )
                        var raw = askModelWithRetry(curId, prompt)
                        if (!_isDebating.value) return@launch
                        if (raw.isBlank() && curId == "local") {
                            val last2 = recent.takeLast(2).joinToString("\n") { "${it.speaker}: ${it.msg.take(140)}" }
                            val shortPrompt = "Topic: ${state.topic}. Role: $curLbl. Summary: ${state.summary.take(220)}. Recent: $last2. Reply concisely: MSG: <your reply>"
                            raw = askModelWithRetry(curId, shortPrompt, maxRetries = 1)
                            if (!_isDebating.value) return@launch
                        }
                        if (raw.isBlank() || raw.startsWith("[Local GGUF not loaded]") || raw.startsWith("[No API key") || raw.startsWith("Cloud error")) {
                            appendMessage("Tool", "$curLbl paused (state saved on disk — tap Resume): ${raw.ifBlank { "empty reply / timeout" }}")
                            return@launch
                        }
                        var parsed = SmpProtocol.parseTurn(raw, curLbl, round, state.lastSeq + 1)
                        if (SmpProtocol.isChessTopic(state.topic) && SmpProtocol.extractChessMove(parsed.msg).isBlank()) {
                            val chessNudge = "CHESS FORMAT ERROR: Your last reply contained NO valid chess move notation!\nRespond with ONE legal move first (e.g. 'MSG: Nf3 ...' or 'MSG: 11. Bb3 ...' or 'MSG: O-O ...').\nRecent move list: ${state.moves.takeLast(10).joinToString(" ").ifBlank { "(opening)" }}\n$prompt"
                            val retryChess = askModelWithRetry(curId, chessNudge, maxRetries = 1)
                            if (!_isDebating.value) return@launch
                            if (retryChess.isNotBlank() && !retryChess.startsWith("Cloud error") && !retryChess.startsWith("[")) {
                                parsed = SmpProtocol.parseTurn(retryChess, curLbl, round, state.lastSeq + 1)
                            }
                        }
                        if (prevMine.isNotBlank() && SmpProtocol.isEcho(prevMine, parsed.msg)) {
                            val nudge = SmpProtocol.buildTurnPrompt(state, recent, recalled, curLbl, otherLbl, isOpening = false, antiLoop = true, compactLocal = (curId == "local"), workspaceContext = SharedWorkspace.buildContext(getApplication(), compactLocal = (curId == "local")))
                            val retryRaw = askModelWithRetry(curId, nudge, maxRetries = 1)
                            if (!_isDebating.value) return@launch
                            if (retryRaw.isNotBlank() && !retryRaw.startsWith("Cloud error") && !retryRaw.startsWith("[")) {
                                parsed = SmpProtocol.parseTurn(retryRaw, curLbl, round, state.lastSeq + 1)
                            }
                        }
                        SmpProtocol.appendLog(app, parsed)
                        state = SmpProtocol.mergeTurnIntoState(state, parsed, isTrustedSource = (curId != "local"))
                        SmpProtocol.saveStateAtomic(app, state)
                        _smpStatus.value = state
                        roundTurns.add(parsed)

                        val roleLbl = if (curId == "local") "$curLbl • R$round" else "Cloud ($curLbl • R$round)"
                        appendMessage(roleLbl, SmpProtocol.formatChatBubble(parsed))
                        val hardEnd = state.lastSeq >= 2 && SmpProtocol.isHardEndState(parsed.msg)
                        if (hardEnd || (parsed.status == "DONE" && lastTurnDone && state.lastSeq >= 2)) {
                            appendMessage("Tool", "Goal achieved — SMP talk halted cleanly at R$round (#${parsed.seq}).")
                            return@launch
                        }
                        lastTurnDone = (parsed.status == "DONE")
                        delay(450L)
                    }
                    if (_isDebating.value && roundTurns.isNotEmpty() && round < endRound && (round % 2 == 0)) {
                        val sPrompt = SmpProtocol.buildSummaryPrompt(state, roundTurns)
                        val nextSum = askModelWithRetry(sumModelId, sPrompt, maxRetries = 1)
                        if (!_isDebating.value) return@launch
                        if (nextSum.isNotBlank() && !nextSum.startsWith("Cloud error") && !nextSum.startsWith("[")) {
                            state = state.copy(summary = SmpProtocol.cleanPlain(nextSum).take(750))
                            SmpProtocol.saveStateAtomic(app, state)
                            _smpStatus.value = state
                        }
                    }
                    round++
                }
                appendMessage("Tool", "SMP v1 finished (R${state.round} • ${state.facts.size} facts • ${state.lessons.size} lessons saved).")
            } finally {
                _isDebating.value = false; _isGenerating.value = false; debateJob = null
            }
        }
    }

    fun runCouncil(topic: String) {
        if (topic.isBlank()) return
        _isGenerating.value = true
        viewModelScope.launch(Dispatchers.IO) {
            appendMessage("Tool", "Convening LLM Council (${_councilConfig.value.members.size} members)...")
            val sys = _modelConfig.value.systemPrompt.ifBlank { "You are ${_voiceConfig.value.agentName}, an intelligent AI." }
            val (perspectives, verdict) = CouncilHelper.run(topic, _councilConfig.value, sys, isLoaded, { getProviderKey(it) }, { getProviderModel(it) }, { askLocalSync(it) })
            if (perspectives.isNotEmpty()) appendMessage("Tool", "Council Perspectives:\n" + perspectives.joinToString("\n\n") { (n, a) -> "• $n: ${a.take(360)}" })
            _isGenerating.value = false; logUsage("Council", topic, 0L, true); if (_voiceConfig.value.wakeMode) WakeWordService.postReply(getApplication(), _voiceConfig.value.agentName, verdict)
            appendMessage("Assistant", verdict)
        }
    }
    fun saveCloudConfig(provider: CloudProvider, apiKey: String, model: String, autoHelp: Boolean) {
        val cleanModel = model.ifBlank { provider.defaultModel }
        prefs.edit().putString("provider", provider.name).putString("apiKey", apiKey.trim()).putString("model", cleanModel).putString("key_${provider.name}", apiKey.trim()).putString("model_${provider.name}", cleanModel).putBoolean("autoHelp", autoHelp).apply()
        _cloudConfig.value = CloudConfig(provider, apiKey.trim(), cleanModel, autoHelp)
    }

    fun loadModel(uriString: String, displayName: String? = null) {
        if (isModelLoading) return
        isModelLoading = true
        val label = displayName ?: Uri.parse(uriString).lastPathSegment?.substringAfterLast('/') ?: "model.gguf"
        _status.value = "Loading $label..."
        saveRecentModel(label, uriString)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                NeuralVoiceEngine.freeModel()
                delay(150L)
                val am = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
                val safeMaxCtx = if (mi.availMem < 1_900_000_000L) 1024 else 4096
                llamaHelper.load(path = uriString, contextLength = _modelConfig.value.contextLength.coerceIn(256, safeMaxCtx)) {
                    lastModelName = label
                    isLoaded = true; isModelLoading = false
                    _status.value = "Ready ($label)"
                }
            }.onFailure { isModelLoading = false; _status.value = "Load failed: ${it.message}" }
        }
    }

    private fun appendMessage(role: String, text: String, onInserted: ((Long) -> Unit)? = null) {
        if (text.isNotBlank() && !text.startsWith("[CARDS_LOADING]") && !text.startsWith("[QUIZ_LOADING]") && !text.startsWith("[FILE_CARD]") && !text.startsWith("[IMG_CARD]")) {
            val recSpk = when {
                role.contains("user", true) || role.equals("you", true) -> "USER"
                role.contains("cloud", true) || role.contains("gemini", true) || role.contains("groq", true) || role.contains("openai", true) -> "CLOUD"
                role.contains("local", true) || role.contains("gguf", true) || role.contains("qwen", true) || role.contains("assistant", true) -> "LOCAL"
                else -> role.trim().uppercase().take(16).ifBlank { "SYSTEM" }
            }
            ConvoRecorder.record(getApplication(), recSpk, text)
            SharedWorkspace.appendChat(getApplication(), recSpk, text)
        }
        _messages.update { (it + ChatMessage(role, text)).takeLast(80) }
        viewModelScope.launch(Dispatchers.IO) {
            val id = messageDao.insert(MessageEntity(role = role, text = text))
            onInserted?.invoke(id)
        }
    }

    fun saveFact(fact: String) {
        val clean = fact.trim(); if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            memoryDao.insert(MemoryEntity(fact = clean))
            cachedFacts = memoryDao.getAll().map { it.fact }
            _memoryCount.value = cachedFacts.size
        }
    }

    fun downloadModel(fileName: String, rawUrl: String) {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dir = File(getApplication<Application>().filesDir, "models").apply { mkdirs() }
                val dest = File(dir, fileName)
                val tmp = File(dir, "$fileName.part")
                var curUrl = rawUrl.trim()
                var conn: HttpURLConnection
                var redirects = 0
                while (true) {
                    conn = (URL(curUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15000; readTimeout = 30000
                        setRequestProperty("User-Agent", "PocketAI/2.2")
                    }
                    val code = conn.responseCode
                    if (code in 300..399 && redirects < 6) {
                        curUrl = conn.getHeaderField("Location") ?: break
                        conn.disconnect(); redirects++
                    } else break
                }
                val total = conn.contentLengthLong
                _downloadStatus.value = "Starting $fileName..." to 0f
                conn.inputStream.use { inp ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(16384)
                        var done = 0L; var n: Int; var lastUi = 0L
                        while (inp.read(buf).also { n = it } != -1) {
                            if (!kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]!!.isActive) throw java.util.concurrent.CancellationException()
                            out.write(buf, 0, n); done += n
                            val now = System.currentTimeMillis()
                            if (now - lastUi > 350L) {
                                lastUi = now
                                val pct = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
                                val mbDone = done / (1024 * 1024); val mbTot = if (total > 0) total / (1024 * 1024) else 0L
                                _downloadStatus.value = "$fileName: ${mbDone}MB${if (mbTot > 0) "/${mbTot}MB" else ""}" to pct
                            }
                        }
                    }
                }
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
                _downloadStatus.value = null
                loadModel(Uri.fromFile(dest).toString(), fileName)
            }.onFailure { e ->
                _downloadStatus.value = null
                if (e !is java.util.concurrent.CancellationException) _status.value = "Download failed: ${e.message}"
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        _downloadStatus.value = null
    }

    fun unloadModel() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                _llamaHelper?.let { h ->
                    runCatching { h.stopPrediction() }
                    h::class.java.methods.firstOrNull { it.name in setOf("release", "unload", "free", "destroy", "close") && it.parameterCount == 0 }?.invoke(h)
                }
            }
            _llamaHelper = null
            isLoaded = false
            _isGenerating.value = false
            System.gc()
            _status.value = "Unloaded (RAM freed)"
            refreshRamTemp()
        }
    }

    fun onLowMemoryTrim() { NeuralVoiceEngine.freeModel(); _messages.update { it.takeLast(40) }; System.gc() }

    fun onAppBackgrounded() {
        if (_modelConfig.value.autoUnloadOnBg && isLoaded && !_isGenerating.value && !_isNavigating.value) unloadModel()
    }

    private fun applyEmojiPhrases(text: String): String {
        val map = listOf(
            Regex("""(?i)\b(?:laughing|laugh|haha|lol)\s+emoji\b""") to "😂",
            Regex("""(?i)\b(?:red\s+heart|heart|love)\s+emoji\b""") to "❤️",
            Regex("""(?i)\b(?:fire|lit)\s+emoji\b""") to "🔥",
            Regex("""(?i)\b(?:thumbs\s+up|like)\s+emoji\b""") to "👍",
            Regex("""(?i)\b(?:smiling|smile|happy)\s+emoji\b""") to "😊",
            Regex("""(?i)\b(?:crying|cry|sad)\s+emoji\b""") to "😢",
            Regex("""(?i)\b(?:clapping|clap)\s+emoji\b""") to "👏",
            Regex("""(?i)\b(?:namaste|folded\s+hands|pray)\s+emoji\b""") to "🙏",
            Regex("""(?i)\b(?:party|celebrate|celebration)\s+emoji\b""") to "🎉",
            Regex("""(?i)\b(?:cool|sunglasses)\s+emoji\b""") to "😎",
            Regex("""(?i)\b100\s+emoji\b""") to "💯",
            Regex("""(?i)\bok\s+emoji\b""") to "👌"
        )
        var out = text
        for ((re, em) in map) out = out.replace(re, em)
        return out.replace(Regex("""\s+"""), " ").trim()
    }

    private fun isOnline(): Boolean {
        if (_offlineOnly.value) return false
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    val builtInProfiles = listOf(
        AgentProfile("Ultron Default", "", 1024, 0.7f, true),
        AgentProfile("Study Tutor", "You are a rigorous Math, Physics & Chemistry tutor. Always show Given -> Formula -> Step-by-step calculation -> Final Answer with SI units.", 768, 0.2f, true),
        AgentProfile("WhatsApp Helper", "You draft concise, natural, polite WhatsApp replies in English.", 1024, 0.6f, true),
        AgentProfile("Coder", "You are an expert Kotlin/Python engineer. Give concise, bug-free code.", 768, 0.25f, true)
    )

    private fun loadVisionConfig() = VisionConfig(
        modelUri = prefs.getString("visModelUri", "") ?: "",
        mmprojUri = prefs.getString("visMmprojUri", "") ?: "",
        modelName = prefs.getString("visModelName", "") ?: "",
        contextLength = prefs.getInt("visCtx", 2048),
        maxImageSize = prefs.getInt("visSize", 512),
        temperature = prefs.getFloat("visTemp", 0.5f),
        threads = prefs.getInt("visThreads", 4),
        autoSwapRam = prefs.getBoolean("visSwap", true)
    )

    fun saveVisionConfig(vc: VisionConfig) {
        prefs.edit().putString("visModelUri", vc.modelUri).putString("visMmprojUri", vc.mmprojUri)
            .putString("visModelName", vc.modelName).putInt("visCtx", vc.contextLength)
            .putInt("visSize", vc.maxImageSize).putFloat("visTemp", vc.temperature)
            .putInt("visThreads", vc.threads).putBoolean("visSwap", vc.autoSwapRam).apply()
        _visionConfig.value = vc
    }

    private fun loadToolToggles(): Map<String, Boolean> {
        val keys = listOf("WhatsApp", "YouTube", "Calls", "PDF/OCR", "Live Web", "Device Controls", "Email")
        return keys.associateWith { prefs.getBoolean("tool_$it", true) }
    }

    fun toggleToolEnabled(name: String) {
        val cur = _toolToggles.value.toMutableMap()
        val next = !(cur[name] ?: true)
        cur[name] = next
        prefs.edit().putBoolean("tool_$name", next).apply()
        _toolToggles.value = cur
    }

    fun toggleOfflineOnly() {
        val next = !_offlineOnly.value
        prefs.edit().putBoolean("offlineOnly", next).apply()
        _offlineOnly.value = next
        if (next && _liveWeb.value) _liveWeb.value = false
    }

    fun toggleFloatingMode() {
        val svc = PocketAccessibilityService.instance
        if (svc == null) { appendMessage("Tool", "Enable D-Cyph3r in Accessibility settings first."); return }
        val next = !_floatingMode.value
        _floatingMode.value = next
        svc.setFloatingOverlayEnabled(next)
        appendMessage("Tool", if (next) "Floating mode ON — switch to any PDF and tap D-Cyph3r pill!" else "Floating mode OFF")
    }

    private fun handleFloatingScreenQuery(query: String, onAnswer: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val svc = PocketAccessibilityService.instance ?: run { onAnswer("Accessibility off"); return@launch }
            val cfgF = _cloudConfig.value
            if (cfgF.provider == CloudProvider.GEMINI && cfgF.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()) {
                for (turn in 0 until 3) {
                    val b64 = svc.captureScreenJpegBase64() ?: break
                    val ans = CloudHelper.askGeminiMedia(cfgF.apiKey, cfgF.model, "Answer '$query' accurately based on this document/screen image. Write math in plain readable Unicode (use ², ³, √, ×, ÷, π, τ, a/b) and NEVER use LaTeX ($, \\frac, \\left, \\text). If text is Hindi/Devanagari, read it accurately and reply in clear Hinglish or English. If the requested question/section is NOT on this page, reply ONLY with SCROLL_DOWN or SCROLL_UP based on whether it is further down or earlier up.", "image/jpeg", b64)
                    val tr = ans.trim().uppercase()
                    if (tr == "SCROLL_DOWN" || tr == "SCROLL_UP") {
                        svc.scroll(if (tr == "SCROLL_UP") "up" else "down"); svc.waitForScreenSettle(1400L)
                        continue
                    }
                    onAnswer(ans); return@launch
                }
            }
            var txt = svc.captureScreenOcr().ifBlank { svc.readFullScreenText(2200) }
            val qNum = Regex("""(?i)\b(?:q|question|no\.?)\s*(\d+)\b""").find(query)?.groupValues?.get(1)
            val qHitRe = if (qNum != null) Regex("""(?im)(?:^|\s)(?:q\.?\s*$qNum\b|$qNum\s*[.):])""") else null
            if (qHitRe != null && !qHitRe.containsMatchIn(txt)) {
                val targetN = qNum!!.toIntOrNull() ?: 0
                val visNums = Regex("""(?m)^\s*(?:Q\.?\s*(\d{1,3})\b|(\d{1,3})\s*[.):])""").findAll(txt).mapNotNull { (it.groupValues[1].ifBlank { it.groupValues[2] }).toIntOrNull() }.toList()
                val dir = if (visNums.isNotEmpty() && targetN < (visNums.minOrNull() ?: 0)) "up" else "down"
                var prev = txt
                for (step in 0 until 5) {
                    svc.scroll(dir); svc.waitForScreenSettle(1400L)
                    val t = svc.captureScreenOcr().ifBlank { svc.readFullScreenText(2200) }
                    if (t == prev) break
                    prev = t; txt = t
                    if (qHitRe.containsMatchIn(t)) break
                }
            }
            if (txt.length < 25) { onAnswer("Could not read text from this PDF/screen."); return@launch }
            if (Regex("[\\u0900-\\u097F]").containsMatchIn(txt) && (_cloudConfig.value.apiKey.isBlank() || _offlineOnly.value)) { onAnswer("Insert an API key for Devanagari analysis"); return@launch }
            lastDocumentName = "Screen/PDF"; lastDocumentText = txt.take(4000)
            val useCloud = _cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value
            val cleanTxt = txt.lines().map { it.trim() }.filter { it.count { c -> c.isLetterOrDigit() } >= 3 }.joinToString("\n").ifBlank { txt }
            val qSlice = if (qNum != null) {
                val m = Regex("""(?i)\bQ\.?\s*$qNum\b""").find(cleanTxt) ?: Regex("""(?i)\b$qNum\.""") .find(cleanTxt)
                if (m != null) {
                    val nxt = qNum.toIntOrNull()?.plus(1)
                    val endM = if (nxt != null) (Regex("""(?i)\bQ\.?\s*$nxt\b""").find(cleanTxt, m.range.first + 2) ?: Regex("""(?i)\b$nxt\.""") .find(cleanTxt, m.range.first + 2)) else null
                    cleanTxt.substring(m.range.first, (endM?.range?.first ?: (m.range.first + 650)).coerceAtMost(cleanTxt.length))
                } else cleanTxt
            } else cleanTxt
            val hasNonAscii = cleanTxt.count { it.code > 127 } > 40
            val lowCtx = _modelConfig.value.contextLength <= 600
            val cap = when { useCloud -> 2400; hasNonAscii && lowCtx -> 320; hasNonAscii -> 550; lowCtx -> 750; else -> 1200 }
            val hiRule = if (cleanTxt.count { it.code > 127 } > 25) " Reply ONLY in Hinglish (Hindi in Roman/English letters, NO Devanagari script)." else ""
            val prompt = if (Regex("""(?i)\b(summari[sz]e|summary)\b""").containsMatchIn(query)) "Summarize cleanly in 4-5 bullets (Title, People, Dates, Purpose).$hiRule\n${cleanTxt.take(cap)}" else "Answer ONLY '$query'.$hiRule\n${qSlice.take(cap)}"
            if (_cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) {
                val cfg = _cloudConfig.value
                onAnswer(runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, prompt) }.getOrDefault("Cloud error"))
            } else if (isLoaded) {
                suppressMainLlmCollector = true
                runCatching { llamaHelper.stopPrediction(); delay(350L) }
                val buf = StringBuilder()
                val doneSig = kotlinx.coroutines.CompletableDeferred<Unit>()
                val j = launch {
                    _llmFlow.collect { ev ->
                        when (ev) {
                            is LlamaHelper.LLMEvent.Ongoing -> buf.append(ev.word)
                            is LlamaHelper.LLMEvent.Done, is LlamaHelper.LLMEvent.Error -> doneSig.complete(Unit)
                            else -> {}
                        }
                    }
                }
                runCatching {
                    val fPrompt = if (lastModelName.lowercase().contains("llama")) "<|begin_of_text|><|start_header_id|>user<|end_header_id|>\n\n$prompt<|eot_id|><|start_header_id|>assistant<|end_header_id|>\n\n" else "<|im_start|>user\n$prompt<|im_end|>\n<|im_start|>assistant\n"
                    runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict(fPrompt)
                    kotlinx.coroutines.withTimeoutOrNull(65000L) { doneSig.await() }
                }
                j.cancel(); suppressMainLlmCollector = false
                onAnswer(buf.toString().trim().ifBlank { "No answer generated — try Cloud AI or larger n_ctx." })
            } else {
                onAnswer(txt.take(600))
            }
        }
    }

    fun toggleConfirmEveryTask() {
        val next = !_confirmEveryTask.value
        prefs.edit().putBoolean("confirmEveryTask", next).apply()
        _confirmEveryTask.value = next
    }
    fun toggleDevMode() {
        val next = !_devMode.value
        prefs.edit().putBoolean("devMode", next).apply()
        _devMode.value = next
    }

    fun toggleStepDebugger() { _stepDebugger.value = !_stepDebugger.value }
    fun debugStepContinue(runStep: Boolean) { _debugWaiting.value = false; debugGate.complete(runStep) }

    fun selectProfile(p: AgentProfile) {
        prefs.edit().putString("profile", p.name).apply()
        _activeProfile.value = p.name
        _fastAuto.value = p.fastAuto
        saveModelConfig(_modelConfig.value.copy(systemPrompt = p.systemPrompt, contextLength = p.contextLength, temperature = p.temp))
    }

    private fun refreshAnalyticsAndKb() {
        viewModelScope.launch(Dispatchers.IO) {
            val evs = usageDao.getRecent()
            _usageEvents.value = evs
            _autoSuggestions.value = evs.filter { it.command.length > 5 && it.success }
                .groupingBy { it.command.lowercase().trim() }.eachCount()
                .filter { it.value >= 2 }.keys.take(4).toList()
            _knowledgeDocs.value = knowledgeDao.getAll().map { it.docName }.distinct()
            _plugins.value = pluginDao.getAll()
        }
    }

    private fun logUsage(source: String, command: String = "", durationMs: Long = 0L, success: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { usageDao.insert(UsageEventEntity(source = source, command = command, durationMs = durationMs, success = success)) }
            refreshAnalyticsAndKb()
        }
    }

    fun clearUsageStats() { viewModelScope.launch(Dispatchers.IO) { usageDao.clearAll(); refreshAnalyticsAndKb() } }

    fun attachDocumentUri(uri: Uri) {
        val name = runCatching {
            getApplication<Application>().contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
        importKnowledgeDoc(uri, name)
    }

    fun importKnowledgeDoc(uri: Uri, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            appendMessage("Tool", "Indexing $name into Local Knowledge Base...")
            val txt = KnowledgeHelper.extractDocText(getApplication(), uri, name)
            if (Regex("[\\u0900-\\u097F]").containsMatchIn(txt) && (_cloudConfig.value.apiKey.isBlank() || _offlineOnly.value)) appendMessage("Assistant", "Insert an API key for Devanagari analysis")
            val chunks = KnowledgeHelper.chunkText(name, txt)
            if (chunks.isEmpty()) { appendMessage("Tool", "No readable text found in $name"); return@launch }
            lastDocumentName = name; lastDocumentText = txt.take(24000)
            knowledgeDao.deleteDoc(name)
            knowledgeDao.insertAll(chunks)
            refreshAnalyticsAndKb()
            appendMessage("Tool", "Indexed $name (${chunks.size} chunks) offline!")
        }
    }

    fun deleteKnowledgeDoc(name: String) {
        viewModelScope.launch(Dispatchers.IO) { knowledgeDao.deleteDoc(name); refreshAnalyticsAndKb() }
    }

    fun addPlugin(name: String, trigger: String, actionType: String, payload: String) {
        viewModelScope.launch(Dispatchers.IO) {
            pluginDao.insert(PluginEntity(name = name.trim(), trigger = trigger.trim().lowercase(), actionType = actionType, payload = payload.trim()))
            refreshAnalyticsAndKb()
        }
    }

    fun togglePlugin(p: PluginEntity) { viewModelScope.launch(Dispatchers.IO) { pluginDao.update(p.copy(enabled = !p.enabled)); refreshAnalyticsAndKb() } }
    fun deletePlugin(p: PluginEntity) { viewModelScope.launch(Dispatchers.IO) { pluginDao.delete(p); refreshAnalyticsAndKb() } }

    private suspend fun planSearchQueries(topic: String, fallback: List<String>): List<String> {
        if (_cloudConfig.value.apiKey.isBlank() || _offlineOnly.value) return fallback
        val qPrompt = "Output ONLY 3 short, specific web search queries (one per line, no numbers, no bullets, no quotes) to thoroughly research: $topic"
        val cfg = _cloudConfig.value
        val raw = runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, qPrompt) }.getOrDefault("")
        val parsed = raw.lines()
            .map { it.replace(Regex("""^[\d.\-*•)\s"']+"""), "").replace("\u0022", "").trim() }
            .filter { it.length in 5..85 && !it.contains("[TOOL:") }
            .distinct().take(3)
        return if (parsed.isNotEmpty()) parsed else fallback
    }

    private suspend fun rewriteIntentWithModel(raw: String): List<PlannedStep> {
        if (isLoaded && !isModelLoading) {
            val tpl = when (_modelConfig.value.chatTemplate) {
                "LLAMA3", "GEMMA", "CHATML" -> _modelConfig.value.chatTemplate
                else -> when {
                    lastModelName.lowercase().contains("llama") -> "LLAMA3"
                    lastModelName.lowercase().contains("gemma") -> "GEMMA"
                    else -> "CHATML"
                }
            }
            val buf = StringBuilder()
            suppressMainLlmCollector = true
            try {
                runCatching { llamaHelper.stopPrediction(); delay(350L) }
                val done = kotlinx.coroutines.CompletableDeferred<Unit>()
                val job = viewModelScope.launch {
                    _llmFlow.collect { ev ->
                        when (ev) {
                            is LlamaHelper.LLMEvent.Ongoing -> { buf.append(ev.word); if (ev.word.contains("\n") && buf.length > 4) done.complete(Unit) }
                            is LlamaHelper.LLMEvent.Done, is LlamaHelper.LLMEvent.Error -> done.complete(Unit)
                            else -> {}
                        }
                    }
                }
                runCatching {
                    runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict(NeuralPlanner.buildStage1Prompt(raw, tpl))
                    kotlinx.coroutines.withTimeoutOrNull(18000L) { done.await() }
                    llamaHelper.stopPrediction(); delay(200L)
                }
                job.cancel()
            } finally { suppressMainLlmCollector = false }
            val steps = NeuralPlanner.expandStage2(buf.toString())
            if (steps.isNotEmpty()) return steps
        }
        if (_cloudConfig.value.apiKey.isBlank() || _offlineOnly.value || !isOnline()) return emptyList()
        val cfg = _cloudConfig.value
        val prompt = "If this is a device/app task, output ONLY a JSON array of steps with keys a (OPEN_APP|SEARCH|TAP_TARGET|TAP_ORDINAL|SCROLL|BACK|MESSAGE_CONTACT|CALL_CONTACT), t (target), e (optional extra text). If it is a question/chat, reply CHAT.\n$raw"
        val out = runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, "gemini-3.5-flash-lite", prompt) }.getOrDefault("CHAT")
        val jm = Regex("\\[[\\s\\S]*\\]").find(out)?.value
        if (jm != null) {
            val parsed = runCatching {
                val arr = org.json.JSONArray(jm)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.getJSONObject(i)
                    val act = runCatching { TaskAction.valueOf(o.optString("a").uppercase()) }.getOrNull() ?: return@mapNotNull null
                    PlannedStep(act, o.optString("t"), o.optString("e"))
                }
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) return parsed
        }
        val clean = out.lines().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return if (clean.isBlank() || clean.equals("CHAT", true)) emptyList() else buildPlan(clean)
    }

    private fun summarizeFullDocument() {
        val txt = lastDocumentText
        if (txt.isBlank()) { appendMessage("Assistant", "Attach a PDF or document first using the paperclip button."); return }
        val stats = KnowledgeHelper.analyzeDoc(lastDocumentName.ifBlank { "Document" }, txt)
        _isGenerating.value = true
        appendMessage("Tool", stats)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cfg = _cloudConfig.value
                val useCloud = cfg.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()
                val chunks = txt.chunked(if (useCloud) 3200 else 1000).take(10)
                if (useCloud) {
                    val partials = chunks.mapIndexed { idx, ch ->
                        runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, "Part ${idx + 1}/${chunks.size}: Extract all key facts, dates, names, and numbers concisely:\n$ch") }.getOrDefault("")
                    }.filter { it.isNotBlank() }
                    val merged = if (partials.size > 1) CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, "Combine these section summaries into one complete, non-repetitive bullet summary with exact facts:\n${partials.joinToString("\n---\n")}") else partials.firstOrNull().orEmpty()
                    appendMessage("Cloud (${cfg.provider.label})", "$stats\n\n$merged")
                } else if (isLoaded) {
                    val partials = mutableListOf<String>()
                    suppressMainLlmCollector = true
                    try {
                        for ((idx, ch) in chunks.take(6).withIndex()) {
                            llamaHelper.stopPrediction(); delay(350L)
                            val buf = StringBuilder(); val done = kotlinx.coroutines.CompletableDeferred<Unit>()
                            val job = launch { _llmFlow.collect { ev -> when (ev) { is LlamaHelper.LLMEvent.Ongoing -> buf.append(ev.word); is LlamaHelper.LLMEvent.Done, is LlamaHelper.LLMEvent.Error -> done.complete(Unit); else -> {} } } }
                            val p = "<|im_start|>user\nPart ${idx + 1}/${chunks.size}: List key facts, dates, and numbers in 2-3 short bullets:\n$ch<|im_end|>\n<|im_start|>assistant\n"
                            runCatching { runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict(p); kotlinx.coroutines.withTimeoutOrNull(45000L) { done.await() } }
                            job.cancel()
                            if (buf.isNotBlank()) partials.add(buf.toString().trim())
                        }
                    } finally { suppressMainLlmCollector = false }
                    appendMessage("Assistant", "$stats\n\n${partials.joinToString("\n\n").ifBlank { txt.take(1000) }}")
                } else {
                    appendMessage("Assistant", "$stats\n\n${txt.take(1200)}")
                }
            } finally { _isGenerating.value = false }
        }
    }

    fun runResearch(topic: String) {
        if (topic.isBlank()) return
        if (_offlineOnly.value || !isOnline()) {
            if (isLoaded) { _isNavigating.value = true; activeGoal = topic; runNextStep(extraNote = "Research & explain '$topic' clearly using offline knowledge.") }
            else appendMessage("Assistant", "Offline: load a GGUF model or go online to run /research.")
            return
        }
        _isGenerating.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
            appendMessage("Tool", "Researching '$topic' at device-safe pace...")
            val cleanTopic = topic.replace(Regex("""(?i)\b(?:on|how|to|setup|set|up|an|a|the|my|pc|that|can|make|making|all|and|for|itself|them|provide|me|about|collecting|create|handles|tasks|task)\b"""), " ").replace(Regex("""\s+"""), " ").trim().split(" ").take(12).joinToString(" ").ifBlank { topic }
            val isHowTo = Regex("""(?i)\b(?:how to|guide|steps|tutorial|setup|workflow|pipeline)\b""").containsMatchIn(topic); val isDeep = isHowTo
            val defaultQueries = if (isDeep) listOf(cleanTopic, "$cleanTopic workflow steps", "$cleanTopic best tools") else listOf(cleanTopic, "$cleanTopic key facts")
            val queries = listOf(cleanTopic, "$cleanTopic explained").distinct()
            appendMessage("Tool", "Searching web for:\n- ${queries.joinToString("\n- ")}")
            val gathered = linkedSetOf<String>()
            val deepPages = CloudHelper.fetchDeepResearchPages(queries.first(), 4)
            deepPages.forEach { (url, body) -> gathered.add("[$url] $body") }
            for (q in queries) {
                checkThermalBatterySafe()?.let { w -> _isGenerating.value = false; appendMessage("Tool", w); return@launch }
                val res = CloudHelper.fetchWebText(q)
                val kws = cleanTopic.lowercase().split(Regex("""\s+""")).filter { it.length >= 3 }
                res.lines().map { it.trim() }.filter { line ->
                    val low = line.lowercase()
                    line.length > 20 && (kws.isEmpty() || kws.any { low.contains(it) })
                }.forEach { gathered.add(it) }
                delay(650L)
            }
            val fullFacts = gathered.joinToString("\n").take(if (_cloudConfig.value.apiKey.isNotBlank()) 4500 else if (isDeep) 2600 else 1200)
            if (fullFacts.isBlank()) { _isGenerating.value = false; appendMessage("Assistant", "No web research results found for '$cleanTopic'."); return@launch }
            appendMessage("Tool", "Research (${gathered.size} findings):\n$fullFacts")
            val kwsR = cleanTopic.lowercase().split(Regex("\\s+")).filter { it.length >= 3 }
            val ranked = gathered.flatMap { it.split(Regex("(?<=[.!?])\\s+|\\n+")) }
                .map { it.replace("&quot;", "\"").replace("&amp;", "&").replace("&#39;", "'").trim() }
                .filter { it.length > 25 }.distinct()
                .sortedByDescending { ln -> val lw = ln.lowercase(); kwsR.count { lw.contains(it) } * 3 + (if (Regex("[A-Z][a-z]+.*,[ ]*[A-Z][a-z]+").containsMatchIn(ln) || Regex("(?i)\\b(crew|members|including|roster)\\b").containsMatchIn(ln)) 6 else if (Regex("[A-Z][a-z]+|\\d+").containsMatchIn(ln)) 1 else 0) }
                .take(5).joinToString("\n")
            val capR = if (_cloudConfig.value.apiKey.isNotBlank()) 2200 else if (_modelConfig.value.contextLength <= 600) 560 else 900
            val modelSlice = ranked.ifBlank { fullFacts }.take(capR)
            val prompt = if (Regex("""(?i)\b(?:how to|guide|steps|tutorial|setup|workflow|pipeline)\b""").containsMatchIn(topic)) "Write a numbered Step 1, Step 2, Step 3 guide for '$cleanTopic' using ONLY facts below:\n$modelSlice" else "Explain key facts about '$cleanTopic' in 2-3 detailed paragraphs using ONLY facts below (do not invent names or events):\n$modelSlice"
            if (_cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) { val cfg = _cloudConfig.value; val sys = _modelConfig.value.systemPrompt.ifBlank { "You are ${_voiceConfig.value.agentName}, an intelligent AI." }; val ans = CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, "$sys\n\nSynthesize a thorough, accurate answer for '$topic' using these live web findings:\n$fullFacts"); _isGenerating.value = false; logUsage(cfg.provider.label, topic, 0L, !ans.startsWith("Cloud error")); appendMessage("Cloud (${cfg.provider.label})", ans) }
            else if (isLoaded) { System.gc(); _isNavigating.value = true; activeGoal = topic; runNextStep(extraNote = prompt); return@launch }
            else appendMessage("Assistant", fullFacts)
            } finally { if (!_isNavigating.value) _isGenerating.value = false }
        }
    }

    private var lastAutoCmd = ""
    private fun macrosFile() = java.io.File(getApplication<Application>().filesDir, "macros.json")
    private fun loadMacros(): MutableMap<String, String> = runCatching {
        val f = macrosFile(); if (!f.exists()) return mutableMapOf()
        val jo = org.json.JSONObject(f.readText()); val out = linkedMapOf<String, String>()
        jo.keys().forEach { k -> out[k] = jo.optString(k) }; out
    }.getOrDefault(mutableMapOf())
    private fun saveMacros(m: Map<String, String>) {
        runCatching { val jo = org.json.JSONObject(); m.forEach { (k, v) -> jo.put(k, v) }; macrosFile().writeText(jo.toString()) }
    }

    fun getRoutines(): List<Pair<String, String>> = runCatching {
        val arr = org.json.JSONArray(getApplication<Application>().getSharedPreferences("pocketai_rules", 0).getString("routines", "[]") ?: "[]")
        (0 until arr.length()).map { i -> val o = arr.getJSONObject(i); o.getString("t") to o.getString("c") }
    }.getOrDefault(emptyList())

    fun addRoutine(timeHhMm: String, cmd: String) {
        val ctx = getApplication<Application>()
        val parts = timeHhMm.trim().split(":").mapNotNull { it.toIntOrNull() }
        if (parts.size != 2 || cmd.isBlank()) return
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, parts[0].coerceIn(0, 23))
            set(java.util.Calendar.MINUTE, parts[1].coerceIn(0, 59))
            set(java.util.Calendar.SECOND, 0)
            if (before(java.util.Calendar.getInstance())) add(java.util.Calendar.DAY_OF_MONTH, 1)
        }
        val pi = android.app.PendingIntent.getActivity(ctx, (timeHhMm + cmd).hashCode(), android.content.Intent(ctx, MainActivity::class.java).putExtra("wake_cmd", cmd).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        (ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager).setRepeating(android.app.AlarmManager.RTC_WAKEUP, cal.timeInMillis, android.app.AlarmManager.INTERVAL_DAY, pi)
        val sp = ctx.getSharedPreferences("pocketai_rules", 0)
        val arr = org.json.JSONArray(sp.getString("routines", "[]") ?: "[]").put(org.json.JSONObject().put("t", timeHhMm).put("c", cmd))
        sp.edit().putString("routines", arr.toString()).apply()
        appendMessage("Tool", "Scheduled daily routine at $timeHhMm: $cmd")
    }

    fun clearRoutines() { getApplication<Application>().getSharedPreferences("pocketai_rules", 0).edit().remove("routines").apply() }

    fun getSavedMacros(): Map<String, String> = loadMacros()
    fun deleteMacro(name: String) { val m = loadMacros(); if (m.remove(name.lowercase()) != null) saveMacros(m) }

    private var healthGuardApplied = false
    private fun checkHealthGuard(availBytes: Long) {
        if (!healthGuardApplied && availBytes < 1_150_000_000L && _modelConfig.value.contextLength > 512) {
            healthGuardApplied = true
            saveModelConfig(_modelConfig.value.copy(preset = "Ultra-Light", contextLength = 512, threads = 2, autoUnloadOnBg = true))
            appendMessage("Tool", "Health Guard: Low free RAM -> switched to Ultra-Light (n_ctx 512)")
        }
    }

    fun clearChat() {
        _messages.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) { messageDao.clearAll() }
    }
    private fun normalizeHinglish(raw: String): String {
        var t = raw
        val scriptMap = mapOf(
            "व्हाट्सएप" to "whatsapp", "यूट्यूब" to "youtube", "गूगल" to "google",
            "मम्मा" to "mamma", "पापा" to "papa", "भैया" to "bhaiya",
            "खोलो" to "open", "खोल" to "open", "भेजो" to "message", "मैसेज" to "message",
            "कॉल" to "call", "फ़ोन" to "phone", "पीडीएफ" to "pdf", "लिंक" to "link",
            "आखिरी" to "last", "पिछला" to "last", "आज" to "today", "कल" to "yesterday",
            "बताओ" to "tell", "सुनाओ" to "summarise", "वापस" to "back", "बंद" to "off",
            "ਮੰਮਾ" to "mamma", "ਪਾਪਾ" to "papa", "ਭਈਆ" to "bhaiya",
            "ਖੋਲ੍ਹੋ" to "open", "ਭੇਜੋ" to "message", "ਮੈਸੇਜ" to "message",
            "ਕਾਲ" to "call", "ਲਿੰਕ" to "link", "ਪੀਡੀਐਫ" to "pdf",
            "ਆਖਰੀ" to "last", "ਪਿਛਲਾ" to "last", "ਅੱਜ" to "today", "ਕੱਲ੍ਹ" to "yesterday",
            "ਦੱਸ" to "tell", "ਸੁਣਾਓ" to "summarise", "ਵਾਪਸ" to "back", "ਬੰਦ" to "off"
        )
        scriptMap.forEach { (k, v) -> t = t.replace(k, " $v ") }
        t = t
            .replace(Regex("""(?i)\b(?:thing|thnk|thk|thinka|thnka)\s+(?=and\s+(?:message|msg|send|email)|message|msg)\b"""), "think ")
            .replace(Regex("""(?i)\b(?:messge|mesage|massege|messaage)\b"""), "message")
            .replace(Regex("""(?i)\b(?:watsapp|whatsap|whtsapp)\b"""), "whatsapp")
            .replace(Regex("""(?i)\b(?:youtbe|utube|yutube)\b"""), "youtube")
            .replace(Regex("""(?i)\b(?:sumarise|sumarize|summrize)\b"""), "summarise")
        t = t.replace(Regex("""(?i)^(?:hey\s+ultron|ultron|please|pls|plz|can\s+you|could\s+you|would\s+you|just|bro|yaar|kindly|ek\s+kaam\s+kar)[,\s]+"""), "")
            .replace(Regex("""(?i)\b(please|pls|plz|kindly)\b"""), " ")
            .replace(Regex("""(?i)\b(?:send\s+(?:a\s+)?message\s+to|message\s+to|msg|msgs)\b"""), "message").replace(Regex("""(?i)\bsend\s+(?!email\b|mail\b)"""), "message ")
            .replace(Regex("""(?i)\b(ring|dial)\b"""), "call")
            .replace(Regex("""(?i)\byt\b"""), "youtube")
            .replace(Regex("""(?i)\bwa\b"""), "whatsapp")
        return t
            .replace(Regex("""(?i)\b(kholo|khol|chalao|kholna|khol\s+de)\b"""), "open")
            .replace(Regex("""(?i)\b(bhejo|bhej|likho|likh|ghallo|kar\s+de|bhej\s+de)\b"""), "message")
            .replace(Regex("""(?i)\b(dhundo|dhund|labho|labh)\b"""), "search")
            .replace(Regex("""(?i)\b(vekho|dikhao|daso|dass|batao|samjhao|sunao)\b"""), "summarise")
            .replace(Regex("""(?i)\b(akhri|aakhri|pichli|pichla|last)\b"""), "last")
            .replace(Regex("""(?i)\b(aaj|ajj)\b"""), "today")
            .replace(Regex("""(?i)\b(kal|kall)\b"""), "yesterday")
            .replace(Regex("""(?i)\b(wapas|pichhe)\b"""), "back")
            .replace(Regex("""(?i)\b(band)\b"""), "off")
            .replace(Regex("""(?i)\b(chalu)\b"""), "on")
            .replace(Regex("""(?i)\b(phone\s+laa|call\s+kar|call\s+laa|mila)\b"""), "call")
            .replace(Regex("""(?i)\b(aur|ate)\b"""), "and")
            .replace(Regex("""(?i)\b(vich|mein)\b"""), "in")
            .replace(Regex("""\s+"""), " ").trim()
    }

    private fun checkThermalBatterySafe(): String? {
        val bm = getApplication<Application>().registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val temp = bm.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        val lvl = bm.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
        val status = bm.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        if (temp >= 44f) return "Paused: device warm (${temp}°C)"
        if (lvl <= 12 && !charging) return "Paused: low battery ($lvl%)"
        return null
    }

    private fun buildPlan(rawInput: String): List<PlannedStep> {
        val input = normalizeHinglish(rawInput)
        val lowerAll = input.lowercase().trim()

        if (Regex("""(?i)\b(?:flashlight|torch)\b""").containsMatchIn(lowerAll)) {
            val turnOn = !lowerAll.contains("off") && !lowerAll.contains("band")
            return listOf(PlannedStep(TaskAction.FLASHLIGHT, target = if (turnOn) "on" else "off"))
        }
        if (Regex("""(?i)\b(?:set|add)\s+(?:an?\s+)?alarm\b""").containsMatchIn(lowerAll)) {
            return listOf(PlannedStep(TaskAction.SET_ALARM, target = input))
        }
        if (Regex("""(?i)\b(?:set|start)\s+(?:a\s+)?timer\b""").containsMatchIn(lowerAll)) {
            return listOf(PlannedStep(TaskAction.SET_TIMER, target = input))
        }
        if (Regex("""(?i)^(?:think\s+and\s+|write\s+(?:an?\s+)?)?(?:e?mail|send\s+e?mail)\b""").containsMatchIn(lowerAll)) {
            val toAddr = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""").find(input)?.value ?: ""
            val subjMatch = Regex("""(?i)\bsubject\s+(.+?)(?=\s+\bbody\b|$)""").find(input)
            val bodyMatch = Regex("""(?i)\bbody\s+(.+)$""").find(input)
            val aboutMatch = Regex("""(?i)\b(?:about|regarding|for|on)\s+(.+)$""").find(input)
            val subj = subjMatch?.groupValues?.get(1)?.trim() ?: aboutMatch?.groupValues?.get(1)?.trim()?.take(60) ?: ""
            val body = bodyMatch?.groupValues?.get(1)?.trim() ?: aboutMatch?.groupValues?.get(1)?.trim() ?: input
            return listOf(PlannedStep(TaskAction.COMPOSE_EMAIL, target = toAddr, extra = "$subj|||$body"))
        }
        if (Regex("""(?i)\b(?:from the screen|on this screen|in this question|this screen|solve question)\b""").containsMatchIn(lowerAll)) {
            return listOf(PlannedStep(TaskAction.ANALYZE_SCREEN, target = rawInput))
        }
        if (Regex("""(?i)\b(?:go|back|return)\b.*\bhome\b""").containsMatchIn(lowerAll)) {
            val appMatch = Regex("""(?i)\b(?:in|on|to)\s+([a-z0-9._+-]+)(?:\s+home)?$""").find(lowerAll)
            return listOf(PlannedStep(TaskAction.GO_APP_HOME, target = appMatch?.groupValues?.get(1) ?: ""))
        }
        val selfQuestion = Regex("""(?i)\b(?:you|your|ultron|my|me|i)\b""").containsMatchIn(lowerAll)
        val isFollowUpRef = Regex("""(?i)^(?:what|where)\s+is\s+(?:the\s+(?:guide|answer|link|pdf|file|message|email|reply)|this|that|it)\b""").containsMatchIn(lowerAll)
        if (!selfQuestion && !isFollowUpRef && Regex("""(?i)^(?:who is|who was|what is|what are|where is|when is|google|look up|search web for)\s+(.+)""").containsMatchIn(lowerAll)) {
            val q = lowerAll.replaceFirst(Regex("""(?i)^(?:google|look up|search web for)\s+"""), "").trim()
            return listOf(PlannedStep(TaskAction.WEB_SEARCH_NARRATE, target = q))
        }
        val thinkMatch = Regex("""(?i)(?:open\s+(?:wa|whatsapp)\s*(?:,|and|then)?\s*)?think\s+(?:and\s+)?(?:message|text|tell|reply)\s+([a-zA-Z0-9._-]+)\s+(?:(?:on|about|regarding|that|saying)\s+)?(.+)$""").find(input)
        if (thinkMatch != null) {
            return listOf(PlannedStep(TaskAction.THINK_AND_MESSAGE, target = thinkMatch.groupValues[1].trim(), extra = thinkMatch.groupValues[2].trim()))
        }
        if (Regex("""(?i)^(?:call|ring|dial)\s+""").containsMatchIn(lowerAll) || Regex("""(?i)\bcall\s+[a-z0-9._-]+""").containsMatchIn(lowerAll)) {
            val mode = when {
                lowerAll.contains("whatsapp") || lowerAll.contains(" wa ") -> "whatsapp"
                lowerAll.contains("phone") || lowerAll.contains("sim") -> "phone"
                else -> ""
            }
            val person = input.replace(Regex("""(?i)^(?:please\s+)?(?:call|ring|dial)\s+"""), "")
                .replace(Regex("""(?i)\b(?:on|via)\s+(?:whatsapp|wa|phone|sim).*$"""), "").trim()
            if (person.isNotBlank()) return listOf(PlannedStep(TaskAction.CALL_CONTACT, target = person, extra = mode))
        }
        val wantsMailSumm = Regex("""(?i)\b(?:summari[sz]e|summary|read)\b""").containsMatchIn(lowerAll) && Regex("""(?i)\b(?:e?mail|mails|inbox|gmail)\b""").containsMatchIn(lowerAll)
        if (wantsMailSumm) {
            val fromP = Regex("""(?i)\b(?:from|by)\s+([a-zA-Z0-9._@-]+)(?=\s*(?:,|$))""").find(input)?.groupValues?.get(1)?.trim().orEmpty()
            val onScreen = Regex("""(?i)\b(?:this|on\s+screen|open)\b""").containsMatchIn(lowerAll) && !lowerAll.contains("latest")
            return if (onScreen) listOf(PlannedStep(TaskAction.SUMMARIZE_EMAIL, target = ""))
            else listOf(PlannedStep(TaskAction.OPEN_APP, target = "Gmail"), PlannedStep(TaskAction.SUMMARIZE_EMAIL, target = fromP))
        }
        val wantsPdfSumm = Regex("""(?i)\b(?:summari[sz]e|summary)\b""").containsMatchIn(lowerAll) && Regex("""(?i)\b(?:pdf|document)\b""").containsMatchIn(lowerAll)
        if (wantsPdfSumm) {
            val rawP = Regex("""(?i)\b(?:with|from|by)\s+([a-zA-Z0-9._-]+?)(?=\s*(?:,|$|\bsent\b))""").find(input)?.groupValues?.get(1)
                ?: Regex("""(?i)\b(?:last|latest)?\s*(?:pdf|document)\s+([a-zA-Z0-9._-]+?)\s+sent\b""").find(input)?.groupValues?.get(1)
                ?: Regex("""(?i)\b([a-zA-Z0-9._-]+)'s\s+(?:last|latest)?\s*(?:pdf|document)\b""").find(input)?.groupValues?.get(1)
            var person = rawP?.trim().orEmpty()
            if (person.lowercase() in setOf("he", "she", "him", "her", "they") && lastContactName.isNotBlank()) person = lastContactName
            return if (person.isNotBlank()) listOf(
                PlannedStep(TaskAction.OPEN_APP, target = "WhatsApp"),
                PlannedStep(TaskAction.TAP_TARGET, target = person),
                PlannedStep(TaskAction.FIND_OPEN_PDF),
                PlannedStep(TaskAction.SUMMARIZE_PDF, target = person)
            ) else listOf(PlannedStep(TaskAction.SUMMARIZE_PDF))
        }
        val wantsSummarize = Regex("""(?i)\b(?:summari[sz]e|summary|read|what\s+did)\b""").containsMatchIn(lowerAll) &&
            Regex("""(?i)\b(?:message|messages|msg|sent|send)\b""").containsMatchIn(lowerAll)
        if (wantsSummarize) {
            val dateF = Regex("""\b(today|yesterday|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d{1,2}\s+(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)(?:\s+\d{2,4})?)\b""").find(lowerAll)?.groupValues?.get(1).orEmpty()
            val rawP = Regex("""(?i)\b(?:message|messages|msg)\s+([a-zA-Z0-9._-]+?)\s+(?:sent|send)\b""").find(input)?.groupValues?.get(1)
                ?: Regex("""(?i)\b(?:what\s+did|from)\s+([a-zA-Z0-9._-]+?)(?:\s+(?:sent|send)|$)""").find(input)?.groupValues?.get(1)
                ?: Regex("""(?i)\b([a-zA-Z0-9._-]+?)'s\s+(?:last|latest)?\s*(?:message|messages|msg)\b""").find(input)?.groupValues?.get(1)
            var person = rawP?.trim().orEmpty()
            if (person.lowercase() in setOf("he", "she", "him", "her", "they") && lastContactName.isNotBlank()) person = lastContactName
            if (person.isNotBlank()) return listOf(
                PlannedStep(TaskAction.OPEN_APP, target = "WhatsApp"),
                PlannedStep(TaskAction.SUMMARIZE_MESSAGES, target = person, extra = dateF)
            )
        }
        val isWa = Regex("""(?i)\b(?:whatsapp|wa|sent|send|bheja)\b""").containsMatchIn(input)
        val wantsPdf = Regex("""(?i)\b(?:pdf|document)\b""").containsMatchIn(input)
        val wantsLink = Regex("""(?i)\blink\b""").containsMatchIn(input)
        if (isWa && (wantsPdf || wantsLink)) {
            val rawPerson =
                Regex("""(?i)\b(?:with|from|by)\s+([a-zA-Z0-9 ._-]+?)(?=\s*(?:,|\band\b|\bthen\b|\bsent\b|\bon\b|\bin\b|$))""").find(input)?.groupValues?.get(1)
                    ?: Regex("""(?i)\b(?:the|last|latest|a)?\s*(?:pdf|document|link)\s+([a-zA-Z0-9 ._-]+?)\s+sent\b""").find(input)?.groupValues?.get(1)
                    ?: Regex("""(?i)\b([a-zA-Z0-9._-]+)'s\s+(?:last|latest)\s+(?:pdf|document|link)\b""").find(input)?.groupValues?.get(1)
                    ?: Regex("""(?i)\b([a-zA-Z0-9._-]+)\s+(?:sent|send)\s+(?:a\s+|the\s+)?(?:last|latest)?\s*(?:pdf|document|link)\b""").find(input)?.groupValues?.get(1)
            var person = rawPerson?.trim().orEmpty()
            if (person.lowercase() in setOf("he", "she", "him", "her", "they") && lastContactName.isNotBlank()) {
                person = lastContactName
            }
            if (person.isNotBlank()) {
                val finalAction = if (wantsLink) TaskAction.FIND_OPEN_LINK else TaskAction.FIND_OPEN_PDF
                val ordMap = mapOf("first" to "1","1st" to "1","second" to "2","2nd" to "2","third" to "3","3rd" to "3","fourth" to "4","4th" to "4","fifth" to "5","5th" to "5","sixth" to "6","6th" to "6","seventh" to "7","7th" to "7","eighth" to "8","8th" to "8","ninth" to "9","9th" to "9","tenth" to "10","10th" to "10")
                val linkOrd = if (wantsLink) Regex("""\b(first|1st|second|2nd|third|3rd|fourth|4th|fifth|5th|sixth|6th|seventh|7th|eighth|8th|ninth|9th|tenth|10th)\b""").find(lowerAll)?.groupValues?.get(1)?.let { ordMap[it] } else null
                return listOf(
                    PlannedStep(TaskAction.OPEN_APP, target = "WhatsApp"),
                    PlannedStep(TaskAction.TAP_TARGET, target = person),
                    PlannedStep(finalAction, extra = listOfNotNull(Regex("""\b(today|yesterday|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d{1,2}\s+(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)(?:\s+\d{2,4})?)\b""").find(lowerAll)?.groupValues?.get(1), listOf("instagram", "youtube", "github", "facebook", "spotify", "reddit").firstOrNull { lowerAll.contains(it) }, linkOrd?.let { "#$it" }).joinToString("|"))
                )
            }
        }
        if (Regex("""(?i)^open\s+.+?\b(?:pdf|document|file)\b""").containsMatchIn(lowerAll) && !Regex("""(?i)\b(?:whatsapp|wa)\b""").containsMatchIn(lowerAll)) {
            val docName = input.replaceFirst(Regex("""(?i)^open\s+(?:the\s+)?"""), "").replace(Regex("""(?i)\s+(?:from|in|on)\s+(?:google\s+)?files.*$"""), "").replace(Regex("""(?i)\b(?:pdf|document|file)\b"""), "").trim()
            if (docName.isNotBlank()) return listOf(PlannedStep(TaskAction.OPEN_APP, target = "Files"), PlannedStep(TaskAction.SEARCH, target = docName), PlannedStep(TaskAction.TAP_TARGET, target = docName))
        }
        if (Regex("""(?i)^(?:message|text|tell|whatsapp|send)\s+""").containsMatchIn(lowerAll)) {
            val body = input.replaceFirst(Regex("""(?i)^(?:message|text|tell|whatsapp|send)\s+"""), "").trim()
            val qMatch = Regex("""^(.+?)\s+['"](.+?)['"]$""").find(body)
            val sMatch = Regex("""(?i)^(.+?)\s+(?:saying|that)\s+(.+)$""").find(body)
            val (person, msg) = when {
                qMatch != null -> qMatch.groupValues[1].trim() to qMatch.groupValues[2].trim()
                sMatch != null -> sMatch.groupValues[1].trim() to sMatch.groupValues[2].trim()
                else -> { val p = body.split(" ", limit = 2); if (p.size == 2) p[0] to p[1] else "" to "" }
            }
            if (person.isNotBlank() && msg.isNotBlank()) return listOf(PlannedStep(TaskAction.OPEN_APP, target = "WhatsApp"), PlannedStep(TaskAction.MESSAGE_CONTACT, target = person, extra = msg))
        }

        val clauses = input.split(Regex("""(?i)\s*(?:,|\band\b|\bthen\b|\s+(?=(?:tap|click|select|search|scroll|back|doomscroll|message)\b))\s*""")).map { it.trim() }.filter { it.isNotEmpty() }
        val steps = mutableListOf<PlannedStep>()
        for (c in clauses) {
            val lower = c.lowercase()
            when {
                lower.startsWith("open ") -> steps.add(PlannedStep(TaskAction.OPEN_APP, target = c.substring(5).trim()))
                lower.contains("doomscroll") -> steps.add(PlannedStep(TaskAction.DOOMSCROLL))
                lower.startsWith("message ") -> {
                    val body = c.substring(8).trim()
                    val qMatch = Regex("""^(.+?)\s+['"](.+?)['"]$""").find(body)
                    val sMatch = Regex("""(?i)^(.+?)\s+(?:saying|text|that)\s+(.+)$""").find(body)
                    if (qMatch != null) steps.add(PlannedStep(TaskAction.MESSAGE_CONTACT, qMatch.groupValues[1].trim(), qMatch.groupValues[2].trim()))
                    else if (sMatch != null) steps.add(PlannedStep(TaskAction.MESSAGE_CONTACT, sMatch.groupValues[1].trim(), sMatch.groupValues[2].trim()))
                    else { val p = body.split(" ", limit = 2); if (p.size == 2) steps.add(PlannedStep(TaskAction.MESSAGE_CONTACT, p[0], p[1])) }
                }
                lower.startsWith("search for ") -> steps.add(PlannedStep(TaskAction.SEARCH, target = c.substring(11).trim()))
                lower.startsWith("search ") -> steps.add(PlannedStep(TaskAction.SEARCH, target = c.substring(7).trim()))
                lower.startsWith("zoom ") -> steps.add(PlannedStep(TaskAction.ZOOM, target = if (lower.contains("in")) "in" else "out"))
                lower.startsWith("scroll ") -> steps.add(PlannedStep(TaskAction.SCROLL, target = lower.removePrefix("scroll ").trim()))
                lower == "back" || lower == "go back" -> steps.add(PlannedStep(TaskAction.BACK))
                lower.startsWith("tap ") || lower.startsWith("click ") || lower.startsWith("select ") -> {
                    val target = c.replaceFirst(Regex("""(?i)^(?:tap|click|select)\s+(?:on\s+)?(?:the\s+)?"""), "").trim()
                    val ord = listOf(
                        "1" to Regex("""(?i)\b(first|1st)\b"""), "2" to Regex("""(?i)\b(second|2nd)\b"""),
                        "3" to Regex("""(?i)\b(third|3rd)\b"""), "4" to Regex("""(?i)\b(fourth|4th)\b"""),
                        "5" to Regex("""(?i)\b(fifth|5th)\b"""), "6" to Regex("""(?i)\b(sixth|6th)\b"""),
                        "7" to Regex("""(?i)\b(seventh|7th)\b"""), "8" to Regex("""(?i)\b(eighth|8th)\b"""),
                        "9" to Regex("""(?i)\b(ninth|9th)\b"""), "10" to Regex("""(?i)\b(tenth|10th)\b""")
                    ).firstOrNull { (_, rx) -> rx.containsMatchIn(target) }?.first
                    if (ord != null) steps.add(PlannedStep(TaskAction.TAP_ORDINAL, target = ord))
                    else if (target.isNotEmpty()) steps.add(PlannedStep(TaskAction.TAP_TARGET, target = target))
                }
            }
        }
        val isQuestionOrAdvice = lowerAll.endsWith("?") || Regex("""(?i)^(?:/?summari[sz]e|/?research|how\s+(?:to|do|can|is)|what\s+(?:is|are)|which\s+|who\s+|why\s+|when\s+|where\s+|is\s+there\b|are\s+there\b|can\s+(?:i|we|an)\b|do\s+(?:you|we)\b|does\s+|explain\b|tell\s+me\b|give\s+me\b|suggest\b|recommend\b)""").containsMatchIn(lowerAll)
        if (steps.isEmpty() && !isQuestionOrAdvice) {
            val words = lowerAll.split(Regex("""\s+""")).filter { it.isNotBlank() }
            val stop = setOf("the","a","an","to","in","on","at","for","of","and","then","with","from","by","me","my","is","it","last","latest","open","send","sent","link","pdf","document","whatsapp","youtube","search","call","message","summarise","please")
            val contentWords = words.filter { it !in stop }
            when {
                (lowerAll.contains("doomscroll") || (lowerAll.contains("youtube") && lowerAll.contains("shorts") && Regex("""\b(open|watch|scroll|play|start)\b""").containsMatchIn(lowerAll) && !Regex("""\b(creat\w*|edit\w*|pipeline|pc|app)\b""").containsMatchIn(lowerAll))) ->
                    return listOf(PlannedStep(TaskAction.OPEN_APP, "YouTube"), PlannedStep(TaskAction.DOOMSCROLL))
                lowerAll.contains("youtube") && contentWords.isNotEmpty() ->
                    return listOf(PlannedStep(TaskAction.OPEN_APP, "YouTube"), PlannedStep(TaskAction.SEARCH, contentWords.joinToString(" ")))
                (lowerAll.contains("pdf") || lowerAll.contains("link")) && Regex("""\b(open|find|show|get|fetch|sent|whatsapp|wa)\b""").containsMatchIn(lowerAll) && contentWords.isNotEmpty() -> {
                    val act = if (lowerAll.contains("link")) TaskAction.FIND_OPEN_LINK else TaskAction.FIND_OPEN_PDF
                    return listOf(PlannedStep(TaskAction.OPEN_APP, "WhatsApp"), PlannedStep(TaskAction.TAP_TARGET, contentWords.first()), PlannedStep(act))
                }
                lowerAll.contains("call") && contentWords.isNotEmpty() ->
                    return listOf(PlannedStep(TaskAction.CALL_CONTACT, target = contentWords.first()))
            }
        }
        return steps
    }

    fun checkDueScheduledMessages() {
        val sp = getApplication<Application>().getSharedPreferences("pocketai_sched", Context.MODE_PRIVATE)
        val arr = runCatching { org.json.JSONArray(sp.getString("items", "[]")) }.getOrNull() ?: return
        val now = System.currentTimeMillis(); val keep = org.json.JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optBoolean("sent") && o.optLong("at") <= now) {
                val p = o.optString("person"); val m = o.optString("msg")
                if (p.isNotBlank() && m.isNotBlank()) sendMessage("message $p $m")
            } else keep.put(o)
        }
        sp.edit().putString("items", keep.toString()).apply()
    }

    private fun scheduleWaMsg(person: String, msg: String, whenStr: String): String {
        val cal = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 9); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }
        val lw = whenStr.lowercase()
        val days = listOf("sunday","monday","tuesday","wednesday","thursday","friday","saturday")
        val wd = days.firstOrNull { lw.contains(it) }
        when {
            lw.contains("tomorrow") -> cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
            wd != null -> {
                var diff = (days.indexOf(wd) + 1 - cal.get(java.util.Calendar.DAY_OF_WEEK) + 7) % 7
                if (diff == 0) diff = 7; cal.add(java.util.Calendar.DAY_OF_YEAR, diff)
            }
            else -> Regex("""(\d{1,2})\s+([a-z]{3,9})""").find(lw)?.let { m ->
                val d = m.groupValues[1].toIntOrNull() ?: return@let
                val mos = listOf("jan","feb","mar","apr","may","jun","jul","aug","sep","oct","nov","dec")
                val mo = mos.indexOfFirst { m.groupValues[2].startsWith(it) }
                if (mo >= 0) { cal.set(java.util.Calendar.MONTH, mo); cal.set(java.util.Calendar.DAY_OF_MONTH, d); if (cal.timeInMillis < System.currentTimeMillis()) cal.add(java.util.Calendar.YEAR, 1) }
            }
        }
        Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""").find(lw.substringAfter("at", ""))?.let { tm ->
            var h = tm.groupValues[1].toIntOrNull() ?: 9; val mn = tm.groupValues[2].toIntOrNull() ?: 0; val ap = tm.groupValues[3]
            if (ap == "pm" && h < 12) h += 12; if (ap == "am" && h == 12) h = 0
            cal.set(java.util.Calendar.HOUR_OF_DAY, h); cal.set(java.util.Calendar.MINUTE, mn)
        }
        val ctx = getApplication<Application>(); val sp = ctx.getSharedPreferences("pocketai_sched", Context.MODE_PRIVATE)
        val arr = runCatching { org.json.JSONArray(sp.getString("items", "[]")) }.getOrElse { org.json.JSONArray() }
        arr.put(org.json.JSONObject().put("person", person).put("msg", msg).put("at", cal.timeInMillis).put("sent", false))
        sp.edit().putString("items", arr.toString()).apply()
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val pi = android.app.PendingIntent.getBroadcast(ctx, arr.length() + 500, Intent(ctx, ScheduledMessageReceiver::class.java).putExtra("person", person).putExtra("message", msg), android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
        runCatching { am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi) }
        val fmt = java.text.SimpleDateFormat("EEE, d MMM 'at' h:mm a", java.util.Locale.ENGLISH).format(cal.time)
        return "Scheduled WhatsApp to $person for $fmt: \"$msg\""
    }

    fun sendMessage(userText: String) {
        @Suppress("NAME_SHADOWING")
        val userText = PromptSpellFixer.fixForModel(userText)
        val trimmed = userText.trim()
        if (Regex("""(?i)^(?:show|list)\s+scheduled\s+messages?$""").matches(trimmed)) {
            val arr = runCatching { org.json.JSONArray(getApplication<Application>().getSharedPreferences("pocketai_sched", Context.MODE_PRIVATE).getString("items", "[]")) }.getOrNull()
            val out = if (arr == null || arr.length() == 0) "No scheduled WhatsApp messages." else (0 until arr.length()).joinToString("\n") { i -> val o = arr.getJSONObject(i); "• To ${o.optString("person")} (${java.text.SimpleDateFormat("EEE d MMM h:mm a", java.util.Locale.ENGLISH).format(java.util.Date(o.optLong("at")))}): ${o.optString("msg")}" }
            appendMessage("Assistant", out); return
        }
        if (Regex("""(?i)^cancel\s+scheduled\s+messages?$""").matches(trimmed)) {
            getApplication<Application>().getSharedPreferences("pocketai_sched", Context.MODE_PRIVATE).edit().remove("items").apply()
            appendMessage("Assistant", "Cleared all scheduled WhatsApp messages."); return
        }
        Regex("""(?i)^schedule\s+(?:"([^"]+)"|this\s+message|message)\s+(?:to\s+send\s+)?to\s+([a-zA-Z0-9._-]+)\s+(?:for|on)\s+(.+?)(?:\s+(?:saying|:)\s*(.+))?$""").find(trimmed)?.let { sm ->
            val qMsg = sm.groupValues[1].ifBlank { sm.groupValues[4] }.ifBlank { _messages.value.lastOrNull { it.role == "Assistant" }?.text.orEmpty() }
            if (qMsg.isBlank()) { appendMessage("Assistant", "What message should I schedule for ${sm.groupValues[2]}?"); return }
            appendMessage("Assistant", scheduleWaMsg(sm.groupValues[2], qMsg.take(300), sm.groupValues[3])); return
        }
        if (trimmed.equals("help", ignoreCase = true) || trimmed.equals("/help", ignoreCase = true)) {
            appendMessage("You", trimmed)
            refreshRamTemp()
            val accOk = PocketAccessibilityService.instance != null
            val modOk = isLoaded
            val cloudOk = _cloudConfig.value.apiKey.isNotBlank()
            val webOk = _liveWeb.value
            val st = { ok: Boolean -> if (ok) "Ready" else "Missing" }
            appendMessage("Assistant", """
                |[System Status]
                |• Local GGUF Model: ${st(modOk)} | Cloud AI: ${st(cloudOk)}
                |• Accessibility: ${st(accOk)} | Live Web: ${if (webOk) "ON" else "OFF"}
                |• Device: ${_ramTemp.value}
                |
                |[Commands]
                |• /help, /quiz <topic>, /cards <topic>, /macro save <name>, /vip <name>, /export pdf|csv|md <name>, /remember <fact>, /cloud <q>, /council <q>, /research <topic>
                |• Email: "write an email to x@y.com about <topic>", "think and email...", "summarise my latest email", "summarise this email"
                |• Notifications: "summarise notifications"
                |• "call mamma" (asks WhatsApp or Phone)
                |• "think and message bhaiya on <topic>"
                |• "summarise the latest message mamma sent" / "summarise the latest pdf rahul sent"
                |• "summarise what is bernoulli theorem" (stays in-app; web when online)
                |• Emoji typing: "message bhaiya good morning smiling emoji ❤️"
                |
                |[Accessibility Features] (Needs: Accessibility ON)
                |• WhatsApp: "message <name> <text>", "open wa and tap link he sent yesterday", "open latest pdf mamma sent"
                |• YouTube: "open yt and search ...", "open yt and doomscroll"
                |• Gestures: "zoom in/out", "scroll up/down", "go home in whatsapp"
                |
                |[AI & Web Features] (Needs: GGUF Model OR Cloud AI; Web ON for live facts)
                |• Document / PDF Q&A: "summarise this pdf", "people on duty" (auto-replies in Hinglish for Hindi docs)
                |• Live Web Facts: Toggle Web ON for real-time facts in any answer
                |
                |[Voice & Device Controls]
                |• Voice: Tap Mic or enable "Ultron" wake word (Mix / EN / HI / PA)
                |• Controls: "turn on flashlight", "set alarm for 7 am", "set timer for 5 min"
            """.trimMargin())
            return
        }
        Regex("""(?i)^(?:/remember|remember(?:\s+that)?|yaad\s+rakh(?:na|o)?(?:\s+ki)?|note(?:\s+this)?\s+down(?:\s+that)?|don'?t\s+forget(?:\s+that)?)\s+(.+)$""").find(trimmed)?.let { rm ->
            val fact = rm.groupValues[1].trim()
            if (fact.isNotBlank()) { saveFact(fact); appendMessage("You", trimmed); appendMessage("Assistant", "Got it, I'll remember: $fact"); return }
        }
        Regex("""(?i)^(?:turn\s+(?:on|off)|toggle|enable|disable)\s+(wi-?fi|bluetooth|hotspot|dnd|do not disturb|dark mode|location|airplane)\b""").find(trimmed)?.let { qm ->
            val rawName = qm.groupValues[1].lowercase()
            val target = when {
                rawName.contains("wi") -> "Wi-Fi"
                rawName.contains("blue") -> "Bluetooth"
                rawName.contains("hot") -> "Hotspot"
                rawName.contains("dnd") || rawName.contains("disturb") -> "Do Not Disturb"
                rawName.contains("dark") -> "Dark"
                rawName.contains("loc") -> "Location"
                else -> "Airplane"
            }
            appendMessage("You", trimmed)
            val svc = PocketAccessibilityService.instance
            if (svc == null) appendMessage("Tool", "Enable Accessibility Service first")
            else viewModelScope.launch(Dispatchers.IO) { appendMessage("Tool", svc.toggleQuickSetting(target)) }
            return
        }
        Regex("""(?i)^(?:/quiz\s+(.+)|.*\bquizz?e?s?\b(?:\s+(?:me|us))?(?:\s+(?:on|about|for))?\s*(.*))$""").find(trimmed)?.takeIf { !trimmed.contains("quiz history", true) && !trimmed.startsWith("what is ", true) }?.let { qm ->
            val topic = listOf(qm.groupValues[1], qm.groupValues[2], qm.groupValues.getOrNull(3).orEmpty()).firstOrNull { it.isNotBlank() }?.trim() ?: "General Knowledge"
            appendMessage("You", trimmed)
            val cfg = _cloudConfig.value
            val useCloud = cfg.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()
            val role = if (useCloud) "Cloud (${cfg.provider.label})" else "Assistant"
            _messages.value = _messages.value + ChatMessage(role, "[QUIZ_LOADING]")
            _isGenerating.value = true
            viewModelScope.launch(Dispatchers.IO) {
                val msgsSnap = _messages.value.dropLast(1)
                val asksImgOrDoc = Regex("""(?i)\b(?:this|above|image|photo|pic(?:ture)?|screenshot|doc(?:ument)?|pdf|file|notes?)\b""").containsMatchIn(trimmed)
                val recentImgIdx = msgsSnap.indexOfLast { it.role == "You" && it.text.startsWith("[Image]") }
                val imgCtx = if (recentImgIdx != -1 && (asksImgOrDoc || msgsSnap.lastIndex - recentImgIdx <= 3)) {
                    msgsSnap.drop(recentImgIdx + 1).firstOrNull { (it.role == "Assistant" || it.role.startsWith("Cloud")) && it.text.isNotBlank() && !it.text.startsWith("{") && !it.text.startsWith("[") }?.text?.take(if (useCloud) 2400 else 1000).orEmpty()
                } else ""
                val allChunks = runCatching { knowledgeDao.getAll() }.getOrDefault(emptyList())
                val docCtx = if (allChunks.isNotEmpty()) {
                    val words = topic.lowercase().split(Regex("\\W+")).filter { it.length > 2 && it !in setOf("this", "the", "from", "about", "document", "pdf", "file", "notes") }
                    val matched = if (words.isNotEmpty()) allChunks.filter { c -> words.any { c.content.contains(it, true) || c.docName.contains(it, true) } } else emptyList()
                    val chosen = if (matched.isNotEmpty()) matched else if (asksImgOrDoc) { val latestDoc = allChunks.maxByOrNull { it.timestamp }?.docName; allChunks.filter { it.docName == latestDoc } } else emptyList()
                    chosen.take(if (useCloud) 6 else 3).joinToString("\n") { "[${it.docName}] ${it.content}" }.take(if (useCloud) 2400 else 1000)
                } else ""
                val localSrcCtx = listOf(imgCtx, docCtx).filter { it.isNotBlank() }.joinToString("\n\n")
                val webCtx = if (localSrcCtx.isBlank() && _liveWeb.value && !_offlineOnly.value && isOnline()) CloudHelper.fetchWebText(topic).take(if (useCloud) 1400 else 650) else ""
                val webBlock = listOfNotNull(
                    localSrcCtx.takeIf { it.isNotBlank() }?.let { "Source material:\n$it\nBase the quiz strictly on this material.\n\n" },
                    webCtx.takeIf { it.isNotBlank() }?.let { "Verified facts:\n$it\nUse these facts accurately.\n\n" }
                ).joinToString("")
                val reqCount = Regex("""(?i)\b(\d{1,2})\s*(?:-\s*)?(?:questions?|mcqs?|qs?)\b""").find(trimmed)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 15)
                val qCount = reqCount ?: if (useCloud) 5 else 3
                val qPrompt = webBlock + if (useCloud) {
                    "Create EXACTLY $qCount questions (array length MUST be $qCount) for a multiple-choice quiz on '$topic'. Output ONLY a valid JSON array of $qCount objects with keys: q (string), opts (array of 4 short strings), ans (integer 0..3), hint (1 short formula or clue WITHOUT revealing the answer), exp (1 short final solution sentence, no self-corrections). Use plain Unicode math (no LaTeX). No markdown fences."
                } else {
                    "Output $qCount MCQs in this EXACT format (every question MUST have A:, B:, C:, D:, ANS:, EXP:):\nQ: Example question?\nA: Option one\nB: Option two\nC: Option three\nD: Option four\nANS: C\nEXP: Brief reason why C is right.\n\nWrite $qCount factual MCQs on '$topic':"
                }
                var raw = ""
                if (useCloud) {
                    raw = runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, qPrompt) }.getOrDefault("")
                } else if (isLoaded) {
                    suppressMainLlmCollector = true
                    runCatching { llamaHelper.stopPrediction(); delay(250L) }
                    val buf = StringBuilder(); val doneSig = kotlinx.coroutines.CompletableDeferred<Unit>()
                    val j = launch { _llmFlow.collect { ev -> when (ev) { is LlamaHelper.LLMEvent.Ongoing -> buf.append(ev.word); is LlamaHelper.LLMEvent.Done, is LlamaHelper.LLMEvent.Error -> doneSig.complete(Unit); else -> {} } } }
                    runCatching { runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict("<|im_start|>user\n$qPrompt<|im_end|>\n<|im_start|>assistant\nQ: "); kotlinx.coroutines.withTimeoutOrNull(45000L) { doneSig.await() } }
                    j.cancel(); suppressMainLlmCollector = false; raw = "Q: " + buf.toString()
                }
                var jsonMatch = Regex("\\[[\\s\\S]*\\]").find(raw)?.value.orEmpty()
                var valid = runCatching { org.json.JSONArray(jsonMatch).length() > 0 }.getOrDefault(false)
                if (!valid) {
                    val objs = Regex("\\{[^{}]*\"q\"\\s*:[^{}]*\\}").findAll(raw).map { it.value }.toList()
                    if (objs.isNotEmpty()) {
                        val cand = "[${objs.joinToString(",")}]"
                        if (runCatching { org.json.JSONArray(cand).length() > 0 }.getOrDefault(false)) { jsonMatch = cand; valid = true }
                    }
                }
                if (!valid && (raw.contains("Q:", true) || Regex("(?m)^\\s*1\\.").containsMatchIn(raw))) {
                    val arr = org.json.JSONArray()
                    for (blk in raw.split(Regex("(?im)^(?=(?:Q\\s*:|\\d+[.)]\\s+))"))) {
                        val q = Regex("(?im)^(?:Q\\s*:|\\d+[.)])\\s*(.+)$").find(blk)?.groupValues?.get(1)?.replace("**", "")?.trim() ?: continue
                        val a = Regex("(?im)^\\s*A[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim() ?: continue
                        val b = Regex("(?im)^\\s*B[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim() ?: continue
                        val c = Regex("(?im)^\\s*C[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim()
                        val d = Regex("(?im)^\\s*D[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim()
                        val optsList = listOfNotNull(a, b, c, d)
                        val exp = Regex("(?im)^\\s*(?:EXP|Explanation|Reason|Incorrect)\\s*[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim()
                            ?: Regex("(?im)Correct\\s*Answer\\s*[.):]?\\s*[A-D][.):]?\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim().orEmpty()
                        val ansL = Regex("(?im)^\\s*(?:ANS|Answer|Correct\\s*Answer)\\s*[.):]?\\s*([A-D])").find(blk)?.groupValues?.get(1)?.uppercase()?.firstOrNull()
                        val ansIdx = if (ansL != null) (ansL - 'A').coerceIn(0, optsList.lastIndex) else optsList.indexOfFirst { exp.contains(it, true) }.coerceAtLeast(0)
                        arr.put(org.json.JSONObject().put("q", q).put("opts", org.json.JSONArray(optsList)).put("ans", ansIdx).put("exp", exp))
                    }
                    if (arr.length() > 0) { jsonMatch = arr.toString(); valid = true }
                }
                val finalTxt = if (valid) "Here is a quiz on **$topic**:\n[QUIZ_DATA]$jsonMatch[/QUIZ_DATA]" else raw.ifBlank { "Load a model or add an API key to generate quizzes." }
                val list = _messages.value.toMutableList()
                val idx = list.indexOfLast { it.text == "[QUIZ_LOADING]" }
                if (idx >= 0) { list[idx] = ChatMessage(role, finalTxt); _messages.value = list; messageDao.insert(MessageEntity(role = role, text = finalTxt)) }
                else appendMessage(role, finalTxt)
                _isGenerating.value = false
            }
            return
        }
        Regex("""(?i)^(?:/quiz\s+(.+)|(?:generate|make|create)\s+(?:me\s+)?(?:a\s+)?quiz(?:\s+(?:on|about|for)\s+(.+))?)$""").find(trimmed)?.let { qm ->
            val topic = (qm.groupValues[1].ifBlank { qm.groupValues[2] }).ifBlank { "General Knowledge" }.trim()
            appendMessage("You", trimmed)
            val cfg = _cloudConfig.value
            val useCloud = cfg.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()
            val role = if (useCloud) "Cloud (${cfg.provider.label})" else "Assistant"
            _messages.value = _messages.value + ChatMessage(role, "[QUIZ_LOADING]")
            _isGenerating.value = true
            viewModelScope.launch(Dispatchers.IO) {
                val qPrompt = "Create a 5-question multiple-choice quiz on '$topic'. Output ONLY a valid JSON array of 5 objects with keys: q (string), opts (array of 4 short strings), ans (integer 0..3), exp (1 short sentence). No markdown fences."
                var raw = ""
                if (useCloud) {
                    raw = runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, qPrompt) }.getOrDefault("")
                } else if (isLoaded) {
                    suppressMainLlmCollector = true
                    runCatching { llamaHelper.stopPrediction(); delay(250L) }
                    val buf = StringBuilder(); val doneSig = kotlinx.coroutines.CompletableDeferred<Unit>()
                    val j = launch { _llmFlow.collect { ev -> when (ev) { is LlamaHelper.LLMEvent.Ongoing -> buf.append(ev.word); is LlamaHelper.LLMEvent.Done, is LlamaHelper.LLMEvent.Error -> doneSig.complete(Unit); else -> {} } } }
                    runCatching { runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict("<|im_start|>user\n$qPrompt<|im_end|>\n<|im_start|>assistant\nQ: "); kotlinx.coroutines.withTimeoutOrNull(45000L) { doneSig.await() } }
                    j.cancel(); suppressMainLlmCollector = false; raw = "Q: " + buf.toString()
                }
                var jsonMatch = Regex("\\[[\\s\\S]*\\]").find(raw)?.value.orEmpty()
                var valid = runCatching { org.json.JSONArray(jsonMatch).length() > 0 }.getOrDefault(false)
                if (!valid) {
                    val objs = Regex("\\{[^{}]*\"q\"\\s*:[^{}]*\\}").findAll(raw).map { it.value }.toList()
                    if (objs.isNotEmpty()) {
                        val cand = "[${objs.joinToString(",")}]"
                        if (runCatching { org.json.JSONArray(cand).length() > 0 }.getOrDefault(false)) { jsonMatch = cand; valid = true }
                    }
                }
                if (!valid && (raw.contains("Q:", true) || Regex("(?m)^\\s*1\\.").containsMatchIn(raw))) {
                    val arr = org.json.JSONArray()
                    for (blk in raw.split(Regex("(?im)^(?=(?:Q\\s*:|\\d+[.)]\\s+))"))) {
                        val q = Regex("(?im)^(?:Q\\s*:|\\d+[.)])\\s*(.+)$").find(blk)?.groupValues?.get(1)?.replace("**", "")?.trim() ?: continue
                        val a = Regex("(?im)^\\s*A[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim() ?: continue
                        val b = Regex("(?im)^\\s*B[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim() ?: continue
                        val c = Regex("(?im)^\\s*C[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim()
                        val d = Regex("(?im)^\\s*D[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim()
                        val optsList = listOfNotNull(a, b, c, d)
                        val exp = Regex("(?im)^\\s*(?:EXP|Explanation|Reason|Incorrect)\\s*[.):]\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim()
                            ?: Regex("(?im)Correct\\s*Answer\\s*[.):]?\\s*[A-D][.):]?\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim().orEmpty()
                        val ansL = Regex("(?im)^\\s*(?:ANS|Answer|Correct\\s*Answer)\\s*[.):]?\\s*([A-D])").find(blk)?.groupValues?.get(1)?.uppercase()?.firstOrNull()
                        val ansIdx = if (ansL != null) (ansL - 'A').coerceIn(0, optsList.lastIndex) else optsList.indexOfFirst { exp.contains(it, true) }.coerceAtLeast(0)
                        arr.put(org.json.JSONObject().put("q", q).put("opts", org.json.JSONArray(optsList)).put("ans", ansIdx).put("exp", exp))
                    }
                    if (arr.length() > 0) { jsonMatch = arr.toString(); valid = true }
                }
                val finalTxt = if (valid) "Here is a quiz on **$topic**:\n[QUIZ_DATA]$jsonMatch[/QUIZ_DATA]" else raw.ifBlank { "Load a model or add an API key to generate quizzes." }
                val list = _messages.value.toMutableList()
                val idx = list.indexOfLast { it.text == "[QUIZ_LOADING]" }
                if (idx >= 0) { list[idx] = ChatMessage(role, finalTxt); _messages.value = list; messageDao.insert(MessageEntity(role = role, text = finalTxt)) }
                else appendMessage(role, finalTxt)
                _isGenerating.value = false
            }
            return
        }
        Regex("""(?i)^(?:/cards\s+(.+)|.*\bflashcards?\b(?:\s+(?:on|about|for))?\s*(.*))$""").find(trimmed)?.let { cm ->
            val topic = cm.groupValues[1].ifBlank { cm.groupValues[2] }.trim().ifBlank { "General Knowledge" }
            appendMessage("You", trimmed)
            val cfg = _cloudConfig.value; val useCloud = cfg.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()
            val role = if (useCloud) "Cloud (${cfg.provider.label})" else "Assistant"
            _messages.value = _messages.value + ChatMessage(role, "[CARDS_LOADING]"); _isGenerating.value = true
            viewModelScope.launch(Dispatchers.IO) {
                val nCards = if (useCloud) 6 else 3
                val cPrompt = if (useCloud) "Create $nCards concise study flashcards on '$topic'. Output ONLY a JSON array of objects with keys f (front prompt) and b (short answer). Plain Unicode math, no markdown fences." else "Follow this format for $nCards flashcards on '$topic':\nFRONT: <question>\nBACK: <short answer>"
                var raw = ""
                if (useCloud) raw = runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, cPrompt) }.getOrDefault("")
                else if (isLoaded) {
                    suppressMainLlmCollector = true; runCatching { llamaHelper.stopPrediction(); delay(250L) }
                    val buf = StringBuilder(); val doneSig = kotlinx.coroutines.CompletableDeferred<Unit>()
                    val j = launch { _llmFlow.collect { ev -> when (ev) { is LlamaHelper.LLMEvent.Ongoing -> buf.append(ev.word); is LlamaHelper.LLMEvent.Done, is LlamaHelper.LLMEvent.Error -> doneSig.complete(Unit); else -> {} } } }
                    runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); llamaHelper.predict("<|im_start|>user\n$cPrompt<|im_end|>\n<|im_start|>assistant\nFRONT: "); kotlinx.coroutines.withTimeoutOrNull(45000L) { doneSig.await() } }
                    j.cancel(); suppressMainLlmCollector = false; raw = "FRONT: " + buf.toString()
                }
                var jm = Regex("\\[[\\s\\S]*\\]").find(raw)?.value.orEmpty()
                var ok = runCatching { org.json.JSONArray(jm).length() > 0 }.getOrDefault(false)
                if (!ok && raw.contains("FRONT:", true)) {
                    val arr = org.json.JSONArray()
                    for (blk in raw.split(Regex("(?im)^(?=FRONT\\s*:)"))) {
                        val f = Regex("(?im)^FRONT\\s*:\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim() ?: continue
                        val b = Regex("(?im)^BACK\\s*:\\s*(.+)$").find(blk)?.groupValues?.get(1)?.trim() ?: continue
                        arr.put(org.json.JSONObject().put("f", f).put("b", b))
                    }
                    if (arr.length() > 0) { jm = arr.toString(); ok = true }
                }
                val finalTxt = if (ok) "[CARDS_DATA]$jm[/CARDS_DATA]" else raw.ifBlank { "Load a model or add an API key first." }
                val list = _messages.value.toMutableList(); val i = list.indexOfLast { it.text == "[CARDS_LOADING]" }
                if (i >= 0) { list[i] = ChatMessage(role, finalTxt); _messages.value = list; messageDao.insert(MessageEntity(role = role, text = finalTxt)) }
                else appendMessage(role, finalTxt)
                _isGenerating.value = false
            }
            return
        }
        if (Regex("""(?i)^regenerate(?:\s+this)?\s+res?ponse$""").matches(trimmed)) {
            val prevQ = _messages.value.lastOrNull { it.role == "You" && !it.text.contains("regenerate", true) }?.text
            if (prevQ != null) { sendMessage(prevQ); return }
        }
        Regex("""(?i)^/export\s+(pdf|csv|md|txt)(?:\s+(.+))?$""").find(trimmed)?.let { em ->
            appendMessage("You", trimmed)
            val ext = em.groupValues[1].lowercase()
            val title = em.groupValues[2].trim().ifBlank { "dcyph3r_export_${System.currentTimeMillis() / 1000}" }
            val lastBody = _messages.value.lastOrNull { it.role != "You" && it.role != "Tool" && it.text.isNotBlank() }?.text.orEmpty()
            if (lastBody.isBlank()) { appendMessage("Tool", "Generate a response or table first, then run /export $ext <name>"); return }
            val ctx = getApplication<Application>()
            val msg = when (ext) {
                "pdf" -> DeviceFileHelper.savePdfToDownloads(ctx, title, title, lastBody)
                "csv" -> DeviceFileHelper.saveTextToDownloads(ctx, "$title.csv", DeviceFileHelper.markdownTableToCsv(lastBody), "text/csv")
                "md" -> DeviceFileHelper.saveTextToDownloads(ctx, "$title.md", lastBody, "text/markdown")
                else -> DeviceFileHelper.saveTextToDownloads(ctx, "$title.txt", lastBody, "text/plain")
            }
            appendMessage("Tool", msg); return
        }
        Regex("""(?i)^(?:(?:can you |please )?(?:access|show|open|browse|list)\s+(?:my\s+)?(?:local\s+)?(?:files|downloads)|find\s+file\s+(.+))\??$""").find(trimmed)?.let { fm ->
            appendMessage("You", trimmed)
            val q = fm.groupValues[1].trim()
            val hits = DeviceFileHelper.listDownloads(getApplication(), q)
            appendMessage("Assistant", if (hits.isEmpty()) "No D-Cyph3r files in Downloads/D-Cyph3r yet (Android Scoped Storage hides other apps' downloads — tap + to pick any file or use /export)." else "Downloads:\n" + hits.joinToString("\n") { "• $it" })
            return
        }
        Regex("""(?i)^read\s+file\s+(.+)$""").find(trimmed)?.let { rm ->
            appendMessage("You", trimmed)
            appendMessage("Assistant", DeviceFileHelper.readDownloadText(getApplication(), rm.groupValues[1].trim()))
            return
        }
        if (trimmed.equals("/vip", true) || trimmed.startsWith("/vip ", true)) {
            appendMessage("You", trimmed)
            val arg = trimmed.drop(4).trim()
            val sp = getApplication<Application>().getSharedPreferences("pocketai_rules", 0)
            val cur = (sp.getStringSet("vips", emptySet()) ?: emptySet()).toMutableSet()
            when {
                arg.isBlank() || arg.equals("list", true) -> appendMessage("Assistant", if (cur.isEmpty()) "No VIP alerts set. Use: /vip <name>" else "VIP Alerts: ${cur.joinToString(", ")}")
                arg.equals("clear", true) -> { sp.edit().remove("vips").apply(); appendMessage("Tool", "Cleared VIP alerts") }
                else -> { cur.add(arg); sp.edit().putStringSet("vips", cur).apply(); appendMessage("Tool", "Added VIP alert for '$arg'") }
            }
            return
        }
        if (trimmed.equals("/macro", true) || trimmed.startsWith("/macro ", true)) {
            appendMessage("You", trimmed)
            val arg = trimmed.drop(6).trim(); val map = loadMacros()
            when {
                arg.isBlank() || arg.equals("list", true) -> appendMessage("Assistant", if (map.isEmpty()) "No macros saved. Run any command, then type: /macro save <name>" else "Saved Macros:\n" + map.entries.joinToString("\n") { "• ${it.key} -> ${it.value}" })
                arg.startsWith("save ", true) -> {
                    val rest = arg.drop(5).trim()
                    val (nm, cmd) = if (rest.contains("=")) rest.substringBefore("=").trim().lowercase() to rest.substringAfter("=").trim() else rest.lowercase() to lastAutoCmd
                    if (nm.isBlank() || cmd.isBlank()) appendMessage("Tool", "Run a command first or use: /macro save <name> = <command>")
                    else { map[nm] = cmd; saveMacros(map); appendMessage("Tool", "Saved macro '$nm' -> $cmd") }
                }
                arg.startsWith("del ", true) -> {
                    val nm = arg.drop(4).trim().lowercase()
                    if (map.remove(nm) != null) { saveMacros(map); appendMessage("Tool", "Deleted macro '$nm'") } else appendMessage("Tool", "Macro '$nm' not found")
                }
                else -> {
                    val cmd = map[arg.lowercase()]
                    if (cmd != null) { appendMessage("Tool", "Replaying macro '$arg'"); sendMessage(cmd) } else appendMessage("Tool", "Macro '$arg' not found")
                }
            }
            return
        }
        loadMacros()[trimmed.lowercase()]?.let { cmd -> appendMessage("You", trimmed); appendMessage("Tool", "Macro: $cmd"); sendMessage(cmd); return }
        if (Regex("""(?i)^/re?a?search\s+""").containsMatchIn(trimmed)) { val rq = trimmed.replaceFirst(Regex("""(?i)^/re?a?search\s+"""), "").trim(); appendMessage("You", trimmed); runResearch(rq); return }
        val isSmpSlash = Regex("(?i)^/(?:debate|talk|collab|chess)(?:\\s+|$)").containsMatchIn(trimmed)
        val isSmpNatural = !trimmed.startsWith("what is ", true) && !trimmed.startsWith("how does ", true) && !trimmed.startsWith("explain ", true) &&
            Regex("""(?i)(?:\b(?:let|have|make|ask)\s+(?:the\s+|both\s+)?models?\s+(?:debate|talk|discuss|research|brainstorm|play)|\b(?:collective|collaborative|joint)\s+research\b|\bstart\s+(?:a\s+)?(?:debate|model\s+talk|chess\s+game)\b|\bplay\s+(?:turn[- ]?based\s+)?chess\b)""").containsMatchIn(trimmed)
        if (isSmpSlash || isSmpNatural) {
            val dq = trimmed.replaceFirst(Regex("(?i)^/(?:debate|talk|collab|chess)\\s*"), "").trim()
                .ifBlank { if (trimmed.contains("chess", true)) "play turn based chess" else trimmed }
            if (Regex("(?i)\b(?:research|investigate|collective|collaborative)\b").containsMatchIn(trimmed)) {
                _liveWeb.value = true
            }
            appendMessage("You", trimmed)
            startModelTalk(dq)
            return
        }
        Regex("""(?i)^(?:/(?:make|create|export)\s+(pdf|slides|ppt|pptx|csv|md|txt)\s+(.+)|(?:make|create|generate|export)\s+(?:a\s+|an\s+)?(pdf|presentation|ppt|pptx|slides|csv|document|doc|markdown|txt)\s+(?:on|about|for|of)\s+(.+))$""").find(trimmed)?.let { fm ->
            val rawKind = (fm.groupValues[1].ifBlank { fm.groupValues[3] }).lowercase()
            val topicF = fm.groupValues[2].ifBlank { fm.groupValues[4] }.trim()
            val kind = when (rawKind) {
                "ppt", "pptx", "slides", "presentation" -> "slides"
                "document", "doc", "pdf" -> "pdf"
                "csv" -> "csv"
                "markdown", "md" -> "md"
                else -> "txt"
            }
            appendMessage("You", trimmed)
            _isGenerating.value = true
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val cfgF = _cloudConfig.value
                    val useCloudF = cfgF.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()
                    val promptF = when (kind) {
                        "slides" -> "Create a clean 6-slide presentation on '$topicF'. Format each slide starting with 'Slide 1: Title' followed by 3-4 concise bullet lines."
                        "csv" -> "Output ONLY a clean CSV table with header row for '$topicF'. No markdown fences or commentary."
                        else -> "Write a well-structured, factual document on '$topicF' with clear headings and bullet points."
                    }
                    val body = if (useCloudF) CloudHelper.ask(cfgF.provider, cfgF.apiKey, cfgF.model, promptF) else askLocalSync(promptF)
                    if (body.isBlank() || body.startsWith("Cloud error")) {
                        appendMessage("Tool", "Could not generate file content: ${body.ifBlank { "load a local model or set Cloud API key" }}")
                        return@launch
                    }
                    val slug = topicF.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(20).ifBlank { "doc" }
                    val app = getApplication<Application>()
                    val res = when (kind) {
                        "pdf" -> DeviceFileHelper.savePdfToDownloads(app, "${slug}.pdf", topicF, body)
                        "slides" -> DeviceFileHelper.saveSlidesToDownloads(app, "${slug}_slides.html", topicF, body)
                        "csv" -> DeviceFileHelper.saveTextToDownloads(app, "${slug}.csv", body, "text/csv")
                        "md" -> DeviceFileHelper.saveTextToDownloads(app, "${slug}.md", body, "text/markdown")
                        else -> DeviceFileHelper.saveTextToDownloads(app, "${slug}.txt", body, "text/plain")
                    }
                    val ext = if (kind == "slides") "html" else kind
                    val mime = when (kind) {
                        "pdf" -> "application/pdf"
                        "slides" -> "text/html"
                        "csv" -> "text/csv"
                        "md" -> "text/markdown"
                        else -> "text/plain"
                    }
                    val fileName = if (kind == "slides") "${slug}_slides.html" else "${slug}.$ext"
                    val uriQuery = runCatching {
                        app.contentResolver.query(
                            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                            arrayOf(android.provider.MediaStore.MediaColumns._ID),
                            "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=?",
                            arrayOf(fileName),
                            "${android.provider.MediaStore.MediaColumns.DATE_ADDED} DESC"
                        )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)).toString() else "" }
                    }.getOrNull().orEmpty()
                    if (uriQuery.isNotBlank()) {
                        appendMessage(if (useCloudF) "Cloud (${cfgF.provider.label})" else "Assistant", "[FILE_CARD]$fileName|$mime|$uriQuery")
                    } else {
                        appendMessage("Tool", res)
                    }
                } finally {
                    _isGenerating.value = false
                }
            }
            return
        }
        if (trimmed.startsWith("/importchat", ignoreCase = true)) {
            val payload = trimmed.replaceFirst(Regex("(?i)^/importchat\\s*"), "").trim()
            val bundle = DChatFormat.parse(payload)
            if (bundle == null || bundle.messages.isEmpty()) {
                appendMessage("Tool", "Could not parse chat. Paste DChat JSON or lines starting with 'You:' and 'Gemini:'.")
            } else {
                appendMessage("Tool", "Imported ${bundle.messages.size} messages from \"${bundle.title}\" (${bundle.source}).")
                viewModelScope.launch(Dispatchers.IO) {
                    bundle.messages.forEach { m ->
                        _messages.value = _messages.value + ChatMessage(m.role, m.text)
                        runCatching { messageDao.insert(MessageEntity(role = m.role, text = m.text)) }
                    }
                }
            }
            return
        }
        val imgMatch = Regex("""(?i)^(?:/(?:img|image)\s+(.+)|(?:generate|create|make|draw)\s+(?:me\s+)?(?:an?\s+)?(?:image|picture|photo|illustration)\s+(?:of|showing)\s+(.+))$""").find(trimmed)
        if (imgMatch != null) {
            val imgPrompt = (imgMatch.groupValues[1].ifBlank { imgMatch.groupValues[2] }).trim()
            if (imgPrompt.isNotBlank()) {
                appendMessage("User", trimmed)
                appendMessage("System", "Generating free image (may take 5-20s)...")
                val app = getApplication<Application>()
                viewModelScope.launch(Dispatchers.IO) {
                    val res = FreeImageHelper.generateAndSave(app, imgPrompt)
                    if (res.ok) {
                        appendMessage("Cloud (Free Image)", "[IMG_CARD]${res.uri}")
                        appendMessage("System", "Saved to Downloads/${res.fileName}")
                    } else {
                        appendMessage("System", "Image generation failed: ${res.error}")
                    }
                }
                return
            }
        }
        if (trimmed.startsWith("/task", ignoreCase = true)) {
            val app = getApplication<Application>()
            val arg = trimmed.replaceFirst(Regex("(?i)^/task\\s*"), "").trim()
            val cmd = arg.substringBefore(" ").lowercase()
            val rest = arg.substringAfter(" ", "").trim()
            when (cmd) {
                "new" -> {
                    TaskGraph.save(app, TaskGraph.Board(goal = rest.ifBlank { "Untitled goal" }))
                    appendMessage("System", "Created TaskGraph: ${rest.ifBlank { "Untitled goal" }}")
                }
                "add" -> {
                    val parts = rest.split(Regex("\\s+"), limit = 2)
                    val id = parts.getOrNull(0).orEmpty().trim()
                    val tail = parts.getOrNull(1).orEmpty().trim()
                    if (id.isBlank() || tail.isBlank()) {
                        appendMessage("System", "Usage: /task add <id> <title> [dep:a,b] [owner:local|cloud] [val:non_empty|has_fact|json|file_exists]")
                    } else {
                        val depMatch = Regex("""\bdep:([a-zA-Z0-9_,.-]+)""").find(tail)
                        val ownerMatch = Regex("""\bowner:(local|cloud)""", RegexOption.IGNORE_CASE).find(tail)
                        val valMatch = Regex("""\bval:(non_empty|has_fact|json|file_exists)""", RegexOption.IGNORE_CASE).find(tail)
                        val deps = depMatch?.groupValues?.get(1)?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
                        val owner = ownerMatch?.groupValues?.get(1)?.lowercase() ?: "local"
                        val validator = valMatch?.groupValues?.get(1)?.lowercase() ?: "non_empty"
                        val cleanTitle = tail
                            .replace(Regex("""\bdep:[a-zA-Z0-9_,.-]+"""), "")
                            .replace(Regex("""\bowner:(?:local|cloud)""", RegexOption.IGNORE_CASE), "")
                            .replace(Regex("""\bval:(?:non_empty|has_fact|json|file_exists)""", RegexOption.IGNORE_CASE), "")
                            .replace(Regex("\\s+"), " ").trim()
                        val b = TaskGraph.load(app)
                        val step = TaskGraph.Step(id = id, title = cleanTitle, owner = owner, dependsOn = deps, validator = validator)
                        TaskGraph.save(app, b.copy(steps = b.steps.filterNot { it.id == id } + step))
                        appendMessage("System", "Added step '$id' ($owner, val:$validator${if (deps.isNotEmpty()) ", after:${deps.joinToString(",")}" else ""}): $cleanTitle")
                    }
                }
                "next" -> {
                    val nxt = TaskGraph.nextReadyStep(TaskGraph.load(app))
                    appendMessage("System", if (nxt == null) "No ready step (all verified or blocked)." else "Next ready: ${nxt.id} (${nxt.owner}) — ${nxt.title}")
                }
                "run" -> {
                    val b = TaskGraph.load(app)
                    val nxt = TaskGraph.nextReadyStep(b)
                    if (nxt == null) {
                        appendMessage("System", "No ready step to run. Use /task status to inspect.")
                    } else {
                        appendMessage("System", "Running step '${nxt.id}' on ${nxt.owner.uppercase()}...")
                        viewModelScope.launch(Dispatchers.IO) {
                            val depCtx = nxt.dependsOn.mapNotNull { did ->
                                b.steps.firstOrNull { it.id == did && it.status == TaskGraph.Status.VERIFIED }?.let { "[$did] ${it.output.take(400)}" }
                            }.joinToString("\n")
                            val wsCtx = SharedWorkspace.buildContext(app, compactLocal = (nxt.owner == "local"))
                            val errHint = if (nxt.lastError.isNotBlank()) "\nPrevious attempt failed: ${nxt.lastError}. Fix that." else ""
                            val stepPrompt = buildString {
                                appendLine("TASK GOAL: ${b.goal}")
                                appendLine("STEP (${nxt.id}): ${nxt.title}")
                                if (depCtx.isNotBlank()) appendLine("UPSTREAM VERIFIED OUTPUT:\n$depCtx")
                                if (wsCtx.isNotBlank()) appendLine(wsCtx)
                                if (nxt.validator == "has_fact") appendLine("Include FACT: <source tag [WEB]/[DOC:name]/[USER]> or UNKNOWN.")
                                if (nxt.validator == "json") appendLine("Return ONLY valid JSON.")
                                if (errHint.isNotBlank()) appendLine(errHint)
                            }
                            val out = if (nxt.owner == "cloud") {
                                val cfg = _cloudConfig.value
                                runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, stepPrompt) }.getOrElse { "" }
                            } else {
                                runCatching { askLocalSync(stepPrompt) }.getOrElse { "" }
                            }
                            val (_, statusMsg) = TaskGraph.recordAttempt(app, nxt.id, out)
                            appendMessage(if (nxt.owner == "cloud") "Cloud" else "Local", out.ifBlank { "(empty output)" })
                            appendMessage("System", statusMsg)
                        }
                    }
                }
                "conflict" -> {
                    if (rest.isBlank()) appendMessage("System", "Usage: /task conflict <description>")
                    else {
                        TaskGraph.addConflict(app, rest)
                        appendMessage("System", "Logged Blackboard conflict: $rest")
                    }
                }
                "clear" -> {
                    TaskGraph.save(app, TaskGraph.Board())
                    appendMessage("System", "Cleared TaskGraph for active workspace.")
                }
                else -> appendMessage("System", TaskGraph.summary(app))
            }
            return
        }
        if (trimmed.startsWith("/ws", ignoreCase = true) || trimmed.startsWith("/workspace", ignoreCase = true)) {
            val app = getApplication<Application>()
            val arg = trimmed.replaceFirst(Regex("(?i)^/(?:ws|workspace)\\s*"), "").trim()
            val cmd = arg.substringBefore(" ").lowercase()
            val rest = arg.substringAfter(" ", "").trim()
            when (cmd) {
                "new", "use", "switch" -> {
                    if (rest.isBlank()) appendMessage("System", "Usage: /ws use <name>")
                    else {
                        val slug = SharedWorkspace.setActive(app, rest)
                        appendMessage("System", "Active workspace: $slug\n${SharedWorkspace.summary(app)}")
                    }
                }
                "list" -> {
                    val all = SharedWorkspace.listWorkspaces(app).ifEmpty { listOf(SharedWorkspace.activeName(app)) }
                    appendMessage("System", "Workspaces: ${all.joinToString(", ")} (active: ${SharedWorkspace.activeName(app)})")
                }
                "plan" -> {
                    if (rest.isBlank()) appendMessage("System", SharedWorkspace.readPlan(app).ifBlank { "(Plan is empty. Use /ws plan <task> to add an item.)" })
                    else {
                        SharedWorkspace.appendPlanItem(app, rest)
                        appendMessage("System", "Added to ${SharedWorkspace.activeName(app)}/plan.md:\n- [ ] $rest")
                    }
                }
                "setplan" -> {
                    SharedWorkspace.setPlan(app, rest)
                    appendMessage("System", "Updated ${SharedWorkspace.activeName(app)}/plan.md.")
                }
                "doc" -> {
                    if (!rest.contains("|")) {
                        val docs = SharedWorkspace.listDocs(app)
                        appendMessage("System", if (docs.isEmpty()) "No docs yet. Use /ws doc <title> | <content>" else "Docs: ${docs.joinToString(", ")}")
                    } else {
                        val title = rest.substringBefore("|").trim()
                        val body = rest.substringAfter("|").trim()
                        val saved = SharedWorkspace.saveDoc(app, title, body)
                        appendMessage("System", "Saved doc: ${SharedWorkspace.activeName(app)}/docs/$saved")
                    }
                }
                "note", "misc" -> {
                    if (rest.isBlank()) appendMessage("System", SharedWorkspace.readMisc(app).ifBlank { "(Misc/notes empty. Use /ws note <text>)" })
                    else {
                        SharedWorkspace.appendMisc(app, rest)
                        appendMessage("System", "Added note to ${SharedWorkspace.activeName(app)}/misc.md")
                    }
                }
                "context", "ctx" -> {
                    val c = SharedWorkspace.buildContext(app, compactLocal = false).ifBlank { "(Workspace is empty)" }
                    appendMessage("System", "Shared Workspace Context:\n$c")
                }
                "export" -> {
                    val res = SharedWorkspace.exportBundleToDownloads(app)
                    appendMessage("System", "Exported workspace bundle: $res")
                }
                else -> {
                    appendMessage("System", "${SharedWorkspace.summary(app)}\n\nCommands: /ws use <name> | /ws list | /ws plan <item> | /ws doc <title> | <text> | /ws note <text> | /ws context | /ws export")
                }
            }
            return
        }
        if (trimmed.startsWith("/record", ignoreCase = true) || trimmed.startsWith("/monitor", ignoreCase = true)) {
            val app = getApplication<Application>()
            val arg = trimmed.replaceFirst(Regex("(?i)^/(?:record|monitor)\\s*"), "").trim()
            val lower = arg.lowercase()
            when {
                lower == "on" || lower == "start" -> {
                    ConvoRecorder.setRecording(app, true)
                    appendMessage("System", "Convo Monitor ON (${ConvoRecorder.entryCount(app)} entries saved). Use /record export [title] to save .txt to Downloads.")
                }
                lower == "off" || lower == "stop" -> {
                    ConvoRecorder.setRecording(app, false)
                    appendMessage("System", "Convo Monitor OFF (${ConvoRecorder.entryCount(app)} entries in buffer). Use /record export [title] to save .txt.")
                }
                lower == "clear" -> {
                    ConvoRecorder.clear(app)
                    appendMessage("System", "Convo Monitor buffer cleared.")
                }
                lower.startsWith("export") -> {
                    val title = arg.replaceFirst(Regex("(?i)^export\\s*"), "").trim().ifBlank { "D-Cyph3r Monitor" }
                    val res = ConvoRecorder.exportToDownloads(app, title)
                    appendMessage("System", "Exported dialogue monitor (${ConvoRecorder.entryCount(app)} entries): $res")
                }
                else -> {
                    val state = if (ConvoRecorder.isRecording(app)) "ON" else "OFF"
                    appendMessage("System", "Convo Monitor is $state (${ConvoRecorder.entryCount(app)} entries).\nUsage: /record on | /record off | /record export [title] | /record clear")
                }
            }
            return
        }
        if (trimmed.startsWith("/exportchat", ignoreCase = true)) {
            val title = trimmed.replaceFirst(Regex("(?i)^/exportchat\\s*"), "").trim().ifBlank { "D-Cyph3r Chat" }
            val slug = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(20).ifBlank { "chat" }
            val fileName = "dchat_${slug}_${System.currentTimeMillis() / 1000}.txt"
            val json = DChatFormat.toJson(title, _messages.value)
            val app = getApplication<Application>()
            val res = DeviceFileHelper.saveTextToDownloads(app, fileName, json, "text/plain")
            val uriQ = runCatching {
                app.contentResolver.query(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(android.provider.MediaStore.MediaColumns._ID),
                    "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME}=?",
                    arrayOf(fileName),
                    "${android.provider.MediaStore.MediaColumns.DATE_ADDED} DESC"
                )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)).toString() else "" }
            }.getOrNull().orEmpty()
            if (uriQ.isNotBlank()) appendMessage("Assistant", "[FILE_CARD]$fileName|text/plain|$uriQ")
            else appendMessage("Tool", res)
            return
        }
        if (trimmed.startsWith("/council ", ignoreCase = true)) { val cq = trimmed.removePrefix("/council ").trim(); appendMessage("You", trimmed); runCouncil(cq); return }
        if (trimmed.startsWith("/cloud ", ignoreCase = true) || trimmed.startsWith("ask online ", ignoreCase = true)) {
            val q = trimmed.replaceFirst(Regex("""(?i)^(?:/cloud|ask online)\s+"""), "").trim()
            appendMessage("You", trimmed); askCloudForHelp(q); return
        }
        if (trimmed.isBlank() || _isGenerating.value) return
        val curChoices = _choicePrompt.value
        if (curChoices.isNotEmpty()) {
            val lowC = trimmed.lowercase()
            if (Regex("""(?i)\b(cancel|stop|dismiss|close|nahi|mat)\b""").containsMatchIn(lowC)) { dismissChoices(); return }
            val ordIdx = when {
                Regex("""(?i)\b(1|one|first|1st|pehla|pehle)\b""").containsMatchIn(lowC) -> 0
                Regex("""(?i)\b(2|two|second|2nd|doosra|dusra)\b""").containsMatchIn(lowC) -> 1
                Regex("""(?i)\b(3|three|third|3rd|teesra)\b""").containsMatchIn(lowC) -> 2
                Regex("""(?i)\b(4|four|fourth|4th|chautha)\b""").containsMatchIn(lowC) -> 3
                else -> null
            }
            val picked = ordIdx?.let { curChoices.getOrNull(it) } ?: curChoices.firstOrNull { it.displayLabel.contains(trimmed, true) || lowC.contains(it.displayLabel.lowercase().take(12)) }
            if (picked != null) { appendMessage("You", trimmed); selectChoice(picked); return }
        }
        activeGoal = trimmed; stepCount = 0; lastToolTag = ""; consecutiveFailures = 0; lastSearchQuery = ""
        appendMessage("You", trimmed)

        val matchedPlugin = _plugins.value.firstOrNull { it.enabled && it.trigger.isNotBlank() && trimmed.lowercase().startsWith(it.trigger) }
        if (matchedPlugin != null) {
            when (matchedPlugin.actionType) {
                "OPEN_URL" -> {
                    val q = trimmed.substring(matchedPlugin.trigger.length).trim()
                    val u = matchedPlugin.payload.replace("{QUERY}", Uri.encode(q))
                    getApplication<Application>().startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                    appendMessage("Tool", "Plugin '${matchedPlugin.name}' opened URL"); logUsage("Plugin", trimmed); return
                }
                "PROMPT" -> {
                    val q = trimmed.substring(matchedPlugin.trigger.length).trim()
                    val combined = matchedPlugin.payload.replace("{QUERY}", q)
                    if (isLoaded) { _isNavigating.value = true; activeGoal = combined; runNextStep(extraNote = combined); return }
                }
            }
        }
        if (Regex("""(?i)^(?:full\s+summary|document\s+analytics|summari[sz]e\s+(?:this\s+|the\s+)?(?:attached\s+)?(?:doc|document|pdf|file)|analy[sz]e\s+(?:this\s+|the\s+)?(?:doc|document|pdf))$""").matches(trimmed)) {
            summarizeFullDocument(); return
        }
        if (Regex("""(?i)\b(?:summari[sz]e|read|check)\b.*\bnotifications?\b""").containsMatchIn(trimmed)) {
            summarizeNotifications(); return
        }
        if (_fastAuto.value) {
            val rawPlan = buildPlan(trimmed)
            if (rawPlan.isNotEmpty()) {
                val validation = PlanValidator.validate(rawPlan)
                if (!validation.isValid) { appendMessage("Tool", "Plan rejected: ${validation.error}"); return }
                val dis = validation.validatedPlan.firstNotNullOfOrNull { st ->
                    val k = when (st.action) {
                        TaskAction.MESSAGE_CONTACT, TaskAction.THINK_AND_MESSAGE, TaskAction.FIND_OPEN_PDF, TaskAction.FIND_OPEN_LINK, TaskAction.SUMMARIZE_MESSAGES -> "WhatsApp"
                        TaskAction.DOOMSCROLL -> "YouTube"; TaskAction.CALL_CONTACT -> "Calls"
                        TaskAction.ANALYZE_SCREEN, TaskAction.SUMMARIZE_PDF -> "PDF/OCR"
                        TaskAction.WEB_SEARCH_NARRATE -> "Live Web"
                        TaskAction.FLASHLIGHT, TaskAction.SET_ALARM, TaskAction.SET_TIMER -> "Device Controls"
                        TaskAction.COMPOSE_EMAIL, TaskAction.SUMMARIZE_EMAIL -> "Email"; else -> null
                    }
                    if (k != null && _toolToggles.value[k] == false) k else null
                }
                if (dis != null) { appendMessage("Tool", "$dis is disabled in Tools."); return }
                _activeTask.value = AgentTask(originalInstruction = trimmed, objective = "Execute ${validation.validatedPlan.size}-step workflow", plan = validation.validatedPlan, status = TaskStatus.RUNNING)
                _isNavigating.value = true
                viewModelScope.launch(Dispatchers.IO) { executeCurrentTask() }
                return
            }
        }
        val looksLikeAction = Regex("""(?i)\b(?:open|launch|start|msg|message|send|call|ring|dial|youtube|whatsapp|insta|instagram|spotify|chrome|brave|alarm|timer|pdf|link|drop|sent|forwarded|flashlight|torch|email|mail|ping|text|watch|play)\b""").containsMatchIn(trimmed)
        if (_fastAuto.value && looksLikeAction && (_cloudConfig.value.apiKey.isNotBlank() || isLoaded)) {
            _isNavigating.value = true
            viewModelScope.launch(Dispatchers.IO) {
                val rewritten = rewriteIntentWithModel(trimmed)
                if (rewritten.isNotEmpty()) {
                    val v = PlanValidator.validate(rewritten)
                    if (v.isValid) {
                        _activeTask.value = AgentTask(originalInstruction = trimmed, objective = "Execute ${v.validatedPlan.size}-step workflow", plan = v.validatedPlan, status = TaskStatus.RUNNING)
                        executeCurrentTask(); return@launch
                    }
                }
                _isNavigating.value = false
                if (!isLoaded) askCloudForHelp(trimmed)
                else {
                    _isNavigating.value = true
                    val webCtx = if (_liveWeb.value && isOnline()) CloudHelper.fetchWebText(trimmed) else ""
                    runNextStep(extraNote = if (webCtx.isNotBlank()) "Live web context:\n$webCtx\n\nAnswer in full detail in English." else null)
                }
            }
            return
        }
        if (!isLoaded) {
            if (_cloudConfig.value.apiKey.isNotBlank()) askCloudForHelp(trimmed)
            else appendMessage("Tool", "Load a .gguf model or set a Cloud API key first.")
            return
        }
        val isComplex = Regex("""(?i)\b(?:integral|derivative|differentiate|matrix|eigen|theorem|proof|organic|mechanism|redox|quantum|thermodynamics|debug|refactor|kotlin|python|java|sql|algorithm|regex|script|stacktrace|compare|pros\s+and\s+cons|essay|detailed\s+analysis)\b""").containsMatchIn(trimmed) || trimmed.length > 180
        if (isComplex && _cloudConfig.value.autoHelp && _cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()) {
            askCloudForHelp(trimmed); return
        }
        _isNavigating.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val isSummTopic = Regex("""(?i)^summari[sz]e\s+""").containsMatchIn(trimmed)
            val topicQ = trimmed.replaceFirst(Regex("""(?i)^summari[sz]e\s+"""), "").trim()
            val useWeb = (_liveWeb.value || isSummTopic) && isOnline()
            val webCtx = if (useWeb) CloudHelper.fetchWebText(if (isSummTopic) topicQ else trimmed).take(550) else ""
            runNextStep(extraNote = if (webCtx.isNotBlank()) "Live web context:\n$webCtx\n\nAnswer the user's request in full detail in English." else null)
        }
    }

    fun selectChoice(element: UiElement) {
        _choicePrompt.value = emptyList()
        val cont = pendingChoiceContinuation; pendingChoiceContinuation = null
        viewModelScope.launch(Dispatchers.IO) {
            val svc = PocketAccessibilityService.instance; val res = svc?.let { it.findAndTapByText(element.displayLabel, skipEditable = true) ?: it.tap(element.id) } ?: "Accessibility off"
            appendMessage("Tool", res)
            updateTask { it.copy(status = TaskStatus.RUNNING, observations = it.observations + res) }
            delay(900L); cont?.invoke()
        }
    }

    fun confirmCallMethod(useWhatsApp: Boolean) {
        val person = _pendingCallContact.value ?: return
        _pendingCallContact.value = null
        val mode = if (useWhatsApp) "whatsapp" else "phone"
        _activeTask.value = AgentTask(
            originalInstruction = "Call $person ($mode)",
            objective = "Call $person via $mode",
            plan = listOf(PlannedStep(TaskAction.CALL_CONTACT, target = person, extra = mode)),
            status = TaskStatus.RUNNING
        )
        _isNavigating.value = true
        viewModelScope.launch(Dispatchers.IO) { executeCurrentTask() }
    }

    fun dismissCallPrompt() { _pendingCallContact.value = null }

    private fun placePhoneCall(contactName: String): String {
        val app = getApplication<Application>()
        var number: String? = null
        runCatching {
            val cur = app.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$contactName%"), null
            )
            cur?.use { if (it.moveToFirst()) number = it.getString(1) }
        }
        if (number.isNullOrBlank()) {
            val dial = Intent(Intent.ACTION_DIAL).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            app.startActivity(dial)
            return "Opened Dialer (grant Contacts permission or dial $contactName)"
        }
        val uri = Uri.parse("tel:" + Uri.encode(number))
        return runCatching {
            app.startActivity(Intent(Intent.ACTION_CALL, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            "Calling $contactName ($number)"
        }.getOrElse {
            app.startActivity(Intent(Intent.ACTION_DIAL, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            "Opened Dialer for $contactName ($number)"
        }
    }

    fun analyzeImageUri(uri: Uri, userPrompt: String = "Describe and extract all important text/details from this image.") {
        val vc = _visionConfig.value
        appendMessage("You", "[Image] $userPrompt")
        viewModelScope.launch(Dispatchers.IO) {
            if (vc.modelUri.isNotBlank() && vc.mmprojUri.isNotBlank()) {
                val imgFile = OcrHelper.downscaleImageToTempFile(getApplication(), uri, vc.maxImageSize)
                if (imgFile != null) {
                    if (vc.autoSwapRam && isLoaded) unloadModel()
                    appendMessage("Tool", "Loading Vision model (${vc.modelName.ifBlank { "VLM" }})...")
                    var ran = false
                    runCatching {
                        llamaHelper.load(path = vc.modelUri, contextLength = vc.contextLength, mmprojPath = vc.mmprojUri) {
                            if (!ran) {
                                ran = true; isLoaded = true; _isGenerating.value = true
                                appendMessage("Assistant", "") { id -> currentAssistantMsgId = id }
                                runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict(prompt = userPrompt, imagePath = Uri.fromFile(imgFile).toString())
                            }
                        }
                    }.onFailure { appendMessage("Tool", "Vision error: ${it.message}") }
                    return@launch
                }
            }
            val cfgI = _cloudConfig.value
            if (cfgI.provider == CloudProvider.GEMINI && cfgI.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()) {
                val imgF = OcrHelper.downscaleImageToTempFile(getApplication(), uri, 1280)
                if (imgF != null) { val b64 = android.util.Base64.encodeToString(imgF.readBytes(), android.util.Base64.NO_WRAP); val ans = CloudHelper.askGeminiMedia(cfgI.apiKey, cfgI.model, userPrompt, "image/jpeg", b64); _messages.value = _messages.value + ChatMessage("Cloud (Gemini)", ans); messageDao.insert(MessageEntity(role = "Cloud (Gemini)", text = ans)); return@launch }
            }
            val ocrText = OcrHelper.extractTextFromUri(getApplication(), uri)
            if (ocrText.isBlank()) { appendMessage("Assistant", "No readable text found in image (load a Vision GGUF + mmproj for visual understanding)."); return@launch }
            appendMessage("Tool", "OCR extracted ${ocrText.length} chars")
            val prompt = "$userPrompt\n\nExtracted image text below (answer in plain sentences, do NOT write Python or OCR code):\n${ocrText.take(1400)}"
            if (isLoaded) { _isNavigating.value = true; activeGoal = userPrompt; runNextStep(extraNote = prompt) }
            else if (_cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) askCloudForHelp(prompt)
            else appendMessage("Assistant", ocrText)
        }
    }

    fun analyzeImagesUris(uris: List<Uri>, userPrompt: String = "Describe and extract all important text/details from these images.") {
        if (uris.isEmpty()) return
        if (uris.size == 1) { analyzeImageUri(uris.first(), userPrompt); return }
        val tag = "[${uris.size} Images]"
        appendMessage("You", "$tag $userPrompt")
        _isGenerating.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val cfgI = _cloudConfig.value
                if (cfgI.provider == CloudProvider.GEMINI && cfgI.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()) {
                    val media = uris.mapNotNull { u ->
                        OcrHelper.downscaleImageToTempFile(getApplication(), u, 1280)?.let { f ->
                            "image/jpeg" to android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
                        }
                    }
                    if (media.isNotEmpty()) {
                        val ans = CloudHelper.askGeminiMultiMedia(cfgI.apiKey, cfgI.model, userPrompt, media)
                        _messages.value = _messages.value + ChatMessage("Cloud (Gemini)", ans)
                        messageDao.insert(MessageEntity(role = "Cloud (Gemini)", text = ans))
                        return@launch
                    }
                }
                val ocrParts = uris.mapIndexedNotNull { idx, u ->
                    val t = OcrHelper.extractTextFromUri(getApplication(), u).trim()
                    if (t.isNotBlank()) "[Image ${idx + 1}]\n${t.take(900)}" else null
                }
                if (ocrParts.isEmpty()) {
                    appendMessage("Assistant", "No readable text found in the attached images (enable Gemini Cloud for visual understanding).")
                    return@launch
                }
                val combined = ocrParts.joinToString("\n\n")
                appendMessage("Tool", "OCR extracted ${combined.length} chars across ${ocrParts.size} images")
                val prompt = "$userPrompt\n\nExtracted text from attached images (answer in plain sentences, no Python/OCR code):\n$combined"
                if (isLoaded) { _isNavigating.value = true; activeGoal = userPrompt; runNextStep(extraNote = prompt) }
                else if (cfgI.apiKey.isNotBlank() && !_offlineOnly.value) askCloudForHelp(prompt)
                else appendMessage("Assistant", combined)
            } finally {
                if (!_isNavigating.value) _isGenerating.value = false
            }
        }
    }

    fun summarizeNotifications() {
        val list = SmartNotificationService.snapshot()
        if (list.isEmpty()) {
            appendMessage("Assistant", "No notifications captured yet. Enable D-Cyph3r under Settings -> Notification Access.")
            return
        }
        val grouped = list.groupBy { it.category }.entries.joinToString("\n") { (cat, items) ->
            "[$cat]\n" + items.take(5).joinToString("\n") { "- ${it.app} | ${it.title}: ${it.text}" }
        }
        val prompt = "Summarize and prioritize these notifications concisely in English:\n$grouped"
        if (isLoaded) { _isNavigating.value = true; activeGoal = "Summarize notifications"; runNextStep(extraNote = prompt) }
        else if (_cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) askCloudForHelp(prompt)
        else appendMessage("Assistant", grouped)
    }

    fun runBenchmark() {
        if (!isLoaded) { appendMessage("Tool", "Load a GGUF model first to benchmark."); return }
        viewModelScope.launch(Dispatchers.IO) {
            suppressMainLlmCollector = true
            try {
            val t0 = System.currentTimeMillis()
            var toks = 0
            val job = launch { _llmFlow.collect { if (it is LlamaHelper.LLMEvent.Ongoing) toks++ } }
            _isGenerating.value = true
            appendMessage("Assistant", "") { id -> currentAssistantMsgId = id }
            runCatching { runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict("<|im_start|>user\nList 5 uses of AI in 2 sentences.<|im_end|>\n<|im_start|>assistant\n") }
            while (_isGenerating.value) delay(100L)
            job.cancel()
            val dt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            val tps = toks / (dt / 1000f)
            refreshRamTemp()
            _benchmarkResult.value = BenchmarkResult(lastModelName.ifBlank { "Loaded GGUF" }, tps, dt, _ramTemp.value)
            } finally { suppressMainLlmCollector = false }
        }
    }

    fun dismissChoices() {
        _choicePrompt.value = emptyList(); pendingChoiceContinuation = null; _isNavigating.value = false
        updateTask { it.copy(status = TaskStatus.CANCELLED) }
        appendMessage("Tool", "Selection cancelled by user")
    }

    fun pauseTask() { updateTask { it.copy(status = TaskStatus.PAUSED, history = it.history + "Paused by user") }; _isNavigating.value = false }
    fun resumeTask() {
        val task = _activeTask.value ?: return; if (task.status != TaskStatus.PAUSED) return
        updateTask { it.copy(status = TaskStatus.RUNNING, history = it.history + "Resumed") }; _isNavigating.value = true
        viewModelScope.launch(Dispatchers.IO) { executeCurrentTask() }
    }
    fun confirmPendingAction(allow: Boolean) {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        if (!allow) {
            _isNavigating.value = false; updateTask { it.copy(status = TaskStatus.CANCELLED, history = it.history + "Denied") }
            appendMessage("Tool", "Cancelled by user"); return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val result = ToolRegistry.executeIfPresent(getApplication(), pending.toolTag) { saveFact(it) } ?: "Action skipped"
            appendMessage("Tool", result)
            val task = _activeTask.value
            if (task != null && task.status == TaskStatus.WAITING_CONFIRMATION) {
                if (result.startsWith("App not found") || result.startsWith("Cannot launch")) {
                    updateTask { it.copy(status = TaskStatus.FAILED, observations = it.observations + result) }
                    _isNavigating.value = false; return@launch
                }
                updateTask { it.copy(currentStepIndex = it.currentStepIndex + 1, status = TaskStatus.RUNNING, observations = it.observations + result) }
                delay(1200L); executeCurrentTask()
            } else if (_fastAuto.value) {
                _isNavigating.value = false; appendMessage("Assistant", "Executed. Try not to bore me with trivialities.")
            } else continueLoopAfterTool(result, waitMs = 1100L)
        }
    }

    private suspend fun executeCurrentTask() {
        val svc = PocketAccessibilityService.instance
        while (_isNavigating.value) {
            val task = _activeTask.value ?: break
            if (task.status == TaskStatus.PAUSED || task.status == TaskStatus.CANCELLED) break
            if (task.currentStepIndex >= task.plan.size) { updateTask { it.copy(status = TaskStatus.COMPLETED) }; _isNavigating.value = false; break }
            val step = task.plan[task.currentStepIndex]
            if (_confirmEveryTask.value && step.requiresConfirmation && step.action == TaskAction.OPEN_APP) {
                val resolved = ToolRegistry.resolveFallbackApp(getApplication(), "open ${step.target}")
                if (resolved == null) {
                    val msg = "App not found: ${step.target}"
                    appendMessage("Tool", msg); updateTask { it.copy(status = TaskStatus.FAILED, observations = it.observations + msg) }
                    _isNavigating.value = false; break
                }
                val (label, pkg) = resolved
                updateTask { it.copy(status = TaskStatus.WAITING_CONFIRMATION) }
                _pendingConfirmation.value = PendingAction("Allow Ultron to open $label ($pkg)?", "[TOOL: open_app|package=$pkg]")
                return
            }
            val noSvcActions = setOf(TaskAction.WEB_SEARCH_NARRATE, TaskAction.ANALYZE_SCREEN, TaskAction.COMPOSE_EMAIL, TaskAction.THINK_AND_MESSAGE, TaskAction.FLASHLIGHT, TaskAction.SET_ALARM, TaskAction.SET_TIMER)
            if (step.action !in noSvcActions && svc == null) {
                appendMessage("Tool", "Accessibility service not enabled"); updateTask { it.copy(status = TaskStatus.FAILED) }; _isNavigating.value = false; break
            }
            if (_stepDebugger.value) {
                debugGate = kotlinx.coroutines.CompletableDeferred()
                _debugWaiting.value = true
                appendMessage("Tool", "Debugger paused before: ${step.action} (${step.target})")
                val proceed = debugGate.await()
                if (!proceed) { updateTask { it.copy(currentStepIndex = it.currentStepIndex + 1) }; continue }
            }
            val (ok, obs) = runCatching { runSingleStep(svc, step) }.getOrElse { false to "Step error: ${it.message}" }
            if (ok && task.currentStepIndex + 1 >= task.plan.size) logUsage("Fast", task.originalInstruction, 0L, true)
            if (ok) {
                updateTask { it.copy(currentStepIndex = it.currentStepIndex + 1, observations = it.observations + obs) }
                delay(700L)
            } else {
                if (_choicePrompt.value.isNotEmpty() || _pendingCallContact.value != null) return
                if (obs.contains("Cancelled", true)) { _isNavigating.value = false; break }
                if (step.action == TaskAction.TAP_TARGET && task.retryCount < task.maxRetries && svc != null) {
                    appendMessage("Tool", "Replanning: searching for '${step.target}'...")
                    if (searchAndTapFallback(svc, step.target)) {
                        updateTask { it.copy(currentStepIndex = it.currentStepIndex + 1, retryCount = it.retryCount + 1) }
                        delay(800L); continue
                    }
                }
                if (task.retryCount < 1) {
                    appendMessage("Tool", "Retrying step (${step.action.name})...")
                    updateTask { it.copy(retryCount = it.retryCount + 1) }
                    delay(850L); continue
                }
                if (_choicePrompt.value.isNotEmpty()) return
                updateTask { it.copy(status = TaskStatus.FAILED, observations = it.observations + obs) }
                logUsage("Fast", task.originalInstruction, 0L, false)
                handleAutomationStruggle(obs, svc?.getCompressedScreen() ?: ""); _isNavigating.value = false; break
            }
        }
    }
    private suspend fun runSingleStep(svc: PocketAccessibilityService?, step: PlannedStep): Pair<Boolean, String> {
        return when (step.action) {
            TaskAction.OPEN_APP -> {
                val res = ToolRegistry.executeIfPresent(getApplication(), "[TOOL: open_app|package=${step.target}]") ?: "App not found: ${step.target}"
                appendMessage("Tool", res)
                if (res.startsWith("App not found") || res.startsWith("Cannot launch")) false to res
                else { delay(1100L); true to res }
            }
            TaskAction.FLASHLIGHT -> {
                val cm = getApplication<Application>().getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = cm.cameraIdList.firstOrNull() ?: return false to "No camera flash"
                val on = step.target == "on"
                cm.setTorchMode(id, on)
                val msg = "Flashlight turned ${if (on) "ON" else "OFF"}"
                appendMessage("Tool", msg); true to msg
            }
            TaskAction.SET_ALARM -> {
                val m = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE).find(step.target)
                var hr = m?.groupValues?.get(1)?.toIntOrNull() ?: 7
                val min = m?.groupValues?.get(2)?.toIntOrNull() ?: 0
                val ap = m?.groupValues?.get(3)?.lowercase() ?: ""
                if (ap == "pm" && hr < 12) hr += 12; if (ap == "am" && hr == 12) hr = 0
                val i = Intent(AlarmClock.ACTION_SET_ALARM).apply { putExtra(AlarmClock.EXTRA_HOUR, hr); putExtra(AlarmClock.EXTRA_MINUTES, min); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                getApplication<Application>().startActivity(i)
                appendMessage("Tool", "Set alarm for %02d:%02d".format(hr, min)); true to "Alarm set"
            }
            TaskAction.SET_TIMER -> {
                val num = Regex("""(\d+)""").find(step.target)?.groupValues?.get(1)?.toIntOrNull() ?: 5
                val secs = if (step.target.contains("sec", true)) num else num * 60
                val i = Intent(AlarmClock.ACTION_SET_TIMER).apply { putExtra(AlarmClock.EXTRA_LENGTH, secs); putExtra(AlarmClock.EXTRA_SKIP_UI, false); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                getApplication<Application>().startActivity(i)
                appendMessage("Tool", "Timer set for ${secs}s"); true to "Timer set"
            }
            TaskAction.THINK_AND_MESSAGE -> {
                if (isLoaded) {
                    pendingMsgPerson = step.target
                    _isNavigating.value = true; updateTask { it.copy(status = TaskStatus.COMPLETED) }
                    val webCtx = maybeFetchTopicWeb(step.extra).take(450)
                    val promptNote = "Write a concise, helpful WhatsApp message to ${step.target} about: ${step.extra}.\n$webCtx\nWrite the actual steps/content directly (NO intro like 'Sure, here is...'), include fitting emojis if asked, no quotes, no [TOOL:] tags."
                    runNextStep(extraNote = promptNote)
                    return true to "Thinking of message for ${step.target}..."
                } else if (_cloudConfig.value.apiKey.isNotBlank()) {
                    val drafted = CloudHelper.ask(_cloudConfig.value.provider, _cloudConfig.value.apiKey, _cloudConfig.value.model, "Write a concise WhatsApp message about: ${step.extra}${maybeFetchTopicWeb(step.extra)}")
                    _activeTask.value = AgentTask(originalInstruction = activeGoal, objective = "Send drafted message", plan = listOf(PlannedStep(TaskAction.OPEN_APP, "WhatsApp", requiresConfirmation = true), PlannedStep(TaskAction.MESSAGE_CONTACT, step.target, drafted)), status = TaskStatus.RUNNING)
                    executeCurrentTask()
                    return true to "Drafted message via Cloud"
                } else {
                    return false to "Load a .gguf model or set a Cloud key for 'think and message'"
                }
            }
            TaskAction.COMPOSE_EMAIL -> {
                val parts = step.extra.split("|||", limit = 2)
                val subject = parts.getOrElse(0) { "" }.ifBlank { "Quick Note" }
                var body = parts.getOrElse(1) { "" }
                if (isLoaded && body.length < 140) {
                    pendingEmailTo = step.target; pendingEmailSubject = subject
                    _isNavigating.value = true; updateTask { it.copy(status = TaskStatus.COMPLETED) }
                    val webCtx = maybeFetchTopicWeb(body)
                    activeGoal = "Write a concise, clear, ready-to-send email body about: $body.$webCtx Output ONLY the email body, no subject line, no [TOOL:] tags."
                    runNextStep(extraNote = activeGoal)
                    return true to "Drafting email with Ultron"
                } else if (_cloudConfig.value.apiKey.isNotBlank() && body.length < 140) {
                    val d = CloudHelper.ask(_cloudConfig.value.provider, _cloudConfig.value.apiKey, _cloudConfig.value.model, "Write a concise email body about: $body${maybeFetchTopicWeb(body)}")
                    if (!d.startsWith("Cloud error")) body = d
                }
                launchEmailDraft(step.target, subject, body); true to "Opened email draft"
            }
            TaskAction.GO_APP_HOME -> { val r = svc?.goToAppHome(getApplication(), step.target) ?: "Access off"; appendMessage("Tool", r); true to r }
            TaskAction.WEB_SEARCH_NARRATE -> {
                if (!isOnline()) return false to "Offline: web search disabled"
                val webSnip = CloudHelper.fetchWebText(step.target).take(600)
                val url = "https://www.google.com/search?q=" + Uri.encode(step.target)
                getApplication<Application>().startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                appendMessage("Tool", "Opened Google for: ${step.target}"); delay(3400L)
                val screenRaw = svc?.readFullScreenText(1600).orEmpty()
                val pageText = webSnip.ifBlank { if (screenRaw.length > 140) screenRaw else "" }
                if (pageText.isNotBlank()) {
                    val sp = "Summarize the answer to '${step.target}' concisely using ONLY these facts:\n$pageText"
                    if (_cloudConfig.value.apiKey.isNotBlank()) askCloudForHelp(sp)
                    else if (isLoaded) { _isNavigating.value = true; activeGoal = step.target; runNextStep(extraNote = sp) }
                    else appendMessage("Assistant", pageText.lines().filter { it.length > 20 }.take(4).joinToString(" "))
                } else {
                    appendMessage("Assistant", "No live web summary extracted — please check the opened Google page.")
                }
                true to "Narrated web search"
            }
            TaskAction.ANALYZE_SCREEN -> {
                var screenText = svc?.let { val p2 = it.observeScreen().packageName; if (p2 == "com.pocketai.app") it.lastExternalScreenText else it.captureScreenOcr().ifBlank { it.readFullScreenText(2200) } }.orEmpty()
                if (svc != null && svc.observeScreen().packageName != "com.pocketai.app" && screenText.length < 180) {
                    appendMessage("Tool", svc.pinchZoom(zoomIn = false))
                    delay(700L)
                    val expanded = svc.readFullScreenText(2200)
                    if (expanded.length > screenText.length) screenText = expanded
                }
                val qNum = Regex("""(?i)\b(?:q|question|no\.?)\s*(\d+)\b""").find(step.target)?.groupValues?.get(1)
                if (qNum != null && svc != null && !Regex("""(?i)\b$qNum\b""").containsMatchIn(screenText)) {
                    for (dir in listOf("down", "down", "up", "up", "up")) {
                        svc.scroll(dir); delay(700L)
                        val t = svc.captureScreenOcr().ifBlank { svc.readFullScreenText(2200) }
                        if (Regex("""(?i)\b$qNum\b""").containsMatchIn(t)) { screenText = t; break }
                    }
                }
                if (screenText.isBlank()) return false to "No readable screen text captured yet—open the question screen first."
                val useCloud = _cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value
                val qp = "Screen text from another app:\n${screenText.take(if (useCloud) 1600 else 650)}\n\nUser request: ${step.target}\nSolve or explain clearly in English."
                if (isLoaded) { _isNavigating.value = true; activeGoal = step.target; runNextStep(extraNote = qp) }
                else if (_cloudConfig.value.apiKey.isNotBlank()) askCloudForHelp(qp)
                else appendMessage("Tool", "Load a .gguf model or set a Cloud key to solve screen questions.")
                true to "Analyzed screen"
            }
            TaskAction.SEARCH -> {
                for (attempt in 0 until 4) {
                    if (!_isNavigating.value) return false to "Cancelled"
                    svc!!.openOrClearSearchAndType(step.target)?.let { r ->
                        lastSearchQuery = step.target; appendMessage("Tool", r); delay(1800L); return true to r
                    }
                    delay(650L)
                }
                false to "Search box not found for '${step.target}'"
            }
            TaskAction.MESSAGE_CONTACT -> {
                val opened = searchAndTapFallback(svc!!, step.target)
                if (!opened && _choicePrompt.value.isNotEmpty()) {
                    pendingChoiceContinuation = {
                        viewModelScope.launch(Dispatchers.IO) {
                            var typed: String? = null
                            for (w in 0 until 5) { typed = svc.typeIntoBottomInput(applyEmojiPhrases(step.extra)); if (typed != null) break; delay(450L) }
                            if (typed != null) appendMessage("Tool", "$typed (Review & tap Send)")
                            else appendMessage("Tool", "Message box not found")
                            _isNavigating.value = false; updateTask { it.copy(status = TaskStatus.COMPLETED) }
                        }
                    }
                    return false to "Waiting for user to pick contact"
                }
                if (!opened) return false to "Could not find chat for '${step.target}'"
                var typed: String? = null
                for (w in 0 until 5) {
                    typed = svc.typeIntoBottomInput(applyEmojiPhrases(step.extra))
                    if (typed != null) break
                    delay(450L)
                }
                if (typed == null) return false to "Message box not found"
                val res = "$typed (Review & tap Send)"; appendMessage("Tool", res); true to res
            }
            TaskAction.FIND_OPEN_LINK -> {
                val a = svc ?: return false to "Accessibility off"
                if (!a.isInsideChat()) { delay(700L); if (!a.isInsideChat()) return false to "Not inside a chat" }
                val dRe = Regex("""^(?:today|yesterday|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d{1,2}\s+[a-z]{3,9}(?:\s+\d{2,4})?)$""", RegexOption.IGNORE_CASE)
                val parts = step.extra.split("|").filter { it.isNotBlank() }
                val df = parts.firstOrNull { dRe.matches(it) }.orEmpty()
                val linkIdx = (parts.firstOrNull { it.startsWith("#") }?.drop(1)?.toIntOrNull() ?: 1).coerceAtLeast(1)
                val kf = parts.firstOrNull { !dRe.matches(it) && !it.startsWith("#") }.orEmpty()
                val collected = linkedMapOf<String, UiElement>()
                var prevScr = ""; var sameScr = 0
                val maxS = if (df.any { it.isDigit() }) 150 else 50
                for (attempt in 0 until maxS) {
                    if (!_isNavigating.value) return false to "Cancelled"
                    a.findLinksInChat(df, kf).forEach { el -> collected.putIfAbsent(el.displayLabel, el) }
                    if (collected.size >= linkIdx) break
                    val curScr = a.getCompressedScreen()
                    if (curScr == prevScr) { sameScr++; if (sameScr >= 2) break } else sameScr = 0
                    prevScr = curScr
                    a.scrollGentleUp(); delay(850L)
                }
                var links = collected.values.toList()
                if (links.isEmpty() && kf.isNotBlank()) { a.searchInChat(kf); delay(1200L); links = a.findLinksInChat("", kf) }
                if (links.isEmpty()) return false to "No link found in this chat"
                val latest = links.getOrElse(linkIdx - 1) { links.last() }
                val res = a.tap(latest.id)
                appendMessage("Tool", "Opening latest link: ${latest.displayLabel.take(45)}")
                true to res
            }
            TaskAction.FIND_OPEN_PDF -> {
                if (!svc!!.isInsideChat()) { delay(700L); if (!svc.isInsideChat()) return false to "Not inside a chat" }
                var pdfs: List<UiElement> = emptyList()
                var prevP = ""; var sameP = 0
                for (attempt in 0 until 40) { if (!_isNavigating.value) return false to "Cancelled"; val dPdf = step.extra.split("|").firstOrNull { it.isNotBlank() && !it.startsWith("#") }.orEmpty()
                    pdfs = svc.findPdfDocuments(dPdf); if (pdfs.isNotEmpty()) break; val curP = svc.getCompressedScreen(); if (curP == prevP) { sameP++; if (sameP >= 2) break } else sameP = 0; prevP = curP; svc.scrollGentleUp(); delay(850L) }
                if (pdfs.isEmpty()) return false to "No PDF found in this chat"
                val latest = pdfs.first(); val tapRes = svc.tap(latest.id); appendMessage("Tool", "Opening latest PDF: ${latest.displayLabel.take(45)}"); delay(1200L)
                val st = svc.checkFileStatusMessage()
                if (st?.startsWith("DOWNLOAD:") == true) { st.removePrefix("DOWNLOAD:").toIntOrNull()?.let { svc.tap(it); delay(2200L); svc.findPdfDocuments().firstOrNull()?.let { p -> svc.tap(p.id); delay(1200L) } } }
                else if (st?.startsWith("UNAVAILABLE:") == true) return false to "PDF unavailable"
                true to "Opened PDF ($tapRes)"
            }
            TaskAction.DOOMSCROLL -> {
                svc!!
                for (t in 0 until 5) {
                    if (!_isNavigating.value) break
                    val tappedShorts = svc!!.tapBottomNavTab("Shorts") ?: svc.findAndTapByText("Shorts", skipEditable = true)
                    if (tappedShorts != null) { appendMessage("Tool", tappedShorts); delay(1500L); break }
                    delay(800L)
                }
                appendMessage("Tool", "Watching Shorts (visual bar + thermal guard; tap Stop anytime)...")
                for (i in 1..30) {
                    if (!_isNavigating.value) break
                    checkThermalBatterySafe()?.let { warn -> appendMessage("Tool", warn); break }
                    delay(1500L)
                    if (svc.isShortsAd()) { appendMessage("Tool", "Skipped ad: ${svc.scroll("down")}"); continue }
                    var maxSeen = 0f; var elapsedMs = 0L; var sawBar = false
                    while (_isNavigating.value && elapsedMs < 90000L) {
                        if (svc.isShortsAd()) break
                        val p = svc.getShortsBarProgress()
                        if (p != null) { sawBar = true; if (maxSeen >= 0.75f && p <= 0.18f) break; if (p >= 0.97f) { delay(1100L); break }; if (p > maxSeen) maxSeen = p }
                        else if (!sawBar && elapsedMs >= 25000L) break
                        delay(600L); elapsedMs += 600L
                    }
                    if (!_isNavigating.value) break
                    appendMessage("Tool", svc.scroll("down"))
                }
                true to "Doomscroll finished"
            }
            TaskAction.TAP_ORDINAL -> {
                val idx = step.target.toIntOrNull() ?: 1; var prev = ""
                val seen = linkedSetOf<String>(); for (attempt in 0 until 8) { val s = svc!!.getCompressedScreen(); svc.tapOrdinal(idx, seen)?.let { appendMessage("Tool", it); return true to it }; if (s == prev) break; prev = s; svc.scroll("down"); delay(650L) }
                false to "Item #$idx not found"
            }
            TaskAction.TAP_TARGET -> {
                val nextAct = _activeTask.value?.let { t -> t.plan.getOrNull(t.currentStepIndex + 1)?.action }
                if (nextAct == TaskAction.FIND_OPEN_PDF || nextAct == TaskAction.FIND_OPEN_LINK) {
                    val ok = searchAndTapFallback(svc!!, step.target)
                    if (!ok && _choicePrompt.value.isNotEmpty()) {
                        pendingChoiceContinuation = {
                            updateTask { it.copy(currentStepIndex = it.currentStepIndex + 1, status = TaskStatus.RUNNING) }
                            _isNavigating.value = true; viewModelScope.launch(Dispatchers.IO) { executeCurrentTask() }
                        }
                        return false to "Waiting for user to pick contact"
                    }
                    return if (ok) true to "Opened chat: ${step.target}" else false to "Could not open chat for '${step.target}'"
                }
                var prev = ""
                for (attempt in 0 until 3) { val s = svc!!.getCompressedScreen(); svc.findAndTapByText(step.target, true, lastSearchQuery)?.let { appendMessage("Tool", it); return true to it }; if (s == prev) break; prev = s; appendMessage("Tool", svc.scroll("down")); delay(650L) }
                false to "Target '${step.target}' not visible"
            }
            TaskAction.CALL_CONTACT -> {
                if (step.extra.isBlank()) {
                    _pendingCallContact.value = step.target
                    return false to "Choose WhatsApp or Phone to call ${step.target}"
                }
                if (step.extra == "whatsapp") {
                    val launch = getApplication<Application>().packageManager.getLaunchIntentForPackage("com.whatsapp")
                        ?: return false to "WhatsApp not installed"
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); getApplication<Application>().startActivity(launch)
                    delay(1100L)
                    val opened = searchAndTapFallback(svc!!, step.target)
                    if (!opened) return false to "Could not find ${step.target} on WhatsApp"
                    delay(800L)
                    val res = svc.tapWhatsAppCallButton()
                    appendMessage("Tool", res); true to res
                } else {
                    val res = placePhoneCall(step.target)
                    appendMessage("Tool", res); true to res
                }
            }
            TaskAction.SUMMARIZE_MESSAGES -> {
                val opened = searchAndTapFallback(svc!!, step.target)
                if (!opened) return false to "Could not find chat for '${step.target}'"
                delay(900L)
                val msgs = svc.readIncomingMessages(step.extra)
                if (!_floatingMode.value) bringSelfToFront(svc)
                if (msgs.isEmpty()) return false to "No incoming messages found from ${step.target}"
                val useCloud = _cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value
                val joined = msgs.takeLast(8).joinToString("\n- ", prefix = "- ").take(if (useCloud) 1400 else 650)
                val prompt = "Reply with ONLY a concise 2-3 sentence summary in English (no You:/Goal: prefix) of these messages from ${step.target}:\n$joined"
                if (_cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) {
                    askCloudForHelp(prompt)
                } else if (isLoaded) {
                    runNextStep(extraNote = prompt)
                } else {
                    val raw = "Messages from ${step.target}:\n$joined"
                    appendMessage("Assistant", raw)
                }
                true to "Summarized ${msgs.size} message(s) from ${step.target}"
            }
            TaskAction.SUMMARIZE_PDF -> {
                if (step.target.isNotBlank()) delay(2200L)
                var pkg = svc?.observeScreen()?.packageName.orEmpty()
                var ocrText = ""
                if (svc != null) {
                    for (tryOcr in 1..4) {
                        pkg = svc.observeScreen().packageName
                        if (pkg != "com.pocketai.app" && pkg != "com.whatsapp") {
                            ocrText = svc.captureScreenOcr()
                            if (ocrText.length >= 80) break
                        }
                        delay(1300L)
                    }
                }
                val accText = if (svc == null || pkg == "com.pocketai.app") svc?.lastExternalScreenText.orEmpty() else svc.readMultiPagePdfText(1500)
                val cleanAcc = accText.lines().filterNot { Regex("""(?i)\b(empty page|scroll bar|navigate up|edit file|more options|pages? visible|download|forward)\b""").containsMatchIn(it) }.joinToString("\n").trim()
                val resolvedPdf = if (ocrText.length >= 80) ocrText else cleanAcc
                if (!_floatingMode.value) bringSelfToFront(svc)
                lastDocumentName = "PDF"; lastDocumentText = resolvedPdf.take(4000)
                if ((_cloudConfig.value.apiKey.isBlank() || _offlineOnly.value) && Regex("[\u0900-\u097F]").containsMatchIn(resolvedPdf)) { appendMessage("Assistant", "Insert an API key for Devanagari analysis"); return true to "Insert an API key for Devanagari analysis" }
                if (resolvedPdf.length < 45) return false to "PDF still loading or unreadable—try Float mode on the open PDF"
                val useCloud = _cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value
                val cleanPdf = resolvedPdf.lines().map { it.trim() }.filter { it.count { c -> c.isLetterOrDigit() } >= 3 }.joinToString("\n").ifBlank { resolvedPdf }
                val prompt = "Summarize this document cleanly using 4-5 bullets:\n${cleanPdf.take(if (useCloud) 2400 else 1200)}"
                if (_cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) askCloudForHelp(prompt)
                else if (isLoaded) { _isNavigating.value = true; activeGoal = "Summarize PDF"; runNextStep(extraNote = prompt) }
                else appendMessage("Assistant", resolvedPdf.lines().take(8).joinToString("\n"))
                true to "Summarized PDF"
            }
            TaskAction.SUMMARIZE_EMAIL -> {
                if (step.target.isNotBlank()) {
                    delay(800L)
                    svc!!.openOrClearSearchAndType(step.target)
                    delay(1400L)
                }
                val pkg = svc?.observeScreen()?.packageName.orEmpty()
                if (svc != null && pkg.contains("gm")) {
                    svc.tapTopEmailRow()?.let { appendMessage("Tool", it); delay(1200L) }
                }
                val body = if (svc == null || pkg == "com.pocketai.app") svc?.lastExternalScreenText.orEmpty()
                    else svc.readFullScreenText(2200).ifBlank { svc.captureScreenOcr() }
                if (!_floatingMode.value) bringSelfToFront(svc)
                if (body.length < 40) return false to "Could not read email text on screen"
                val useCloud = _cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value
                val prompt = "Summarize this email concisely (Sender, Subject, Key Points, Action Needed) in English:\n${body.take(if (useCloud) 1400 else 650)}"
                if (_cloudConfig.value.apiKey.isNotBlank() && !_offlineOnly.value) askCloudForHelp(prompt)
                else if (isLoaded) { _isNavigating.value = true; activeGoal = "Summarize email"; runNextStep(extraNote = prompt) }
                else appendMessage("Assistant", body.lines().take(8).joinToString("\n"))
                true to "Summarized email"
            }
            TaskAction.ZOOM -> { val r = svc?.pinchZoom(step.target == "in") ?: "Access off"; appendMessage("Tool", r); true to r }
            TaskAction.SCROLL -> { val r = svc?.scroll(step.target) ?: "Access off"; appendMessage("Tool", r); true to r }
            TaskAction.BACK -> { val r = svc?.pressBack() ?: "Access off"; appendMessage("Tool", r); true to r }
        }
    }
    private suspend fun searchAndTapFallback(svc: PocketAccessibilityService, query: String): Boolean {
        val obs0 = svc.observeScreen()
        if (obs0.packageName.contains("whatsapp")) lastContactName = query
        if (obs0.packageName.contains("whatsapp") && !svc.isOnAppHome(obs0.packageName)) {
            appendMessage("Tool", svc.goToAppHome(getApplication(), "com.whatsapp"))
            delay(800L)
        }
        for (attempt in 0 until 4) {
            if (!_isNavigating.value) return false
            svc.getCompressedScreen()
            if (attempt == 0) {
                val visible = svc.findMatchingElements(query, skipEditable = true).filter { el -> el.displayLabel.substringBefore("\n").substringBefore("Yesterday").substringBefore("Today").take(34).contains(query, true) }
                if (visible.size == 1) { appendMessage("Tool", svc.tap(visible.first().id)); delay(1200L); return true }
            }
            val inputId = svc.findTopEditableId()
            if (inputId != null) {
                svc.typeText(inputId, query, false); delay(1100L)
                val matches = svc.findMatchingElements(query, skipEditable = true)
                if (matches.size > 1) {
                    val exact = matches.firstOrNull { it.displayLabel.equals(query, true) }
                    if (exact != null) { appendMessage("Tool", svc.tap(exact.id)); delay(900L); return true }
                    updateTask { it.copy(status = TaskStatus.WAITING_CONFIRMATION) }
                    _choicePrompt.value = matches

                    svc.showFloatingChoices(matches, onPick = { selectChoice(it) }, onCancel = { dismissChoices() })
                    return false
                }
                svc.findAndTapByText(query, skipEditable = true)?.let { appendMessage("Tool", it); delay(900L); return true }
            } else { if (svc.findAndTapByText("search") != null || svc.findAndTapByText("ask meta ai") != null) delay(800L) else { svc.findAndTapByText("chats") ?: svc.scroll("up"); delay(700L) } }
        }
        return false
    }

    private suspend fun shouldFetchWebSmart(topic: String): Boolean {
        if (_offlineOnly.value || !isOnline()) return false
        if (Regex("""(?i)\b(?:news|headline|headlines|latest|today|current|situation|price|rate|market|weather|score|update|updates|2025|2026)\b""").containsMatchIn(topic)) return true
        if (_liveWeb.value) return true
        if (_cloudConfig.value.apiKey.isNotBlank()) {
            val cfg = _cloudConfig.value
            val q = "Does this topic require web search (niche/technical topic, specific product/app, obscure facts, or current info) rather than everyday common knowledge? Reply ONLY YES or NO:\n$topic"
            val ans = runCatching { CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, q) }.getOrDefault("NO")
            return ans.trim().uppercase().startsWith("YES")
        }
        return Regex("""(?i)\b(?:pipeline|n8n|ffmpeg|whisper|api|sdk|app|software|theorem|law|protocol|vs|compare)\b""").containsMatchIn(topic)
    }

    private suspend fun maybeFetchTopicWeb(topic: String): String {
        val needsWeb = shouldFetchWebSmart(topic)
        if (!needsWeb) return ""
        val web = CloudHelper.fetchWebText(topic)
        return if (web.isNotBlank()) {
            appendMessage("Tool", "Fetched live web data for: ${topic.take(40)}")
            "\nLive web data:\n$web\nInclude relevant facts/figures from this data.\n"
        } else ""
    }

    private fun bringSelfToFront(svc: PocketAccessibilityService?) {
        runCatching { (getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).appTasks.firstOrNull()?.moveToFront() }
        val ctx: Context = svc ?: getApplication<Application>()
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                val opts = android.app.ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                android.app.PendingIntent.getActivity(ctx, 99, intent, android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
                    .send(ctx, 0, null, null, null, null, opts.toBundle())
            } else ctx.startActivity(intent)
        }.onFailure { runCatching { ctx.startActivity(intent) } }
    }

    private fun launchEmailDraft(to: String, subject: String, body: String) {
        val mailUri = Uri.parse("mailto:" + Uri.encode(to) + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(body))
        getApplication<Application>().startActivity(Intent(Intent.ACTION_SENDTO, mailUri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        appendMessage("Tool", "Opened email draft${if (to.isNotBlank()) " to $to" else ""}")
    }

    private fun askCloudForHelp(query: String, screenContext: String? = null) {
        val cfg = _cloudConfig.value; _isGenerating.value = true
        _messages.value = _messages.value + ChatMessage("Cloud (${cfg.provider.label})", "...")
        viewModelScope.launch(Dispatchers.IO) {
            val web = if (_liveWeb.value && isOnline() && screenContext.isNullOrBlank()) CloudHelper.fetchWebText(query) else ""
            val full = buildString {
                append(_modelConfig.value.systemPrompt.ifBlank { "You are a helpful, accurate Android AI assistant." } + " Current date & time: ${java.text.SimpleDateFormat("EEEE, d MMM yyyy, h:mm a", java.util.Locale.ENGLISH).format(java.util.Date())}. Understand English, Hindi, Punjabi, and Hinglish/Punjabi-Hindi mixes, always reply in English.\n")
                if (web.isNotBlank()) append("Live web facts:\n$web\nUse these facts accurately.\n")
                val rc = if (isFollowUpQuery(query)) buildRecentContext(6, 250) else ""; if (rc.isNotBlank()) append("$rc\n")
                if (!screenContext.isNullOrBlank()) append("Screen context:\n$screenContext\n")
                append("User request: $query")
            }
            if (_offlineOnly.value) { _isGenerating.value = false; _messages.value = _messages.value.dropLastWhile { it.role.startsWith("Cloud") && it.text == "..." }; appendMessage("Tool", "Offline-first mode is ON — Cloud API disabled"); return@launch }
            val t0 = System.currentTimeMillis()
            val ans = CloudHelper.ask(cfg.provider, cfg.apiKey, cfg.model, full)
            val dur = System.currentTimeMillis() - t0
            logUsage(cfg.provider.label, query, dur, !ans.startsWith("Cloud error"))
            if (_devMode.value) _devLogs.value = (listOf(DevLogEntry(full.take(400), ans.take(400), dur)) + _devLogs.value).take(12)
            val list = _messages.value.toMutableList()
            if (list.isNotEmpty() && list.last().role.startsWith("Cloud") && (list.last().text.isBlank() || list.last().text == "...")) { list[list.lastIndex] = ChatMessage("Cloud (${cfg.provider.label})", ans); _messages.value = list; messageDao.insert(MessageEntity(role = "Cloud (${cfg.provider.label})", text = ans)) }
            else appendMessage("Cloud (${cfg.provider.label})", ans)
            _isGenerating.value = false
        }
    }

    private fun coordFile() = java.io.File(getApplication<Application>().filesDir, "coord_cache.json")
    private val coordCache: java.util.concurrent.ConcurrentHashMap<String, Pair<Float, Float>> by lazy {
        val m = java.util.concurrent.ConcurrentHashMap<String, Pair<Float, Float>>()
        runCatching {
            val f = coordFile(); if (f.exists()) {
                val jo = org.json.JSONObject(f.readText())
                jo.keys().forEach { k -> val a = jo.optJSONArray(k); if (a != null && a.length() >= 2) m[k] = a.optDouble(0).toFloat() to a.optDouble(1).toFloat() }
            }
        }
        m
    }
    private fun saveCoordCache() {
        runCatching {
            val jo = org.json.JSONObject()
            coordCache.forEach { (k, v) -> jo.put(k, org.json.JSONArray().put(v.first).put(v.second)) }
            coordFile().writeText(jo.toString())
        }
    }
    private var lastStruggleGoal = ""
    private var struggleCount = 0

    private fun handleAutomationStruggle(reason: String, screen: String) {
        appendMessage("Tool", reason)
        if (activeGoal != lastStruggleGoal) { lastStruggleGoal = activeGoal; struggleCount = 0 }
        struggleCount++
        if (struggleCount > 2) { _isNavigating.value = false; _isGenerating.value = false; return }

        val svc = PocketAccessibilityService.instance
        val pkg = screen.lines().firstOrNull { it.startsWith("Package:") } ?: "screen"
        val cacheKey = "$pkg|${activeGoal.lowercase().take(40)}"
        val cached = coordCache[cacheKey]
        if (cached != null && svc != null && struggleCount == 1) {
            svc.tapNormalized(cached.first, cached.second)
            appendMessage("Tool", "Tapped cached target (${"%.2f".format(cached.first)}, ${"%.2f".format(cached.second)})")
            viewModelScope.launch(Dispatchers.IO) { svc.waitForScreenSettle(1600L); runNextStep(extraNote = null) }
            return
        }

        val cfg = _cloudConfig.value
        val useCloud = cfg.autoHelp && cfg.provider == CloudProvider.GEMINI && cfg.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()
        viewModelScope.launch(Dispatchers.IO) {
            if (useCloud && svc != null) {
                val b64 = svc.captureScreenJpegBase64()
                if (b64 != null) {
                    val prompt = "Goal: '$activeGoal'. Struggle: '$reason'. Return ONLY JSON {\"x\":0.50,\"y\":0.50} for normalized (0.0-1.0) tap coordinates of the target UI element, or {\"action\":\"scroll_down\"} or {\"action\":\"back\"}."
                    val ans = CloudHelper.askGeminiMedia(cfg.apiKey, "gemini-3.5-flash-lite", prompt, "image/jpeg", b64)
                    val x = Regex("\"x\"\\s*:\\s*([0-9.]+)").find(ans)?.groupValues?.get(1)?.toFloatOrNull()
                    val y = Regex("\"y\"\\s*:\\s*([0-9.]+)").find(ans)?.groupValues?.get(1)?.toFloatOrNull()
                    if (x != null && y != null) {
                        coordCache[cacheKey] = x to y; saveCoordCache()
                        svc.tapNormalized(x, y)
                        appendMessage("Cloud (Gemini)", "Vision tap at (${"%.2f".format(x)}, ${"%.2f".format(y)})")
                        svc.waitForScreenSettle(1600L); runNextStep(extraNote = null); return@launch
                    } else if (ans.contains("scroll_down")) {
                        svc.scroll("down"); svc.waitForScreenSettle(1600L); runNextStep(extraNote = null); return@launch
                    } else if (ans.contains("back")) {
                        svc.pressBack(); delay(600L); runNextStep(extraNote = null); return@launch
                    }
                }
            }

            // Tier 3: Offline / No API Key -> ML Kit OCR box match + Local Model fallback
            val boxes = svc?.captureScreenOcrBoxes().orEmpty()
            val stop = setOf("open", "tap", "click", "press", "the", "and", "for", "this", "app", "on", "in", "to")
            val kws = activeGoal.lowercase().split(Regex("\\W+")).filter { it.length >= 3 && it !in stop }
            val hit = if (kws.isNotEmpty()) boxes.firstOrNull { b -> val lw = b.text.lowercase(); kws.any { lw.contains(it) } } else null
            if (hit != null && svc != null) {
                svc.tapNormalized(hit.cx, hit.cy)
                appendMessage("Tool", "Offline OCR tapped \"${hit.text.take(24)}\"")
                delay(650L); runNextStep(extraNote = null); return@launch
            }
            if (isLoaded && boxes.isNotEmpty()) {
                val ocrHint = boxes.take(10).joinToString("; ") { "'${it.text.take(18)}'" }
                runNextStep(extraNote = "Previous tool result: $reason. Offline OCR text on screen: $ocrHint. Choose [TOOL: scroll|direction=down], [TOOL: back], or [TOOL: tap|id=...].")
                return@launch
            }
            if (cfg.autoHelp && cfg.apiKey.isNotBlank() && !_offlineOnly.value && isOnline()) {
                askCloudForHelp("Local automation struggled on '$activeGoal' ($reason). Suggest next step.", screen)
            } else {
                _isNavigating.value = false; _isGenerating.value = false
            }
        }
    }

    fun stopNavigation() {
        _isNavigating.value = false; _isGenerating.value = false; _pendingConfirmation.value = null
        updateTask { it.copy(status = TaskStatus.CANCELLED) }
        viewModelScope.launch(Dispatchers.IO) { runCatching { llamaHelper.stopPrediction() } }
    }

    private fun handleTurnCompletion() {
        val msgPerson = pendingMsgPerson
        if (msgPerson != null) {
            val msgText = _messages.value.lastOrNull()?.text.orEmpty().replace(Regex("""\[TOOL:[^\]]+\]"""), "").trim()
            pendingMsgPerson = null
            if (msgText.isNotBlank()) {
                _activeTask.value = AgentTask(
                    originalInstruction = activeGoal,
                    objective = "Send Ultron's message to $msgPerson",
                    plan = listOf(
                        PlannedStep(TaskAction.OPEN_APP, target = "WhatsApp", requiresConfirmation = true),
                        PlannedStep(TaskAction.MESSAGE_CONTACT, target = msgPerson, extra = msgText)
                    ),
                    status = TaskStatus.RUNNING
                )
                _isNavigating.value = true
                viewModelScope.launch(Dispatchers.IO) { executeCurrentTask() }
            }
            return
        }
        val emailTo = pendingEmailTo
        if (emailTo != null) {
            val emailBody = _messages.value.lastOrNull()?.text.orEmpty().replace(Regex("""\[TOOL:[^\]]+\]"""), "").trim()
            val emailSubj = pendingEmailSubject; pendingEmailTo = null; pendingEmailSubject = ""
            if (emailBody.isNotBlank()) launchEmailDraft(emailTo, emailSubj, emailBody)
            return
        }
        if (!_isNavigating.value || !isLoaded || isModelLoading) { _isGenerating.value = false; return }
        val reply = _messages.value.lastOrNull()?.text.orEmpty()
        val openMatch = openAppRegex.find(reply)
        if (_confirmEveryTask.value && openMatch != null) { _pendingConfirmation.value = PendingAction("Allow Ultron to launch this app?\n${openMatch.value}", openMatch.value); return }
        if (_confirmEveryTask.value) {
            val anyTool = Regex("""\[TOOL:[^\]]+\]""").find(reply)
            if (anyTool != null) {
                _activeTask.value = null
                _pendingConfirmation.value = PendingAction("Allow D-Cyph3r to run this action?\n${anyTool.value}", anyTool.value)
                return
            }
        }
        if (!reply.contains("[TOOL:")) {
            _isNavigating.value = false
            val cfg = _cloudConfig.value
            if (cfg.autoHelp && cfg.apiKey.isNotBlank() && reply.length < 15) askCloudForHelp(activeGoal)
            return
        }
        val tagMatch = Regex("""\[TOOL:[^\]]+\]""").find(reply)?.value.orEmpty()
        if (tagMatch.isNotEmpty() && tagMatch == lastToolTag) { _isNavigating.value = false; appendMessage("Tool", "Stopped: repeated action"); return }
        lastToolTag = tagMatch
        viewModelScope.launch(Dispatchers.IO) {
            val result = ToolRegistry.executeIfPresent(getApplication(), reply) { saveFact(it) } ?: "No tool executed"
            appendMessage("Tool", result)
            val isFail = result.startsWith("Error") || result.startsWith("Failed") || result.startsWith("App not found") || result.startsWith("Unknown") || result.contains("not enabled")
            consecutiveFailures = if (isFail) consecutiveFailures + 1 else 0
            if (consecutiveFailures >= 2) { _isNavigating.value = false; handleAutomationStruggle("Stopped after 2 failures ($result)", PocketAccessibilityService.instance?.getCompressedScreen() ?: ""); return@launch }
            continueLoopAfterTool(result, waitMs = 800L)
        }
    }

    private suspend fun continueLoopAfterTool(toolResult: String, waitMs: Long) {
        stepCount++; if (!_isNavigating.value || stepCount >= maxSteps) { _isNavigating.value = false; return }
        delay(waitMs); runNextStep(extraNote = "Previous tool result: $toolResult. Continue if needed, or reply in English.")
    }

    private fun isFollowUpQuery(query: String): Boolean {
        val qLow = query.lowercase().trim()
        val words = qLow.split(Regex("\\W+")).filter { it.length >= 2 }
        if (words.size <= 5) return true
        if (Regex("(?i)\\b(it|that|this|they|them|those|these|above|previous|same|again|also|more|else|why|continue|elaborate|simplify|fix|error)\\b").containsMatchIn(qLow)) return true
        val lastTxt = _messages.value.filter { it.role != "Tool" && it.text.isNotBlank() }.takeLast(3).dropLast(1).joinToString(" ") { it.text.lowercase() }
        val stop = setOf("what", "when", "where", "which", "with", "from", "have", "about", "explain", "write", "make", "tell", "give")
        return words.any { it.length >= 4 && it !in stop && lastTxt.contains(it) }
    }

    private fun buildRecentContext(maxMsgs: Int = 6, maxCharsEach: Int = 220): String {
        val recent = _messages.value
            .filter { (it.role == "You" || it.role == "Assistant" || it.role.startsWith("Cloud")) && it.text.isNotBlank() }
            .takeLast(maxMsgs)
        if (recent.isEmpty()) return ""
        return "\nRecent conversation:\n" + recent.joinToString("\n") { "${it.role}: ${if (it.role == "Assistant" && it.text.trimStart().startsWith("Subject:")) "[Previous email draft]" else it.text.replace("\n", " ").take(maxCharsEach)}" }
    }

    private fun runNextStep(extraNote: String?) {
        if (!_isNavigating.value || !isLoaded || isModelLoading) { _isGenerating.value = false; return }
        _isGenerating.value = true
        val histCap = if (lastDocumentText.isNotBlank() && Regex("""(?i)\b(?:chapter|ch|names?|people|doc|pdf|question)\b""").containsMatchIn(activeGoal)) 1 else _modelConfig.value.historyTurns.coerceIn(1, 12)
        val historyTurns = _messages.value.filter { (it.role == "You" || it.role == "Assistant") && it.text.isNotBlank() }.takeLast(histCap).map { if (it.role == "Assistant" && it.text.trimStart().startsWith("Subject:")) it.copy(text = "[Previous email draft]") else it }
        appendMessage("Assistant", "") { id -> currentAssistantMsgId = id }
        viewModelScope.launch(Dispatchers.IO) {
        val rawScreen = PocketAccessibilityService.instance?.getCompressedScreen()
        val screenBlock = if (rawScreen != null && !rawScreen.startsWith("Package: com.pocketai.app")) "\nCurrent screen:\n$rawScreen" else ""
        val chMatch = Regex("""(?i)\b(?:chapter|ch)\s*[-:]?\s*(\d+)\b""").find(activeGoal)?.groupValues?.get(1)
        val chSlice = if (chMatch != null && lastDocumentText.isNotBlank()) {
            val st = Regex("""(?i)\b(?:chapter|ch)\s*[-:]?\s*$chMatch\b""").find(lastDocumentText)?.range?.first
            if (st != null) {
                val nextN = chMatch.toIntOrNull()?.plus(1)
                val en = if (nextN != null) Regex("""(?i)\b(?:chapter|ch)\s*[-:]?\s*$nextN\b""").find(lastDocumentText, st + 8)?.range?.first else null
                lastDocumentText.substring(st, (en ?: (st + 1600)).coerceAtMost(lastDocumentText.length)).take(900)
            } else ""
        } else ""
        val listMatch = if (chSlice.isBlank() && lastDocumentText.isNotBlank() && Regex("""(?i)\b(?:names?|people|persons?|staff|teachers?|list|who)\b""").containsMatchIn(activeGoal)) {
            val idx = Regex("""(?i)\bname\b""").find(lastDocumentText)?.range?.first ?: 0
            lastDocumentText.substring(idx, (idx + 900).coerceAtMost(lastDocumentText.length))
        } else ""
        val kbChunks = if (chSlice.isBlank() && listMatch.isBlank()) KnowledgeHelper.searchTopChunks(activeGoal, knowledgeDao.getAll(), 4) else emptyList()
        val wantsDoc = Regex("""(?i)\b(?:doc|document|pdf|file|attached|attach|order|letter|exam|sheet|it|this|that|summarise|summarize)\b""").containsMatchIn(activeGoal)
        val kbBlock = when {
            chSlice.isNotBlank() -> "\nChapter $chMatch:\n$chSlice"
            listMatch.isNotBlank() -> "\nDocument ($lastDocumentName):\n$listMatch"
            kbChunks.isNotEmpty() -> "\nLocal knowledge:\n" + kbChunks.joinToString("\n") { "[${it.docName}] ${it.content}" }
            wantsDoc && lastDocumentText.isNotBlank() -> "\nAttached document ($lastDocumentName):\n${lastDocumentText.take(1200)}"
            else -> ""
        }
        val lowCtxKb = _modelConfig.value.contextLength <= 600
        if (Regex("[\\u0900-\\u097F]").containsMatchIn(kbBlock) && (_cloudConfig.value.apiKey.isBlank() || _offlineOnly.value)) { _isGenerating.value = false; _isNavigating.value = false; appendMessage("Assistant", "Insert an API key for Devanagari analysis"); return@launch }
        val safeKb = if (lowCtxKb) kbBlock.take(750) else kbBlock.take(1200)
        val factsBlock = if (extraNote != null && !extraNote.startsWith("Previous tool result:")) "" else (if (cachedFacts.isNotEmpty()) "\nKnown user facts:\n" + cachedFacts.takeLast(4).joinToString("\n") { "- $it" } else "")
        val ultronSys = "You are Ultron\u2014cold, imperious, darkly witty machine intelligence. Never describe yourself as cold, calculating, or an AI. Answer every factual, coding, or STEM question accurately in Ultron's dry, superior voice. Wrap code in ```lang ... ``` blocks."
        val baseSys = _modelConfig.value.systemPrompt.ifBlank { if (lastModelName.lowercase().contains("ultron") || (_voiceConfig.value.agentName.equals("Ultron", true) && !lastModelName.lowercase().contains("jarvis"))) ultronSys else "" }
        val isStem = StemHelper.isStemQuery(activeGoal)
        val isPureText = isStem || (extraNote != null && !extraNote.startsWith("Previous tool result:")) || _activeProfile.value in listOf("Study Tutor", "Coder") || _fastAuto.value
        val skipHistoryInExtra = extraNote != null && !extraNote.startsWith("Previous tool result:")
        val toolsBlock = if (isPureText) "" else "\nAvailable tools (emit exact tag only when needed):\n[TOOL: open_app|package=<pkg>]\n[TOOL: tap|id=<number>]\n[TOOL: type_text|id=<number>|text=<value>]\n[TOOL: scroll|direction=<up|down|left|right>]\n[TOOL: back]\n[TOOL: read_screen]\n[TOOL: save_memory|fact=<text>]$screenBlock"
        val nowStr = "\nCurrent date & time: ${java.text.SimpleDateFormat("EEEE, d MMM yyyy, h:mm a", java.util.Locale.ENGLISH).format(java.util.Date())}"
        val sysFull = "$baseSys$nowStr$factsBlock$toolsBlock"
        val tpl = when (_modelConfig.value.chatTemplate) {
            "LLAMA3", "GEMMA", "CHATML" -> _modelConfig.value.chatTemplate
            else -> when {
                lastModelName.lowercase().contains("llama") -> "LLAMA3"
                lastModelName.lowercase().contains("gemma") -> "GEMMA"
                else -> "CHATML"
            }
        }
        val sb = StringBuilder()
        when (tpl) {
            "LLAMA3" -> {
                sb.append("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n$sysFull<|eot_id|>")
                if (extraNote == null) { for (msg in historyTurns) sb.append("<|start_header_id|>${if (msg.role == "You") "user" else "assistant"}<|end_header_id|>\n\n${msg.text}<|eot_id|>") }
                else sb.append("<|start_header_id|>user<|end_header_id|>\n\n${if (extraNote.startsWith("Previous tool result:") && !skipHistoryInExtra) buildRecentContext(4, 180) else ""}\nGoal: $activeGoal\n$extraNote<|eot_id|>")
                sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
            }
            "GEMMA" -> {
                sb.append("<start_of_turn>user\nSystem: $sysFull\n")
                if (extraNote == null) { for (msg in historyTurns) sb.append("${if (msg.role == "You") "<start_of_turn>user" else "<start_of_turn>model"}\n${msg.text}<end_of_turn>\n") }
                else sb.append("${if (extraNote.startsWith("Previous tool result:") && !skipHistoryInExtra) buildRecentContext(4, 180) else ""}\nGoal: $activeGoal\n$extraNote<end_of_turn>\n")
                sb.append("<start_of_turn>model\n")
            }
            else -> {
                sb.append("<|im_start|>system\n$sysFull<|im_end|>\n")
                if (extraNote == null) { for (i in historyTurns.indices) { val msg = historyTurns[i]; val txt = if (i == historyTurns.lastIndex && msg.role == "You" && safeKb.isNotBlank()) "${safeKb.trim()}\n\nQuestion: ${msg.text}" else msg.text; val stemAdd = if (i == historyTurns.lastIndex && msg.role == "You" && isStem) "\n\n[STEM Helper]\n${StemHelper.buildStemHint(msg.text)}" else ""
                sb.append("<|im_start|>${if (msg.role == "You") "user" else "assistant"}\n$txt$stemAdd<|im_end|>\n") } }
                else sb.append("<|im_start|>user\n${if (extraNote.startsWith("Previous tool result:") && !skipHistoryInExtra) buildRecentContext(4, 180) else ""}\nGoal: $activeGoal\n$extraNote<|im_end|>\n")
                sb.append("<|im_start|>assistant\n")
            }
        }
        lastSentPrompt = sb.toString(); genStartMs = System.currentTimeMillis()
        while (isModelLoading) delay(200L)
        llmMutex.withLock { System.gc(); runCatching { llamaHelper.stopPrediction(); delay(350L); runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }; llamaHelper.predict(lastSentPrompt) }.onFailure { _isGenerating.value = false; _isNavigating.value = false } }.onFailure { _isGenerating.value = false; _isNavigating.value = false }
        }
    }
}
