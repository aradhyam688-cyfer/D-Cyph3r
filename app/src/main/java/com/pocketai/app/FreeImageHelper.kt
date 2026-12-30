package com.pocketai.app

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object FreeImageHelper {
    data class ImgResult(val ok: Boolean, val fileName: String = "", val uri: String = "", val error: String = "")

    fun generateAndSave(ctx: Context, prompt: String): ImgResult = runCatching {
        val clean = prompt.trim()
        if (clean.isEmpty()) return ImgResult(false, error = "Empty image prompt.")
        val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        val seed = (System.currentTimeMillis() % 999999L).toInt()
        val urlStr = "https://image.pollinations.ai/prompt/$encoded?width=768&height=768&nologo=true&seed=$seed"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 45000
            setRequestProperty("User-Agent", "D-Cyph3r/1.0")
        }
        val code = conn.responseCode
        if (code == 402 || code == 429 || code == 503) {
            return ImgResult(false, error = "Free endpoint rate-limited (HTTP $code). Wait ~45 seconds and try again.")
        }
        if (code !in 200..299) {
            return ImgResult(false, error = "Image request failed (HTTP $code).")
        }
        val bytes = conn.inputStream.use { it.readBytes() }
        conn.disconnect()
        if (bytes.size < 1024) {
            return ImgResult(false, error = "Image response was too small or invalid.")
        }
        val slug = clean.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(24).ifBlank { "image" }
        val fileName = "dcyph3r_${slug}_${System.currentTimeMillis() / 1000L}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val vals = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, vals)
                ?: return ImgResult(false, error = "Could not create file in Downloads.")
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            ImgResult(true, fileName = fileName, uri = uri.toString())
        } else {
            val f = File(ctx.filesDir, fileName)
            f.writeBytes(bytes)
            ImgResult(true, fileName = fileName, uri = f.toURI().toString())
        }
    }.getOrElse { ImgResult(false, error = it.message ?: "Image generation error.") }
}
