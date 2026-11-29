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

    fun voiceDir(ctx: Context, id: String) = File(ctx.filesDir, "neural_voices/$id")
    fun isDownloaded(ctx: Context, id: String): Boolean {
        val d = voiceDir(ctx, id)
        return d.exists() && File(d, "tokens.txt").exists() && (d.listFiles()?.any { it.extension == "onnx" } == true)
    }

    fun stop() { runCatching { activeTrack?.stop(); activeTrack?.release() }; activeTrack = null }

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
                val outFile = File(root, e.name)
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
        if (!isDownloaded(ctx, id)) return false
        if (tts != null && loadedVoiceId == id) return true
        tts?.free(); tts = null
        val d = voiceDir(ctx, id)
        val onnx = d.listFiles()?.firstOrNull { it.extension == "onnx" } ?: return false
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
        loadedVoiceId = id
        return true
    }

    fun speak(ctx: Context, id: String, text: String, speed: Float, ultronDsp: Boolean): Boolean {
        if (!ensureLoaded(ctx, id)) return false
        val audio = tts?.generate(text = text, sid = 0, speed = speed) ?: return false
        val sr = audio.sampleRate
        val raw = audio.samples
        val pcm = ShortArray(raw.size)
        if (!ultronDsp) {
            for (i in raw.indices) pcm[i] = (raw[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        } else {
            val d1 = (sr * 0.018).toInt(); val d2 = (sr * 0.031).toInt()
            for (i in raw.indices) {
                val dry = raw[i]
                val low = raw[(i * 0.82).toInt().coerceIn(0, raw.lastIndex)]
                val mod = ((sr * 0.004) * (1.0 + sin(2.0 * Math.PI * 0.9 * i / sr))).toInt()
                val flg = raw[(i - mod).coerceIn(0, raw.lastIndex)]
                val rev = (if (i > d1) raw[i - d1] * 0.28f else 0f) + (if (i > d2) raw[i - d2] * 0.18f else 0f)
                val mix = tanh(((dry * 0.55f + low * 0.48f + flg * 0.25f + rev) * 1.45).toDouble()).toFloat()
                pcm[i] = (mix.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
        }
        stop()
        val bufBytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(bufBytes).build()
        track.write(pcm, 0, pcm.size); activeTrack = track; track.play()
        return true
    }
}
