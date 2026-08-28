package com.antigravity.jarvis.ui.screens

import android.Manifest
import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.antigravity.jarvis.R
import com.antigravity.jarvis.service.JarvisAccessibilityService
import com.antigravity.jarvis.service.JarvisQuickTileService
import com.antigravity.jarvis.service.JarvisVoiceService
import com.antigravity.jarvis.ui.theme.JarvisBackground
import com.antigravity.jarvis.ui.theme.JarvisBorder
import com.antigravity.jarvis.ui.theme.JarvisCyan
import com.antigravity.jarvis.ui.theme.JarvisGreen
import com.antigravity.jarvis.ui.theme.JarvisRed
import com.antigravity.jarvis.ui.theme.JarvisSurface
import com.antigravity.jarvis.ui.theme.JarvisSurfaceElevated
import com.antigravity.jarvis.ui.theme.JarvisTextPrimary
import com.antigravity.jarvis.ui.theme.JarvisTextSecondary

@Composable
fun PermissionsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasContactsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasCallPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasOverlayPermission by remember {
        mutableStateOf(Settings.canDrawOverlays(context))
    }

    var hasBatteryExemption by remember {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }

    var isAccessibilityEnabled by remember {
        mutableStateOf(JarvisAccessibilityService.isRunning())
    }

    var isDefaultAssistant by remember {
        mutableStateOf(isJarvisDefaultAssistant(context))
    }

    var hasBtPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
    }

    val contactsAndCallLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasContactsPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        hasCallPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
    }

    val btLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasBtPermission = granted
    }

    val assistantRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultAssistant = isJarvisDefaultAssistant(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasMicPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                hasContactsPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                hasCallPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                hasOverlayPermission = Settings.canDrawOverlays(context)
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                hasBatteryExemption = powerManager.isIgnoringBatteryOptimizations(context.packageName)
                isAccessibilityEnabled = JarvisAccessibilityService.isRunning()
                isDefaultAssistant = isJarvisDefaultAssistant(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    hasBtPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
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
            text = "СИСТЕМНЫЕ РАЗРЕШЕНИЯ",
            style = MaterialTheme.typography.headlineMedium.copy(
                color = JarvisCyan,
                fontSize = 20.sp,
                letterSpacing = 1.5.sp
            )
        )
        Text(
            text = "Для полноценной работы в фоне, звонков и управления телефоном необходимы следующие права",
            style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextSecondary)
        )

        Spacer(modifier = Modifier.height(20.dp))

        // 1. Microphone
        PermissionCard(
            title = "Запись аудио (Микрофон)",
            description = "Необходимо для фонового прослушивания фразы «Джарвис» и распознавания ваших команд.",
            icon = Icons.Default.Mic,
            isGranted = hasMicPermission,
            buttonText = "Разрешить микрофон",
            onAction = {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Contacts and Calls
        PermissionCard(
            title = "Контакты и звонки",
            description = "Позволяет ассистенту находить контакты в телефонной книге и совершать прямые звонки («Позвони маме», «Набери +7...»).",
            icon = Icons.Default.Phone,
            isGranted = hasContactsPermission && hasCallPermission,
            buttonText = "Разрешить контакты и звонки",
            onAction = {
                contactsAndCallLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.CALL_PHONE
                    )
                )
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Overlay
        PermissionCard(
            title = "Отображение поверх окон (HUD)",
            description = "Позволяет выводить плавающий оверлей Джарвиса поверх любого открытого приложения или игры.",
            icon = Icons.Default.Layers,
            isGranted = hasOverlayPermission,
            buttonText = if (hasOverlayPermission) "Настройки разрешения" else "Открыть настройки окон",
            onAction = {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                context.startActivity(intent)
            },
            secondaryButtonText = if (hasOverlayPermission) "Проверить показ HUD" else null,
            onSecondaryAction = if (hasOverlayPermission) {
                {
                    JarvisVoiceService.showTestHud(context)
                    Toast.makeText(context, "Отправлен запрос на показ HUD...", Toast.LENGTH_SHORT).show()
                }
            } else null
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Battery Optimizations
        PermissionCard(
            title = "Работа без ограничений батареи",
            description = "Предотвращает закрытие ассистента системой Android при блокировке экрана.",
            icon = Icons.Default.BatteryChargingFull,
            isGranted = hasBatteryExemption,
            buttonText = "Отключить оптимизацию",
            onAction = {
                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 5. Accessibility
        PermissionCard(
            title = "Специальные возможности (Автоматизация)",
            description = "Позволяет ассистенту делать скриншоты, нажимать кнопки в приложениях, блокировать экран и читать контекст.\n\n⚠️ Если телефон пишет «Ограниченные настройки»: нажмите кнопку «1. Снять ограничение», в открывшемся окне нажмите три точки (⋮) вверху справа и выберите «Разрешить ограниченные настройки». Затем нажмите «2. Включить спец. возможности».",
            icon = Icons.Default.Accessibility,
            isGranted = isAccessibilityEnabled,
            buttonText = "1. Снять ограничение (Инфо о приложении)",
            onAction = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            },
            secondaryButtonText = "2. Включить спец. возможности",
            onSecondaryAction = {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 6. Bluetooth Headset
        PermissionCard(
            title = "Bluetooth Наушники (Кнопка гарнитуры)",
            description = "Позволяет вызывать Джарвиса по нажатию кнопки на Bluetooth-наушниках и говорить через встроенный микрофон гарнитуры.",
            icon = Icons.Default.Headset,
            isGranted = hasBtPermission,
            buttonText = "Разрешить Bluetooth",
            onAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    btLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 7. Default Voice Assistant
        PermissionCard(
            title = "Ассистент по умолчанию (Долгое нажатие)",
            description = "Назначьте Джарвиса главным ассистентом системы. Android направляет долгое удержание сенсора гарнитуры системному ассистенту, поэтому одного Bluetooth-разрешения недостаточно.",
            icon = Icons.Default.RecordVoiceOver,
            isGranted = isDefaultAssistant,
            buttonText = "Выбрать Джарвиса ассистентом",
            onAction = {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val roleManager = context.getSystemService(RoleManager::class.java)
                        if (roleManager?.isRoleAvailable(RoleManager.ROLE_ASSISTANT) == true) {
                            assistantRoleLauncher.launch(
                                roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                            )
                        } else {
                            assistantRoleLauncher.launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                        }
                    } else {
                        assistantRoleLauncher.launch(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                    }
                } catch (_: Exception) {
                    try {
                        assistantRoleLauncher.launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                    } catch (_: Exception) {
                        assistantRoleLauncher.launch(Intent(Settings.ACTION_SETTINGS))
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 8. Quick Settings Tile
        PermissionCard(
            title = "Кнопка Jarvis в быстрой шторке",
            description = "Добавляет отдельную системную кнопку. Одно нажатие сразу запускает запись команды и потоковую расшифровку.",
            icon = Icons.Default.Layers,
            isGranted = false,
            buttonText = "Добавить кнопку в шторку",
            onAction = { requestJarvisQuickTile(context) }
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun isJarvisDefaultAssistant(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager?.isRoleAvailable(RoleManager.ROLE_ASSISTANT) == true) {
            return roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        }
    }
    return Settings.Secure.getString(context.contentResolver, "assistant")
        ?.contains(context.packageName, ignoreCase = true) == true
}

private fun requestJarvisQuickTile(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val statusBarManager = context.getSystemService(StatusBarManager::class.java)
        statusBarManager.requestAddTileService(
            ComponentName(context, JarvisQuickTileService::class.java),
            "Jarvis · говорить",
            Icon.createWithResource(context, R.drawable.ic_quick_tile),
            context.mainExecutor
        ) { result: Int ->
            val message = if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                "Кнопка Jarvis добавлена"
            } else {
                "Если кнопка уже есть, найдите её в редакторе шторки"
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    } else {
        try {
            context.startActivity(Intent("android.settings.QUICK_SETTINGS_SETTINGS"))
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Откройте шторку, нажмите «Изменить» и перетащите плитку Jarvis",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

@Composable
fun PermissionCard(
    title: String,
    description: String,
    icon: ImageVector,
    isGranted: Boolean,
    buttonText: String,
    onAction: () -> Unit,
    secondaryButtonText: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(JarvisSurface)
            .border(
                1.dp,
                if (isGranted) JarvisGreen.copy(alpha = 0.4f) else JarvisBorder,
                RoundedCornerShape(16.dp)
            )
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(JarvisSurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isGranted) JarvisGreen else JarvisCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = JarvisTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isGranted) JarvisGreen.copy(alpha = 0.15f)
                        else JarvisRed.copy(alpha = 0.15f)
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isGranted) Icons.Default.Check else Icons.Default.Close,
                        contentDescription = null,
                        tint = if (isGranted) JarvisGreen else JarvisRed,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isGranted) "ВКЛЮЧЕНО" else "НУЖНО",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (isGranted) JarvisGreen else JarvisRed,
                            fontSize = 10.sp
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium.copy(color = JarvisTextSecondary)
        )

        if (!isGranted) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JarvisSurfaceElevated,
                    contentColor = JarvisCyan
                )
            ) {
                Text(text = buttonText, fontWeight = FontWeight.SemiBold)
            }

            if (secondaryButtonText != null && onSecondaryAction != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onSecondaryAction,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = JarvisCyan,
                        contentColor = JarvisBackground
                    )
                ) {
                    Text(text = secondaryButtonText, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
