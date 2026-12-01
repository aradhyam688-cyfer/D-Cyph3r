package com.pocketai.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.tanh

object NeuralVoiceEngine {
    data class VoiceSpec(val id: String, val label: String)
    val voices = listOf(
        VoiceSpec("vits-piper-en_GB-alan-medium", "Alan (UK Male • 64MB)"),
        VoiceSpec("vits-piper-en_US-ryan-medium", "Ryan (US Male • 64MB)"),
        VoiceSpec("vits-piper-hi_IN-pratham-medium", "Pratham (Hindi Male • 64MB)")
    )

    @Volatile private var tts: OfflineTts? = null
    @Volatile private var loadedVoiceId: String? = null
    @Volatile private var activeTrack: AudioTrack? = null
    private val trackLock = Any()
    private val speakSeq = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var activePlayer: android.media.MediaPlayer? = null
    fun nextSeq(): Long = speakSeq.incrementAndGet()
    fun currentSeq(): Long = speakSeq.get()
    @Volatile var lastError: String? = null

    fun voiceDir(ctx: Context, id: String) = File(ctx.filesDir, "neural_voices/$id")
    fun isDownloaded(ctx: Context, id: String): Boolean {
        val d = voiceDir(ctx, id)
        return d.exists() && File(d, "tokens.txt").exists() && (d.listFiles()?.any { it.extension == "onnx" } == true)
    }

    @Synchronized fun freeModel() { stop(); runCatching { tts?.free() }; tts = null; loadedVoiceId = null }

    fun stop(bumpSeq: Boolean = true) { if (bumpSeq) speakSeq.incrementAndGet(); synchronized(trackLock) { runCatching { activeTrack?.pause(); activeTrack?.flush(); activeTrack?.stop(); activeTrack?.release() }; activeTrack = null; runCatching { activePlayer?.stop(); activePlayer?.release() }; activePlayer = null } }

    fun downloadVoice(ctx: Context, id: String, onProgress: (Int) -> Unit) {
        val root = File(ctx.filesDir, "neural_voices").apply { mkdirs() }
        val tmp = File(root, "$id.tar.bz2")
        val conn = (URL("https://huggingface.co/4-alokk/piper-voices/resolve/main/$id.tar.bz2").openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true; connectTimeout = 15000; readTimeout = 60000
        }
        val total = conn.contentLengthLong.coerceAtLeast(1L)
        conn.inputStream.use { inp ->
            FileOutputStream(tmp).use { out ->
                val buf = ByteArray(16384); var readSum = 0L; var n: Int
                while (inp.read(buf).also { n = it } != -1) {
                    out.write(buf, 0, n); readSum += n
                    onProgress(((readSum * 90) / total).toInt().coerceIn(1, 90))
                }
            }
        }
        TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(tmp.inputStream()))).use { tis ->
            var e = tis.nextEntry
            while (e != null) {
                val outFile = File(root, e.name); if (!outFile.canonicalPath.startsWith(root.canonicalPath + File.separator)) { e = tis.nextEntry; continue }
                if (e.isDirectory) outFile.mkdirs() else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { tis.copyTo(it) }
                }
                e = tis.nextEntry
            }
        }
        tmp.delete(); onProgress(100)
    }

    @Synchronized
    fun ensureLoaded(ctx: Context, id: String): Boolean {
        if (!isDownloaded(ctx, id)) { lastError = "Model files missing"; return false }
        if (tts != null && loadedVoiceId == id) return true
        tts?.free(); tts = null
        val d = voiceDir(ctx, id)
        val onnx = d.listFiles()?.firstOrNull { it.extension == "onnx" } ?: run { lastError = "No .onnx file"; return false }
        val espeak = File(d, "espeak-ng-data")
        val cfg = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = onnx.absolutePath,
                    tokens = File(d, "tokens.txt").absolutePath,
                    dataDir = if (espeak.exists()) espeak.absolutePath else ""
                ), numThreads = 2
            )
        )
        tts = OfflineTts(assetManager = null, config = cfg)
        loadedVoiceId = id; lastError = null
        return true
    }

    fun speak(ctx: Context, id: String, text: String, speed: Float, ultronDsp: Boolean, seq: Long = speakSeq.get()): Boolean {
        return try {
            if (!ensureLoaded(ctx, id)) return false
            val audio = tts?.generate(text = text, sid = 0, speed = speed) ?: run { lastError = "TTS generate returned null"; return false }
            val sr = audio.sampleRate; val raw = audio.samples
            if (raw.isEmpty()) { lastError = "Empty audio"; return false }
            val pcm = ShortArray(raw.size)
            if (!ultronDsp) {
                for (i in raw.indices) pcm[i] = (raw[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            } else {
                val c1 = (sr * 0.006).toInt().coerceAtLeast(1)
                val c2 = (sr * 0.0095).toInt().coerceAtLeast(1)
                val d1 = (sr * 0.018).toInt(); val d2 = (sr * 0.032).toInt()
                var prev = 0f
                for (i in raw.indices) {
                    val dry = raw[i]
                    val hp = dry - 0.35f * prev; prev = dry
                    val ring = hp * (0.82f + 0.18f * sin(2.0 * Math.PI * 38.0 * i / sr).toFloat())
                    val comb = (if (i > c1) raw[i - c1] * 0.42f else 0f) + (if (i > c2) raw[i - c2] * 0.32f else 0f)
                    val mod = ((sr * 0.0028) * (1.0 + sin(2.0 * Math.PI * 0.75 * i / sr))).toInt() + (sr * 0.0012).toInt()
                    val flg = raw[(i - mod).coerceIn(0, raw.lastIndex)] * 0.45f
                    val rev = (if (i > d1) raw[i - d1] * 0.24f else 0f) + (if (i > d2) raw[i - d2] * 0.16f else 0f)
                    val mix = tanh(((ring * 0.65f + comb + flg + rev) * 2.1).toDouble()).toFloat()
                    pcm[i] = (mix.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                }
            }
            if (seq != speakSeq.get()) return false
            stop(bumpSeq = false)
            val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(minBuf).build()
            synchronized(trackLock) {
                if (track.state != AudioTrack.STATE_INITIALIZED) { lastError = "AudioTrack init failed"; return false }
                activeTrack = track; track.play()
            }
            var off = 0
            while (off < pcm.size) {
                val chunk = minOf(4096, pcm.size - off)
                val wrote = synchronized(trackLock) {
                    if (seq != speakSeq.get() || activeTrack !== track || track.state != AudioTrack.STATE_INITIALIZED) -1
                    else track.write(pcm, off, chunk)
                }
                if (wrote <= 0) break
                off += wrote
            }
            lastError = null; true
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            false
        }
    }

    fun downloadCustomArchive(ctx: Context, rawUrl: String, onProgress: (Int) -> Unit): String {
        val id = "custom_" + rawUrl.substringAfterLast('/').substringBefore(".tar").replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
        val root = File(ctx.filesDir, "neural_voices").apply { mkdirs() }
        val tmp = File(root, "$id.tar.bz2")
        val conn = (URL(rawUrl.trim()).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true; connectTimeout = 15000; readTimeout = 60000
        }
        val total = conn.contentLengthLong.coerceAtLeast(1L)
        conn.inputStream.use { inp ->
            FileOutputStream(tmp).use { out ->
                val buf = ByteArray(16384); var sum = 0L; var n: Int
                while (inp.read(buf).also { n = it } != -1) {
                    out.write(buf, 0, n); sum += n; onProgress(((sum * 90) / total).toInt().coerceIn(1, 90))
                }
            }
        }
        var extractedRoot = id
        TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(tmp.inputStream()))).use { tis ->
            var e = tis.nextEntry
            while (e != null) {
                if (e.name.contains('/')) extractedRoot = e.name.substringBefore('/')
                val outFile = File(root, e.name); if (!outFile.canonicalPath.startsWith(root.canonicalPath + File.separator)) { e = tis.nextEntry; continue }
                if (e.isDirectory) outFile.mkdirs() else { outFile.parentFile?.mkdirs(); FileOutputStream(outFile).use { tis.copyTo(it) } }
                e = tis.nextEntry
            }
        }
        tmp.delete(); onProgress(100)
        return extractedRoot
    }

    fun speakHttpEndpoint(ctx: Context, endpointUrl: String, text: String, seq: Long = speakSeq.get()): Boolean {
        return try {
            val conn = (URL(endpointUrl.trim()).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 8000; readTimeout = 30000
                setRequestProperty("Content-Type", "application/json")
            }
            val safe = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
            val body = "{\"text\":\"$safe\",\"input\":\"$safe\",\"model\":\"tts-1\",\"voice\":\"ultron\"}"
            conn.outputStream.use { it.write(body.toByteArray()) }
            if (conn.responseCode !in 200..299) { lastError = "HTTP ${conn.responseCode}"; return false }
            val out = File(ctx.cacheDir, "custom_tts_audio.bin")
            conn.inputStream.use { inp -> FileOutputStream(out).use { inp.copyTo(it) } }
            if (seq != speakSeq.get()) return false
            stop(bumpSeq = false)
            val mp = android.media.MediaPlayer().apply {
                activePlayer = this
                setDataSource(out.absolutePath); prepare(); start()
                setOnCompletionListener { runCatching { it.release() }; if (activePlayer === it) activePlayer = null }
            }
            lastError = null; true
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"; false
        }
    }

}
