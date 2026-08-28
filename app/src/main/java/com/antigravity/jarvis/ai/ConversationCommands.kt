package com.antigravity.jarvis.ai

/** Commands handled locally so clearing memory never depends on a network model. */
object ConversationCommands {
    private val clearCommands = setOf(
        "очисти контекст",
        "сбрось контекст",
        "удали контекст",
        "очисти историю",
        "сбрось историю",
        "забудь историю",
        "очисти историю диалога",
        "забудь наш диалог",
        "начни новый диалог",
        "начнем новый диалог",
        "начнём новый диалог",
        "начнем заново",
        "начнём заново"
    )
    private val normalizedClearCommands = clearCommands.map { it.replace('ё', 'е') }.toSet()

    fun isClearContextRequest(text: String): Boolean {
        var normalized = text.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

        normalized = normalized
            .removePrefix("джарвис ")
            .removePrefix("jarvis ")
            .removeSuffix(" пожалуйста")
            .trim()

        return normalized in normalizedClearCommands
    }
}
