package com.pocketai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class OcrBox(val text: String, val cx: Float, val cy: Float)

object OcrHelper {
    private val exec = Executors.newSingleThreadExecutor()
    private val latRec by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    fun extractText(bitmap: Bitmap): String {
        val latch = CountDownLatch(1); var res = ""
        latRec.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener(exec) { res = it.text.trim(); latch.countDown() }
            .addOnFailureListener(exec) { latch.countDown() }
        latch.await(8, TimeUnit.SECONDS)
        return res
    }


    fun extractBoxes(bitmap: Bitmap): List<OcrBox> {
        val latch = CountDownLatch(1)
        val out = mutableListOf<OcrBox>()
        val w = bitmap.width.coerceAtLeast(1).toFloat()
        val h = bitmap.height.coerceAtLeast(1).toFloat()
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        rec.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { vt ->
                for (blk in vt.textBlocks) {
                    val b = blk.boundingBox ?: continue
                    val t = blk.text.replace("\n", " ").trim()
                    if (t.isNotBlank()) out.add(OcrBox(t, b.centerX() / w, b.centerY() / h))
                }
                latch.countDown()
            }
            .addOnFailureListener { latch.countDown() }
        latch.await(6, TimeUnit.SECONDS)
        runCatching { rec.close() }
        return out.take(40)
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
