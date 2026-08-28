package com.antigravity.jarvis.ai

/**
 * Commands that do not need an LLM. Keeping literal search and text entry here is
 * intentional: the user's payload must not be rewritten by a cloud model.
 */
sealed interface LocalCommand {
    data class Search(val query: String) : LocalCommand
    data class Weather(val city: String) : LocalCommand
    data class MediaControl(val action: String) : LocalCommand
    data class SetVolume(val percent: Int) : LocalCommand
    data class PlayMusic(val query: String) : LocalCommand
    data class TypeText(val text: String) : LocalCommand
    data class OpenApp(val appName: String) : LocalCommand
    data class Tap(val target: String) : LocalCommand
    data class Scroll(val direction: String) : LocalCommand
    data class Flashlight(val enabled: Boolean?) : LocalCommand
    data class OpenSettings(val section: String) : LocalCommand
    data class Timer(val seconds: Int) : LocalCommand
    data object Back : LocalCommand
    data object Home : LocalCommand
    data object InspectScreen : LocalCommand
    data object DeviceInfo : LocalCommand
    data object Battery : LocalCommand
    data object DateTime : LocalCommand
}

object LocalCommandRouter {
    private val searchPatterns = listOf(
        Regex("^\\s*(?:найди|поищи|ищи|загугли|погугли)(?:\\s+(?:в\\s+интернете|в\\s+сети))?\\s*[:,-]?\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*(?:выполни|сделай)\\s+поиск(?:\\s+(?:в\\s+интернете|в\\s+сети))?\\s*[:,-]?\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)
    )

    private val textPatterns = listOf(
        Regex("^\\s*(?:введи|впиши|напечатай)(?:\\s+(?:текст|в\\s+поле|сюда|здесь))?\\s*[:,-]?\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*набери\\s+(?:текст|в\\s+поле|сюда|здесь)\\s*[:,-]?\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE),
        Regex("^\\s*напиши\\s+(?:текст|в\\s+поле|сюда|здесь)\\s*[:,-]?\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)
    )

    private val weatherPatterns = listOf(
        Regex("^\\s*(?:какая\\s+погода|скажи\\s+погоду|узнай\\s+погоду|прогноз\\s+погоды|погода)(?:\\s+(?:в|на|для))?\\s*(.*?)\\s*$", RegexOption.IGNORE_CASE)
    )

    /** Commands that must always bypass the cloud model, even while online. */
    fun routeLiteral(userText: String): LocalCommand? {
        extractPayload(userText, searchPatterns)?.let { return LocalCommand.Search(it) }
        extractPayload(userText, textPatterns)?.let { return LocalCommand.TypeText(it) }
        return null
    }

    /** Broader deterministic command set used when the device has no validated internet. */
    fun routeOffline(userText: String): LocalCommand? {
        routeLiteral(userText)?.let { return it }
        extractPayload(userText, weatherPatterns)?.let {
            val cleanedCity = it.replace(Regex("^(?:в|во|на|для)\\s+", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*(?:сегодня|завтра|сейчас|на улице)$", RegexOption.IGNORE_CASE), "")
                .trim()
            return LocalCommand.Weather(cleanedCity)
        }
        val normalized = userText.trim().lowercase()

        Regex("^\\s*(?:нажми|кликни|тапни)(?:\\s+на)?\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)
            .matchEntire(userText)?.groupValues?.getOrNull(1)?.trim()?.takeIf(String::isNotBlank)
            ?.let { return LocalCommand.Tap(it) }

        when {
            normalized in setOf("пауза", "стоп музыка", "останови музыку", "поставь на паузу", "паузу", "останови воспроизведение") ->
                return LocalCommand.MediaControl("pause")
            normalized in setOf("продолжи музыку", "включи музыку", "плей", "играй", "сними с паузы", "продолжи воспроизведение") ->
                return LocalCommand.MediaControl("play")
            normalized in setOf("переключи трек", "следующий трек", "следующая песня", "перемотай вперед", "дальше", "следующий") ->
                return LocalCommand.MediaControl("next")
            normalized in setOf("предыдущий трек", "предыдущая песня", "перемотай назад", "назад трек", "предыдущий") ->
                return LocalCommand.MediaControl("previous")
            normalized in setOf("громче", "сделай громче", "прибавь громкость", "увеличь громкость") ->
                return LocalCommand.MediaControl("volume_up")
            normalized in setOf("тише", "сделай тише", "убавь громкость", "уменьши громкость") ->
                return LocalCommand.MediaControl("volume_down")
            normalized in setOf("выключи звук", "без звука", "мут") ->
                return LocalCommand.MediaControl("mute")
            normalized in setOf("включи звук", "верни звук") ->
                return LocalCommand.MediaControl("unmute")
            normalized in setOf("назад", "вернись назад", "нажми назад") -> return LocalCommand.Back
            normalized in setOf("домой", "на главный экран", "открой главный экран") -> return LocalCommand.Home
            normalized.contains("что на экране") || normalized in setOf("прочитай экран", "осмотри экран") ->
                return LocalCommand.InspectScreen
            normalized.contains("состояние телефона") || normalized.contains("информация об устройстве") ->
                return LocalCommand.DeviceInfo
            normalized.contains("заряд") || normalized.contains("батаре") -> return LocalCommand.Battery
            normalized in setOf("который час", "сколько времени", "какая дата", "дата и время") ->
                return LocalCommand.DateTime
            normalized.contains("включи фонарик") -> return LocalCommand.Flashlight(true)
            normalized.contains("выключи фонарик") -> return LocalCommand.Flashlight(false)
            normalized == "переключи фонарик" -> return LocalCommand.Flashlight(null)
            normalized.contains("листай вниз") || normalized.contains("прокрути вниз") ->
                return LocalCommand.Scroll("down")
            normalized.contains("листай вверх") || normalized.contains("прокрути вверх") ->
                return LocalCommand.Scroll("up")
            normalized.contains("листай влево") || normalized.contains("смахни влево") ->
                return LocalCommand.Scroll("left")
            normalized.contains("листай вправо") || normalized.contains("смахни вправо") ->
                return LocalCommand.Scroll("right")
        }

        Regex("^(?:поставь|установи|сделай)?\\s*громкость\\s*(?:на)?\\s*(\\d+)\\s*%?$", RegexOption.IGNORE_CASE)
            .matchEntire(normalized)?.let {
                val pct = it.groupValues[1].toIntOrNull() ?: 50
                return LocalCommand.SetVolume(pct)
            }

        Regex("^\\s*открой\\s+настройки(?:\\s+(.+?))?\\s*$", RegexOption.IGNORE_CASE)
            .matchEntire(userText)?.let { match ->
                return LocalCommand.OpenSettings(match.groupValues.getOrNull(1)?.trim().orEmpty().ifBlank { "общие" })
            }

        parseTimerSeconds(normalized)?.let { return LocalCommand.Timer(it) }

        Regex("^\\s*(?:открой|запусти|включи)(?:\\s+приложение)?\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)
            .matchEntire(userText)?.groupValues?.getOrNull(1)?.trim()?.takeIf(String::isNotBlank)
            ?.let { return LocalCommand.OpenApp(it) }
        return null
    }

    private fun extractPayload(text: String, patterns: List<Regex>): String? {
        for (pattern in patterns) {
            val payload = pattern.matchEntire(text)?.groupValues?.getOrNull(1)?.trim()
            if (!payload.isNullOrEmpty()) return payload
        }
        return null
    }

    private fun parseTimerSeconds(normalized: String): Int? {
        val match = Regex("^(?:поставь|установи|запусти)\\s+таймер\\s+на\\s+(\\d+)\\s*(секунд[уы]?|сек|минут[уы]?|мин|час(?:а|ов)?)$")
            .matchEntire(normalized) ?: return null
        val amount = match.groupValues[1].toIntOrNull() ?: return null
        val unit = match.groupValues[2]
        val multiplier = when {
            unit.startsWith("час") -> 3_600
            unit.startsWith("мин") -> 60
            else -> 1
        }
        return (amount * multiplier).coerceIn(1, 86_400)
    }
}
