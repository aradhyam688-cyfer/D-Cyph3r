package com.pocketai.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ConvoRecorder {
    private const val PREFS = "convo_recorder_prefs"
    private const val KEY_ON = "recording_enabled"
    private const val FILE_NAME = "convo_monitor.txt"

    private fun logFile(ctx: Context): File = File(ctx.filesDir, FILE_NAME)

    fun isRecording(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    fun setRecording(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, enabled).apply()
    }

    fun record(ctx: Context, speaker: String, text: String) {
        if (!isRecording(ctx)) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        runCatching {
            val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            val tag = speaker.uppercase(Locale.getDefault())
            logFile(ctx).appendText("[$ts] $tag:\n$clean\n\n")
        }
    }

    fun entryCount(ctx: Context): Int = runCatching {
        val f = logFile(ctx)
        if (!f.exists()) 0 else Regex("""^\[\d{2}:\d{2}:\d{2}\] [A-Z_]+:$""", RegexOption.MULTILINE).findAll(f.readText()).count()
    }.getOrDefault(0)

    fun compileDialogueText(ctx: Context, title: String = "D-Cyph3r Monitor"): String {
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val body = runCatching { logFile(ctx).takeIf { it.exists() }?.readText()?.trim().orEmpty() }.getOrDefault("")
        return buildString {
            appendLine("=== D-Cyph3r Conversation Monitor ===")
            appendLine("Title: $title")
            appendLine("Exported: $now")
            appendLine("Entries: ${entryCount(ctx)}")
            appendLine("=====================================")
            appendLine()
            if (body.isEmpty()) appendLine("(No recorded turns yet.)") else appendLine(body)
        }
    }

    fun exportToDownloads(ctx: Context, title: String = "D-Cyph3r Monitor"): String {
        val slug = title.lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(24)
            .ifBlank { "convo" }
        val ts = System.currentTimeMillis() / 1000L
        val fileName = "convo_${slug}_${ts}.txt"
        val content = compileDialogueText(ctx, title)
        return DeviceFileHelper.saveTextToDownloads(ctx, fileName, content, "text/plain")
    }

    fun clear(ctx: Context) {
        runCatching { logFile(ctx).delete() }
    }
}
