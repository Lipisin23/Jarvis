package com.antigravity.jarvis.ai.models

import com.google.gson.annotations.SerializedName

// --- OpenAI / DeepSeek Compatible Models ---

data class ChatCompletionRequest(
    @SerializedName("model") val model: String,
    @SerializedName("messages") val messages: List<ChatMessageDto>,
    @SerializedName("temperature") val temperature: Double = 0.7,
    @SerializedName("tools") val tools: List<ToolDefinitionDto>? = null,
    @SerializedName("tool_choice") val toolChoice: String? = null
)

data class ChatMessageDto(
    @SerializedName("role") val role: String, // "system", "user", "assistant", "tool"
    @SerializedName("content") val content: Any? = null, // String or List of content parts for multimodal/vision
    @SerializedName("tool_calls") val toolCalls: List<ToolCallDto>? = null,
    @SerializedName("tool_call_id") val toolCallId: String? = null,
    @SerializedName("name") val name: String? = null
)

data class ToolDefinitionDto(
    @SerializedName("type") val type: String = "function",
    @SerializedName("function") val function: FunctionDefinitionDto
)

data class FunctionDefinitionDto(
    @SerializedName("name") val name: String,
    @SerializedName("description") val description: String,
    @SerializedName("parameters") val parameters: Map<String, Any>
)

data class ToolCallDto(
    @SerializedName("id") val id: String,
    @SerializedName("type") val type: String = "function",
    @SerializedName("function") val function: FunctionCallDto
)

data class FunctionCallDto(
    @SerializedName("name") val name: String,
    @SerializedName("arguments") val arguments: String // JSON string
)

data class ChatCompletionResponse(
    @SerializedName("id") val id: String?,
    @SerializedName("choices") val choices: List<ChoiceDto>?,
    @SerializedName("error") val error: ApiErrorDto?
)

data class ChoiceDto(
    @SerializedName("index") val index: Int,
    @SerializedName("message") val message: ChatMessageDto,
    @SerializedName("finish_reason") val finishReason: String?
)

data class ApiErrorDto(
    @SerializedName("message") val message: String?,
    @SerializedName("type") val type: String?,
    @SerializedName("code") val code: String?
)
