package com.pocketai.app

object PromptSpellFixer {
    private val replacements = listOf(
        // Domain / app / STT fixes (keeps mama -> mamma preference)
        Regex("""\bmama\b""", RegexOption.IGNORE_CASE) to "mamma",
        Regex("""\bmoniter\b""", RegexOption.IGNORE_CASE) to "monitor",
        Regex("""\bwhatsapp more\b""", RegexOption.IGNORE_CASE) to "what more",
        Regex("""\bdcypher\b""", RegexOption.IGNORE_CASE) to "D-Cyph3r",
        Regex("""\blocal model\b""", RegexOption.IGNORE_CASE) to "local model",
        // Common phone-keyboard typos
        Regex("""\bteh\b""", RegexOption.IGNORE_CASE) to "the",
        Regex("""\brecieve\b""", RegexOption.IGNORE_CASE) to "receive",
        Regex("""\bseperate\b""", RegexOption.IGNORE_CASE) to "separate",
        Regex("""\bdefinatly\b""", RegexOption.IGNORE_CASE) to "definitely",
        Regex("""\bdefinately\b""", RegexOption.IGNORE_CASE) to "definitely",
        Regex("""\boccured\b""", RegexOption.IGNORE_CASE) to "occurred",
        Regex("""\buntill\b""", RegexOption.IGNORE_CASE) to "until",
        Regex("""\bbecasue\b""", RegexOption.IGNORE_CASE) to "because",
        Regex("""\bbecuz\b""", RegexOption.IGNORE_CASE) to "because",
        Regex("""\bthier\b""", RegexOption.IGNORE_CASE) to "their",
        Regex("""\bwich\b""", RegexOption.IGNORE_CASE) to "which",
        Regex("""\bwhith\b""", RegexOption.IGNORE_CASE) to "with",
        Regex("""\bfrome\b""", RegexOption.IGNORE_CASE) to "from",
        Regex("""\brealy\b""", RegexOption.IGNORE_CASE) to "really",
        Regex("""\bexplan\b""", RegexOption.IGNORE_CASE) to "explain",
        Regex("""\bexplian\b""", RegexOption.IGNORE_CASE) to "explain",
        Regex("""\bsummery\b""", RegexOption.IGNORE_CASE) to "summary",
        Regex("""\banalize\b""", RegexOption.IGNORE_CASE) to "analyze",
        Regex("""\bcalander\b""", RegexOption.IGNORE_CASE) to "calendar",
        Regex("""\bremider\b""", RegexOption.IGNORE_CASE) to "reminder",
        Regex("""\bmessege\b""", RegexOption.IGNORE_CASE) to "message",
        Regex("""\bdont\b""", RegexOption.IGNORE_CASE) to "don't",
        Regex("""\bcant\b""", RegexOption.IGNORE_CASE) to "can't",
        Regex("""\bwont\b""", RegexOption.IGNORE_CASE) to "won't",
        Regex("""\bim\b""", RegexOption.IGNORE_CASE) to "I'm",
        Regex("""\bpls\b""", RegexOption.IGNORE_CASE) to "please",
        Regex("""\bplz\b""", RegexOption.IGNORE_CASE) to "please",
        Regex("""\bwanna\b""", RegexOption.IGNORE_CASE) to "want to",
        Regex("""\bgonna\b""", RegexOption.IGNORE_CASE) to "going to"
    )

    /**
     * Lightly normalizes phone/STT typos while leaving slash commands, URLs, and code fences untouched.
     */
    fun fixForModel(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty() || t.startsWith("/") || t.contains("```") || t.contains("http://") || t.contains("https://")) {
            return raw
        }
        var out = raw
        for ((rx, repl) in replacements) {
            out = rx.replace(out) { m ->
                val src = m.value
                when {
                    src.all { it.isUpperCase() } && src.length > 1 -> repl.uppercase()
                    src.firstOrNull()?.isUpperCase() == true -> repl.replaceFirstChar { it.uppercase() }
                    else -> repl
                }
            }
        }
        return out
    }
}
