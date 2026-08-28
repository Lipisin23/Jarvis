package com.antigravity.jarvis.ai

sealed interface HeadlessWebCommand {
    data class Weather(val location: String) : HeadlessWebCommand
    data class Search(val query: String) : HeadlessWebCommand
}

/**
 * Deterministic routing for commands that must work without touching the UI.
 * This deliberately runs before LLM tool selection: `tool_choice=auto` is not a
 * guarantee and is especially unreliable for short voice requests.
 */
object HeadlessWebCommandRouter {
    private val weatherStem = Regex("погод(?:а|у|ы|е|ой)", RegexOption.IGNORE_CASE)

    private val searchPrefixes = listOf(
        Regex("^\\s*(?:найди|поищи)\\s+в\\s+(?:интернете|сети)\\s+(?:информацию\\s+)?(?:о|об|про)?\\s*", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:найди|поищи)\\s+информацию\\s+(?:в\\s+(?:интернете|сети)\\s+)?(?:о|об|про)?\\s*", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:загугли|погугли)\\s+", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:проверь|узнай)\\s+(?:в\\s+(?:интернете|сети))\\s*[:,-]?\\s*", RegexOption.IGNORE_CASE),
        Regex("^\\s*поиск\\s+(?:в\\s+(?:интернете|сети))\\s*[:,-]?\\s*", RegexOption.IGNORE_CASE)
    )

    fun route(userText: String): HeadlessWebCommand? {
        val clean = userText.trim()
        if (clean.isBlank()) return null

        if (weatherStem.containsMatchIn(clean)) {
            return HeadlessWebCommand.Weather(extractWeatherLocation(clean))
        }

        for (prefix in searchPrefixes) {
            val match = prefix.find(clean) ?: continue
            val query = clean.removeRange(match.range).trim(' ', ',', '.', ':', ';', '!', '?')
            if (query.isNotBlank()) return HeadlessWebCommand.Search(query)
        }

        val normalized = clean.lowercase()
        if ((normalized.contains("последние новости") || normalized.contains("свежие новости")) &&
            normalized.length > "последние новости".length
        ) {
            return HeadlessWebCommand.Search(clean)
        }
        return null
    }

    private fun extractWeatherLocation(command: String): String {
        Regex(
            "(?:^|\\s)(?:в|во|для|по)\\s+([\\p{L}][\\p{L} .'-]*?)(?=\\s+(?:какая|какую|что)\\s+погод|\\s+погод)",
            RegexOption.IGNORE_CASE
        ).find(command)?.groupValues?.getOrNull(1)?.trim()?.takeIf(String::isNotBlank)?.let { return it }

        val withoutRequest = command
            .replace(Regex("^.*?(?:погод(?:а|у|ы|е|ой)?|прогноз(?:\\s+погоды)?)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("(?:на\\s+)?(?:сейчас|сегодня|завтра|послезавтра|неделю)", RegexOption.IGNORE_CASE), " ")
            .replace(
                Regex(
                    "^(?:\\s*(?:в|во|для|по|на)\\s+)*(?:(?:городе|город|пос[её]лке|пос[её]лок|селе|деревне)\\s+)?",
                    RegexOption.IGNORE_CASE
                ),
                ""
            )
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '.', ':', ';', '!', '?')

        return withoutRequest.ifBlank { "здесь" }
    }
}
