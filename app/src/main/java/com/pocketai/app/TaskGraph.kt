package com.pocketai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object TaskGraph {
    enum class Status { PENDING, RUNNING, VERIFIED, FAILED }

    data class Step(
        val id: String,
        val title: String,
        val owner: String = "local", // "local" | "cloud" | "code"
        val dependsOn: List<String> = emptyList(),
        val validator: String = "non_empty", // "non_empty" | "has_fact" | "file_exists" | "json"
        val status: Status = Status.PENDING,
        val output: String = "",
        val attempts: Int = 0,
        val lastError: String = ""
    )

    data class Board(
        val goal: String = "",
        val decisions: List<String> = emptyList(),
        val conflicts: List<String> = emptyList(),
        val blockers: List<String> = emptyList(),
        val steps: List<Step> = emptyList()
    )

    private fun graphFile(ctx: Context, ws: String = SharedWorkspace.activeName(ctx)): File {
        val dir = File(ctx.filesDir, "workspaces/$ws").apply { mkdirs() }
        return File(dir, "task_graph.json")
    }

    fun load(ctx: Context): Board = runCatching {
        val f = graphFile(ctx)
        if (!f.exists()) return Board()
        val o = JSONObject(f.readText())
        val stepsArr = o.optJSONArray("steps") ?: JSONArray()
        val steps = (0 until stepsArr.length()).map { i ->
            val s = stepsArr.getJSONObject(i)
            val depArr = s.optJSONArray("dependsOn") ?: JSONArray()
            Step(
                id = s.optString("id"),
                title = s.optString("title"),
                owner = s.optString("owner", "local"),
                dependsOn = (0 until depArr.length()).map { depArr.getString(it) },
                validator = s.optString("validator", "non_empty"),
                status = runCatching { Status.valueOf(s.optString("status", "PENDING")) }.getOrDefault(Status.PENDING),
                output = s.optString("output", ""),
                attempts = s.optInt("attempts", 0),
                lastError = s.optString("lastError", "")
            )
        }
        fun strList(k: String): List<String> {
            val a = o.optJSONArray(k) ?: return emptyList()
            return (0 until a.length()).map { a.getString(it) }
        }
        Board(
            goal = o.optString("goal", ""),
            decisions = strList("decisions"),
            conflicts = strList("conflicts"),
            blockers = strList("blockers"),
            steps = steps
        )
    }.getOrDefault(Board())

    fun save(ctx: Context, board: Board) {
        val f = graphFile(ctx)
        val tmp = File(f.parentFile, "${f.name}.tmp")
        val o = JSONObject().apply {
            put("goal", board.goal)
            put("decisions", JSONArray(board.decisions))
            put("conflicts", JSONArray(board.conflicts))
            put("blockers", JSONArray(board.blockers))
            put("steps", JSONArray(board.steps.map { s ->
                JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("owner", s.owner)
                    put("dependsOn", JSONArray(s.dependsOn))
                    put("validator", s.validator)
                    put("status", s.status.name)
                    put("output", s.output)
                    put("attempts", s.attempts)
                    put("lastError", s.lastError)
                }
            }))
        }
        tmp.writeText(o.toString(2))
        tmp.renameTo(f)
    }

    fun nextReadyStep(board: Board): Step? {
        val verifiedIds = board.steps.filter { it.status == Status.VERIFIED }.map { it.id }.toSet()
        return board.steps.firstOrNull { st ->
            (st.status == Status.PENDING || st.status == Status.FAILED) &&
                st.dependsOn.all { it in verifiedIds }
        }
    }

    fun validate(step: Step, output: String): Pair<Boolean, String> {
        val clean = output.trim()
        if (clean.isEmpty()) return false to "Empty output"
        return when (step.validator) {
            "json" -> runCatching {
                val t = clean.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
                if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
                true to "Valid JSON"
            }.getOrElse { false to "Invalid JSON: ${it.message}" }
            "has_fact" -> {
                val ok = clean.contains("FACT:", true) || clean.contains("[WEB]", true) || clean.contains("[DOC:", true) || clean.contains("UNKNOWN", true)
                ok to if (ok) "Grounded or UNKNOWN" else "Missing FACT:/source tag or UNKNOWN escape"
            }
            "file_exists" -> {
                val ok = clean.contains("Downloads/", true) || clean.contains("Saved", true) || File(clean).exists()
                ok to if (ok) "File confirmed" else "No saved file confirmed"
            }
            else -> true to "OK"
        }
    }

    fun recordAttempt(ctx: Context, stepId: String, output: String, maxLocalAttempts: Int = 2): Pair<Step?, String> {
        val b = load(ctx)
        val idx = b.steps.indexOfFirst { it.id == stepId }
        if (idx < 0) return null to "Step not found: $stepId"
        val st = b.steps[idx]
        val (ok, reason) = validate(st, output)
        val nextAttempts = st.attempts + 1
        val nextOwner = if (!ok && st.owner == "local" && nextAttempts >= maxLocalAttempts) "cloud" else st.owner
        val updated = st.copy(
            status = if (ok) Status.VERIFIED else Status.FAILED,
            output = if (ok) output.trim() else st.output,
            attempts = nextAttempts,
            owner = nextOwner,
            lastError = if (ok) "" else reason
        )
        val nextSteps = b.steps.toMutableList().apply { this[idx] = updated }
        val nextBlockers = if (!ok && updated.owner == "cloud" && nextAttempts > maxLocalAttempts) {
            (b.blockers + "${st.id}:$reason").distinct().takeLast(8)
        } else b.blockers
        save(ctx, b.copy(steps = nextSteps, blockers = nextBlockers))
        val msg = when {
            ok -> "Step '${st.id}' VERIFIED."
            nextOwner != st.owner -> "Step '${st.id}' failed ($reason) — escalated to CLOUD."
            else -> "Step '${st.id}' failed ($reason) — retry #${nextAttempts}."
        }
        return updated to msg
    }

    fun addConflict(ctx: Context, note: String) {
        val b = load(ctx)
        save(ctx, b.copy(conflicts = (b.conflicts + note.trim()).distinct().takeLast(8)))
    }

    fun summary(ctx: Context): String {
        val b = load(ctx)
        if (b.goal.isBlank() && b.steps.isEmpty()) return "No active TaskGraph. Use /task new <goal> or /task add <id> <title> [dep:<id>]"
        return buildString {
            appendLine("Goal: ${b.goal.ifBlank { "(none)" }}")
            b.steps.forEach { s ->
                val dep = if (s.dependsOn.isEmpty()) "" else " [after: ${s.dependsOn.joinToString(",")}]"
                val err = if (s.lastError.isNotBlank()) " — err: ${s.lastError}" else ""
                appendLine("- [${s.status}]${s.id} (${s.owner}):${s.title}$dep$err")
            }
            if (b.conflicts.isNotEmpty()) appendLine("Conflicts: ${b.conflicts.joinToString(" | ")}")
            if (b.blockers.isNotEmpty()) appendLine("Blockers: ${b.blockers.joinToString(" | ")}")
        }.trim()
    }
}
