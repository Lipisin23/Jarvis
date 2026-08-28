package com.antigravity.jarvis

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.antigravity.jarvis.service.JarvisVoiceService
import com.antigravity.jarvis.ui.screens.ChatScreen
import com.antigravity.jarvis.ui.screens.HomeScreen
import com.antigravity.jarvis.ui.screens.PermissionsScreen
import com.antigravity.jarvis.ui.screens.SettingsScreen
import com.antigravity.jarvis.ui.theme.JarvisBackground
import com.antigravity.jarvis.ui.theme.JarvisCyan
import com.antigravity.jarvis.ui.theme.JarvisSurface
import com.antigravity.jarvis.ui.theme.JarvisTextDim
import com.antigravity.jarvis.ui.theme.JarvisTextSecondary
import com.antigravity.jarvis.ui.theme.JarvisTheme

enum class NavigationTab(val label: String, val icon: ImageVector) {
    HOME("Главная", Icons.Default.Home),
    CHAT("Диалог", Icons.AutoMirrored.Filled.Chat),
    SETTINGS("Настройки", Icons.Default.Settings),
    PERMISSIONS("Доступы", Icons.Default.Security)
}

class MainActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.RECORD_AUDIO] == true) {
            startJarvisService()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        checkAndRequestPermissions()

        val preferences = (application as JarvisApp).preferences

        setContent {
            JarvisTheme {
                MainAppContent(
                    preferences = preferences
                )
            }
        }
    }

    private fun checkAndRequestPermissions() {
        val permissionsToRequest = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        val allGranted = permissionsToRequest.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

        if (allGranted) {
            startJarvisService()
        } else {
            requestPermissionLauncher.launch(permissionsToRequest.toTypedArray())
        }
    }

    private fun startJarvisService() {
        val serviceIntent = Intent(this, JarvisVoiceService::class.java).apply {
            action = JarvisVoiceService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }
}

@Composable
fun MainAppContent(
    preferences: com.antigravity.jarvis.data.AppPreferences
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(NavigationTab.HOME.ordinal) }
    var prefilledChatText by rememberSaveable { mutableStateOf("") }
    val tabs = NavigationTab.entries

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = JarvisSurface,
                tonalElevation = 8.dp
            ) {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = {
                            Text(
                                text = tab.label,
                                fontSize = 11.sp
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = JarvisBackground,
                            selectedTextColor = JarvisCyan,
                            indicatorColor = JarvisCyan,
                            unselectedIconColor = JarvisTextDim,
                            unselectedTextColor = JarvisTextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(JarvisBackground)
                .padding(innerPadding)
        ) {
            when (NavigationTab.entries[selectedTab]) {
                NavigationTab.HOME -> HomeScreen(
                    preferences = preferences,
                    onNavigateToChat = { command ->
                        if (!command.isNullOrBlank()) {
                            prefilledChatText = command
                        }
                        selectedTab = NavigationTab.CHAT.ordinal
                    },
                    onNavigateToSettings = { selectedTab = NavigationTab.SETTINGS.ordinal }
                )
                NavigationTab.CHAT -> ChatScreen(
                    preferences = preferences,
                    initialInputText = prefilledChatText,
                    onInputTextConsumed = { prefilledChatText = "" }
                )
                NavigationTab.SETTINGS -> SettingsScreen(preferences = preferences)
                NavigationTab.PERMISSIONS -> PermissionsScreen()
            }
        }
    }
}
