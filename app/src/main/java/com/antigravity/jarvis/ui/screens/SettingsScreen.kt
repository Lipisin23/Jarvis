package com.antigravity.jarvis.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.jarvis.ai.DeepSeekClient
import com.antigravity.jarvis.data.AppPreferences
import com.antigravity.jarvis.data.WakeWordProfiles
import com.antigravity.jarvis.service.JarvisVoiceService
import com.antigravity.jarvis.ui.components.WaveformVisualizer
import com.antigravity.jarvis.ui.theme.JarvisBackground
import com.antigravity.jarvis.ui.theme.JarvisBorder
import com.antigravity.jarvis.ui.theme.JarvisCyan
import com.antigravity.jarvis.ui.theme.JarvisGreen
import com.antigravity.jarvis.ui.theme.JarvisRed
import com.antigravity.jarvis.ui.theme.JarvisSurface
import com.antigravity.jarvis.ui.theme.JarvisSurfaceElevated
import com.antigravity.jarvis.ui.theme.JarvisTextPrimary
import com.antigravity.jarvis.ui.theme.JarvisTextSecondary
import com.antigravity.jarvis.voice.SpeechRecognizerHelper
import com.antigravity.jarvis.voice.TextToSpeechHelper
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val installedVersion = remember(context.packageName) {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toLong()
        }
        "Версия ${packageInfo.versionName ?: "—"} ($versionCode)"
    }
    val scope = rememberCoroutineScope()
    val ttsHelper = remember { TextToSpeechHelper(context, preferences) }
    val speechRecognizerHelper = remember { SpeechRecognizerHelper(context) }

    var deepSeekKey by remember { mutableStateOf(preferences.deepSeekApiKey) }
    var showDeepSeekKey by remember { mutableStateOf(false) }
    var selectedDeepSeekModel by remember { mutableStateOf(preferences.deepSeekModel) }

    var operationMode by remember { mutableStateOf(preferences.operationMode) }
    var assistantName by remember { mutableStateOf(preferences.assistantName) }
    var customWakeWords by remember { mutableStateOf(preferences.customWakeWords) }

    var wakeWordEnabled by remember { mutableStateOf(preferences.isWakeWordEnabled) }
    var wakeSensitivity by remember { mutableStateOf(preferences.wakeSensitivity) }

    // TTS & Voice Management States
    var ttsEngine by remember { mutableStateOf(preferences.ttsEngine) }
    var fishAudioApiKey by remember { mutableStateOf(preferences.fishAudioApiKey) }
    var showFishAudioKey by remember { mutableStateOf(false) }
    var ttsPitch by remember { mutableFloatStateOf(preferences.ttsPitch) }
    var selectedVoiceRefId by remember { mutableStateOf(preferences.selectedVoiceReferenceId) }
    var availableVoices by remember { mutableStateOf(preferences.getAllVoices()) }
    var showAddVoiceDialog by remember { mutableStateOf(false) }
    var newVoiceName by remember { mutableStateOf("") }
    var newVoiceRefId by remember { mutableStateOf("") }

    var overlayEnabled by remember { mutableStateOf(preferences.isOverlayEnabled) }
    var ttsSpeed by remember { mutableFloatStateOf(preferences.ttsSpeed) }
    var followUpTimeout by remember { mutableIntStateOf(preferences.followUpTimeoutSec) }

    var isTestingApi by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var isTestSuccess by remember { mutableStateOf(false) }

    // Voice Input Test States
    var isSttListening by remember { mutableStateOf(false) }
    var sttRmsLevel by remember { mutableFloatStateOf(0f) }
    var sttRecognizedText by remember { mutableStateOf("Нажмите «Начать тест» и скажите что-нибудь") }
    var sttStatusText by remember { mutableStateOf("Микрофон готов") }

    // Voice Output Test States
    var testTtsPhrase by remember { mutableStateOf("Привет! Это проверка нейросетевого голоса. Система синтеза речи готова к работе.") }
    var isTtsPlaying by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        speechRecognizerHelper.setListener(object : SpeechRecognizerHelper.Listener {
            override fun onReadyForSpeech() {
                isSttListening = true
                sttStatusText = "Слушаю вас..."
                sttRecognizedText = "Говорите..."
            }

            override fun onRmsChanged(rmsdB: Float) {
                sttRmsLevel = rmsdB
            }

            override fun onPartialResults(partialText: String) {
                sttRecognizedText = partialText
            }

            override fun onFinalResult(recognizedText: String) {
                isSttListening = false
                sttStatusText = "Распознавание завершено"
                sttRecognizedText = if (recognizedText.isNotBlank()) "«$recognizedText»" else "Речь не обнаружена"
            }

            override fun onError(errorCode: Int, errorMessage: String) {
                isSttListening = false
                sttStatusText = "Ошибка: $errorMessage"
                sttRmsLevel = 0f
            }
        })

        onDispose {
            speechRecognizerHelper.destroy()
            ttsHelper.shutdown()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisBackground)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = "НАСТРОЙКИ СИСТЕМЫ",
            style = MaterialTheme.typography.headlineMedium.copy(
                color = JarvisCyan,
                fontSize = 20.sp,
                letterSpacing = 1.5.sp
            )
        )
        Text(
            text = "Конфигурация DeepSeek AI, микрофона и нейросетевого голоса",
            style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextSecondary)
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 1. AI Provider Card
        SettingsCard(title = "НЕЙРОСЕТЬ DEEPSEEK (МОЗГ ДЖАРВИСА)") {
            OutlinedTextField(
                value = deepSeekKey,
                onValueChange = {
                    deepSeekKey = it
                    testResultText = null
                },
                label = { Text("DeepSeek API Key (sk-...)") },
                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = JarvisCyan) },
                trailingIcon = {
                    IconButton(onClick = { showDeepSeekKey = !showDeepSeekKey }) {
                        Icon(
                            if (showDeepSeekKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = null,
                            tint = JarvisTextSecondary
                        )
                    }
                },
                visualTransformation = if (showDeepSeekKey) VisualTransformation.None else PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisCyan,
                    unfocusedBorderColor = JarvisBorder,
                    focusedContainerColor = JarvisSurfaceElevated,
                    unfocusedContainerColor = JarvisSurfaceElevated
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text("Модель DeepSeek:", style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextSecondary))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "deepseek-v4-flash" to "V4 Flash",
                    "deepseek-v4-flash-vision-exp" to "V4 Vision Exp"
                ).forEach { (modelId, displayName) ->
                    val isSelected = selectedDeepSeekModel == modelId
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) JarvisCyan.copy(alpha = 0.2f) else JarvisSurfaceElevated)
                            .border(1.dp, if (isSelected) JarvisCyan else JarvisBorder, RoundedCornerShape(8.dp))
                            .clickable { selectedDeepSeekModel = modelId }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = if (isSelected) JarvisCyan else JarvisTextPrimary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    scope.launch {
                        isTestingApi = true
                        testResultText = null
                        val client = DeepSeekClient({ deepSeekKey.trim() }, { selectedDeepSeekModel })
                        try {
                            val reply = client.testConnection()
                            isTestingApi = false
                            isTestSuccess = true
                            testResultText = "Связь успешна: $reply"
                        } catch (e: Exception) {
                            isTestingApi = false
                            isTestSuccess = false
                            testResultText = "Ошибка: ${e.message}"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isTestingApi && deepSeekKey.isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = JarvisSurfaceElevated, contentColor = JarvisCyan)
            ) {
                if (isTestingApi) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = JarvisCyan, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Проверка ключа...")
                } else {
                    Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ПРОВЕРИТЬ DEEPSEEK API", fontWeight = FontWeight.Bold)
                }
            }

            testResultText?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = if (isTestSuccess) JarvisGreen else JarvisRed,
                        fontWeight = FontWeight.SemiBold
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 2. TTS Voice & Engine Selection Card
        SettingsCard(title = "СИНТЕЗ РЕЧИ: НАСТРОЙКА ГОЛОСА (TTS)") {
            Text(
                text = "Выберите движок озвучки ответов ассистента:",
                style = MaterialTheme.typography.bodySmall.copy(color = JarvisTextSecondary)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Engine Selector Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SensitivityChip(
                    label = "⚡ Fish Audio AI",
                    desc = "Нейросеть",
                    isSelected = ttsEngine == "fish_audio",
                    modifier = Modifier.weight(1f),
                    onClick = { ttsEngine = "fish_audio" }
                )
                SensitivityChip(
                    label = "🔊 Системный TTS",
                    desc = "Встроенный",
                    isSelected = ttsEngine == "system",
                    modifier = Modifier.weight(1f),
                    onClick = { ttsEngine = "system" }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (ttsEngine == "fish_audio") {
                // Fish Audio API Key Field
                OutlinedTextField(
                    value = fishAudioApiKey,
                    onValueChange = { fishAudioApiKey = it },
                    label = { Text("Fish Audio API Key (sk-...)") },
                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = JarvisCyan) },
                    trailingIcon = {
                        IconButton(onClick = { showFishAudioKey = !showFishAudioKey }) {
                            Icon(
                                if (showFishAudioKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null,
                                tint = JarvisTextSecondary
                            )
                        }
                    },
                    visualTransformation = if (showFishAudioKey) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = JarvisCyan,
                        unfocusedBorderColor = JarvisBorder,
                        focusedContainerColor = JarvisSurfaceElevated,
                        unfocusedContainerColor = JarvisSurfaceElevated
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Выберите голос ассистента из каталога:",
                    style = MaterialTheme.typography.bodySmall.copy(color = JarvisTextSecondary)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Voices List
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableVoices.forEach { voice ->
                        val isSelected = selectedVoiceRefId.equals(voice.referenceId, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) JarvisCyan.copy(alpha = 0.15f) else JarvisSurfaceElevated)
                                .border(
                                    1.dp,
                                    if (isSelected) JarvisCyan else JarvisBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    selectedVoiceRefId = voice.referenceId
                                    preferences.selectedVoiceReferenceId = voice.referenceId
                                }
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Default.Check else Icons.Default.RecordVoiceOver,
                                        contentDescription = null,
                                        tint = if (isSelected) JarvisCyan else JarvisTextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = voice.name,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    color = if (isSelected) JarvisCyan else JarvisTextPrimary,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            )
                                            if (voice.isPreset) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(JarvisCyan.copy(alpha = 0.2f))
                                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = "Базовый",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            color = JarvisCyan,
                                                            fontSize = 9.sp
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "ID: " + voice.referenceId.take(12) + "...",
                                            style = MaterialTheme.typography.labelSmall.copy(color = JarvisTextSecondary)
                                        )
                                    }
                                }

                                if (!voice.isPreset) {
                                    IconButton(
                                        onClick = {
                                            preferences.deleteCustomVoice(voice.referenceId)
                                            availableVoices = preferences.getAllVoices()
                                            selectedVoiceRefId = preferences.selectedVoiceReferenceId
                                            Toast.makeText(context, "Голос «${voice.name}» удален", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Удалить голос",
                                            tint = JarvisRed.copy(alpha = 0.8f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Add Custom Voice Button
                OutlinedButton(
                    onClick = { showAddVoiceDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = JarvisCyan)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = "ДОБАВИТЬ СВОЙ ГОЛОС", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text("Скорость речи: ${String.format("%.2f", ttsSpeed)}x", style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = ttsSpeed,
                    onValueChange = { ttsSpeed = it },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(thumbColor = JarvisCyan, activeTrackColor = JarvisCyan)
                )
            } else {
                Text(
                    text = "Стандартный системный синтезатор речи Android (работает мгновенно, без интернета и без API-ключей).",
                    style = MaterialTheme.typography.bodySmall.copy(color = JarvisTextSecondary)
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text("Скорость речи: ${String.format("%.2f", ttsSpeed)}x", style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = ttsSpeed,
                    onValueChange = { ttsSpeed = it },
                    valueRange = 0.5f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = JarvisCyan, activeTrackColor = JarvisCyan)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text("Высота тона: ${String.format("%.2f", ttsPitch)}x", style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = ttsPitch,
                    onValueChange = { ttsPitch = it },
                    valueRange = 0.5f..1.5f,
                    colors = SliderDefaults.colors(thumbColor = JarvisCyan, activeTrackColor = JarvisCyan)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Voice Test Section
            OutlinedTextField(
                value = testTtsPhrase,
                onValueChange = { testTtsPhrase = it },
                label = { Text("Тестовая фраза для озвучки") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisCyan,
                    unfocusedBorderColor = JarvisBorder,
                    focusedContainerColor = JarvisSurfaceElevated,
                    unfocusedContainerColor = JarvisSurfaceElevated
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        preferences.ttsEngine = ttsEngine
                        preferences.fishAudioApiKey = fishAudioApiKey
                        preferences.ttsSpeed = ttsSpeed
                        preferences.ttsPitch = ttsPitch
                        preferences.selectedVoiceReferenceId = selectedVoiceRefId
                        isTtsPlaying = true
                        ttsHelper.speak(testTtsPhrase) {
                            isTtsPlaying = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisCyan,
                        contentColor = JarvisBackground
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = if (isTtsPlaying) "ОЗВУЧИВАЮ..." else "ОЗВУЧИТЬ", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = {
                        ttsHelper.stop()
                        isTtsPlaying = false
                    },
                    modifier = Modifier.weight(0.7f),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = JarvisRed)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "СТОП")
                }
            }
        }

        // Add Voice Dialog
        if (showAddVoiceDialog) {
            AlertDialog(
                onDismissRequest = { showAddVoiceDialog = false },
                title = {
                    Text(
                        text = "Добавить голос Fish Audio",
                        style = MaterialTheme.typography.titleMedium.copy(color = JarvisCyan, fontWeight = FontWeight.Bold)
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Введите название и ID модели голоса из каталога Fish Audio (reference_id):",
                            style = MaterialTheme.typography.bodySmall.copy(color = JarvisTextSecondary)
                        )
                        OutlinedTextField(
                            value = newVoiceName,
                            onValueChange = { newVoiceName = it },
                            label = { Text("Название голоса (например, Оптимус)") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = JarvisCyan,
                                unfocusedBorderColor = JarvisBorder,
                                focusedContainerColor = JarvisSurfaceElevated,
                                unfocusedContainerColor = JarvisSurfaceElevated
                            )
                        )
                        OutlinedTextField(
                            value = newVoiceRefId,
                            onValueChange = { newVoiceRefId = it },
                            label = { Text("Voice / Reference ID") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = JarvisCyan,
                                unfocusedBorderColor = JarvisBorder,
                                focusedContainerColor = JarvisSurfaceElevated,
                                unfocusedContainerColor = JarvisSurfaceElevated
                            )
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (newVoiceName.isNotBlank() && newVoiceRefId.isNotBlank()) {
                                preferences.addCustomVoice(newVoiceName.trim(), newVoiceRefId.trim())
                                availableVoices = preferences.getAllVoices()
                                selectedVoiceRefId = newVoiceRefId.trim()
                                preferences.selectedVoiceReferenceId = selectedVoiceRefId
                                newVoiceName = ""
                                newVoiceRefId = ""
                                showAddVoiceDialog = false
                                Toast.makeText(context, "Голос добавлен!", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisBackground)
                    ) {
                        Text("ДОБАВИТЬ", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddVoiceDialog = false }) {
                        Text("ОТМЕНА", color = JarvisTextSecondary)
                    }
                },
                containerColor = JarvisSurface,
                shape = RoundedCornerShape(16.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 3. STT Voice Input Test Card
        SettingsCard(title = "ТЕСТИРОВАНИЕ МИКРОФОНА (STT)") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (isSttListening) JarvisGreen else JarvisCyan)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = sttStatusText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = if (isSttListening) JarvisGreen else JarvisTextSecondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }

                if (isSttListening) {
                    WaveformVisualizer(
                        rmsLevel = sttRmsLevel,
                        isListening = true,
                        modifier = Modifier.height(24.dp),
                        barCount = 8
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(JarvisSurfaceElevated)
                    .border(1.dp, JarvisBorder, RoundedCornerShape(10.dp))
                    .padding(14.dp)
            ) {
                Text(
                    text = sttRecognizedText,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        color = if (isSttListening) JarvisCyan else JarvisTextPrimary,
                        fontWeight = if (isSttListening) FontWeight.Bold else FontWeight.Normal
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    if (isSttListening) {
                        speechRecognizerHelper.stopListening()
                        isSttListening = false
                        sttStatusText = "Остановлено"
                    } else {
                        speechRecognizerHelper.startListening()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isSttListening) JarvisRed else JarvisCyan,
                    contentColor = JarvisBackground
                )
            ) {
                Icon(
                    imageVector = if (isSttListening) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isSttListening) "ОСТАНОВИТЬ ЗАПИСЬ" else "НАЧАТЬ ТЕСТ РАСПОЗНАВАНИЯ",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Operation Mode Card (Телефон vs Наушники)
        SettingsCard(title = "РЕЖИМ РАБОТЫ: ТЕЛЕФОН / НАУШНИК") {
            Text(
                text = "Выберите основной сценарий взаимодействия:",
                style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextSecondary)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Phone Mode Chip
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (operationMode == "phone") JarvisCyan else JarvisSurfaceElevated)
                        .border(1.dp, if (operationMode == "phone") JarvisCyan else JarvisBorder, RoundedCornerShape(10.dp))
                        .clickable { operationMode = "phone" }
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = "📱 ТЕЛЕФОН",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = if (operationMode == "phone") JarvisBackground else JarvisTextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Активация голосом по ключевому слову в комнате или кнопкой",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (operationMode == "phone") JarvisBackground.copy(alpha = 0.8f) else JarvisTextSecondary,
                                fontSize = 11.sp
                            )
                        )
                    }
                }

                // Headset Mode Chip
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (operationMode == "headset") JarvisCyan else JarvisSurfaceElevated)
                        .border(1.dp, if (operationMode == "headset") JarvisCyan else JarvisBorder, RoundedCornerShape(10.dp))
                        .clickable { operationMode = "headset" }
                        .padding(12.dp)
                ) {
                    Column {
                        Text(
                            text = "🎧 НАУШНИК",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = if (operationMode == "headset") JarvisBackground else JarvisTextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Активация по кнопке блютуз гарнитуры без лишней фоновой прослушки",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = if (operationMode == "headset") JarvisBackground.copy(alpha = 0.8f) else JarvisTextSecondary,
                                fontSize = 11.sp
                            )
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5. Activation Words & Assistant Name
        SettingsCard(title = "ИМЯ И СЛОВА АКТИВАЦИИ") {
            OutlinedTextField(
                value = assistantName,
                onValueChange = {
                    assistantName = it
                    customWakeWords = WakeWordProfiles.editorValue(it, customWakeWords)
                },
                label = { Text("Имя ассистента") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisCyan,
                    unfocusedBorderColor = JarvisBorder,
                    focusedContainerColor = JarvisSurfaceElevated,
                    unfocusedContainerColor = JarvisSurfaceElevated
                )
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = customWakeWords,
                onValueChange = { customWakeWords = it },
                label = { Text("Фразы активации (через запятую)") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JarvisCyan,
                    unfocusedBorderColor = JarvisBorder,
                    focusedContainerColor = JarvisSurfaceElevated,
                    unfocusedContainerColor = JarvisSurfaceElevated
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Голосовая активация (Wake Word)", style = MaterialTheme.typography.bodyLarge)
                    Text("Слушать ключевое слово в фоне", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(
                    checked = wakeWordEnabled,
                    onCheckedChange = { wakeWordEnabled = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = JarvisCyan, checkedTrackColor = JarvisSurfaceElevated)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text("Чувствительность микрофона:", style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextSecondary))
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SensitivityChip(
                    label = "Низкая",
                    desc = "Вблизи",
                    isSelected = wakeSensitivity == "low",
                    modifier = Modifier.weight(1f),
                    onClick = { wakeSensitivity = "low" }
                )
                SensitivityChip(
                    label = "Средняя",
                    desc = "Стандарт",
                    isSelected = wakeSensitivity == "medium",
                    modifier = Modifier.weight(1f),
                    onClick = { wakeSensitivity = "medium" }
                )
                SensitivityChip(
                    label = "Высокая",
                    desc = "Издалека",
                    isSelected = wakeSensitivity == "high",
                    modifier = Modifier.weight(1f),
                    onClick = { wakeSensitivity = "high" }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 6. Assistant Behavior Card
        SettingsCard(title = "ПОВЕДЕНИЕ И ОКНА") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Плавающий HUD Оверлей", style = MaterialTheme.typography.bodyLarge)
                    Text("Показывать неоновый виджет поверх окон", style = MaterialTheme.typography.bodyMedium)
                }
                Switch(
                    checked = overlayEnabled,
                    onCheckedChange = { overlayEnabled = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = JarvisCyan, checkedTrackColor = JarvisSurfaceElevated)
                )
            }

            if (overlayEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        if (android.provider.Settings.canDrawOverlays(context)) {
                            com.antigravity.jarvis.service.JarvisVoiceService.showTestHud(context)
                            Toast.makeText(context, "Отправлен запрос на показ HUD...", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Включите разрешение «Отображение поверх окон» на вкладке «Доступы»", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = JarvisCyan)
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Проверить показ HUD на экране", color = JarvisCyan)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text("Окно продолжения диалога: $followUpTimeout сек", style = MaterialTheme.typography.bodyLarge)
            Slider(
                value = followUpTimeout.toFloat(),
                onValueChange = { followUpTimeout = it.toInt() },
                valueRange = 2f..10f,
                steps = 7,
                colors = SliderDefaults.colors(thumbColor = JarvisCyan, activeTrackColor = JarvisCyan)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Main Save Button
        Button(
            onClick = {
                preferences.deepSeekApiKey = deepSeekKey.trim()
                preferences.deepSeekModel = selectedDeepSeekModel
                preferences.operationMode = operationMode
                preferences.assistantName = assistantName.trim()
                preferences.customWakeWords = WakeWordProfiles.editorValue(assistantName, customWakeWords)
                preferences.isWakeWordEnabled = wakeWordEnabled
                preferences.wakeSensitivity = wakeSensitivity
                preferences.isOverlayEnabled = overlayEnabled
                preferences.selectedVoiceReferenceId = selectedVoiceRefId
                preferences.ttsEngine = ttsEngine
                preferences.fishAudioApiKey = fishAudioApiKey.trim()
                preferences.ttsSpeed = ttsSpeed
                preferences.ttsPitch = ttsPitch
                preferences.followUpTimeoutSec = followUpTimeout

                // Restart service to apply runtime settings
                context.startService(Intent(context, JarvisVoiceService::class.java).apply {
                    action = JarvisVoiceService.ACTION_APPLY_SETTINGS
                })

                Toast.makeText(context, "Все настройки успешно сохранены!", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = JarvisCyan, contentColor = JarvisBackground)
        ) {
            Icon(Icons.Default.Save, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("СОХРАНИТЬ ВСЕ НАСТРОЙКИ", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = installedVersion,
            modifier = Modifier.fillMaxWidth(),
            color = JarvisTextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(JarvisSurface)
            .border(1.dp, JarvisBorder, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                color = JarvisCyan,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        )
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
fun SensitivityChip(
    label: String,
    desc: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) JarvisSurfaceElevated else JarvisBackground)
            .border(
                1.dp,
                if (isSelected) JarvisCyan else JarvisBorder,
                RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 8.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = if (isSelected) JarvisCyan else JarvisTextPrimary,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 12.sp
                )
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = JarvisTextSecondary,
                    fontSize = 9.sp
                )
            )
        }
    }
}
