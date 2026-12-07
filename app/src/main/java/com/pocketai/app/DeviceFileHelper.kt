package com.pocketai.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object DeviceFileHelper {
    fun markdownTableToCsv(raw: String): String {
        val rows = raw.lines().map { it.trim() }.filter { it.startsWith("|") && it.endsWith("|") && !it.replace("|", "").replace("-", "").replace(":", "").isBlank() }
        if (rows.isEmpty()) return raw.lines().filter { it.isNotBlank() }.joinToString("\n") { "\"${it.replace("\"", "\"\"")}\"" }
        return rows.joinToString("\n") { row ->
            row.trim('|').split("|").joinToString(",") { cell -> "\"${cell.trim().replace("\"", "\"\"")}\"" }
        }
    }

    fun saveTextToDownloads(ctx: Context, fileName: String, content: String, mime: String): String = runCatching {
        val cleanName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/D-Cyph3r")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: return "Failed to create file"
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "D-Cyph3r").apply { mkdirs() }
            File(dir, cleanName).writeText(content)
        }
        "Saved to Downloads/D-Cyph3r/$cleanName"
    }.getOrElse { "Export failed: ${it.message}" }

    fun savePdfToDownloads(ctx: Context, fileName: String, title: String, body: String): String = runCatching {
        val cleanName = (if (fileName.endsWith(".pdf", true)) fileName else "$fileName.pdf").replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val doc = PdfDocument()
        val titleP = Paint().apply { color = Color.BLACK; textSize = 16f; isFakeBoldText = true; isAntiAlias = true }
        val bodyP = Paint().apply { color = Color.DKGRAY; textSize = 11f; isAntiAlias = true }
        val wrapped = mutableListOf<String>()
        for (p in body.lines()) {
            if (p.length <= 78) wrapped.add(p) else p.chunked(78).forEach { wrapped.add(it) }
        }
        var idx = 0; var pageNum = 1
        while (idx < wrapped.size || pageNum == 1) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum++).create())
            val c = page.canvas
            var y = 52f
            if (pageNum == 2) { c.drawText(title.take(60), 42f, y, titleP); y += 26f }
            while (idx < wrapped.size && y < 795f) { c.drawText(wrapped[idx++], 42f, y, bodyP); y += 16f }
            doc.finishPage(page)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/D-Cyph3r")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: return "Failed to create PDF"
            ctx.contentResolver.openOutputStream(uri)?.use { doc.writeTo(it) }
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "D-Cyph3r").apply { mkdirs() }
            File(dir, cleanName).outputStream().use { doc.writeTo(it) }
        }
        doc.close()
        "Saved PDF to Downloads/D-Cyph3r/$cleanName"
    }.getOrElse { "PDF export failed: ${it.message}" }

    fun listDownloads(ctx: Context, query: String = ""): List<String> = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val out = mutableListOf<String>()
        val proj = arrayOf(MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE)
        ctx.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Downloads.DATE_MODIFIED} DESC")?.use { c ->
            while (c.moveToNext() && out.size < 15) {
                val nm = c.getString(0) ?: continue
                if (query.isBlank() || nm.contains(query, true)) {
                    val kb = c.getLong(1) / 1024L
                    out.add("$nm (${if (kb >= 1024) "${kb / 1024} MB" else "$kb KB"})")
                }
            }
        }
        out
    }.getOrDefault(emptyList())

    fun readDownloadText(ctx: Context, query: String): String = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Requires Android 10+"
        val proj = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME)
        ctx.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, null, null, "${MediaStore.Downloads.DATE_MODIFIED} DESC")?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0); val nm = c.getString(1) ?: continue
                if (nm.contains(query, true)) {
                    val uri = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    val txt = KnowledgeHelper.extractDocText(ctx, uri, nm)
                    return if (txt.isNotBlank()) "[$nm]\n${txt.take(2000)}" else "Found $nm (no readable text)"
                }
            }
        }
        "No file matching '$query' in Downloads"
    }.getOrElse { "Read error: ${it.message}" }
}
