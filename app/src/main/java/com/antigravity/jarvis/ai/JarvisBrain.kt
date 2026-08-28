package com.antigravity.jarvis.ai

import com.antigravity.jarvis.ai.models.ChatMessageDto
import com.antigravity.jarvis.data.AppPreferences
import com.antigravity.jarvis.tools.JarvisToolRegistry
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class JarvisBrain(
    private val preferences: AppPreferences,
    private val toolRegistry: JarvisToolRegistry
) {
    private val deepSeekClient = DeepSeekClient(
        apiKeyProvider = { preferences.deepSeekApiKey },
        modelProvider = { preferences.deepSeekModel }
    )

    private val openAiHistory = mutableListOf<ChatMessageDto>()
    private val gson = Gson()

    init {
        resetHistory()
    }

    private fun buildSystemPrompt(): String {
        val deviceInfo = toolRegistry.deviceInfoTools.getFullDeviceSummary()
        val appsSummary = toolRegistry.appLauncherTools.getFullAppsCatalogForPrompt()
        return PromptTemplate.getSystemPrompt(
            assistantName = preferences.assistantName,
            deviceInfo = deviceInfo,
            appsSummary = appsSummary,
            operationMode = preferences.operationMode
        )
    }

    private fun resetHistory() {
        openAiHistory.clear()
        openAiHistory.add(ChatMessageDto(role = "system", content = buildSystemPrompt()))
    }

    suspend fun resetHistorySafely() {
        resetHistory()
    }

    suspend fun updateSystemPrompt() {
        if (openAiHistory.isNotEmpty() && openAiHistory.first().role == "system") {
            openAiHistory[0] = ChatMessageDto(role = "system", content = buildSystemPrompt())
        } else {
            openAiHistory.add(0, ChatMessageDto(role = "system", content = buildSystemPrompt()))
        }
    }

    suspend fun processUserQuery(
        userText: String,
        onToolExecuted: ((toolName: String, result: String) -> Unit)? = null
    ): String = withContext(Dispatchers.IO) {
        return@withContext try {
            processWithDeepSeek(userText, onToolExecuted)
        } catch (e: Exception) {
            val errorMsg = e.message ?: "Неизвестная ошибка"
            if (errorMsg.contains("400") || errorMsg.contains("format") || errorMsg.contains("sequence")) {
                resetHistory()
                try {
                    processWithDeepSeek(userText, onToolExecuted)
                } catch (retryEx: Exception) {
                    "Ошибка связи с ИИ: ${retryEx.message}"
                }
            } else {
                "Ошибка связи с ИИ: $errorMsg"
            }
        }
    }

    private fun sanitizeOpenAiHistory() {
        if (openAiHistory.isEmpty()) {
            openAiHistory.add(ChatMessageDto(role = "system", content = buildSystemPrompt()))
            return
        }

        if (openAiHistory.first().role != "system") {
            openAiHistory.add(0, ChatMessageDto(role = "system", content = buildSystemPrompt()))
        }

        val sanitized = mutableListOf<ChatMessageDto>()
        sanitized.add(openAiHistory.first())

        var i = 1
        while (i < openAiHistory.size) {
            val msg = openAiHistory[i]
            if (msg.role == "assistant" && !msg.toolCalls.isNullOrEmpty()) {
                val expectedToolIds = msg.toolCalls.map { it.id }.toSet()
                val toolResponses = mutableListOf<ChatMessageDto>()
                var j = i + 1
                while (j < openAiHistory.size && openAiHistory[j].role == "tool") {
                    toolResponses.add(openAiHistory[j])
                    j++
                }
                val providedToolIds = toolResponses.mapNotNull { it.toolCallId }.toSet()

                if (expectedToolIds == providedToolIds) {
                    sanitized.add(msg)
                    sanitized.addAll(toolResponses)
                    i = j
                } else {
                    if (msg.content != null && msg.content.toString().isNotBlank()) {
                        sanitized.add(ChatMessageDto(role = "assistant", content = msg.content))
                    }
                    i = j
                }
            } else if (msg.role == "tool") {
                i++
            } else {
                sanitized.add(msg)
                i++
            }
        }

        if (sanitized.size > 20) {
            val sys = sanitized.first()
            val recent = sanitized.takeLast(19)
            sanitized.clear()
            sanitized.add(sys)
            sanitized.addAll(recent)
        }

        openAiHistory.clear()
        openAiHistory.addAll(sanitized)
    }

    private suspend fun processWithDeepSeek(
        userText: String,
        onToolExecuted: ((toolName: String, result: String) -> Unit)?
    ): String {
        sanitizeOpenAiHistory()
        openAiHistory.add(ChatMessageDto(role = "user", content = userText))

        val tools = toolRegistry.getOpenAiTools()
        var loopCount = 0
        val maxLoops = 8

        while (loopCount < maxLoops) {
            loopCount++
            val response = deepSeekClient.sendChatCompletion(
                messages = openAiHistory,
                tools = tools
            )

            val choice = response.choices?.firstOrNull()
                ?: throw Exception(response.error?.message ?: "Пустой ответ от DeepSeek")

            val message = choice.message
            openAiHistory.add(message)

            val toolCalls = message.toolCalls
            if (!toolCalls.isNullOrEmpty()) {
                for (toolCall in toolCalls) {
                    val toolName = toolCall.function.name
                    val argsJson = toolCall.function.arguments
                    val toolResult = toolRegistry.executeTool(toolName, argsJson)

                    onToolExecuted?.invoke(toolName, toolResult)

                    openAiHistory.add(
                        ChatMessageDto(
                            role = "tool",
                            toolCallId = toolCall.id,
                            name = toolName,
                            content = toolResult
                        )
                    )

                    if (toolResult.startsWith("COMPLETE:")) {
                        return toolResult.removePrefix("COMPLETE:").trim()
                    }
                }
            } else {
                return (message.content as? String) ?: "Слушаю вас."
            }
        }

        return "Задача выполнена."
    }
}
