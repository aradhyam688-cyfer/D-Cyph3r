package com.pocketai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor

object KnowledgeHelper {
    fun extractDocText(context: Context, uri: Uri, name: String): String {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        val isPdfBytes = runCatching { context.contentResolver.openInputStream(uri)?.use { val b = ByteArray(4); it.read(b) == 4 && String(b) == "%PDF" } }.getOrDefault(false)
        if (mime.contains("pdf", true) || name.lowercase().endsWith(".pdf") || isPdfBytes == true) {
            return runCatching {
                val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return ""
                val renderer = PdfRenderer(pfd)
                val sb = StringBuilder()
                val pages = minOf(renderer.pageCount, 25)
                for (i in 0 until pages) {
                    val page = renderer.openPage(i)
                    val bmp = Bitmap.createBitmap((page.width * 1.5f).toInt().coerceAtLeast(400), (page.height * 1.5f).toInt().coerceAtLeast(400), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    val txt = OcrHelper.extractText(bmp)
                    bmp.recycle()
                    if (txt.isNotBlank()) sb.append(txt).append("\n")
                }
                renderer.close(); pfd.close()
                sb.toString().trim()
            }.getOrDefault("")
        }
        return runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "" }.getOrDefault("")
    }

    fun analyzeDoc(name: String, text: String): String {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        val dates = Regex("""\b(?:\d{1,2}[./-]\d{1,2}[./-]\d{2,4}|\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*(?:\s+\d{2,4})?)\b""", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.value }.distinct().take(8).toList()
        val nums = Regex("""\b(?:No\.?|Letter|Ref|Code|ID)[:\s#-]*[A-Z0-9/-]{3,}""", RegexOption.IGNORE_CASE)
            .findAll(text).map { it.value.trim() }.distinct().take(6).toList()
        return buildString {
            append("Document: $name | $words words | ${text.length} chars")
            if (dates.isNotEmpty()) append("\nDates: ${dates.joinToString(", ")}")
            if (nums.isNotEmpty()) append("\nRefs/IDs: ${nums.joinToString(", ")}")
        }
    }

    fun chunkText(docName: String, text: String, size: Int = 380): List<KnowledgeChunkEntity> {
        val clean = text.replace(Regex("[ \\t]+"), " ").trim()
        if (clean.isBlank()) return emptyList()
        val out = mutableListOf<KnowledgeChunkEntity>()
        var i = 0
        while (i < clean.length) {
            val end = (i + size).coerceAtMost(clean.length)
            out.add(KnowledgeChunkEntity(docName = docName, content = clean.substring(i, end)))
            i += (size - 60).coerceAtLeast(100)
        }
        return out
    }

    fun searchTopChunks(query: String, all: List<KnowledgeChunkEntity>, k: Int = 3): List<KnowledgeChunkEntity> {
        val tokens = query.lowercase().split(Regex("\\W+")).filter { it.length >= 3 || it.all { c -> c.isDigit() } }.toSet()
        val chNum = Regex("""(?i)\b(?:chapter|ch)\s*[-:]?\s*(\d+)\b""").find(query)?.groupValues?.get(1)
        if (tokens.isEmpty() || all.isEmpty()) return emptyList()
        return all.map { ch ->
            val low = ch.content.lowercase()
            var score = tokens.count { Regex("\\b" + Regex.escape(it) + "\\b").containsMatchIn(low) }
            if (chNum != null && Regex("""(?i)\b(?:chapter|ch)\s*[-:]?\s*$chNum\b""").containsMatchIn(low)) score += 6
            ch to score
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(k).map { it.first }
    }
}
