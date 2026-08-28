package com.antigravity.jarvis.ai

import com.antigravity.jarvis.ai.models.ChatCompletionRequest
import com.antigravity.jarvis.ai.models.ChatCompletionResponse
import com.antigravity.jarvis.ai.models.ChatMessageDto
import com.antigravity.jarvis.ai.models.ToolDefinitionDto
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class DeepSeekClient(
    private val apiKeyProvider: () -> String,
    private val modelProvider: () -> String
) {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun sendChatCompletion(
        messages: List<ChatMessageDto>,
        tools: List<ToolDefinitionDto>? = null
    ): ChatCompletionResponse = withContext(Dispatchers.IO) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            throw IllegalStateException("Ключ DeepSeek API не задан. Пожалуйста, укажите его на вкладке «Настройки».")
        }

        val requestDto = ChatCompletionRequest(
            model = modelProvider().ifBlank { "deepseek-v4-flash" },
            messages = messages,
            // Lower variance makes intent extraction and tool selection more repeatable,
            // while the system prompt still provides the assistant's conversational style.
            temperature = 0.3,
            tools = tools,
            toolChoice = if (!tools.isNullOrEmpty()) "auto" else null
        )

        val requestBody = gson.toJson(requestDto).toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url("https://api.deepseek.com/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        val response = httpClient.newCall(request).execute()
        val responseBody = response.body?.string() ?: ""

        if (!response.isSuccessful) {
            val errorMessage = try {
                val json = JsonParser.parseString(responseBody).asJsonObject
                json.getAsJsonObject("error")?.get("message")?.asString ?: responseBody
            } catch (_: Exception) {
                responseBody
            }

            val friendlyMsg = when (response.code) {
                401 -> "Неверный API ключ DeepSeek. Проверьте ключ в настройках."
                402 -> "Недостаточно средств на балансе аккаунта DeepSeek."
                429 -> "Превышен лимит запросов к DeepSeek API. Попробуйте чуть позже."
                500, 503 -> "Серверы DeepSeek временно перегружены. Попробуйте снова через несколько секунд."
                else -> "Ошибка DeepSeek (${response.code}): $errorMessage"
            }
            throw Exception(friendlyMsg)
        }

        return@withContext gson.fromJson(responseBody, ChatCompletionResponse::class.java)
    }

    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            throw IllegalStateException("Введите API ключ для проверки")
        }

        val testMessage = listOf(ChatMessageDto(role = "user", content = "Ответь одним словом: 'Работаю'"))
        val response = sendChatCompletion(testMessage, null)
        return@withContext (response.choices?.firstOrNull()?.message?.content as? String) ?: "Связь установлена"
    }
}
