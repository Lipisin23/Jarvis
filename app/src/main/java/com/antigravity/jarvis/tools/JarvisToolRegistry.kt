package com.antigravity.jarvis.tools

import android.content.Context
import com.antigravity.jarvis.ai.models.FunctionDefinitionDto
import com.antigravity.jarvis.ai.models.ToolDefinitionDto
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pure AppAgent / AppAgentX Universal Action Space (Tencent AppAgent architecture).
 * Operates smartphones through human-like UI primitives: tap, text, long_press, swipe, open_app, back, home, wait, inspect_screen, task_complete.
 * And Headless Web Engine (Background search, page scraping, Wikipedia, Weather).
 */
class JarvisToolRegistry(private val context: Context) {

    val appLauncherTools = AppLauncherTools(context)
    val deviceInfoTools = DeviceInfoTools(context)
    private val systemControlTools = SystemControlTools(context)
    private val browserTools = BrowserTools(context)
    private val webTools = WebTools(context)
    private val mediaTools = MediaTools(context)
    private val navAndMediaTools = NavigationAndMediaTools(context)
    private val gson = Gson()

    fun getOpenAiTools(): List<ToolDefinitionDto> {
        return listOf(
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "search_web",
                    description = "Внутренний поиск в интернете в фоновом режиме (работает мгновенно даже при заблокированном экране). Находит актуальные факты, курсы валют, новости, информацию с сайтов.",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "query" to mapOf("type" to "string", "description" to "Поисковый запрос (например: курс доллара, новости)")
                        ),
                        "required" to listOf("query")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "fetch_web_page",
                    description = "Фоновое скачивание и чтение содержимого веб-страницы или статьи по URL (работает без открытия браузера при заблокированном экране)",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "url" to mapOf("type" to "string", "description" to "Ссылка (URL) страницы для чтения")
                        ),
                        "required" to listOf("url")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "get_weather",
                    description = "Узнать точную текущую погоду, прогноз на сегодня, температуру, осадки и ветер в указанном городе в фоновом режиме (работает мгновенно даже при заблокированном экране)",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "city" to mapOf("type" to "string", "description" to "Название города")
                        ),
                        "required" to listOf("city")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "get_wikipedia",
                    description = "Получить точную энциклопедическую справку и факты из Википедии в фоновом режиме (работает при заблокированном экране)",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "topic" to mapOf("type" to "string", "description" to "Тема, персона или термин")
                        ),
                        "required" to listOf("topic")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "control_media",
                    description = "Управление воспроизведением музыки и медиаплеером в фоновом режиме (работает ДАЖЕ ПРИ ЗАБЛОКИРОВАННОМ ЭКРАНЕ без открытия приложений). Действия: 'play' (продолжить/включить), 'pause' (пауза/остановить), 'toggle' (плей/пауза), 'next' (следующий трек), 'previous' (предыдущий трек), 'volume_up' (прибавить громкость), 'volume_down' (убавить громкость), 'mute' (выключить звук), 'unmute' (включить звук).",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "action" to mapOf(
                                "type" to "string",
                                "description" to "Действие: play, pause, toggle, next, previous, volume_up, volume_down, mute, unmute"
                            )
                        ),
                        "required" to listOf("action")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "set_volume",
                    description = "Установить точный уровень громкости медиа от 0 до 100% в фоновом режиме (работает при заблокированном экране)",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "percent" to mapOf("type" to "integer", "description" to "Процент громкости (0..100)")
                        ),
                        "required" to listOf("percent")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "play_music",
                    description = "Найти и включить песню, трек или исполнителя в Яндекс Музыке, VK Музыке, Spotify или YouTube",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "query" to mapOf("type" to "string", "description" to "Название трека, исполнителя или альбома"),
                            "service" to mapOf("type" to "string", "description" to "Музыкальный сервис: yandex, vk, spotify, youtube")
                        ),
                        "required" to listOf("query")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "tap",
                    description = "Нажать (кликнуть) на элемент интерфейса по номеру индекса [1..N], названию/описанию элемента или координатам",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "element" to mapOf("type" to "integer", "description" to "Номер индекса [1..N] элемента из inspect_screen"),
                            "target" to mapOf("type" to "string", "description" to "Текст, заголовок или описание элемента для нажатия"),
                            "x" to mapOf("type" to "number", "description" to "Опциональная координата X"),
                            "y" to mapOf("type" to "number", "description" to "Опциональная координата Y")
                        )
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "text",
                    description = "Ввести текст в поле ввода на экране (по номеру элемента [N] или в активное поле)",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "input" to mapOf("type" to "string", "description" to "Текст, который нужно напечатать"),
                            "element" to mapOf("type" to "integer", "description" to "Опциональный номер индекса поля [1..N]"),
                            "target" to mapOf("type" to "string", "description" to "Опциональное название/подсказка поля ввода")
                        ),
                        "required" to listOf("input")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "long_press",
                    description = "Выполнить долгое нажатие (зажатие) на элемент или координаты",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "element" to mapOf("type" to "integer", "description" to "Номер индекса [1..N] элемента"),
                            "target" to mapOf("type" to "string", "description" to "Текст или описание элемента"),
                            "duration_ms" to mapOf("type" to "integer", "description" to "Длительность зажатия в миллисекундах (по умолчанию 1000)")
                        )
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "swipe",
                    description = "Прокрутить экран или смахнуть в указанном направлении (down, up, left, right)",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "direction" to mapOf(
                                "type" to "string",
                                "enum" to listOf("down", "up", "left", "right"),
                                "description" to "Направление свайпа: down (прокрутка вниз), up (прокрутка вверх), left, right"
                            )
                        ),
                        "required" to listOf("direction")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "open_app",
                    description = "Запустить любое приложение на смартфоне по его названию (например: Opera, Telegram, Chrome, Камера, Настройки, Музыка, ВКонтакте, Карты)",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "app_name" to mapOf("type" to "string", "description" to "Название приложения для запуска")
                        ),
                        "required" to listOf("app_name")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "press_back",
                    description = "Нажать системную кнопку «Назад» на телефоне",
                    parameters = mapOf("type" to "object", "properties" to emptyMap<String, Any>())
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "press_home",
                    description = "Нажать системную кнопку «Домой» (перейти на рабочий стол)",
                    parameters = mapOf("type" to "object", "properties" to emptyMap<String, Any>())
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "wait",
                    description = "Подождать загрузки страницы или завершения анимации",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "seconds" to mapOf("type" to "integer", "description" to "Количество секунд ожидания (1..10)")
                        ),
                        "required" to listOf("seconds")
                    )
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "inspect_screen",
                    description = "Осмотреть экран: возвращает свежую карту всех видимых элементов, кнопок, полей ввода и текста с номерами индексов [1..N]",
                    parameters = mapOf("type" to "object", "properties" to emptyMap<String, Any>())
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "get_device_info",
                    description = "Получить сведения об устройстве: модель телефона, заряд батареи, память и сеть",
                    parameters = mapOf("type" to "object", "properties" to emptyMap<String, Any>())
                )
            ),
            ToolDefinitionDto(
                function = FunctionDefinitionDto(
                    name = "task_complete",
                    description = "Завершить задачу и сформировать итоговый голосовой ответ пользователю",
                    parameters = mapOf(
                        "type" to "object",
                        "properties" to mapOf(
                            "summary" to mapOf("type" to "string", "description" to "Краткий и понятный итог выполнения для пользователя")
                        ),
                        "required" to listOf("summary")
                    )
                )
            )
        )
    }

    suspend fun executeTool(name: String, argumentsJson: String): String = withContext(Dispatchers.Main) {
        val argsObj: JsonObject = try {
            if (argumentsJson.isNotBlank()) {
                JsonParser.parseString(argumentsJson).asJsonObject
            } else {
                JsonObject()
            }
        } catch (_: Exception) {
            JsonObject()
        }

        return@withContext when (name) {
            "tap", "click", "click_screen_element" -> {
                val elementIndex = argsObj.get("element")?.asInt ?: argsObj.get("target_index")?.asInt ?: argsObj.get("index")?.asInt
                val targetText = argsObj.get("target")?.asString ?: argsObj.get("target_text")?.asString ?: argsObj.get("text")?.asString
                val x = argsObj.get("x")?.asFloat
                val y = argsObj.get("y")?.asFloat

                if (x != null && y != null) {
                    systemControlTools.tapCoordinates(x, y)
                } else {
                    systemControlTools.executeAgentAction("click", elementIndex, targetText, null, null)
                }
            }
            "text", "type", "type_text" -> {
                val input = argsObj.get("input")?.asString ?: argsObj.get("text")?.asString ?: ""
                val elementIndex = argsObj.get("element")?.asInt ?: argsObj.get("index")?.asInt
                val targetText = argsObj.get("target")?.asString ?: argsObj.get("target_field")?.asString
                systemControlTools.executeAgentAction("type", elementIndex, targetText, input, null)
            }
            "long_press", "press_and_hold" -> {
                val elementIndex = argsObj.get("element")?.asInt ?: argsObj.get("index")?.asInt
                val targetText = argsObj.get("target")?.asString
                systemControlTools.executeAgentAction("long_press", elementIndex, targetText, null, null)
            }
            "swipe", "scroll", "scroll_screen" -> {
                val direction = argsObj.get("direction")?.asString ?: "down"
                systemControlTools.executeAgentAction("scroll", null, null, null, direction)
            }
            "open_app", "open_application" -> {
                val appName = argsObj.get("app_name")?.asString ?: argsObj.get("name")?.asString ?: "Браузер"
                val launchResult = appLauncherTools.launchApp(appName)
                kotlinx.coroutines.delay(600)
                val screenState = systemControlTools.inspectScreen()
                "$launchResult\n\nТЕКУЩИЙ ЭКРАН ПОСЛЕ ЗАПУСКА:\n$screenState"
            }
            "press_back" -> {
                systemControlTools.executeAgentAction("back", null, null, null, null)
            }
            "press_home" -> {
                systemControlTools.executeAgentAction("home", null, null, null, null)
            }
            "wait" -> {
                val sec = argsObj.get("seconds")?.asInt ?: 2
                systemControlTools.executeAgentAction("wait", sec, null, sec.toString(), null)
            }
            "search_web", "search_internet" -> {
                val query = argsObj.get("query")?.asString ?: ""
                webTools.searchWebHeadless(query)
            }
            "fetch_web_page", "read_web_page" -> {
                val url = argsObj.get("url")?.asString ?: ""
                webTools.fetchWebPageHeadless(url)
            }
            "get_weather" -> {
                val city = argsObj.get("city")?.asString ?: "Москва"
                webTools.getQuickWeather(city)
            }
            "get_wikipedia" -> {
                val topic = argsObj.get("topic")?.asString ?: ""
                webTools.getWikipediaSummary(topic)
            }
            "control_media", "media_control", "music_control" -> {
                val action = argsObj.get("action")?.asString ?: "toggle"
                mediaTools.controlMedia(action)
            }
            "set_volume", "volume_set" -> {
                val percent = argsObj.get("percent")?.asInt ?: argsObj.get("volume")?.asInt ?: 50
                mediaTools.setVolumePercent(percent)
            }
            "play_music", "play_track" -> {
                val query = argsObj.get("query")?.asString ?: argsObj.get("track")?.asString ?: ""
                val service = argsObj.get("service")?.asString ?: "yandex"
                navAndMediaTools.playMusicQuery(query, service)
            }
            "inspect_screen", "read_screen_content", "get_web_search_results", "agent_step" -> {
                systemControlTools.inspectScreen()
            }
            "get_device_info" -> {
                deviceInfoTools.getFullDeviceSummary()
            }
            "task_complete" -> {
                val summary = argsObj.get("summary")?.asString ?: "Задача успешно выполнена."
                "COMPLETE: $summary"
            }
            else -> {
                systemControlTools.executeAgentAction(name, null, null, null, null)
            }
        }
    }
}
