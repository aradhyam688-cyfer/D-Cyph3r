package com.pocketai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object OcrHelper {
    private val cbExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun layoutLines(vt: com.google.mlkit.vision.text.Text): String {
        val lines = vt.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }
        if (lines.isEmpty()) return vt.text.trim()
        val sorted = lines.sortedBy { it.boundingBox!!.top }
        val rows = mutableListOf<MutableList<com.google.mlkit.vision.text.Text.Line>>()
        for (ln in sorted) {
            val b = ln.boundingBox!!
            val row = rows.lastOrNull()
            val ref = row?.firstOrNull()?.boundingBox
            if (row != null && ref != null && kotlin.math.abs(b.centerY() - ref.centerY()) <= (ref.height().coerceAtLeast(18) * 0.65f)) row.add(ln)
            else rows.add(mutableListOf(ln))
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.boundingBox!!.left }.joinToString(" | ") { it.text.trim() } }.trim()
    }

    private fun bestOrientation(recognizer: com.google.mlkit.vision.text.TextRecognizer, bitmap: Bitmap, vt0: com.google.mlkit.vision.text.Text): String {
        val lines0 = vt0.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }
        val vertCount = lines0.count { val b = it.boundingBox!!; b.height() > b.width() * 1.15f }
        if (lines0.isNotEmpty() && vertCount <= lines0.size * 0.35f) return layoutLines(vt0)
        var best = layoutLines(vt0); var bestScore = lines0.sumOf { it.text.length }
        for (deg in listOf(270, 90)) {
            val l = CountDownLatch(1); var vtR: com.google.mlkit.vision.text.Text? = null
            recognizer.process(InputImage.fromBitmap(bitmap, deg)).addOnSuccessListener(cbExec) { vtR = it; l.countDown() }.addOnFailureListener(cbExec) { l.countDown() }
            l.await(6, TimeUnit.SECONDS)
            vtR?.let { vt ->
                val ls = vt.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }
                val horiz = ls.count { val b = it.boundingBox!!; b.width() >= b.height() }
                val sc = horiz * 10 + ls.sumOf { it.text.length }
                if (sc > bestScore) { bestScore = sc; best = layoutLines(vt) }
            }
        }
        return best
    }

    fun extractText(bitmap: Bitmap): String {
        val latch = CountDownLatch(1)
        var result = ""
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener(cbExec) { visionText -> result = bestOrientation(recognizer, bitmap, visionText); latch.countDown() }
            .addOnFailureListener(cbExec) { latch.countDown() }
        latch.await(8, TimeUnit.SECONDS)
        runCatching { recognizer.close() }
        if (result.length < 40 || result.count { it.code > 127 } > 0) {
            val l2 = CountDownLatch(1); var r2 = ""
            val rec2 = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
            rec2.process(InputImage.fromBitmap(bitmap, 0)).addOnSuccessListener(cbExec) { r2 = bestOrientation(rec2, bitmap, it); l2.countDown() }.addOnFailureListener(cbExec) { l2.countDown() }
            l2.await(8, TimeUnit.SECONDS); runCatching { rec2.close() }
            if (r2.length > result.length) result = r2
        }
        return result
    }

    fun downscaleImageToTempFile(context: Context, uri: Uri, maxDim: Int): File? = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
        val scale = minOf(1f, maxDim.toFloat() / maxOf(raw.width, raw.height).coerceAtLeast(1))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true) else raw
        val out = File(context.cacheDir, "vision_input.jpg")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        out
    }.getOrNull()

    fun extractTextFromUri(context: Context, uri: Uri): String = runCatching {
        val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return ""
        extractText(bmp)
    }.getOrDefault("")
}
