package com.pocketai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SmpTurn(
    val seq: Int,
    val round: Int,
    val speaker: String,
    val msg: String,
    val learned: String = "",
    val consult: String = "",
    val fact: String = "",
    val status: String = "CONTINUE",
    val ts: Long = System.currentTimeMillis()
)

data class SmpState(
    val topic: String = "",
    val modelA: String = "local",
    val modelB: String = "gemini:gemini-4-hydrogen",
    val labelA: String = "Model A",
    val labelB: String = "Model B",
    val round: Int = 0,
    val lastSeq: Int = 0,
    val summary: String = "",
    val facts: List<String> = emptyList(),
    val pendingFacts: List<String> = emptyList(),
    val moves: List<String> = emptyList(),
    val lessons: List<String> = emptyList(),
    val openConsult: String = ""
)

object SmpProtocol {
    private const val LOG_NAME = "smp_log.jsonl"
    private const val STATE_NAME = "smp_state.json"

    private val STOP_WORDS = setOf(
        "the", "and", "for", "that", "this", "with", "you", "your", "are", "was",
        "were", "have", "has", "had", "not", "but", "from", "they", "will", "would",
        "could", "should", "about", "what", "when", "where", "which", "while", "into",
        "more", "than", "then", "also", "very", "just", "only", "like", "your", "none",
        "sir", "well", "okay", "sure", "let", "how", "why", "who", "can", "all"
    )

    fun logFile(ctx: Context): File = File(ctx.filesDir, LOG_NAME)
    fun stateFile(ctx: Context): File = File(ctx.filesDir, STATE_NAME)

    fun clearSession(ctx: Context) {
        runCatching { logFile(ctx).delete(); stateFile(ctx).delete() }
    }

    fun isHardEndState(msg: String): Boolean {
        return Regex("""(?i)\b(?:checkmate|stalemate|i resign|resigns|i concede|forfeit|match aborted|session is terminated|agreed draw|game over)\b""").containsMatchIn(msg)
    }

    fun hasSavedSession(ctx: Context): Boolean {
        val st = loadState(ctx) ?: return false
        return st.topic.isNotBlank() && st.lastSeq > 0
    }

    fun resetSession(ctx: Context, topic: String, modelA: String, modelB: String, labelA: String, labelB: String): SmpState {
        val st = SmpState(topic = topic, modelA = modelA, modelB = modelB, labelA = labelA, labelB = labelB)
        runCatching { logFile(ctx).writeText("") }
        saveStateAtomic(ctx, st)
        return st
    }

    fun saveStateAtomic(ctx: Context, state: SmpState) {
        runCatching {
            val target = stateFile(ctx)
            val tmp = File(ctx.filesDir, "$STATE_NAME.tmp")
            val jo = JSONObject()
                .put("topic", state.topic)
                .put("modelA", state.modelA)
                .put("modelB", state.modelB)
                .put("labelA", state.labelA)
                .put("labelB", state.labelB)
                .put("round", state.round)
                .put("lastSeq", state.lastSeq)
                .put("summary", state.summary)
                .put("openConsult", state.openConsult)
                .put("facts", JSONArray().apply { state.facts.forEach { put(it) } })
                .put("pendingFacts", JSONArray().apply { state.pendingFacts.forEach { put(it) } })
                .put("moves", JSONArray().apply { state.moves.forEach { put(it) } })
                .put("lessons", JSONArray().apply { state.lessons.forEach { put(it) } })
            tmp.writeText(jo.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(jo.toString())
                tmp.delete()
            }
        }
    }

    fun loadState(ctx: Context): SmpState? = runCatching {
        val f = stateFile(ctx)
        if (!f.exists()) return null
        val jo = JSONObject(f.readText())
        val factsArr = jo.optJSONArray("facts") ?: JSONArray()
        val pendArr = jo.optJSONArray("pendingFacts") ?: JSONArray()
        val movesArr = jo.optJSONArray("moves") ?: JSONArray()
        val lessonsArr = jo.optJSONArray("lessons") ?: JSONArray()
        SmpState(
            topic = jo.optString("topic", ""),
            modelA = jo.optString("modelA", "local"),
            modelB = jo.optString("modelB", "gemini:gemini-4-hydrogen"),
            labelA = jo.optString("labelA", "Model A"),
            labelB = jo.optString("labelB", "Model B"),
            round = jo.optInt("round", 0),
            lastSeq = jo.optInt("lastSeq", 0),
            summary = jo.optString("summary", ""),
            openConsult = jo.optString("openConsult", ""),
            facts = (0 until factsArr.length()).map { factsArr.getString(it) },
            pendingFacts = (0 until pendArr.length()).map { pendArr.getString(it) },
            moves = (0 until movesArr.length()).map { movesArr.getString(it) },
            lessons = (0 until lessonsArr.length()).map { lessonsArr.getString(it) }
        )
    }.getOrNull()

    fun appendLog(ctx: Context, turn: SmpTurn) {
        runCatching {
            val jo = JSONObject()
                .put("seq", turn.seq)
                .put("round", turn.round)
                .put("speaker", turn.speaker)
                .put("msg", turn.msg)
                .put("learned", turn.learned)
                .put("consult", turn.consult)
                .put("fact", turn.fact)
                .put("ts", turn.ts)
            logFile(ctx).appendText(jo.toString() + "\n")
        }
    }

    fun loadRecentTurns(ctx: Context, limit: Int = 6): List<SmpTurn> = runCatching {
        val f = logFile(ctx)
        if (!f.exists()) return emptyList()
        val buf = ArrayDeque<SmpTurn>(limit + 1)
        f.forEachLine { line ->
            if (line.isBlank()) return@forEachLine
            parseLogLine(line)?.let { t ->
                if (buf.size >= limit) buf.removeFirst()
                buf.addLast(t)
            }
        }
        buf.toList()
    }.getOrDefault(emptyList())

    private fun parseLogLine(line: String): SmpTurn? = runCatching {
        val jo = JSONObject(line)
        SmpTurn(
            seq = jo.optInt("seq", 0),
            round = jo.optInt("round", 0),
            speaker = jo.optString("speaker", ""),
            msg = jo.optString("msg", ""),
            learned = jo.optString("learned", ""),
            consult = jo.optString("consult", ""),
            fact = jo.optString("fact", ""),
            ts = jo.optLong("ts", 0L)
        )
    }.getOrNull()

    fun cleanPlain(text: String): String {
        return text
            .replace(Regex("""\\text\{([^}]*)\}"""), "$1")
            .replace(Regex("""\\dots\b"""), "...")
            .replace(Regex("""\$([^$]{1,40})\$"""), "$1")
            .replace(Regex("""(?i)\b(?:as you wish|very well|right away|of course),?\s*sir[.!,]?\s*"""), "")
            .replace(Regex("""(?i),\s*sir(?=\s*[.!?\n]|$)"""), "")
            .replace(Regex("""(?i)\bsir,\s*"""), "")
            .replace(Regex("""(?i)\b(?:STATUS|REPLY|REPLIES|MSG)\s*:\s*(?:CONTINUE|DONE|COMPLETE|HALT)?\s*"""), "")
            .replace(Regex(""" {2,}"""), " ")
            .replace(Regex("""[ \t]+\n"""), "\n")
            .trim()
    }

    private fun cleanField(v: String): String {
        val c = cleanPlain(v).trim().trim('"', '\'')
        if (c.equals("none", true) || c.equals("n/a", true) || c == "-" || c == "—") return ""
        if (c.length < 18 || c.split(Regex("\\s+")).size < 4) return ""
        return c.take(260)
    }

    fun parseTurn(raw: String, speaker: String, round: Int, seq: Int): SmpTurn {
        val cleaned = cleanPlain(raw)
        fun grab(label: String): String {
            val rx = Regex("""(?im)^\s*(?:\*\*)?$label(?:\*\*)?\s*:\s*(.+)$""")
            return rx.find(cleaned)?.groupValues?.get(1)?.trim().orEmpty()
        }
        val msgRaw = grab("MSG")
        val learned = cleanField(grab("LEARNED"))
        val consult = cleanField(grab("CONSULT"))
        val fact = cleanField(grab("FACT"))

        val msg = if (msgRaw.isNotBlank()) {
            msgRaw
        } else {
            cleaned.lines()
                .filterNot { Regex("""(?i)^\s*(?:\*\*)?(?:LEARNED|CONSULT|FACT)(?:\*\*)?\s*:""").containsMatchIn(it) }
                .joinToString(" ")
                .replace(Regex("""(?i)^\s*(?:\*\*)?MSG(?:\*\*)?\s*:\s*"""), "")
                .trim()
                .ifBlank { cleaned }
        }
        val statusRaw = grab("STATUS").uppercase()
        val status = if (statusRaw.startsWith("DONE") || statusRaw.startsWith("COMPLETE") || statusRaw.startsWith("HALT")) "DONE" else "CONTINUE"
        return SmpTurn(
            seq = seq,
            round = round,
            speaker = speaker,
            msg = msg.take(700),
            learned = learned,
            consult = consult,
            fact = fact,
            status = status
        )
    }

    private fun keywords(text: String): Set<String> =
        text.lowercase()
            .split(Regex("""\W+"""))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

    fun recallRelevant(ctx: Context, query: String, minExcludeSeq: Int, maxHits: Int = 2): List<SmpTurn> {
        val qWords = keywords(query)
        if (qWords.isEmpty()) return emptyList()
        val scored = mutableListOf<Pair<Int, SmpTurn>>()
        runCatching {
            val f = logFile(ctx)
            if (!f.exists()) return emptyList()
            f.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val t = parseLogLine(line) ?: return@forEachLine
                if (t.seq >= minExcludeSeq) return@forEachLine
                val overlap = keywords("${t.msg} ${t.fact} ${t.learned}").intersect(qWords).size
                if (overlap >= 2) scored.add(overlap to t)
            }
        }
        return scored.sortedByDescending { it.first }.take(maxHits).map { it.second }
    }

    fun isEcho(prev: String, cur: String): Boolean {
        val a = keywords(prev)
        val b = keywords(cur)
        if (a.size < 4 || b.size < 4) return false
        val inter = a.intersect(b).size.toFloat()
        val union = a.union(b).size.toFloat().coerceAtLeast(1f)
        return (inter / union) >= 0.58f
    }

    private val SAN_RX = Regex("""\b(?:O-O-O|O-O|[KQRBN][a-h]?[1-8]?x?[a-h][1-8](?:=[QRBN])?[+#]?|[a-h]x[a-h][1-8](?:=[QRBN])?[+#]?|[a-h][1-8](?:=[QRBN])?[+#]?)\b""")

    fun isChessTopic(topic: String): Boolean = topic.contains("chess", true)

    fun extractChessMove(msg: String): String {
        val m = SAN_RX.find(msg.take(80)) ?: SAN_RX.find(msg) ?: return ""
        return m.value
    }

    fun mergeTurnIntoState(state: SmpState, turn: SmpTurn, isTrustedSource: Boolean = true): SmpState {
        val factEntry = if (turn.fact.isNotBlank()) "[${turn.speaker}] ${turn.fact}" else ""
        val nextFacts: List<String>
        val nextPending: List<String>
        if (factEntry.isNotBlank()) {
            if (isTrustedSource) {
                nextFacts = if (state.facts.none { it.equals(factEntry, true) }) (state.facts + factEntry).takeLast(12) else state.facts
                nextPending = state.pendingFacts.takeLast(6)
            } else {
                nextFacts = state.facts
                nextPending = if (state.pendingFacts.none { it.equals(factEntry, true) }) (state.pendingFacts + factEntry).takeLast(6) else state.pendingFacts
            }
        } else {
            nextFacts = state.facts
            nextPending = if (isTrustedSource) emptyList() else state.pendingFacts
        }
        val cleanPrevMoves = state.moves.map { it.substringAfter(":").trim() }.filter { it.isNotBlank() }
        val move = if (isChessTopic(state.topic)) {
            val legal = ChessTracker.legalMoves(cleanPrevMoves)
            if (legal.isEmpty()) ""
            else {
                val cand = extractChessMove(turn.msg)
                val fromCand = legal.firstOrNull { it.replace(Regex("[+#!?]+$"), "").equals(cand.replace(Regex("[+#!?]+$"), ""), ignoreCase = true) }
                val fromScan = legal.firstOrNull { lm ->
                    val base = lm.replace(Regex("[+#!?]+$"), "")
                    Regex("\\b" + Regex.escape(base) + "\\b").containsMatchIn(turn.msg)
                }
                fromCand ?: fromScan ?: legal.first()
            }
        } else ""
        val nextMoves = if (move.isNotBlank()) (state.moves + "${turn.speaker.take(1)}:$move").takeLast(120) else state.moves

        val lessonEntry = if (turn.learned.isNotBlank()) "[${turn.speaker}] ${turn.learned}" else ""
        val nextLessons = if (lessonEntry.isNotBlank() && state.lessons.none { it.equals(lessonEntry, true) }) {
            (state.lessons + lessonEntry).takeLast(12)
        } else state.lessons

        return state.copy(
            round = maxOf(state.round, turn.round),
            lastSeq = maxOf(state.lastSeq, turn.seq),
            facts = nextFacts,
            pendingFacts = nextPending,
            moves = nextMoves,
            lessons = nextLessons,
            openConsult = turn.consult
        )
    }

    fun buildTurnPrompt(
        state: SmpState,
        recent: List<SmpTurn>,
        recalled: List<SmpTurn>,
        curLbl: String,
        otherLbl: String,
        isOpening: Boolean,
        antiLoop: Boolean,
        webSnippet: String = "",
        compactLocal: Boolean = false,
        workspaceContext: String = ""
    ): String {
        if (compactLocal) {
            val cb = StringBuilder()
            cb.append("ROLE: $curLbl (partner: $otherLbl)\n")
            cb.append("TOPIC: ${state.topic}\n")
            if (isChessTopic(state.topic)) {
                val cm = state.moves.map { it.substringAfter(":").trim() }.filter { it.isNotBlank() }
                val side = ChessTracker.sideToMove(cm)
                val legal = ChessTracker.legalMoves(cm)
                val last = cm.lastOrNull() ?: "(start)"
                val shown = legal.take(28).joinToString(", ")
                return "YOU ARE: $side\nLAST MOVE: $last\nLEGAL MOVES: $shown\nReply with ONLY one move from LEGAL MOVES. Example: ${legal.firstOrNull() ?: "e4"}"
            }
            if (workspaceContext.isNotBlank() && !isChessTopic(state.topic)) cb.append(workspaceContext).append("\n")
            if (state.facts.isNotEmpty()) cb.append("FACTS:\n").append(state.facts.takeLast(3).joinToString("\n") { "- $it" }).append("\n")
            if (state.openConsult.isNotBlank() && !isOpening) cb.append("QUESTION: ${state.openConsult}\n")
            if (webSnippet.isNotBlank()) cb.append("WEB: ${webSnippet.take(280)}\n")
            val last2 = recent.takeLast(2)
            if (last2.isNotEmpty()) cb.append("RECENT:\n").append(last2.joinToString("\n") { "${it.speaker}: ${it.msg.take(220)}" }).append("\n")
            if (antiLoop) cb.append("WARNING: Do NOT repeat your last message. Give a new move/point.\n")
            cb.append("FORMAT (plain text, no Sir, no LaTeX):\nMSG: <1-3 short sentences>\nFACT: <1 short fact or none>\nSTATUS: CONTINUE")
            return cb.toString()
        }
        val sb = StringBuilder()
        sb.append("SMP v1 Protocol — You are $curLbl talking autonomously with $otherLbl.\n")
        sb.append("Topic: ${state.topic}\n")
        sb.append("STRICT ROLE LOCK: You are ONLY $curLbl. Never speak or act as $otherLbl.\n")
        sb.append("STYLE: Direct, concise AI-to-AI peer tone. Never say 'Sir', 'As you wish', 'Your move', or 'Ready when you are'.\n")
        if (state.topic.contains("chess", true)) {
            sb.append("CHESS RULE: Start MSG with ONE legal standard algebraic move (e.g. '1. e4', '1... e5', '2. Nf3', 'O-O'). Never invent non-existent moves or repeat a plan without playing a concrete square move.\n")
        }
        if (isOpening) sb.append("Jump straight in with a concrete opening move or point—do NOT say 'Ready when you are' or 'Your move'.\n")
        if (workspaceContext.isNotBlank() && !isChessTopic(state.topic)) sb.append("\n").append(workspaceContext).append("\n")
        if (state.summary.isNotBlank()) sb.append("\n[MEMORY SUMMARY]\n${state.summary}\n")
        if (isChessTopic(state.topic)) {
            val cm = state.moves.map { it.substringAfter(":").trim() }.filter { it.isNotBlank() }
            if (state.moves.isNotEmpty()) sb.append("\n[MOVE LIST]\n").append(state.moves.joinToString(" ")).append("\n")
            sb.append("\n[CHESS BOARD & LEGAL MOVES]\n").append(ChessTracker.promptBlock(cm, maxList = 40)).append("\n")
        }
        if (state.facts.isNotEmpty()) sb.append("\n[VERIFIED FACTS]\n").append(state.facts.joinToString("\n") { "- $it" }).append("\n")
        if (state.pendingFacts.isNotEmpty()) sb.append("\n[UNVERIFIED CLAIMS — verify or correct]\n").append(state.pendingFacts.joinToString("\n") { "- $it" }).append("\n")
        if (state.lessons.isNotEmpty()) sb.append("\n[SHARED LESSONS LEARNED]\n").append(state.lessons.takeLast(6).joinToString("\n") { "- $it" }).append("\n")
        if (recalled.isNotEmpty()) sb.append("\n[RECALLED FROM ARCHIVE]\n").append(recalled.joinToString("\n") { "[R${it.round}] ${it.speaker}: ${it.msg.take(220)}" }).append("\n")
        if (recent.isNotEmpty()) sb.append("\n[RECENT TURNS]\n").append(recent.joinToString("\n") { "[R${it.round}] ${it.speaker}: ${it.msg}" }).append("\n")
        if (state.openConsult.isNotBlank() && !isOpening) sb.append("\n[PENDING QUESTION FROM $otherLbl]\n${state.openConsult}\n")
        if (webSnippet.isNotBlank()) sb.append("\n[LIVE WEB RESEARCH]\n$webSnippet\n")
        if (antiLoop) sb.append("\nWARNING: Do NOT repeat your previous message. Advance with a brand-new point, move, or answer.\n")

        sb.append(
            "\nReply using ONLY these 4 plain-text lines (no LaTeX, no $, no markdown fences):\n" +
            "MSG: <your direct reply in 2-4 crisp sentences>\n" +
            "LEARNED: <1 new thing you learned from $otherLbl, or none>\n" +
            "CONSULT: <1 sharp question to ask $otherLbl, or none>\n" +
            "FACT: <1 agreed fact/exact state update, or none>\n" +
            "STATUS: <DONE only if the topic goal is completely finished (e.g. checkmate/draw/consensus reached), else CONTINUE>"
        )
        return sb.toString()
    }

    fun buildSummaryPrompt(state: SmpState, latestPair: List<SmpTurn>): String {
        val pairTxt = latestPair.joinToString("\n") { "[R${it.round}] ${it.speaker}: ${it.msg}" }
        return "Compress this into a dense plain-text state summary (max 110 words). Keep the EXACT roles from the topic verbatim — never swap sides or colors. Topic: ${state.topic}. Models: ${state.labelA} vs ${state.labelB}. Record only concrete moves/decisions and current status. No LaTeX.\n" +
            "Previous summary: ${state.summary.ifBlank { "(none)" }}\n" +
            "Latest round:\n$pairTxt"
    }

    fun formatChatBubble(turn: SmpTurn): String = buildString {
        append(turn.msg)
        if (turn.learned.isNotBlank()) append("\n\n• Learned: ${turn.learned}")
        if (turn.consult.isNotBlank()) append("\n• Consult: ${turn.consult}")
        if (turn.fact.isNotBlank()) append("\n• Fact: ${turn.fact}")
    }

    fun exportTranscript(ctx: Context): String {
        val st = loadState(ctx) ?: return "No SMP session saved yet."
        val sb = StringBuilder()
        sb.append("=== D-Cyph3r SMP v1 Transcript ===\n")
        sb.append("Topic: ${st.topic}\nModels: ${st.labelA} vs ${st.labelB}\nRounds: ${st.round} | Turns: ${st.lastSeq}\n\n")
        if (st.summary.isNotBlank()) sb.append("SUMMARY:\n${st.summary}\n\n")
        if (st.moves.isNotEmpty()) sb.append("MOVE LIST:\n").append(st.moves.joinToString(" ")).append("\n\n")
        if (st.facts.isNotEmpty()) sb.append("VERIFIED FACTS:\n").append(st.facts.joinToString("\n") { "- $it" }).append("\n\n")
        if (st.pendingFacts.isNotEmpty()) sb.append("UNVERIFIED CLAIMS:\n").append(st.pendingFacts.joinToString("\n") { "- $it" }).append("\n\n")
        if (st.lessons.isNotEmpty()) sb.append("LESSONS LEARNED:\n").append(st.lessons.joinToString("\n") { "- $it" }).append("\n\n")
        sb.append("FULL LOG:\n")
        val f = logFile(ctx)
        if (f.exists()) {
            f.forEachLine { line ->
                parseLogLine(line)?.let { t ->
                    sb.append("[R${t.round} #${t.seq}] ${t.speaker}: ${t.msg}\n")
                    if (t.learned.isNotBlank()) sb.append("   Learned: ${t.learned}\n")
                    if (t.consult.isNotBlank()) sb.append("   Consult: ${t.consult}\n")
                    if (t.fact.isNotBlank()) sb.append("   Fact: ${t.fact}\n")
                }
            }
        }
        return sb.toString()
    }
}
