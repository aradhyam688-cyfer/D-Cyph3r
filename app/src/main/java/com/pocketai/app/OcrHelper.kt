package com.pocketai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object OcrHelper {
    private val exec = Executors.newSingleThreadExecutor()
    private fun runRec(bmp: Bitmap, dev: Boolean): String {
        val latch = CountDownLatch(1); var res = ""
        val rec = TextRecognition.getClient(if (dev) DevanagariTextRecognizerOptions.Builder().build() else TextRecognizerOptions.DEFAULT_OPTIONS)
        rec.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener(exec) { res = it.text.trim(); latch.countDown() }
            .addOnFailureListener(exec) { latch.countDown() }
        latch.await(8, TimeUnit.SECONDS); runCatching { rec.close() }
        return res
    }
    fun extractText(bitmap: Bitmap): String {
        val lat = runRec(bitmap, false)
        val dev = if (lat.length < 40 || Regex("[\u0900-\u097F]").containsMatchIn(lat)) runRec(bitmap, true) else ""
        return if (dev.length > lat.length) dev else lat
    }
    fun downscaleImageToTempFile(context: Context, uri: Uri, maxDim: Int): File? = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
        val scale = minOf(1f, maxDim.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true) else raw
        File(context.cacheDir, "vision_input.jpg").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
    }.getOrNull()
    fun extractTextFromUri(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }?.let { extractText(it) } ?: ""
    }.getOrDefault("")
}
