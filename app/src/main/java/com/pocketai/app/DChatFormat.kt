package com.pocketai.app

import org.json.JSONArray
import org.json.JSONObject

data class DChatMessage(val role: String, val text: String)

data class DChatBundle(
    val title: String = "Imported Chat",
    val source: String = "gemini",
    val messages: List<DChatMessage> = emptyList()
)

object DChatFormat {
    private val ROLE_RX = Regex("""(?im)^\s*(?:\*\*)?(You|User|Human|Me|Gemini|Assistant|Model|Cloud(?:\s*\([^)]*\))?|Ultron)(?:\*\*)?\s*:\s*(.*)$""")

    fun normalizeRole(raw: String): String {
        val r = raw.trim().lowercase()
        return when {
            r in setOf("you", "user", "human", "me") -> "You"
            r.startsWith("cloud") -> raw.trim()
            r.startsWith("gemini") -> "Cloud (Gemini)"
            else -> "Assistant"
        }
    }

    fun parse(raw: String): DChatBundle? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        // 1. Try strict dchat/v1 JSON
        if (trimmed.startsWith("{")) {
            val parsed = runCatching {
                val jo = JSONObject(trimmed)
                val arr = jo.optJSONArray("messages") ?: return@runCatching null
                val msgs = mutableListOf<DChatMessage>()
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val txt = m.optString("text", "").trim()
                    if (txt.isNotBlank()) msgs.add(DChatMessage(normalizeRole(m.optString("role", "You")), txt))
                }
                if (msgs.isEmpty()) null else DChatBundle(
                    title = jo.optString("title", "Imported Chat").ifBlank { "Imported Chat" },
                    source = jo.optString("source", "gemini").ifBlank { "gemini" },
                    messages = msgs
                )
            }.getOrNull()
            if (parsed != null) return parsed
        }

        // 2. Try === DCHAT v1 === or plain role-prefixed transcript (You: / Gemini: / Assistant:)
        var title = "Imported Gemini Chat"
        val msgs = mutableListOf<DChatMessage>()
        var curRole: String? = null
        val curBuf = StringBuilder()

        fun flush() {
            val r = curRole ?: return
            val t = curBuf.toString().trim()
            if (t.isNotBlank()) msgs.add(DChatMessage(r, t))
            curRole = null
            curBuf.setLength(0)
        }

        for (line in trimmed.lines()) {
            if (line.trim().startsWith("=== DCHAT", ignoreCase = true)) continue
            if (line.trim().startsWith("Title:", ignoreCase = true) && msgs.isEmpty() && curRole == null) {
                title = line.substringAfter(":").trim().ifBlank { title }
                continue
            }
            val m = ROLE_RX.matchEntire(line)
            if (m != null) {
                flush()
                curRole = normalizeRole(m.groupValues[1])
                curBuf.append(m.groupValues[2])
            } else if (curRole != null) {
                if (curBuf.isNotEmpty()) curBuf.append("\n")
                curBuf.append(line)
            }
        }
        flush()

        return if (msgs.isNotEmpty()) DChatBundle(title = title, source = "gemini", messages = msgs) else null
    }

    fun toJson(title: String, messages: List<ChatMessage>): String {
        val arr = JSONArray()
        for (m in messages) {
            if (m.role == "Tool" || m.text.isBlank()) continue
            arr.put(JSONObject().put("role", m.role).put("text", m.text))
        }
        return JSONObject()
            .put("format", "dchat/v1")
            .put("title", title.ifBlank { "D-Cyph3r Chat" })
            .put("source", "d-cyph3r")
            .put("exportedAt", System.currentTimeMillis())
            .put("messages", arr)
            .toString(2)
    }

    fun toReadableText(title: String, messages: List<ChatMessage>): String = buildString {
        append("=== DCHAT v1 ===\n")
        append("Title: ").append(title.ifBlank { "D-Cyph3r Chat" }).append("\n\n")
        for (m in messages) {
            if (m.role == "Tool" || m.text.isBlank()) continue
            append(m.role).append(": ").append(m.text.trim()).append("\n\n")
        }
    }
}
