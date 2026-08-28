package com.antigravity.jarvis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.jarvis.ai.JarvisBrain
import com.antigravity.jarvis.data.AppPreferences
import com.antigravity.jarvis.data.ChatMessage
import com.antigravity.jarvis.data.SenderType
import com.antigravity.jarvis.service.JarvisVoiceService
import com.antigravity.jarvis.tools.JarvisToolRegistry
import com.antigravity.jarvis.ui.theme.JarvisBackground
import com.antigravity.jarvis.ui.theme.JarvisBorder
import com.antigravity.jarvis.ui.theme.JarvisCyan
import com.antigravity.jarvis.ui.theme.JarvisGold
import com.antigravity.jarvis.ui.theme.JarvisGreen
import com.antigravity.jarvis.ui.theme.JarvisSurface
import com.antigravity.jarvis.ui.theme.JarvisSurfaceElevated
import com.antigravity.jarvis.ui.theme.JarvisTextPrimary
import com.antigravity.jarvis.ui.theme.JarvisTextSecondary
import com.antigravity.jarvis.utils.TextFormatter
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    preferences: AppPreferences,
    initialInputText: String = "",
    onInputTextConsumed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val messages by JarvisVoiceService.chatMessages.collectAsState()
    val liveTranscript by JarvisVoiceService.liveTranscript.collectAsState()
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(initialInputText) {
        if (initialInputText.isNotBlank()) {
            inputText = initialInputText
            onInputTextConsumed()
        }
    }

    val brain = remember(context) { JarvisVoiceService.getBrain(context) }
    var previousSize by remember { mutableStateOf(0) }
    LaunchedEffect(messages.size) {
        if (messages.isEmpty()) {
            previousSize = 0
        } else if (messages.size > previousSize) {
            previousSize = messages.size
            try {
                listState.animateScrollToItem(messages.size - 1)
            } catch (_: Throwable) {
                try {
                    listState.scrollToItem(messages.size - 1)
                } catch (_: Throwable) {}
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisBackground)
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        // Chat Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "КОНСОЛЬ ДИАЛОГА",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        color = JarvisCyan,
                        fontSize = 18.sp,
                        letterSpacing = 1.sp
                    )
                )
                Text(
                    text = "Сообщений: ${messages.size}",
                    style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextSecondary)
                )
            }

            IconButton(onClick = {
                scope.launch { brain.resetHistorySafely() }
                JarvisVoiceService.clearConversation()
                android.widget.Toast.makeText(context, "История чата очищена", android.widget.Toast.LENGTH_SHORT).show()
            }) {
                Icon(
                    imageVector = Icons.Default.DeleteSweep,
                    contentDescription = "Очистить историю",
                    tint = JarvisTextSecondary
                )
            }
        }

        if (liveTranscript.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(JarvisCyan.copy(alpha = 0.09f))
                    .border(1.dp, JarvisCyan.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(JarvisCyan)
                )
                Spacer(modifier = Modifier.width(9.dp))
                Text(
                    text = liveTranscript,
                    style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextPrimary)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        // Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Скажите «Джарвис» или введите команду снизу для начала работы.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = JarvisTextSecondary
                            )
                        )
                    }
                }
            }

            items(messages, key = { it.id }) { message ->
                ChatMessageItem(message)
            }
        }

        // Bottom Input Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text("Введите команду или вопрос...", color = JarvisTextSecondary)
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisCyan,
                    unfocusedBorderColor = JarvisBorder,
                    focusedContainerColor = JarvisSurface,
                    unfocusedContainerColor = JarvisSurface,
                    focusedTextColor = JarvisTextPrimary,
                    unfocusedTextColor = JarvisTextPrimary
                ),
                maxLines = 3
            )

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = {
                    val text = inputText.trim()
                    if (text.isNotEmpty()) {
                        inputText = ""
                        JarvisVoiceService.addMessage(ChatMessage(sender = SenderType.USER, text = text))
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val reply = brain.processUserQuery(text) { toolName, result ->
                                    JarvisVoiceService.addMessage(
                                        ChatMessage(
                                            sender = SenderType.SYSTEM_TOOL,
                                            text = "Выполнен инструмент: $toolName",
                                            toolName = toolName,
                                            toolResult = result
                                        )
                                    )
                                }
                                JarvisVoiceService.addMessage(ChatMessage(sender = SenderType.JARVIS, text = reply))
                            } catch (e: Exception) {
                                JarvisVoiceService.addMessage(
                                    ChatMessage(
                                        sender = SenderType.JARVIS,
                                        text = "Ошибка: ${e.message}"
                                    )
                                )
                            }
                        }
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(JarvisCyan)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Отправить",
                    tint = JarvisBackground
                )
            }
        }
    }
}

@Composable
fun ChatMessageItem(message: ChatMessage) {
    when (message.sender) {
        SenderType.USER -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                        .background(JarvisSurfaceElevated)
                        .border(1.dp, JarvisCyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                        .padding(12.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "ВЫ",
                                style = MaterialTheme.typography.labelSmall.copy(color = JarvisCyan)
                            )
                            Text(
                                text = message.formattedTime,
                                style = MaterialTheme.typography.labelSmall.copy(color = JarvisTextSecondary, fontSize = 9.sp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = TextFormatter.formatForDisplay(message.text),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
        SenderType.JARVIS -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .clip(RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp))
                        .background(JarvisSurface)
                        .border(1.dp, JarvisBorder, RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp))
                        .padding(12.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "JARVIS",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = JarvisGreen,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = message.formattedTime,
                                style = MaterialTheme.typography.labelSmall.copy(color = JarvisTextSecondary, fontSize = 9.sp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = TextFormatter.formatForDisplay(message.text),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
            }
        }
        SenderType.SYSTEM_TOOL -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(JarvisBackground)
                    .border(1.dp, JarvisGold.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(10.dp)
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = Icons.Default.Build,
                        contentDescription = "Tool",
                        tint = JarvisGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Действие: ${message.toolName ?: "инструмент"}",
                            style = MaterialTheme.typography.labelSmall.copy(color = JarvisGold)
                        )
                        message.toolResult?.let { result ->
                            Text(
                                text = TextFormatter.formatForDisplay(result),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = JarvisTextSecondary,
                                    fontSize = 11.sp
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
