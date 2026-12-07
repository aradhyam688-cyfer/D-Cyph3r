package com.pocketai.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.sin
import kotlin.math.tanh

class VoiceController(
    private val context: Context,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val prefs = context.getSharedPreferences("pocketai_voice", Context.MODE_PRIVATE)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var wakeMode = false
    @Volatile var liveLoop = false
    private var wakeWord = prefs.getString("wakeWord", "ultron") ?: "ultron"
    private var sttLangTag = prefs.getString("lang", "mix") ?: "mix"
    var useNeuralVoice = prefs.getBoolean("use_neural", false)
    var neuralVoiceId = prefs.getString("neural_id", "vits-piper-en_GB-alan-medium") ?: "vits-piper-en_GB-alan-medium"
    var neuralSpeed = prefs.getFloat("neural_speed", 1.0f)
    var useCustomEndpoint = prefs.getBoolean("use_custom_ep", false)
    var customEndpoint = prefs.getString("custom_ep", "") ?: ""

    fun setCustomEndpoint(enabled: Boolean, url: String) {
        useCustomEndpoint = enabled; customEndpoint = url.trim()
        prefs.edit().putBoolean("use_custom_ep", enabled).putString("custom_ep", customEndpoint).apply()
    }

    fun setNeuralVoice(enabled: Boolean, voiceId: String, speed: Float = 1.0f) {
        useNeuralVoice = enabled; neuralVoiceId = voiceId; neuralSpeed = speed
        prefs.edit().putBoolean("use_neural", enabled).putString("neural_id", voiceId).putFloat("neural_speed", speed).apply()
    }
    private var metallicMode = prefs.getBoolean("metallic", true)
    private var savedVoiceName = prefs.getString("voiceName", "") ?: ""
    private var savedPitch = prefs.getFloat("pitch", 0.76f)
    private var savedRate = prefs.getFloat("rate", 0.94f)
    private var activeTrack: AudioTrack? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var onNextSpeakDone: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale.US
                applySavedOrDefaultVoice()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == "ultron_wav") playMetallicWav() else if (liveLoop) mainHandler.postDelayed({ if (liveLoop) startListening() }, 400L) else mainHandler.post { val cb = onNextSpeakDone; onNextSpeakDone = null; cb?.invoke() }
                    }
                    @Deprecated("Deprecated")
                    override fun onError(utteranceId: String?) {}
                })
            }
        }
    }

    private fun applySavedOrDefaultVoice() {
        tts?.setPitch(savedPitch.coerceIn(0.5f, 1.5f))
        tts?.setSpeechRate(savedRate.coerceIn(0.6f, 1.5f))
        val voices = tts?.voices?.filter { !it.isNetworkConnectionRequired } ?: emptyList()
        val chosen = if (savedVoiceName.isNotBlank()) voices.firstOrNull { it.name == savedVoiceName } else null
        val maleFallback = voices.filter { it.locale.language == "en" }.firstOrNull {
            val n = it.name.lowercase()
            !n.contains("sfg") && !n.contains("tpf") && !n.contains("female") &&
                (n.contains("iom") || n.contains("iol") || n.contains("tpd") || n.contains("rjs") || n.contains("gba") || n.contains("male"))
        }
        (chosen ?: maleFallback)?.let { tts?.voice = it }
    }

    fun getAvailableVoices(): List<String> =
        if (!ttsReady) emptyList() else tts?.voices?.filter { !it.isNetworkConnectionRequired }?.map { it.name }?.sorted() ?: emptyList()

    fun applyVoiceSettings(voiceName: String, pitch: Float, rate: Float, langTag: String, metallic: Boolean, customWake: String = wakeWord) {
        wakeWord = customWake.trim().lowercase().ifBlank { "ultron" }; prefs.edit().putString("wakeWord", wakeWord).apply()
        savedVoiceName = voiceName; savedPitch = pitch.coerceIn(0.5f, 1.5f); savedRate = rate.coerceIn(0.6f, 1.5f)
        sttLangTag = langTag.ifBlank { "mix" }; metallicMode = metallic
        prefs.edit().putString("voiceName", savedVoiceName).putFloat("pitch", savedPitch)
            .putFloat("rate", savedRate).putString("lang", sttLangTag).putBoolean("metallic", metallicMode).apply()
        if (ttsReady) applySavedOrDefaultVoice()
    }

    fun setWakeMode(enabled: Boolean) {
        wakeMode = enabled
        val svcIntent = Intent(context, WakeWordService::class.java).putExtra("wakeWord", wakeWord).putExtra("langTag", sttLangTag)
        runCatching {
            if (enabled) { if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) { onError("Grant Mic permission first"); wakeMode = false; return }; context.startForegroundService(svcIntent) }
            else { context.stopService(svcIntent); stopListening() }
        }
    }

    fun startListening() {
        WakeWordService.isPaused = true
        if (!SpeechRecognizer.isRecognitionAvailable(context)) { onError("Speech recognition unavailable"); return }
        stopSpeaking()
        mainHandler.post {
            runCatching {
                recognizer?.destroy()
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) { onListeningChanged(true) }
                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() { onListeningChanged(false) }
                        override fun onError(error: Int) {
                            WakeWordService.isPaused = false; onListeningChanged(false)
                            // WakeWordService owns continuous wake listening
                            if (!wakeMode) onError("Voice input error ($error)")
                        }
                        override fun onResults(results: Bundle?) {
                            WakeWordService.isPaused = false; onListeningChanged(false)
                            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                            if (!text.isNullOrBlank()) {
                                if (wakeMode) {
                                    if (text.lowercase().contains(wakeWord)) {
                                        val cmd = text.replaceFirst(Regex("(?i)^.*?\\b(?:hey\\s+)?" + Regex.escape(wakeWord) + "[,:\\s]*"), "").trim()
                                        if (cmd.isNotEmpty()) onResult(cmd) else speak("I am listening.")
                                    }
                                } else onResult(text)
                            }
                            if (wakeMode) mainHandler.postDelayed({ if (wakeMode) startListening() }, 700L)
                        }
                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
                val lang = if (sttLangTag == "mix") "en-IN" else sttLangTag
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
                    if (sttLangTag == "mix") putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("hi-IN", "pa-IN", "en-US"))
                    else putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
                recognizer?.startListening(intent)
            }.onFailure { onError("Mic failed: ${it.message}") }
        }
    }

    fun stopListening() { mainHandler.post { runCatching { recognizer?.stopListening() }; onListeningChanged(false) } }

    fun speak(rawText: String, onDone: (() -> Unit)? = null) {
        onNextSpeakDone = onDone
        val clean = rawText.replace(Regex("""\[QUIZ_DATA\][\s\S]*?\[/QUIZ_DATA\]"""), "Ready.").replace(Regex("""\[CARDS_DATA\][\s\S]*?\[/CARDS_DATA\]"""), "Flashcards ready.").replace(Regex("""```[\s\S]*?```"""), "").replace(Regex("""\[TOOL:[^\]]+\]"""), "").replace("**", "").replace("\\[", "").replace("\\]", "").replace(Regex("""(?im)^\s*(?:You|Assistant|Goal|Live web context)\s*:[^\n]*\n?"""), "").replace("—", ", ").replace("...", ", ").trim()
        if (clean.isEmpty()) return
        stopSpeaking()
        val seq = NeuralVoiceEngine.nextSeq()
        if (useCustomEndpoint && customEndpoint.isNotBlank()) {
            thread {
                val ok = NeuralVoiceEngine.speakHttpEndpoint(context, customEndpoint, clean, seq)
                if (!ok) {
                    mainHandler.post {
                        NeuralVoiceEngine.lastError?.let { onError("Neural TTS error: $it") }
                        if (seq == NeuralVoiceEngine.currentSeq() && ttsReady) { if (metallicMode) tts?.synthesizeToFile(clean, null, File(context.cacheDir, "ultron_tts.wav"), "ultron_wav") else tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "ultron_utt") }
                    }
                }
            }
            return
        }
        if (useNeuralVoice && NeuralVoiceEngine.isDownloaded(context, neuralVoiceId)) {
            thread {
                val ok = runCatching { NeuralVoiceEngine.speak(context, neuralVoiceId, clean, neuralSpeed, metallicMode, seq) }.getOrDefault(false)
                if (!ok) {
                    mainHandler.post {
                        NeuralVoiceEngine.lastError?.let { onError("Neural TTS error: $it") }
                        if (seq == NeuralVoiceEngine.currentSeq() && ttsReady) { if (metallicMode) tts?.synthesizeToFile(clean, null, File(context.cacheDir, "ultron_tts.wav"), "ultron_wav") else tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "ultron_utt") }
                    }
                }
            }
            return
        }
        if (!ttsReady) return
        if (metallicMode) {
            val wavFile = File(context.cacheDir, "ultron_tts.wav")
            tts?.synthesizeToFile(clean, null, wavFile, "ultron_wav")
        } else tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "ultron_utt")
    }

    private fun playMetallicWav() {
        thread(isDaemon = true) {
            runCatching {
                val file = File(context.cacheDir, "ultron_tts.wav")
                if (!file.exists()) return@runCatching
                val bytes = file.readBytes(); if (bytes.size <= 44) return@runCatching
                val sr = ByteBuffer.wrap(bytes, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 48000)
                val n = (bytes.size - 44) / 2; val src = ShortArray(n)
                ByteBuffer.wrap(bytes, 44, n * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(src)
                val flBuf = FloatArray(n); val revBuf = FloatArray(n); val out = ShortArray(n)
                val r1 = (sr * 0.018f).toInt().coerceAtLeast(1); val r2 = (sr * 0.031f).toInt().coerceAtLeast(2)
                var lp = 0f; var hp = 0f; var prev = 0f
                for (i in 0 until n) {
                    val orig = src[i] / 32768f
                    val c1 = (sr * 0.006f).toInt().coerceAtLeast(1); val c2 = (sr * 0.0095f).toInt().coerceAtLeast(1)
                    val comb = (if (i > c1) src[i - c1] / 32768f * 0.42f else 0f) + (if (i > c2) src[i - c2] / 32768f * 0.32f else 0f)
                    val ring = orig * (0.82f + 0.18f * sin(2.0 * Math.PI * 38.0 * i / sr).toFloat())
                    val layered = ring * 0.75f + comb
                    val lfo = 0.0030f + 0.0015f * sin(2.0 * Math.PI * 0.9 * i / sr).toFloat()
                    val fd = (sr * lfo).toInt().coerceIn(1, n - 1)
                    val fl = if (i >= fd) layered + flBuf[i - fd] * 0.42f else layered
                    flBuf[i] = fl.coerceIn(-1.2f, 1.2f)
                    val rv = fl + (if (i >= r1) revBuf[i - r1] * 0.22f else 0f) + (if (i >= r2) revBuf[i - r2] * 0.14f else 0f)
                    revBuf[i] = rv.coerceIn(-1.2f, 1.2f)
                    lp += 0.35f * (rv - lp); hp = lp - prev; prev = lp
                    val eq = lp * 0.75f + hp * 0.40f
                    val sat = tanh((eq * 1.45f).toDouble()).toFloat()
                    out[i] = (sat * 32767f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(out.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                activeTrack = track; track.write(out, 0, out.size); track.play()
            }
        }
    }

    fun stopSpeaking() { NeuralVoiceEngine.stop(); tts?.stop(); runCatching { activeTrack?.stop(); activeTrack?.release(); activeTrack = null } }
    fun release() { wakeMode = false; runCatching { recognizer?.destroy() }; stopSpeaking(); tts?.shutdown() }
}
