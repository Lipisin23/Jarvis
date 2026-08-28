package com.antigravity.jarvis.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.jarvis.data.AppPreferences
import com.antigravity.jarvis.service.JarvisState
import com.antigravity.jarvis.service.JarvisVoiceService
import com.antigravity.jarvis.ui.components.ArcReactorView
import com.antigravity.jarvis.ui.components.WaveformVisualizer
import com.antigravity.jarvis.ui.theme.JarvisBackground
import com.antigravity.jarvis.ui.theme.JarvisBorder
import com.antigravity.jarvis.ui.theme.JarvisCyan
import com.antigravity.jarvis.ui.theme.JarvisGold
import com.antigravity.jarvis.ui.theme.JarvisGreen
import com.antigravity.jarvis.ui.theme.JarvisSurface
import com.antigravity.jarvis.ui.theme.JarvisSurfaceElevated
import com.antigravity.jarvis.ui.theme.JarvisTextDim
import com.antigravity.jarvis.ui.theme.JarvisTextPrimary
import com.antigravity.jarvis.ui.theme.JarvisTextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    preferences: AppPreferences,
    onNavigateToChat: (String?) -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val serviceState by JarvisVoiceService.serviceState.collectAsState()
    val rmsLevel by JarvisVoiceService.rmsLevel.collectAsState()
    val liveTranscript by JarvisVoiceService.liveTranscript.collectAsState()

    var currentMode by remember { mutableStateOf(preferences.operationMode) }

    val statusText = when (serviceState) {
        JarvisState.IDLE_WAKE_WORD -> if (currentMode == "headset") "РЕЖИМ НАУШНИКА (КНОПКА ГАРНИТУРЫ)" else "ОЖИДАНИЕ «${preferences.assistantName.uppercase()}»"
        JarvisState.CHECKING_WAKE_WORD -> "РАСПОЗНАВАНИЕ ИМЕНИ..."
        JarvisState.LISTENING_USER_COMMAND -> "СЛУШАЮ ВАШУ КОМАНДУ..."
        JarvisState.THINKING -> "ОБРАБОТКА ДАННЫХ..."
        JarvisState.SPEAKING -> "ОТВЕЧАЕТ..."
        JarvisState.FOLLOW_UP_WAITING -> "ОЖИДАНИЕ СЛЕДУЮЩЕЙ КОМАНДЫ..."
    }

    val statusColor = when (serviceState) {
        JarvisState.IDLE_WAKE_WORD, JarvisState.CHECKING_WAKE_WORD -> JarvisCyan
        JarvisState.LISTENING_USER_COMMAND, JarvisState.FOLLOW_UP_WAITING -> JarvisCyan
        JarvisState.THINKING -> JarvisGold
        JarvisState.SPEAKING -> JarvisGreen
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisBackground)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top HUD Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "JARVIS AI SYSTEM",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        color = JarvisCyan,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                )
                Text(
                    text = "ACTIVE ENGINE: DEEPSEEK (${preferences.deepSeekModel})",
                    style = MaterialTheme.typography.labelSmall.copy(color = JarvisTextSecondary)
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(JarvisSurfaceElevated)
                    .border(1.dp, JarvisBorder, RoundedCornerShape(8.dp))
                    .clickable { onNavigateToSettings() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "CONFIG",
                    style = MaterialTheme.typography.labelSmall.copy(color = JarvisCyan)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Mode Switcher: Phone vs Headset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(JarvisSurfaceElevated)
                .border(1.dp, JarvisBorder, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Phone Mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (currentMode == "phone") JarvisCyan else Color.Transparent)
                    .clickable {
                        currentMode = "phone"
                        preferences.operationMode = "phone"
                        val intent = Intent(context, JarvisVoiceService::class.java).apply {
                            action = JarvisVoiceService.ACTION_APPLY_SETTINGS
                        }
                        androidx.core.content.ContextCompat.startForegroundService(context, intent)
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "📱 ТЕЛЕФОН",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = if (currentMode == "phone") JarvisBackground else JarvisTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Headset Mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (currentMode == "headset") JarvisCyan else Color.Transparent)
                    .clickable {
                        currentMode = "headset"
                        preferences.operationMode = "headset"
                        val intent = Intent(context, JarvisVoiceService::class.java).apply {
                            action = JarvisVoiceService.ACTION_APPLY_SETTINGS
                        }
                        androidx.core.content.ContextCompat.startForegroundService(context, intent)
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "🎧 НАУШНИК",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = if (currentMode == "headset") JarvisBackground else JarvisTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Arc Reactor Central Visualizer
        ArcReactorView(
            state = serviceState,
            rmsLevel = rmsLevel,
            size = 230.dp,
            onClick = {
                triggerVoiceService(context)
            }
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Audio Waveform Visualizer
        WaveformVisualizer(
            rmsLevel = rmsLevel,
            isListening = serviceState == JarvisState.LISTENING_USER_COMMAND ||
                    serviceState == JarvisState.FOLLOW_UP_WAITING,
            modifier = Modifier.height(36.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        if (serviceState == JarvisState.LISTENING_USER_COMMAND ||
            serviceState == JarvisState.FOLLOW_UP_WAITING ||
            liveTranscript.isNotBlank()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(JarvisSurface)
                    .border(1.dp, JarvisCyan.copy(alpha = 0.38f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "●  LIVE · ПОТОКОВАЯ РАСШИФРОВКА",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = JarvisCyan,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = liveTranscript.ifBlank { "Говорите — слова появятся здесь в реальном времени…" },
                    style = MaterialTheme.typography.bodyLarge.copy(color = JarvisTextPrimary)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }

        // Status Badge Pill
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(JarvisSurface)
                .border(1.dp, statusColor.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Manual Voice Trigger Button
        ElevatedButton(
            onClick = { triggerVoiceService(context) },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.elevatedButtonColors(
                containerColor = JarvisCyan,
                contentColor = JarvisBackground
            )
        ) {
            Icon(
                imageVector = if (serviceState == JarvisState.LISTENING_USER_COMMAND ||
                    serviceState == JarvisState.CHECKING_WAKE_WORD ||
                    serviceState == JarvisState.THINKING ||
                    serviceState == JarvisState.FOLLOW_UP_WAITING
                ) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = when (serviceState) {
                    JarvisState.SPEAKING -> "Перебить и слушать"
                    JarvisState.IDLE_WAKE_WORD -> "Слушать"
                    else -> "Остановить"
                },
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = when (serviceState) {
                    JarvisState.SPEAKING -> "ПЕРЕБИТЬ И ГОВОРИТЬ"
                    JarvisState.LISTENING_USER_COMMAND,
                    JarvisState.CHECKING_WAKE_WORD,
                    JarvisState.FOLLOW_UP_WAITING -> "ОСТАНОВИТЬ ПРОСЛУШИВАНИЕ"
                    JarvisState.THINKING -> "ОТМЕНИТЬ ОБРАБОТКУ"
                    JarvisState.IDLE_WAKE_WORD -> "ГОВОРИТЬ С ${preferences.assistantName.uppercase()}"
                },
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Example Voice Prompts Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(JarvisSurface)
                .border(1.dp, JarvisBorder, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "ПРИМЕРЫ ГОЛОСОВЫХ КОМАНД",
                style = MaterialTheme.typography.labelSmall.copy(color = JarvisCyan),
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val sampleCommands = listOf(
                    "Включи фонарик",
                    "Открой Яндекс Погоду",
                    "Поставь будильник на 7:30",
                    "Включи следующий трек",
                    "Сколько заряда батареи?",
                    "Какая погода в Москве?",
                    "Найди в интернете рецепт пасты",
                    "Поставь таймер на 5 минут"
                )

                for (cmd in sampleCommands) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(JarvisSurfaceElevated)
                            .border(1.dp, JarvisBorder, RoundedCornerShape(8.dp))
                            .clickable {
                                onNavigateToChat(cmd)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = JarvisTextPrimary,
                                fontSize = 12.sp
                            )
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun triggerVoiceService(context: Context) {
    val intent = Intent(context, JarvisVoiceService::class.java).apply {
        action = JarvisVoiceService.ACTION_TRIGGER_VOICE
    }
    androidx.core.content.ContextCompat.startForegroundService(context, intent)
}
