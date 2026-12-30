package com.pocketai.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object SharedWorkspace {
    private const val PREFS = "shared_workspace_prefs"
    private const val KEY_ACTIVE = "active_ws"
    private const val DEFAULT_WS = "default"

    private fun slugify(raw: String): String =
        raw.lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(32)
            .ifBlank { DEFAULT_WS }

    private fun rootDir(ctx: Context): File = File(ctx.filesDir, "workspaces").apply { mkdirs() }

    fun activeName(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, DEFAULT_WS)
            ?.ifBlank { DEFAULT_WS } ?: DEFAULT_WS

    fun setActive(ctx: Context, name: String): String {
        val slug = slugify(name)
        wsDir(ctx, slug)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACTIVE, slug).apply()
        return slug
    }

    private fun wsDir(ctx: Context, slug: String = activeName(ctx)): File {
        val d = File(rootDir(ctx), slug).apply { mkdirs() }
        File(d, "docs").mkdirs()
        return d
    }

    fun listWorkspaces(ctx: Context): List<String> =
        rootDir(ctx).listFiles()?.filter { it.isDirectory }?.map { it.name }?.sorted().orEmpty()

    fun setPlan(ctx: Context, text: String) {
        File(wsDir(ctx), "plan.md").writeText(text.trim() + "\n")
    }

    fun appendPlanItem(ctx: Context, item: String) {
        val clean = item.trim().removePrefix("- [ ]").removePrefix("-").trim()
        if (clean.isEmpty()) return
        File(wsDir(ctx), "plan.md").appendText("- [ ] $clean\n")
    }

    fun readPlan(ctx: Context): String =
        runCatching { File(wsDir(ctx), "plan.md").takeIf { it.exists() }?.readText()?.trim().orEmpty() }.getOrDefault("")

    fun saveDoc(ctx: Context, title: String, content: String): String {
        val name = "${slugify(title)}.txt"
        File(File(wsDir(ctx), "docs"), name).writeText(content.trim() + "\n")
        return name
    }

    fun listDocs(ctx: Context): List<String> =
        File(wsDir(ctx), "docs").listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()

    fun readDoc(ctx: Context, title: String): String {
        val docs = File(wsDir(ctx), "docs")
        val exact = File(docs, "${slugify(title)}.txt")
        val target = if (exact.exists()) exact else docs.listFiles()?.firstOrNull { it.name.contains(slugify(title), true) }
        return target?.takeIf { it.exists() }?.readText()?.trim().orEmpty()
    }

    fun appendChat(ctx: Context, speaker: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        runCatching {
            File(wsDir(ctx), "chat.txt").appendText("[$ts] ${speaker.uppercase(Locale.getDefault())}: $clean\n")
        }
    }

    fun appendMisc(ctx: Context, note: String) {
        val clean = note.trim()
        if (clean.isEmpty()) return
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        runCatching {
            File(wsDir(ctx), "misc.md").appendText("- [$ts] $clean\n")
        }
    }

    fun readMisc(ctx: Context): String =
        runCatching { File(wsDir(ctx), "misc.md").takeIf { it.exists() }?.readText()?.trim().orEmpty() }.getOrDefault("")

    fun readChatTail(ctx: Context, maxLines: Int = 20): String = runCatching {
        val f = File(wsDir(ctx), "chat.txt")
        if (!f.exists()) "" else f.readLines().takeLast(maxLines).joinToString("\n")
    }.getOrDefault("")

    fun buildContext(ctx: Context, compactLocal: Boolean): String {
        val name = activeName(ctx)
        val plan = readPlan(ctx)
        val docs = listDocs(ctx)
        val misc = readMisc(ctx)
        if (plan.isEmpty() && docs.isEmpty() && misc.isEmpty()) return ""

        if (compactLocal) {
            val cb = StringBuilder()
            cb.append("WORKSPACE: $name\n")
            if (plan.isNotEmpty()) cb.append("PLAN: ").append(plan.lines().take(5).joinToString(" | ").take(260)).append("\n")
            if (docs.isNotEmpty()) cb.append("DOCS: ").append(docs.take(5).joinToString(", ")).append("\n")
            if (misc.isNotEmpty()) cb.append("NOTES: ").append(misc.lines().takeLast(3).joinToString(" | ").take(200)).append("\n")
            return cb.toString().trim()
        }

        val sb = StringBuilder()
        sb.append("[SHARED WORKSPACE: $name]\n")
        if (plan.isNotEmpty()) sb.append("Plan:\n").append(plan.take(800)).append("\n")
        if (docs.isNotEmpty()) {
            sb.append("Documents (${docs.size}): ${docs.joinToString(", ")}\n")
            docs.take(2).forEach { d ->
                val txt = runCatching { File(File(wsDir(ctx), "docs"), d).readText().trim().take(450) }.getOrDefault("")
                if (txt.isNotEmpty()) sb.append("- $d: $txt\n")
            }
        }
        if (misc.isNotEmpty()) sb.append("Misc/Notes:\n").append(misc.lines().takeLast(8).joinToString("\n").take(600)).append("\n")
        return sb.toString().trim()
    }

    fun summary(ctx: Context): String {
        val name = activeName(ctx)
        val all = listWorkspaces(ctx).ifEmpty { listOf(name) }
        val planLines = readPlan(ctx).lines().count { it.isNotBlank() }
        val docList = listDocs(ctx)
        val miscLines = readMisc(ctx).lines().count { it.isNotBlank() }
        val chatLines = runCatching { File(wsDir(ctx), "chat.txt").takeIf { it.exists() }?.readLines()?.size ?: 0 }.getOrDefault(0)
        return buildString {
            appendLine("Active Workspace: $name")
            appendLine("All Workspaces: ${all.joinToString(", ")}")
            appendLine("Plan items: $planLines | Docs: ${docList.size} | Notes: $miscLines | Chat lines: $chatLines")
            if (docList.isNotEmpty()) appendLine("Doc files: ${docList.joinToString(", ")}")
        }.trim()
    }

    fun exportBundleToDownloads(ctx: Context): String {
        val name = activeName(ctx)
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val content = buildString {
            appendLine("# D-Cyph3r Workspace: $name")
            appendLine("Exported: $now")
            appendLine()
            appendLine("## Plan")
            appendLine(readPlan(ctx).ifBlank { "(empty)" })
            appendLine()
            appendLine("## Documents")
            val docs = listDocs(ctx)
            if (docs.isEmpty()) appendLine("(none)")
            else docs.forEach { d ->
                val txt = runCatching { File(File(wsDir(ctx), "docs"), d).readText().trim() }.getOrDefault("")
                appendLine("### $d")
                appendLine(txt)
                appendLine()
            }
            appendLine("## Misc / Notes")
            appendLine(readMisc(ctx).ifBlank { "(none)" })
            appendLine()
            appendLine("## Recent Chat")
            appendLine(readChatTail(ctx, 80).ifBlank { "(none)" })
        }
        val ts = System.currentTimeMillis() / 1000L
        return DeviceFileHelper.saveTextToDownloads(ctx, "ws_${name}_${ts}.md", content, "text/markdown")
    }
}
