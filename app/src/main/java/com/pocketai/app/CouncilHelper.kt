package com.pocketai.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class CouncilConfig(
    val members: Set<String> = setOf("local", "gemini:gemini-3.5-flash-lite", "gemini:gemini-3.6-flash"),
    val chairman: String = "gemini:gemini-4-hydrogen",
    val peerReview: Boolean = false
)

object CouncilHelper {
    val allMembers = listOf(
        "local" to "Local GGUF",
        "gemini:gemini-3.5-flash-lite" to "Gemini 3.5 Lite",
        "gemini:gemini-3.6-flash" to "Gemini 3.6 Flash",
        "gemini:gemini-4-hydrogen" to "Gemini 4 Hydrogen",
        "openai" to "OpenAI",
        "claude" to "Claude"
    )

    fun labelOf(id: String): String = allMembers.firstOrNull { it.first == id }?.second ?: id

    suspend fun run(
        question: String,
        cfg: CouncilConfig,
        sysPrompt: String,
        isLocalLoaded: Boolean,
        getKey: (CloudProvider) -> String,
        getModel: (CloudProvider) -> String,
        askLocal: suspend (String) -> String
    ): Pair<List<Pair<String, String>>, String> = coroutineScope {
        suspend fun callMember(id: String, prompt: String): String {
            return when {
                id == "local" -> if (isLocalLoaded) askLocal(prompt) else ""
                id.startsWith("gemini:") -> {
                    val k = getKey(CloudProvider.GEMINI)
                    if (k.isBlank()) "" else CloudHelper.ask(CloudProvider.GEMINI, k, id.removePrefix("gemini:"), prompt)
                }
                id == "openai" -> {
                    val k = getKey(CloudProvider.OPENAI)
                    if (k.isBlank()) "" else CloudHelper.ask(CloudProvider.OPENAI, k, getModel(CloudProvider.OPENAI), prompt)
                }
                id == "claude" -> {
                    val k = getKey(CloudProvider.CLAUDE)
                    if (k.isBlank()) "" else CloudHelper.ask(CloudProvider.CLAUDE, k, getModel(CloudProvider.CLAUDE), prompt)
                }
                else -> ""
            }
        }

        val cloudIds = cfg.members.filter { it != "local" }
        val cloudJobs = cloudIds.map { id ->
            async(Dispatchers.IO) {
                labelOf(id) to callMember(id, "$sysPrompt\n\nAnswer concisely and accurately:\n$question")
            }
        }
        val localAns = if ("local" in cfg.members && isLocalLoaded) {
            listOf(labelOf("local") to askLocal("Answer concisely and accurately:\n$question"))
        } else emptyList()

        val stage1 = (localAns + cloudJobs.awaitAll()).filter { it.second.isNotBlank() && !it.second.startsWith("Cloud error") }
        if (stage1.isEmpty()) return@coroutineScope emptyList<Pair<String, String>>() to "No council members available (load a GGUF model or add API keys)."

        var critiques = ""
        if (cfg.peerReview && stage1.size >= 2) {
            val anon = stage1.mapIndexed { i, (_, a) -> "Response ${'A' + i}: ${a.take(500)}" }.joinToString("\n\n")
            val cJobs = cloudIds.take(3).map { id ->
                async(Dispatchers.IO) {
                    val r = callMember(id, "Briefly rank these anonymized responses (best to worst) and note any errors:\n$anon")
                    if (r.isNotBlank() && !r.startsWith("Cloud error")) "${labelOf(id)}: ${r.take(260)}" else ""
                }
            }
            critiques = cJobs.awaitAll().filter { it.isNotBlank() }.joinToString("\n")
        }

        val board = stage1.joinToString("\n\n") { (n, a) -> "[$n]\n${a.take(900)}" }
        val chairPrompt = buildString {
            append("$sysPrompt\nYou are the Chairman of an AI Council. Synthesize the best, most accurate final answer for:\n$question\n\nMember Responses:\n$board")
            if (critiques.isNotBlank()) append("\n\nPeer Critiques:\n$critiques")
            append("\n\nDeliver one authoritative final synthesis (resolve any disagreements).")
        }
        val order = (listOf(cfg.chairman) + cloudIds + listOf("local")).distinct()
        var verdict = ""
        for (cid in order) {
            val res = callMember(cid, chairPrompt)
            if (res.isNotBlank() && !res.startsWith("Cloud error")) { verdict = "[Chairman: ${labelOf(cid)}]\n$res"; break }
        }
        stage1 to verdict.ifBlank { stage1.first().second }
    }
}
