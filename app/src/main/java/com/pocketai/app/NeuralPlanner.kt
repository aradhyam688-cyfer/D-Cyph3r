package com.pocketai.app

object NeuralPlanner {
    fun buildStage1Prompt(raw: String, tpl: String): String {
        val sys = "Classify the user message into ONE line: INTENT|target|extra OR CHAT.\n" +
            "Intents:\n" +
            "OPEN_APP|app_name|\n" +
            "MESSAGE_CONTACT|person|message\n" +
            "CALL_CONTACT|person|whatsapp_or_phone\n" +
            "FIND_OPEN_LINK|person|today_or_yesterday_or_weekday\n" +
            "FIND_OPEN_PDF|person|\n" +
            "SUMMARIZE_PDF|person|\n" +
            "SUMMARIZE_MESSAGES|person|today_or_yesterday\n" +
            "SUMMARIZE_EMAIL|sender_or_empty|\n" +
            "SET_ALARM|time|\n" +
            "SET_TIMER|duration|\n" +
            "FLASHLIGHT|on_or_off|\n" +
            "YOUTUBE_SEARCH|query|\n" +
            "CHAT\n" +
            "Output ONLY the single line, nothing else."
        return when (tpl) {
            "LLAMA3" -> "<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n$sys<|eot_id|><|start_header_id|>user<|end_header_id|>\n\n$raw<|eot_id|><|start_header_id|>assistant<|end_header_id|>\n\n"
            "GEMMA" -> "<start_of_turn>user\n$sys\n\n$raw<end_of_turn>\n<start_of_turn>model\n"
            else -> "<|im_start|>system\n$sys<|im_end|>\n<|im_start|>user\n$raw<|im_end|>\n<|im_start|>assistant\n"
        }
    }

    fun expandStage2(output: String): List<PlannedStep> {
        val line = output.lines().map { it.trim() }.firstOrNull { it.isNotBlank() } ?: return emptyList()
        if (line.equals("CHAT", true) || !line.contains("|")) return emptyList()
        val p = line.split("|", limit = 3).map { it.trim() }
        val intent = p[0].uppercase()
        val target = p.getOrElse(1) { "" }
        val extra = p.getOrElse(2) { "" }
        return when (intent) {
            "OPEN_APP" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, target = target)) else emptyList()
            "MESSAGE_CONTACT" -> if (target.isNotBlank() && extra.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, "WhatsApp"), PlannedStep(TaskAction.MESSAGE_CONTACT, target, extra)) else emptyList()
            "CALL_CONTACT" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.CALL_CONTACT, target, extra)) else emptyList()
            "FIND_OPEN_LINK" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, "WhatsApp"), PlannedStep(TaskAction.TAP_TARGET, target), PlannedStep(TaskAction.FIND_OPEN_LINK, extra = extra)) else emptyList()
            "FIND_OPEN_PDF" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, "WhatsApp"), PlannedStep(TaskAction.TAP_TARGET, target), PlannedStep(TaskAction.FIND_OPEN_PDF)) else emptyList()
            "SUMMARIZE_PDF" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, "WhatsApp"), PlannedStep(TaskAction.TAP_TARGET, target), PlannedStep(TaskAction.FIND_OPEN_PDF), PlannedStep(TaskAction.SUMMARIZE_PDF, target)) else listOf(PlannedStep(TaskAction.SUMMARIZE_PDF))
            "SUMMARIZE_MESSAGES" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, "WhatsApp"), PlannedStep(TaskAction.SUMMARIZE_MESSAGES, target, extra)) else emptyList()
            "SUMMARIZE_EMAIL" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, "Gmail"), PlannedStep(TaskAction.SUMMARIZE_EMAIL, target)) else listOf(PlannedStep(TaskAction.SUMMARIZE_EMAIL))
            "SET_ALARM" -> listOf(PlannedStep(TaskAction.SET_ALARM, target.ifBlank { extra }))
            "SET_TIMER" -> listOf(PlannedStep(TaskAction.SET_TIMER, target.ifBlank { extra }))
            "FLASHLIGHT" -> listOf(PlannedStep(TaskAction.FLASHLIGHT, if (target.equals("off", true)) "off" else "on"))
            "YOUTUBE_SEARCH" -> if (target.isNotBlank()) listOf(PlannedStep(TaskAction.OPEN_APP, "YouTube"), PlannedStep(TaskAction.SEARCH, target)) else emptyList()
            else -> emptyList()
        }
    }
}
