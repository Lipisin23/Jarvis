package com.antigravity.jarvis.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.annotation.RequiresApi
import com.antigravity.jarvis.MainActivity
import com.antigravity.jarvis.R
import com.antigravity.jarvis.ai.JarvisBrain
import com.antigravity.jarvis.ai.LocalCommand
import com.antigravity.jarvis.ai.LocalCommandRouter
import com.antigravity.jarvis.data.AppPreferences
import com.antigravity.jarvis.data.ChatMessage
import com.antigravity.jarvis.data.SenderType
import com.antigravity.jarvis.tools.JarvisToolRegistry
import com.antigravity.jarvis.tools.ScreenStateController
import com.antigravity.jarvis.utils.NetworkStatusProvider
import com.antigravity.jarvis.voice.SoundEffectManager
import com.antigravity.jarvis.voice.SpeechRecognizerHelper
import com.antigravity.jarvis.voice.TextToSpeechHelper
import com.antigravity.jarvis.voice.WakeWordDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.google.gson.Gson

enum class JarvisState {
    IDLE_WAKE_WORD,
    CHECKING_WAKE_WORD,
    LISTENING_USER_COMMAND,
    THINKING,
    SPEAKING,
    FOLLOW_UP_WAITING
}

class JarvisVoiceService : Service() {

    companion object {
        const val ACTION_START = "com.antigravity.jarvis.ACTION_START"
        const val ACTION_STOP = "com.antigravity.jarvis.ACTION_STOP"
        const val ACTION_TRIGGER_VOICE = "com.antigravity.jarvis.ACTION_TRIGGER_VOICE"
        const val ACTION_APPLY_SETTINGS = "com.antigravity.jarvis.ACTION_APPLY_SETTINGS"
        const val ACTION_TEST_HUD = "com.antigravity.jarvis.ACTION_TEST_HUD"

        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "jarvis_service_channel"
        private const val WAKE_LOCK_TIMEOUT_MS = 13L * 60L * 60L * 1000L
        private const val WAKE_LOCK_RENEW_MS = 12L * 60L * 60L * 1000L

        private val _serviceState = MutableStateFlow(JarvisState.IDLE_WAKE_WORD)
        val serviceState = _serviceState.asStateFlow()

        private val _rmsLevel = MutableStateFlow(0f)
        val rmsLevel = _rmsLevel.asStateFlow()

        private val _liveTranscript = MutableStateFlow("")
        val liveTranscript = _liveTranscript.asStateFlow()

        private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
        val chatMessages = _chatMessages.asStateFlow()

        var isRunning: Boolean = false
            private set

        var instance: JarvisVoiceService? = null
            private set

        private var sharedBrain: JarvisBrain? = null
        private var sharedToolRegistry: JarvisToolRegistry? = null

        fun showTestHud(context: Context) {
            val s = instance
            if (s != null) {
                s.showTestHud()
            } else {
                val intent = Intent(context, JarvisVoiceService::class.java).apply {
                    action = ACTION_TEST_HUD
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun getBrain(context: Context): JarvisBrain {
            instance?.let { return it.brain }
            if (sharedBrain == null) {
                val prefs = AppPreferences(context.applicationContext)
                val tools = getToolRegistry(context)
                sharedBrain = JarvisBrain(prefs, tools)
            }
            return sharedBrain!!
        }

        fun getToolRegistry(context: Context): JarvisToolRegistry {
            instance?.let { return it.toolRegistry }
            if (sharedToolRegistry == null) {
                sharedToolRegistry = JarvisToolRegistry(context.applicationContext)
            }
            return sharedToolRegistry!!
        }

        @Synchronized
        fun addMessage(msg: ChatMessage) {
            try {
                val current = _chatMessages.value.toMutableList()
                current.add(msg)
                _chatMessages.value = current
            } catch (_: Throwable) {}
        }

        @Synchronized
        fun clearMessages() {
            try {
                _chatMessages.value = emptyList()
            } catch (_: Throwable) {}
        }

        fun clearConversation() {
            clearMessages()
            instance?.resetConversationHistory()
            sharedBrain?.let {
                CoroutineScope(Dispatchers.IO).launch {
                    it.resetHistorySafely()
                }
            }
        }
    }

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private lateinit var preferences: AppPreferences
    private lateinit var soundEffectManager: SoundEffectManager
    private lateinit var toolRegistry: JarvisToolRegistry
    private lateinit var brain: JarvisBrain
    private lateinit var ttsHelper: TextToSpeechHelper
    private lateinit var speechRecognizerHelper: SpeechRecognizerHelper
    private lateinit var wakeWordDetector: WakeWordDetector
    private lateinit var overlayHudManager: OverlayHudManager
    private lateinit var audioManager: AudioManager
    private lateinit var networkStatusProvider: NetworkStatusProvider
    private val gson = Gson()

    private var mediaSession: MediaSessionCompat? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wakeLockRenewRunnable: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var followUpRunnable: Runnable? = null
    private var passiveRestartRunnable: Runnable? = null
    private var commandStartRunnable: Runnable? = null
    private var processingJob: Job? = null
    private var resourcesReleased = false

    // Distinguishes between manual button/headset trigger (no keyword needed) and passive room hearing (keyword mandatory)
    private var isManualTrigger = false
    private var isPassiveKeywordMonitoring = false
    private var keywordDetectedInCurrentSession = false
    private var passiveRecognitionFailures = 0
    private var passiveVoiceDetected = false
    private var useVadWakeFallback = false
    private var commandRecognitionRetries = 0
    private var commandRecognizerReady = false
    private val headsetTriggerGate = HeadsetTriggerGate()
    private var audioModeBeforeHeadset: Int? = null
    private var pendingCommandAfterUnlock: String? = null
    private var unlockResumeRunnable: Runnable? = null
    private var unlockReceiverRegistered = false

    private val userPresentReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                schedulePendingCommandResume()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        isRunning = true
        preferences = AppPreferences(this)
        networkStatusProvider = NetworkStatusProvider(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        soundEffectManager = SoundEffectManager(this)
        toolRegistry = sharedToolRegistry ?: JarvisToolRegistry(this).also { sharedToolRegistry = it }
        brain = sharedBrain ?: JarvisBrain(preferences, toolRegistry).also { sharedBrain = it }
        ttsHelper = TextToSpeechHelper(this, preferences)
        overlayHudManager = OverlayHudManager(this) {
            handleVoiceButtonPress()
        }

        acquireWakeLock()
        registerUnlockReceiver()
        initMediaSessionForBluetoothHeadset()
        initSpeechRecognizer()
        initWakeWordDetector()
        startForegroundServiceWithNotification()

        if (preferences.isWakeWordEnabled) {
            startWakeWordListening()
        }

    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdownServiceCompletely()
                return START_NOT_STICKY
            }
            ACTION_TRIGGER_VOICE -> {
                handleVoiceButtonPress()
            }
            ACTION_APPLY_SETTINGS -> {
                applyRuntimeSettings()
            }
            ACTION_TEST_HUD -> {
                showTestHud()
            }
            ACTION_START, null -> {
                if (preferences.isWakeWordEnabled) {
                    startWakeWordListening()
                }
            }
        }
        return START_STICKY
    }

    fun showTestHud() {
        overlayHudManager.showTestHud()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun shutdownServiceCompletely() {
        isRunning = false
        preferences.isWakeWordEnabled = false
        releaseResources()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        notificationManager?.cancel(NOTIFICATION_ID)

        _serviceState.value = JarvisState.IDLE_WAKE_WORD
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        releaseResources()
        if (instance == this) {
            instance = null
        }
        super.onDestroy()
    }

    private fun releaseResources() {
        if (resourcesReleased) return
        resourcesReleased = true
        cancelFollowUpTimer()
        cancelPassiveRestart()
        cancelCommandStart()
        cancelPendingUnlockResume()
        pendingCommandAfterUnlock = null
        processingJob?.cancel()
        processingJob = null
        releaseBluetoothSco()
        try {
            mediaSession?.release()
        } catch (error: Exception) {
            Log.w("JarvisVoiceService", "Unable to release media session", error)
        }
        wakeWordDetector.stop()
        speechRecognizerHelper.stopListening()
        ttsHelper.shutdown()
        soundEffectManager.shutdown()
        overlayHudManager.hide()
        releaseWakeLock()
        unregisterUnlockReceiver()
        serviceScope.cancel()
    }

    private fun applyRuntimeSettings() {
        serviceScope.launch {
            try {
                brain.updateSystemPrompt()
            } catch (_: Exception) {}
        }
        cancelFollowUpTimer()
        cancelPassiveRestart()
        cancelCommandStart()
        wakeWordDetector.stop()

        if (_serviceState.value == JarvisState.IDLE_WAKE_WORD ||
            _serviceState.value == JarvisState.CHECKING_WAKE_WORD ||
            _serviceState.value == JarvisState.LISTENING_USER_COMMAND ||
            _serviceState.value == JarvisState.FOLLOW_UP_WAITING
        ) {
            speechRecognizerHelper.stopListening()
            releaseBluetoothSco()
            overlayHudManager.hide()
            isManualTrigger = false
            isPassiveKeywordMonitoring = false
            keywordDetectedInCurrentSession = false
            _liveTranscript.value = ""
            _serviceState.value = JarvisState.IDLE_WAKE_WORD
        }

        if (preferences.isWakeWordEnabled) {
            startWakeWordListening()
        }
    }

    private fun resetConversationHistory() {
        processingJob?.cancel()
        processingJob = null
        pendingCommandAfterUnlock = null
        cancelPendingUnlockResume()
        ttsHelper.stop()
        serviceScope.launch {
            brain.resetHistorySafely()
        }
    }

    /**
     * Captures button clicks from Bluetooth Headsets
     */
    private fun initMediaSessionForBluetoothHeadset() {
        try {
            mediaSession = MediaSessionCompat(this, "JarvisHeadsetMediaSession").apply {
                @Suppress("DEPRECATION")
                setFlags(
                    MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                            MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
                )
                val playbackState = PlaybackStateCompat.Builder()
                    .setActions(
                        PlaybackStateCompat.ACTION_PLAY or
                                PlaybackStateCompat.ACTION_PAUSE or
                                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                    )
                    .setState(PlaybackStateCompat.STATE_PLAYING, 0, 1.0f)
                    .build()
                setPlaybackState(playbackState)

                setCallback(object : MediaSessionCompat.Callback() {
                    override fun onMediaButtonEvent(mediaButtonEvent: Intent?): Boolean {
                        val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonEvent?.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonEvent?.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        }
                        val isHeadsetKey = when (keyEvent?.keyCode) {
                                KeyEvent.KEYCODE_HEADSETHOOK,
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_MEDIA_PLAY,
                                KeyEvent.KEYCODE_VOICE_ASSIST,
                                KeyEvent.KEYCODE_ASSIST -> true
                            else -> false
                        }
                        if (isHeadsetKey) {
                            if (keyEvent?.action == KeyEvent.ACTION_DOWN &&
                                headsetTriggerGate.shouldTrigger(
                                    eventTimeMs = keyEvent.eventTime,
                                    repeatCount = keyEvent.repeatCount
                                )
                            ) {
                                requestHeadsetVoiceInteraction()
                            }
                            // Consume DOWN, repeat and UP portions of the same physical press.
                            return true
                        }
                        return super.onMediaButtonEvent(mediaButtonEvent)
                    }

                    override fun onPlay() {
                        if (headsetTriggerGate.shouldTrigger(SystemClock.elapsedRealtime())) {
                            requestHeadsetVoiceInteraction()
                        }
                    }

                    override fun onPause() {
                        if (headsetTriggerGate.shouldTrigger(SystemClock.elapsedRealtime())) {
                            requestHeadsetVoiceInteraction()
                        }
                    }
                })

                isActive = true
            }
        } catch (e: Exception) {
            Log.e("JarvisVoiceService", "Error initializing MediaSession", e)
        }
    }

    private fun requestHeadsetVoiceInteraction() {
        mainHandler.post {
            if (!resourcesReleased && isRunning) {
                handleVoiceButtonPress()
            }
        }
    }

    fun handleVoiceButtonPress() {
        when (VoiceButtonPolicy.actionFor(_serviceState.value)) {
            VoiceButtonAction.START_LISTENING -> triggerManualVoiceInteraction()
            VoiceButtonAction.INTERRUPT_AND_LISTEN -> {
                // TTS callback is cleared by stop(), so it cannot put the service into
                // follow-up mode after the user has already started a new request.
                ttsHelper.stop()
                triggerManualVoiceInteraction()
            }
            VoiceButtonAction.STOP_CURRENT -> stopCurrentInteraction()
        }
    }

    private fun stopCurrentInteraction() {
        cancelFollowUpTimer()
        cancelPassiveRestart()
        cancelCommandStart()
        cancelPendingUnlockResume()
        pendingCommandAfterUnlock = null
        processingJob?.cancel()
        processingJob = null
        speechRecognizerHelper.stopListening()
        wakeWordDetector.pause()
        ttsHelper.stop()
        releaseBluetoothSco()
        overlayHudManager.hide()
        isManualTrigger = false
        isPassiveKeywordMonitoring = false
        keywordDetectedInCurrentSession = false
        _liveTranscript.value = ""
        _serviceState.value = JarvisState.IDLE_WAKE_WORD
        if (preferences.isWakeWordEnabled) startWakeWordListening()
    }

    private fun initWakeWordDetector() {
        wakeWordDetector = WakeWordDetector(
            context = this,
            preferences = preferences,
            onVoiceLevelUpdate = { level ->
                if (_serviceState.value == JarvisState.IDLE_WAKE_WORD) {
                    _rmsLevel.value = level
                }
            }
        ) {
            mainHandler.post {
                onVoiceAcousticTriggered()
            }
        }
    }

    private fun initSpeechRecognizer() {
        speechRecognizerHelper = SpeechRecognizerHelper(this)
        speechRecognizerHelper.setListener(object : SpeechRecognizerHelper.Listener {
            override fun onReadyForSpeech() {
                if (isPassiveKeywordMonitoring) return
                commandRecognizerReady = true
                if (_serviceState.value == JarvisState.LISTENING_USER_COMMAND ||
                    _serviceState.value == JarvisState.FOLLOW_UP_WAITING
                ) {
                    overlayHudManager.updateState(HudState.LISTENING, "Слушаю вас...")
                }
            }

            override fun onSpeechStarted() {
                if (isPassiveKeywordMonitoring) {
                    passiveVoiceDetected = true
                }
                if (_serviceState.value == JarvisState.FOLLOW_UP_WAITING) {
                    cancelFollowUpTimer()
                }
            }

            override fun onRmsChanged(rmsdB: Float) {
                _rmsLevel.value = rmsdB
                if (isPassiveKeywordMonitoring && rmsdB > 2f) {
                    passiveVoiceDetected = true
                }
                if (_serviceState.value == JarvisState.FOLLOW_UP_WAITING && rmsdB > -2f) {
                    cancelFollowUpTimer()
                }
            }

            override fun onPartialResults(partialText: String) {
                if (isPassiveKeywordMonitoring) {
                    passiveRecognitionFailures = 0
                    if (containsWakeWord(partialText)) {
                        activateKeywordInCurrentStream(partialText)
                    }
                    return
                }

                if (_serviceState.value == JarvisState.LISTENING_USER_COMMAND ||
                    _serviceState.value == JarvisState.FOLLOW_UP_WAITING
                ) {
                    if (_serviceState.value == JarvisState.FOLLOW_UP_WAITING) {
                        cancelFollowUpTimer()
                    }
                    _liveTranscript.value = stripWakePrefix(partialText)
                    overlayHudManager.updateRecognizedText(partialText)
                }
            }

            override fun onFinalResult(recognizedText: String) {
                if (isPassiveKeywordMonitoring) {
                    passiveRecognitionFailures = 0
                    passiveVoiceDetected = false
                    if (recognizedText.isNotBlank() && containsWakeWord(recognizedText)) {
                        activateKeywordInCurrentStream(recognizedText)
                        keywordDetectedInCurrentSession = false
                        handleSpeechRecognitionResult(recognizedText)
                    } else {
                        isPassiveKeywordMonitoring = false
                        schedulePassiveKeywordRestart()
                    }
                    return
                }

                if (keywordDetectedInCurrentSession) {
                    keywordDetectedInCurrentSession = false
                }
                if (recognizedText.isNotBlank()) {
                    _liveTranscript.value = stripWakePrefix(recognizedText)
                    handleSpeechRecognitionResult(recognizedText)
                } else {
                    if (_serviceState.value == JarvisState.CHECKING_WAKE_WORD) {
                        // Silent return if no wake word detected
                        returnToIdleWakeWord()
                    } else if (_serviceState.value == JarvisState.FOLLOW_UP_WAITING) {
                        returnToIdleWakeWord()
                    } else {
                        handleVoiceError("Речь не распознана")
                    }
                }
            }

            override fun onError(errorCode: Int, errorMessage: String) {
                Log.w("JarvisVoiceService", "Speech recognizer error: $errorMessage ($errorCode)")
                if (isPassiveKeywordMonitoring) {
                    isPassiveKeywordMonitoring = false
                    val expectedSilence = errorCode == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                            errorCode == android.speech.SpeechRecognizer.ERROR_NO_MATCH
                    if (!expectedSilence || passiveVoiceDetected) {
                        passiveRecognitionFailures++
                    }
                    passiveVoiceDetected = false

                    if (passiveRecognitionFailures >= 2) {
                        enableVadWakeFallback()
                    } else {
                        schedulePassiveKeywordRestart(
                            if (errorCode == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 900L else 300L
                        )
                    }
                    return
                }

                val retryableCommandError = errorCode == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        errorCode == android.speech.SpeechRecognizer.ERROR_CLIENT ||
                        errorCode == android.speech.SpeechRecognizer.ERROR_AUDIO ||
                        (errorCode == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT && !commandRecognizerReady)
                if (_serviceState.value == JarvisState.LISTENING_USER_COMMAND &&
                    retryableCommandError && commandRecognitionRetries < 1
                ) {
                    commandRecognitionRetries++
                    overlayHudManager.updateState(HudState.LISTENING, "Перезапускаю микрофон...")
                    scheduleCommandRecognition(650L)
                    return
                }
                if (_serviceState.value == JarvisState.CHECKING_WAKE_WORD ||
                    _serviceState.value == JarvisState.FOLLOW_UP_WAITING
                ) {
                    // Silently reset without annoying error chimes
                    returnToIdleWakeWord()
                } else {
                    handleVoiceError(errorMessage)
                }
            }
        })
    }

    /**
     * Called when voice energy is heard in the room.
     * Quietly transcribes speech to verify if the wake word ("джарвис", "дипсик") was spoken.
     */
    private fun onVoiceAcousticTriggered() {
        if (_serviceState.value != JarvisState.IDLE_WAKE_WORD) return
        if (preferences.operationMode == "headset") return

        cancelFollowUpTimer()
        wakeWordDetector.pause()
        ttsHelper.stop()

        isManualTrigger = false
        _serviceState.value = JarvisState.CHECKING_WAKE_WORD

        if (preferences.operationMode == "headset" && isBluetoothHeadsetConnected()) {
            enableBluetoothScoIfConnected()
        }

        // Start listening quietly to verify if the spoken words contain "джарвис" or "дипсик"
        speechRecognizerHelper.startListening(
            SpeechRecognizerHelper.RecognitionMode.KEYWORD,
            preferences.getWakeWordList()
        )
    }

    /**
     * Triggered manually via App Button, Bluetooth Headset Button, or Android Assist gesture
     */
    fun triggerManualVoiceInteraction() {
        cancelFollowUpTimer()
        cancelPassiveRestart()
        cancelCommandStart()
        isPassiveKeywordMonitoring = false
        keywordDetectedInCurrentSession = false
        speechRecognizerHelper.stopListening()
        wakeWordDetector.pause()
        ttsHelper.stop()

        isManualTrigger = true
        commandRecognitionRetries = 0
        commandRecognizerReady = false
        _liveTranscript.value = ""
        val useHeadsetMicrophone = preferences.operationMode == "headset" &&
                isBluetoothHeadsetConnected()
        if (useHeadsetMicrophone) {
            enableBluetoothScoIfConnected()
        } else {
            releaseBluetoothSco()
        }

        _serviceState.value = JarvisState.LISTENING_USER_COMMAND
        if (preferences.isOverlayEnabled) {
            overlayHudManager.show()
            overlayHudManager.updateState(HudState.LISTENING, "Слушаю вас...")
        }

        // Recognition must not depend on AudioTrack succeeding on a particular device.
        soundEffectManager.playActivationSound()
        // A Bluetooth communication route needs more time than the phone microphone.
        scheduleCommandRecognition(if (useHeadsetMicrophone) 950L else 350L)
    }

    private fun handleSpeechRecognitionResult(rawText: String) {
        val wakeWordList = preferences.getWakeWordList()

        // 1. If we were checking passive room speech:
        if (_serviceState.value == JarvisState.CHECKING_WAKE_WORD && !isManualTrigger) {
            val isWakeWord = containsWakeWord(rawText)

            if (!isWakeWord) {
                // User said "привет", "да", "алло" or random room sound -> SILENTLY IGNORE!
                Log.d("JarvisVoiceService", "Ignored non-wake speech: \"$rawText\"")
                returnToIdleWakeWord()
                return
            }

            // User REALLY called Jarvis!
            var cleanCommand = rawText.trim()
            val prefixes = mutableListOf("эй", "слушай", "привет", "ок", "ассистент")
            val allWakeWords = wakeWordList
            val fullPrefixes = mutableListOf<String>()
            for (w in allWakeWords) {
                for (p in prefixes) {
                    fullPrefixes.add("$p $w")
                }
                fullPrefixes.add(w)
            }

            for (prefix in fullPrefixes) {
                if (cleanCommand.lowercase().startsWith(prefix)) {
                    cleanCommand = cleanCommand.substring(prefix.length).trim(',', ' ', '!', '?')
                    break
                }
            }

            // If user only called the assistant name -> respond "Да, я слушаю." and listen for command
            if (cleanCommand.isBlank()) {
                val greeting = "Да, я слушаю."
                _serviceState.value = JarvisState.SPEAKING
                if (preferences.isOverlayEnabled) {
                    overlayHudManager.show()
                    overlayHudManager.updateState(HudState.SPEAKING, greeting)
                }
                soundEffectManager.playActivationSound()
                addMessage(ChatMessage(sender = SenderType.JARVIS, text = greeting))
                ttsHelper.speak(greeting) {
                    mainHandler.post {
                        enterFollowUpState()
                    }
                }
                return
            } else {
                // User said "Джарвис, какая погода" in one breath
                _serviceState.value = JarvisState.LISTENING_USER_COMMAND
                if (preferences.isOverlayEnabled) {
                    overlayHudManager.show()
                }
                soundEffectManager.playActivationSound()
                processRecognizedCommand(cleanCommand)
                return
            }
        }

        if (rawText.isBlank()) {
            returnToIdleWakeWord()
            return
        }

        processRecognizedCommand(rawText)
    }

    private fun processRecognizedCommand(rawCommand: String) {
        if (processingJob?.isActive == true) {
            Log.w("JarvisVoiceService", "Ignoring overlapping command while another request is active")
            return
        }
        cancelFollowUpTimer()

        // Clean any trigger prefix like "джарвис", "дипсик", or custom assistant name
        var cleanCommand = rawCommand.trim()
        val wakeWords = preferences.getWakeWordList()
        val prefixes = mutableListOf<String>()
        for (w in wakeWords) {
            prefixes.add("эй $w")
            prefixes.add("слушай $w")
            prefixes.add("привет $w")
            prefixes.add("ок $w")
            prefixes.add(w)
        }

        for (prefix in prefixes) {
            if (cleanCommand.lowercase().startsWith(prefix)) {
                cleanCommand = cleanCommand.substring(prefix.length).trim(',', ' ', '!', '?')
                break
            }
        }

        // If user only called the assistant name without a command -> reply warmly and wait for command
        if (cleanCommand.isBlank()) {
            val greeting = "Да, я слушаю."
            _serviceState.value = JarvisState.SPEAKING
            if (preferences.isOverlayEnabled) {
                overlayHudManager.show()
                overlayHudManager.updateState(HudState.SPEAKING, greeting)
            }
            addMessage(ChatMessage(sender = SenderType.JARVIS, text = greeting))
            ttsHelper.speak(greeting) {
                mainHandler.post { enterFollowUpState() }
            }
            return
        }

        _liveTranscript.value = cleanCommand
        _serviceState.value = JarvisState.THINKING
        if (preferences.isOverlayEnabled) {
            overlayHudManager.show()
            overlayHudManager.updateState(HudState.THINKING, "Обработка: \"$cleanCommand\"")
        }
        addMessage(ChatMessage(sender = SenderType.USER, text = cleanCommand))

        val commandForProcessing = cleanCommand
        processingJob = serviceScope.launch {
            val commandNetworkLock = acquireCommandNetworkLock()
            try {
                val trackingCallback: (String, String) -> Unit = { toolName, result ->
                    if (result.contains(ScreenStateController.UNLOCK_REQUIRED_MARKER)) {
                        pendingCommandAfterUnlock = commandForProcessing
                        schedulePendingCommandResume()
                    }
                    addMessage(
                        ChatMessage(
                            sender = SenderType.SYSTEM_TOOL,
                            text = "Выполнен инструмент: $toolName",
                            toolName = toolName,
                            toolResult = result
                        )
                    )
                }
                val response = withTimeoutOrNull(45_000L) {
                    processWithAutomaticOfflineFallback(commandForProcessing, trackingCallback)
                }

                if (response == null) {
                    speakSimplifiedError("Время ожидания истекло")
                    return@launch
                }

                _serviceState.value = JarvisState.SPEAKING
                if (preferences.isOverlayEnabled) {
                    overlayHudManager.show()
                    overlayHudManager.updateState(HudState.SPEAKING, response)
                }
                addMessage(ChatMessage(sender = SenderType.JARVIS, text = response))

                ttsHelper.speak(response) {
                    mainHandler.post {
                        enterFollowUpState()
                    }
                }
            } catch (e: Exception) {
                addMessage(ChatMessage(sender = SenderType.JARVIS, text = "Ошибка: ${e.message}"))
                speakSimplifiedError(e.message ?: "Ошибка")
            } finally {
                try {
                    if (commandNetworkLock?.isHeld == true) commandNetworkLock.release()
                } catch (_: Exception) {}
                processingJob = null
                if (pendingCommandAfterUnlock != null) {
                    schedulePendingCommandResume()
                }
            }
        }
    }

    private suspend fun processWithAutomaticOfflineFallback(
        command: String,
        onToolExecuted: (String, String) -> Unit
    ): String {
        val onlineAtStart = networkStatusProvider.isOnline()

        if (!onlineAtStart) {
            overlayHudManager.updateState(HudState.THINKING, "Офлайн-режим: выполняю локально")
            val offlineCommand = LocalCommandRouter.routeOffline(command)
                ?: return offlineCapabilityMessage()
            return executeLocalCommand(offlineCommand, false, onToolExecuted)
        }

        return try {
            brain.processUserQuery(command, onToolExecuted)
        } catch (error: Exception) {
            // The connection may disappear after the command starts. Retry only through
            // the deterministic local router, never through another cloud request.
            if (networkStatusProvider.isOnline()) throw error
            overlayHudManager.updateState(HudState.THINKING, "Связь пропала — продолжаю офлайн")
            val offlineCommand = LocalCommandRouter.routeOffline(command)
                ?: return offlineCapabilityMessage()
            executeLocalCommand(offlineCommand, false, onToolExecuted)
        }
    }

    private suspend fun executeLocalCommand(
        command: LocalCommand,
        isOnline: Boolean,
        onToolExecuted: (String, String) -> Unit
    ): String {
        if (command is LocalCommand.Search && !isOnline) {
            return "Сейчас нет подключения к интернету. Поисковый запрос не изменён: «${command.query}». " +
                    "Остальные локальные команды продолжают работать."
        }

        val (toolName, arguments) = when (command) {
            is LocalCommand.Search -> "search_web" to mapOf("query" to command.query)
            is LocalCommand.Weather -> "get_weather" to mapOf("city" to command.city)
            is LocalCommand.MediaControl -> "control_media" to mapOf("action" to command.action)
            is LocalCommand.SetVolume -> "set_volume" to mapOf("percent" to command.percent)
            is LocalCommand.PlayMusic -> "play_music" to mapOf("query" to command.query)
            is LocalCommand.TypeText -> "text" to mapOf("input" to command.text)
            is LocalCommand.OpenApp -> "open_app" to mapOf("app_name" to command.appName)
            is LocalCommand.Tap -> "tap" to mapOf("target" to command.target)
            is LocalCommand.Scroll -> "scroll" to mapOf("direction" to command.direction)
            is LocalCommand.Flashlight -> "toggle_flashlight" to mapOf("enabled" to command.enabled)
            is LocalCommand.OpenSettings -> "open_settings" to mapOf("section" to command.section)
            is LocalCommand.Timer -> "set_timer" to mapOf("seconds" to command.seconds)
            LocalCommand.Back -> "press_back" to emptyMap<String, Any?>()
            LocalCommand.Home -> "press_home" to emptyMap<String, Any?>()
            LocalCommand.InspectScreen -> "inspect_screen" to emptyMap<String, Any?>()
            LocalCommand.DeviceInfo -> "get_device_info" to emptyMap<String, Any?>()
            LocalCommand.Battery -> "get_battery" to emptyMap<String, Any?>()
            LocalCommand.DateTime -> "get_date_time" to emptyMap<String, Any?>()
        }
        val result = toolRegistry.executeTool(toolName, gson.toJson(arguments))
        onToolExecuted(toolName, result)
        return if (isOnline || command is LocalCommand.TypeText) {
            result
        } else {
            "Офлайн-режим. $result"
        }
    }

    private fun offlineCapabilityMessage(): String {
        return "Сейчас нет интернета, поэтому облачный ответ недоступен. Офлайн я могу открывать приложения " +
                "и настройки, вводить текст, нажимать и прокручивать экран, управлять фонариком, ставить таймер, " +
                "сообщать время, заряд и сведения об устройстве."
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiverRegistered) return
        try {
            val receiverFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.RECEIVER_EXPORTED
            } else {
                0
            }
            ContextCompat.registerReceiver(
                this,
                userPresentReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                receiverFlag
            )
            unlockReceiverRegistered = true
        } catch (error: Exception) {
            Log.w("JarvisVoiceService", "Unable to register unlock receiver", error)
        }
    }

    private fun unregisterUnlockReceiver() {
        if (!unlockReceiverRegistered) return
        try {
            unregisterReceiver(userPresentReceiver)
        } catch (_: Exception) {
        } finally {
            unlockReceiverRegistered = false
        }
    }

    private fun schedulePendingCommandResume(delayMs: Long = 450L) {
        cancelPendingUnlockResume()
        if (pendingCommandAfterUnlock == null) return
        unlockResumeRunnable = Runnable {
            unlockResumeRunnable = null
            val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            // While still locked, wait for ACTION_USER_PRESENT instead of polling forever.
            if (keyguard.isDeviceLocked) return@Runnable
            if (processingJob?.isActive == true) {
                schedulePendingCommandResume(600L)
                return@Runnable
            }

            val originalCommand = pendingCommandAfterUnlock ?: return@Runnable
            pendingCommandAfterUnlock = null
            ttsHelper.stop()
            addMessage(
                ChatMessage(
                    sender = SenderType.SYSTEM_TOOL,
                    text = "Телефон разблокирован — автоматически продолжаю задачу."
                )
            )
            processRecognizedCommand(
                "Телефон уже разблокирован. Продолжи ранее приостановленную задачу с текущего экрана. " +
                        "Исходная команда пользователя: «$originalCommand»"
            )
        }
        mainHandler.postDelayed(unlockResumeRunnable!!, delayMs)
    }

    private fun cancelPendingUnlockResume() {
        unlockResumeRunnable?.let(mainHandler::removeCallbacks)
        unlockResumeRunnable = null
    }

    @Suppress("DEPRECATION")
    private fun acquireCommandNetworkLock(): WifiManager.WifiLock? {
        return try {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            wifiManager.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "Jarvis::CommandNetwork"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (error: Exception) {
            Log.w("JarvisVoiceService", "Unable to acquire command Wi-Fi lock", error)
            null
        }
    }

    /**
     * User-requested: Never vocalize technical errors, simply say a friendly error
     */
    private fun speakSimplifiedError(technicalDetails: String) {
        Log.e("JarvisVoiceService", "Command failed: $technicalDetails")
        soundEffectManager.playErrorSound()
        overlayHudManager.updateState(HudState.IDLE, "Ошибка выполнения")

        val speechError = "Не удалось это сделать. Произошла ошибка."
        ttsHelper.speak(speechError) {
            mainHandler.postDelayed({
                returnToIdleWakeWord()
            }, 1200)
        }
    }

    private fun enterFollowUpState() {
        cancelCommandStart()
        _serviceState.value = JarvisState.FOLLOW_UP_WAITING
        _liveTranscript.value = ""
        commandRecognitionRetries = 0
        commandRecognizerReady = false
        if (preferences.isOverlayEnabled) {
            overlayHudManager.show()
            overlayHudManager.updateState(HudState.LISTENING, "Слушаю вас...")
        }

        // Play activation chime so the user knows assistant is listening for follow-up command
        soundEffectManager.playActivationSound()
        scheduleCommandRecognition(350L)

        // Ample follow-up window (minimum 6 seconds)
        val timeoutMs = (preferences.followUpTimeoutSec.coerceAtLeast(6)) * 1000L
        followUpRunnable = Runnable {
            returnToIdleWakeWord()
        }
        mainHandler.postDelayed(followUpRunnable!!, timeoutMs)
    }

    private fun cancelFollowUpTimer() {
        followUpRunnable?.let { mainHandler.removeCallbacks(it) }
        followUpRunnable = null
    }

    private fun handleVoiceError(reason: String) {
        soundEffectManager.playErrorSound()
        overlayHudManager.updateState(HudState.IDLE, reason)
        mainHandler.postDelayed({
            returnToIdleWakeWord()
        }, 1200)
    }

    private fun returnToIdleWakeWord() {
        cancelFollowUpTimer()
        cancelPassiveRestart()
        cancelCommandStart()
        releaseBluetoothSco()
        speechRecognizerHelper.stopListening()
        overlayHudManager.hide()
        isManualTrigger = false
        isPassiveKeywordMonitoring = false
        keywordDetectedInCurrentSession = false
        _liveTranscript.value = ""
        _serviceState.value = JarvisState.IDLE_WAKE_WORD

        if (preferences.isWakeWordEnabled) {
            startWakeWordListening()
        }
    }

    private fun startWakeWordListening() {
        _serviceState.value = JarvisState.IDLE_WAKE_WORD
        isManualTrigger = false

        // In Headset mode, background mic listening is disabled. Jarvis waits for headset button or app tap.
        if (preferences.operationMode == "headset") {
            isPassiveKeywordMonitoring = false
            speechRecognizerHelper.stopListening()
            wakeWordDetector.stop()
            return
        }

        // Start the recognizer before speech begins so the first syllable of the wake name is not lost.
        // Ambient text stays private from the UI and is discarded unless a configured wake name is heard.
        if (preferences.isWakeWordEnabled) {
            if (useVadWakeFallback) {
                isPassiveKeywordMonitoring = false
                speechRecognizerHelper.stopListening()
                mainHandler.postDelayed({
                    if (isRunning && preferences.isWakeWordEnabled &&
                        preferences.operationMode != "headset" &&
                        _serviceState.value == JarvisState.IDLE_WAKE_WORD
                    ) {
                        wakeWordDetector.start()
                    }
                }, 400L)
                return
            }
            if (isPassiveKeywordMonitoring) return
            wakeWordDetector.stop()
            if (speechRecognizerHelper.isRecognitionAvailable()) {
                isPassiveKeywordMonitoring = true
                keywordDetectedInCurrentSession = false
                passiveVoiceDetected = false
                speechRecognizerHelper.startListening(
                    SpeechRecognizerHelper.RecognitionMode.KEYWORD,
                    preferences.getWakeWordList()
                )
            } else {
                wakeWordDetector.start()
            }
        }
    }

    private fun containsWakeWord(text: String): Boolean {
        val normalized = text.lowercase()
        return preferences.getWakeWordList().any { wakeWord ->
            Regex("(^|[^\\p{L}\\p{N}])${Regex.escape(wakeWord.lowercase())}([^\\p{L}\\p{N}]|$)")
                .containsMatchIn(normalized)
        }
    }

    private fun stripWakePrefix(text: String): String {
        var cleaned = text.trim()
        val leadIns = listOf("эй", "слушай", "привет", "ок", "ассистент")
        val wakeWords = preferences.getWakeWordList()
        val candidates = buildList {
            wakeWords.forEach { wakeWord ->
                leadIns.forEach { add("$it $wakeWord") }
                add(wakeWord)
            }
        }.sortedByDescending { it.length }

        candidates.firstOrNull { cleaned.startsWith(it, ignoreCase = true) }?.let { prefix ->
            cleaned = cleaned.substring(prefix.length).trim(',', ' ', '!', '?', ':')
        }
        return cleaned
    }

    private fun activateKeywordInCurrentStream(partialText: String) {
        if (!isPassiveKeywordMonitoring) return
        isPassiveKeywordMonitoring = false
        keywordDetectedInCurrentSession = true
        passiveRecognitionFailures = 0
        _serviceState.value = JarvisState.LISTENING_USER_COMMAND
        _liveTranscript.value = stripWakePrefix(partialText)
        if (preferences.isOverlayEnabled) {
            overlayHudManager.show()
            overlayHudManager.updateState(HudState.LISTENING, "Слушаю вас...")
            if (_liveTranscript.value.isNotBlank()) {
                overlayHudManager.updateRecognizedText(_liveTranscript.value)
            }
        }
    }

    private fun schedulePassiveKeywordRestart(delayMs: Long = 250L) {
        cancelPassiveRestart()
        if (!isRunning || !preferences.isWakeWordEnabled || preferences.operationMode == "headset") return
        isPassiveKeywordMonitoring = false
        keywordDetectedInCurrentSession = false
        _serviceState.value = JarvisState.IDLE_WAKE_WORD
        passiveRestartRunnable = Runnable {
            passiveRestartRunnable = null
            startWakeWordListening()
        }
        mainHandler.postDelayed(passiveRestartRunnable!!, delayMs)
    }

    private fun cancelPassiveRestart() {
        passiveRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        passiveRestartRunnable = null
    }

    private fun enableVadWakeFallback() {
        Log.w("JarvisVoiceService", "SpeechRecognizer wake loop is unstable; enabling AudioRecord fallback")
        cancelPassiveRestart()
        isPassiveKeywordMonitoring = false
        keywordDetectedInCurrentSession = false
        useVadWakeFallback = true
        _serviceState.value = JarvisState.IDLE_WAKE_WORD
        speechRecognizerHelper.stopListening()
        mainHandler.postDelayed({
            if (isRunning && preferences.isWakeWordEnabled &&
                preferences.operationMode != "headset" &&
                _serviceState.value == JarvisState.IDLE_WAKE_WORD
            ) {
                wakeWordDetector.start()
            }
        }, 400L)
    }

    private fun scheduleCommandRecognition(delayMs: Long) {
        cancelCommandStart()
        commandRecognizerReady = false
        commandStartRunnable = Runnable {
            commandStartRunnable = null
            if (_serviceState.value == JarvisState.LISTENING_USER_COMMAND ||
                _serviceState.value == JarvisState.FOLLOW_UP_WAITING
            ) {
                speechRecognizerHelper.startListening(SpeechRecognizerHelper.RecognitionMode.COMMAND)
            }
        }
        mainHandler.postDelayed(commandStartRunnable!!, delayMs)
    }

    private fun cancelCommandStart() {
        commandStartRunnable?.let { mainHandler.removeCallbacks(it) }
        commandStartRunnable = null
    }

    private fun isBluetoothHeadsetConnected(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.availableCommunicationDevices.any(::isBluetoothCommunicationDevice)
            } else {
                @Suppress("DEPRECATION")
                audioManager.isBluetoothA2dpOn
            }
        } catch (_: Exception) {
            false
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun isBluetoothCommunicationDevice(device: AudioDeviceInfo): Boolean {
        return device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }

    private fun enableBluetoothScoIfConnected() {
        try {
            if (audioModeBeforeHeadset == null) {
                audioModeBeforeHeadset = audioManager.mode
            }
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val device = audioManager.availableCommunicationDevices
                    .firstOrNull(::isBluetoothCommunicationDevice)
                if (device != null) {
                    audioManager.setCommunicationDevice(device)
                }
            } else if (isBluetoothHeadsetConnected()) {
                @Suppress("DEPRECATION")
                audioManager.startBluetoothSco()
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = true
            }
        } catch (error: Exception) {
            Log.w("JarvisVoiceService", "Unable to activate Bluetooth microphone", error)
        }
    }

    private fun releaseBluetoothSco() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                if (audioManager.isBluetoothScoOn) {
                    @Suppress("DEPRECATION")
                    audioManager.stopBluetoothSco()
                    @Suppress("DEPRECATION")
                    audioManager.isBluetoothScoOn = false
                }
            }
            audioModeBeforeHeadset?.let { previousMode ->
                audioManager.mode = previousMode
                audioModeBeforeHeadset = null
            }
        } catch (error: Exception) {
            Log.w("JarvisVoiceService", "Unable to release Bluetooth microphone", error)
        }
    }

    private fun startForegroundServiceWithNotification() {
        createNotificationChannel()

        val mainIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            mainIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val triggerIntent = Intent(this, JarvisVoiceService::class.java).apply {
            action = ACTION_TRIGGER_VOICE
        }
        val triggerPendingIntent = PendingIntent.getService(
            this,
            1,
            triggerIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, JarvisVoiceService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.service_running_title))
            .setContentText(getString(R.string.service_running_desc))
            .setSmallIcon(R.drawable.ic_quick_tile)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_quick_tile, "Слушать", triggerPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Выключить", stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Служба Jarvis",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Фоновая служба голосового ассистента Jarvis"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        wakeLockRenewRunnable?.let(mainHandler::removeCallbacks)
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Jarvis::VoiceServiceWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
        wakeLockRenewRunnable = Runnable {
            if (isRunning && !resourcesReleased) acquireWakeLock()
        }.also { mainHandler.postDelayed(it, WAKE_LOCK_RENEW_MS) }
    }

    private fun releaseWakeLock() {
        wakeLockRenewRunnable?.let(mainHandler::removeCallbacks)
        wakeLockRenewRunnable = null
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {}
    }
}
