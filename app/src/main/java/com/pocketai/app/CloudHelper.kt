package com.pocketai.app

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

enum class CloudProvider(val label: String, val defaultModel: String) {
    GEMINI("Gemini", "gemini-3.5-flash-lite"),
    OPENAI("ChatGPT", "gpt-4o-mini"),
    CLAUDE("Claude", "claude-sonnet-4-5")
}

object CloudHelper {
    private val keyIdx = java.util.concurrent.atomic.AtomicInteger(0)
    private val exhaustedKeys = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var qPrefs: android.content.SharedPreferences? = null
    fun init(ctx: android.content.Context) { if (qPrefs == null) qPrefs = ctx.applicationContext.getSharedPreferences("cloud_quota", android.content.Context.MODE_PRIVATE) }
    private fun ptDate(): String = java.time.LocalDate.now(java.time.ZoneId.of("America/Los_Angeles")).toString()
    fun dailyCap(model: String): Int = if (model.contains("lite", true) || model.isBlank()) 500 else 20
    fun usedToday(key: String): Int = qPrefs?.getInt("${ptDate()}_${key.takeLast(8)}", 0) ?: 0
    private val rpmHits = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CopyOnWriteArrayList<Long>>()
    private fun recordRpm(k: String) {
        val now = System.currentTimeMillis()
        val list = rpmHits.getOrPut(k) { java.util.concurrent.CopyOnWriteArrayList() }
        list.removeIf { now - it > 60_000L }; list.add(now)
    }
    fun rpmLimitFor(model: String): Int = if (model.contains("lite", true) || model.isBlank()) 15 else 5
    fun keyCooldownSec(k: String): Int { val t = exhaustedKeys[k] ?: return 0; return ((60_000L - (System.currentTimeMillis() - t)) / 1000L).toInt().coerceAtLeast(0) }
    fun rpmStatus(raw: String, model: String): Triple<Int, Int, Int> {
        pruneKeys(); val now = System.currentTimeMillis(); val keys = parseKeys(raw)
        val used = keys.sumOf { k -> val l = rpmHits[k]; l?.removeIf { now - it > 60_000L }; l?.size ?: 0 }
        val maxCd = keys.maxOfOrNull { keyCooldownSec(it) } ?: 0
        return Triple(used, (keys.size * rpmLimitFor(model)).coerceAtLeast(1), maxCd)
    }
    private fun markUsed(key: String) { val p = qPrefs ?: return; val k = "${ptDate()}_${key.takeLast(8)}"; p.edit().putInt(k, p.getInt(k, 0) + 1).apply(); recordRpm(key) }
    fun remainingDailyQuota(raw: String, model: String): Pair<Int, Int> {
        pruneKeys(); val cap = dailyCap(model); val all = parseKeys(raw)
        val rem = all.sumOf { k -> if (exhaustedKeys.containsKey(k)) 0 else (cap - usedToday(k)).coerceAtLeast(0) }
        return rem to (all.size * cap)
    }
    private fun pruneKeys() { val now = System.currentTimeMillis(); exhaustedKeys.entries.removeIf { now - it.value > 60_000L } }
    fun parseKeys(raw: String): List<String> = raw.split(Regex("""[,\s;]+""")).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    fun keyStats(raw: String): Pair<Int, Int> {
        pruneKeys(); val all = parseKeys(raw); val rem = all.count { !exhaustedKeys.containsKey(it) }; return rem to all.size
    }
    fun keyListWithStatus(raw: String): List<Pair<String, Boolean>> { pruneKeys(); return parseKeys(raw).map { it to (!exhaustedKeys.containsKey(it)) } }
    fun resetExhaustedKeys() { exhaustedKeys.clear() }

    fun fetchDeepResearchPages(query: String, maxPages: Int = 4): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        runCatching {
            fun httpGet(u: String): String = (URL(u).openConnection() as HttpURLConnection).run {
                requestMethod = "GET"; connectTimeout = 5000; readTimeout = 6000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36")
                inputStream.bufferedReader().use { it.readText() }
            }
            val urls = linkedSetOf<String>()
            val bing = runCatching { httpGet("https://www.bing.com/search?q=" + Uri.encode(query)) }.getOrDefault("")
            Regex("""<li class="b_algo".*?<h2><a[^>]+href="(https?://[^"]+)"""" , RegexOption.DOT_MATCHES_ALL)
                .findAll(bing).map { it.groupValues[1] }
                .filter { !it.contains("youtube.com") && !it.contains("tiktok.com") && !it.contains("instagram.com") }
                .take(maxPages + 2).forEach { urls.add(it) }
            if (urls.size < maxPages) {
                val ddg = runCatching { httpGet("https://html.duckduckgo.com/html/?q=" + Uri.encode(query)) }.getOrDefault("")
                Regex("""class="result__a"[^>]+href="(https?://[^"]+)"""").findAll(ddg)
                    .map { it.groupValues[1] }
                    .filter { !it.contains("youtube.com") && !it.contains("duckduckgo.com") }
                    .take(maxPages).forEach { urls.add(it) }
            }
            for (u in urls.take(maxPages)) {
                val html = runCatching { httpGet(u) }.getOrDefault("")
                if (html.isBlank()) continue
                val paras = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL).findAll(html)
                    .map { it.groupValues[1].replace(Regex("<[^>]+>"), " ").trim() }
                    .filter { it.length > 45 }.take(6).joinToString(" ")
                val clean = paras.ifBlank {
                    html.replace(Regex("""<(script|style|nav|footer|header|aside)[^>]*>.*?</\1>""", RegexOption.DOT_MATCHES_ALL), " ")
                        .replace(Regex("<[^>]+>"), " ")
                }
                    .replace("&amp;", "&").replace("&nbsp;", " ").replace("&#0183;", "·").replace("&#39;", "'").replace("&quot;", "\"")
                    .replace(Regex("""\s+"""), " ").trim()
                if (clean.length > 120) out.add(u to clean.take(650))
            }
        }
        return out
    }

    fun fetchWebText(query: String): String {
        return try {
            val cleanQ = query.trim()
            fun httpGet(u: String): String = (URL(u).openConnection() as HttpURLConnection).run {
                requestMethod = "GET"; connectTimeout = 6000; readTimeout = 7000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124.0 Safari/537.36")
                inputStream.bufferedReader().use { it.readText() }
            }
            val out = linkedSetOf<String>()
            val fluffRe = Regex("""(?i)\b(?:in this video|this video (?:covers|shows|explains)|this tutorial will|watch (?:until|till) the end|subscribe to|like and share)\b""")

            // 0. DuckDuckGo HTML snippets
            val ddgH = runCatching { httpGet("https://html.duckduckgo.com/html/?q=" + Uri.encode(cleanQ)) }.getOrDefault("")
            Regex("""class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL).findAll(ddgH)
                .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&#x27;", "'").replace("&quot;", "\"").trim() }
                .filter { it.length > 25 && !fluffRe.containsMatchIn(it) }.take(4).forEach { out.add("- $it") }

            // 1. Bing HTML snippets (great for tutorials & general web)
            val bingHtml = runCatching { httpGet("https://www.bing.com/search?q=" + Uri.encode(cleanQ)) }.getOrDefault("")
            Regex("""<li class="b_algo".*?<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL).findAll(bingHtml)
                .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&#039;", "'").replace("&quot;", "\"").trim() }
                .filter { it.length > 25 && !fluffRe.containsMatchIn(it) }.take(4).forEach { out.add("- $it") }

            // 2. DuckDuckGo Instant Answer JSON
            if (out.size < 3) {
                val ddgJson = runCatching { httpGet("https://api.duckduckgo.com/?q=" + Uri.encode(cleanQ) + "&format=json&no_html=1") }.getOrDefault("")
                runCatching {
                    val o = JSONObject(ddgJson)
                    val abs = o.optString("AbstractText", "").trim()
                    if (abs.length > 20) out.add("- $abs")
                    val rel = o.optJSONArray("RelatedTopics")
                    if (rel != null) for (i in 0 until minOf(rel.length(), 4)) {
                        val t = rel.optJSONObject(i)?.optString("Text", "")?.trim().orEmpty()
                        if (t.length > 25) out.add("- $t")
                    }
                }
            }

            // 3. Wikipedia Full-Text Search JSON (never 404s on multi-word topics)
            if (out.size < 3) {
                val wikiS = runCatching { httpGet("https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=" + Uri.encode(cleanQ) + "&format=json&srlimit=3") }.getOrDefault("")
                runCatching {
                    val arr = JSONObject(wikiS).getJSONObject("query").getJSONArray("search")
                    for (i in 0 until arr.length()) {
                        val snip = arr.getJSONObject(i).optString("snippet", "").replace(Regex("<[^>]+>"), "").replace("&quot;", "\"").trim()
                        if (snip.length > 20) out.add("- [${arr.getJSONObject(i).optString("title")}] $snip")
                    }
                }
            }

            // 4. Google News RSS fallback
            if (out.isEmpty()) {
                val rssXml = runCatching { httpGet("https://news.google.com/rss/search?q=" + Uri.encode(cleanQ) + "&hl=en-IN&gl=IN&ceid=IN:en") }.getOrDefault("")
                Regex("""<title>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL).findAll(rssXml).drop(1)
                    .map { "- " + it.groupValues[1].replace("<![CDATA[", "").replace("]]>", "").trim() }
                    .filter { it.length > 18 }.take(4).forEach { out.add(it) }
            }

            out.joinToString("\n").take(1400)
        } catch (_: Exception) {
            ""
        }
    }

    fun askGeminiMedia(apiKey: String, model: String, prompt: String, mimeType: String, base64Data: String): String {
        pruneKeys()
        val keys = parseKeys(apiKey); if (keys.isEmpty()) return "Cloud Help: No API key set."
        val avail = keys.filter { !exhaustedKeys.containsKey(it) }.ifEmpty { exhaustedKeys.clear(); keys }
        val rot = if (avail.isEmpty()) 0 else (keyIdx.getAndIncrement() and 0x7fffffff) % avail.size
        val active = avail.drop(rot) + avail.take(rot)
        val chosen = model.ifBlank { CloudProvider.GEMINI.defaultModel }
        var lastErr = "Unknown error"
        for (k in active) {
            try {
                markUsed(k)
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$chosen:generateContent?key=$k")
                val parts = JSONArray()
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", mimeType).put("data", base64Data)))
                    .put(JSONObject().put("text", prompt))
                val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                val resp = postJson(url, body.toString(), emptyMap())
                return JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
            } catch (e: Exception) {
                lastErr = e.message ?: "Error"
                if (lastErr.contains("503") || lastErr.contains("UNAVAILABLE", true)) {
                    Thread.sleep(900L); continue
                }
                if (lastErr.contains("429") || lastErr.contains("quota", true) || lastErr.contains("RESOURCE_EXHAUSTED", true)) {
                    exhaustedKeys[k] = System.currentTimeMillis(); continue
                }
                return "Cloud error (Gemini): $lastErr"
            }
        }
        return "Cloud error (Gemini): All keys exhausted ($lastErr)"
    }

    fun askGeminiMultiMedia(apiKey: String, model: String, prompt: String, mediaList: List<Pair<String, String>>): String {
        pruneKeys()
        val keys = parseKeys(apiKey); if (keys.isEmpty()) return "Cloud Help: No API key set."
        val avail = keys.filter { !exhaustedKeys.containsKey(it) }.ifEmpty { exhaustedKeys.clear(); keys }
        val rot = if (avail.isEmpty()) 0 else (keyIdx.getAndIncrement() and 0x7fffffff) % avail.size
        val active = avail.drop(rot) + avail.take(rot)
        val chosen = model.ifBlank { CloudProvider.GEMINI.defaultModel }
        var lastErr = "Unknown error"
        for (k in active) {
            try {
                markUsed(k)
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$chosen:generateContent?key=$k")
                val parts = JSONArray()
                for ((mime, b64) in mediaList) {
                    parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", b64)))
                }
                parts.put(JSONObject().put("text", prompt))
                val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                val resp = postJson(url, body.toString(), emptyMap())
                return JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
            } catch (e: Exception) {
                lastErr = e.message ?: "Error"
                if (lastErr.contains("503") || lastErr.contains("UNAVAILABLE", true)) {
                    Thread.sleep(900L); continue
                }
                if (lastErr.contains("429") || lastErr.contains("quota", true) || lastErr.contains("RESOURCE_EXHAUSTED", true)) {
                    exhaustedKeys[k] = System.currentTimeMillis(); continue
                }
                return "Cloud error (Gemini): $lastErr"
            }
        }
        return "Cloud error (Gemini): All keys exhausted ($lastErr)"
    }

    fun ask(provider: CloudProvider, apiKey: String, model: String, prompt: String): String {
        val keys = parseKeys(apiKey)
        if (keys.isEmpty()) return "Cloud Help: No API key set. Tap API to add one."
        val chosenModel = model.ifBlank { provider.defaultModel }
        pruneKeys()
        val avail = keys.filter { !exhaustedKeys.containsKey(it) }.ifEmpty { exhaustedKeys.clear(); keys }
        val rot = if (avail.isEmpty()) 0 else (keyIdx.getAndIncrement() and 0x7fffffff) % avail.size
        val active = avail.drop(rot) + avail.take(rot)
        var lastErr = "Unknown error"
        for (k in active) {
            try {
                if (provider == CloudProvider.GEMINI) markUsed(k)
                return when (provider) {
                    CloudProvider.GEMINI -> callGemini(k, chosenModel, prompt)
                    CloudProvider.OPENAI -> callOpenAI(k, chosenModel, prompt)
                    CloudProvider.CLAUDE -> callClaude(k, chosenModel, prompt)
                }
            } catch (e: Exception) {
                lastErr = e.message ?: "Error"
                if (lastErr.contains("503") || lastErr.contains("UNAVAILABLE", true)) {
                    Thread.sleep(900L)
                    if (provider == CloudProvider.GEMINI && chosenModel != "gemini-3.5-flash-lite") {
                        runCatching { return callGemini(k, "gemini-3.5-flash-lite", prompt) }
                    }
                    continue
                }
                if (lastErr.contains("429") || lastErr.contains("quota", true) || lastErr.contains("RESOURCE_EXHAUSTED", true)) {
                    exhaustedKeys[k] = System.currentTimeMillis(); continue
                }
                return "Cloud error (${provider.label}):$lastErr"
            }
        }
        return "Cloud error (${provider.label}): All keys exhausted ($lastErr)"
    }

    private fun callGemini(key: String, model: String, prompt: String): String {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key")
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt))))).put("generationConfig", JSONObject().put("maxOutputTokens", 4096))
        val resp = postJson(url, body.toString(), emptyMap())
        return JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
    }

    private fun callOpenAI(key: String, model: String, prompt: String): String {
        val url = URL("https://api.openai.com/v1/chat/completions")
        val body = JSONObject().put("model", model).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        val resp = postJson(url, body.toString(), mapOf("Authorization" to "Bearer $key"))
        return JSONObject(resp).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
    }

    private fun callClaude(key: String, model: String, prompt: String): String {
        val url = URL("https://api.anthropic.com/v1/messages")
        val body = JSONObject().put("model", model).put("max_tokens", 512)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        val resp = postJson(url, body.toString(), mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"))
        return JSONObject(resp).getJSONArray("content").getJSONObject(0).getString("text").trim()
    }

    private fun postJson(url: URL, jsonBody: String, headers: Map<String, String>): String {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 15000; readTimeout = 45000; doOutput = true
            setRequestProperty("Content-Type", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) throw RuntimeException("HTTP $code:${text.take(180)}")
        return text
    }
}
