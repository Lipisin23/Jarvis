package com.antigravity.jarvis.service

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.antigravity.jarvis.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.N)
class JarvisQuickTileService : TileService() {
    private var listeningScope: CoroutineScope? = null
    private var stateJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
        stateJob?.cancel()
        listeningScope?.cancel()
        listeningScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        stateJob = listeningScope?.launch {
            JarvisVoiceService.serviceState.collectLatest {
                updateTileState()
            }
        }
    }

    override fun onStopListening() {
        stateJob?.cancel()
        stateJob = null
        listeningScope?.cancel()
        listeningScope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            val appIntent = packageManager.getLaunchIntentForPackage(packageName)
            appIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (appIntent != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val pendingIntent = PendingIntent.getActivity(
                        this,
                        30,
                        appIntent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                    startActivityAndCollapse(pendingIntent)
                } else {
                    startActivity(appIntent)
                }
            }
            return
        }

        val triggerIntent = Intent(this, JarvisVoiceService::class.java).apply {
            action = JarvisVoiceService.ACTION_TRIGGER_VOICE
        }
        ContextCompat.startForegroundService(this, triggerIntent)
        renderOptimisticNextState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val state = JarvisVoiceService.serviceState.value
        val subtitle = when {
            !JarvisVoiceService.isRunning -> "Служба выключена"
            state == JarvisState.SPEAKING -> "Говорит · нажмите, чтобы перебить"
            state == JarvisState.THINKING -> "Думает · нажмите, чтобы отменить"
            state == JarvisState.LISTENING_USER_COMMAND ||
                    state == JarvisState.CHECKING_WAKE_WORD ||
                    state == JarvisState.FOLLOW_UP_WAITING -> "Слушает · нажмите, чтобы остановить"
            else -> "Нажмите и говорите"
        }
        tile.state = if (state in setOf(
                JarvisState.LISTENING_USER_COMMAND,
                JarvisState.CHECKING_WAKE_WORD,
                JarvisState.FOLLOW_UP_WAITING,
                JarvisState.SPEAKING,
                JarvisState.THINKING
            )
        ) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Jarvis"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
            tile.contentDescription = "Jarvis. $subtitle"
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_quick_tile)
        tile.updateTile()
    }

    private fun renderOptimisticNextState() {
        val tile = qsTile ?: return
        val current = JarvisVoiceService.serviceState.value
        val startsListening = current == JarvisState.IDLE_WAKE_WORD || current == JarvisState.SPEAKING
        tile.state = if (startsListening) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Jarvis"
        val subtitle = if (startsListening) "Запускаю микрофон…" else "Останавливаю…"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
            tile.contentDescription = "Jarvis. $subtitle"
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_quick_tile)
        tile.updateTile()
    }
}
