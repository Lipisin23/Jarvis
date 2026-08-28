package com.antigravity.jarvis.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Fully local Russian speech recognition based on sherpa-onnx.
 *
 * Unlike the platform recognizer this class never starts a system recognition UI,
 * never plays start/stop sounds, and never sends microphone audio to a network service.
 */
class SpeechRecognizerHelper(context: Context) {

    enum class RecognitionMode {
        KEYWORD,
        COMMAND
    }

    interface Listener {
        fun onReadyForSpeech()
        fun onSpeechStarted() {}
        fun onRmsChanged(rmsdB: Float)
        fun onPartialResults(partialText: String)
        fun onFinalResult(recognizedText: String)
        fun onError(errorCode: Int, errorMessage: String)
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val recognitionExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "JarvisSherpaRecognizer").apply { priority = Thread.NORM_PRIORITY }
    }
    private val sessionGeneration = AtomicLong(0L)
    private val audioLock = Any()

    @Volatile
    private var listener: Listener? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var destroyed = false

    // Accessed only from recognitionExecutor.
    private var recognizer: OnlineRecognizer? = null

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun isRecognitionAvailable(): Boolean {
        if (destroyed) return false
        return runCatching {
            appContext.assets.open("$MODEL_DIR/tokens.txt").use { it.read() }
            true
        }.getOrDefault(false)
    }

    fun startListening(
        mode: RecognitionMode = RecognitionMode.COMMAND,
        biasingStrings: List<String> = emptyList()
    ) {
        if (destroyed) {
            postError(ERROR_MODEL, "Локальный модуль распознавания уже остановлен")
            return
        }
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            postError(ERROR_PERMISSION, "Требуется разрешение на микрофон")
            return
        }

        val generation = sessionGeneration.incrementAndGet()
        stopActiveRecorder()
        recognitionExecutor.execute {
            runRecognition(generation, mode, biasingStrings)
        }
    }

    fun stopListening() {
        sessionGeneration.incrementAndGet()
        stopActiveRecorder()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        sessionGeneration.incrementAndGet()
        stopActiveRecorder()
        recognitionExecutor.execute {
            runCatching { recognizer?.release() }
            recognizer = null
        }
        recognitionExecutor.shutdown()
        listener = null
    }

    private fun runRecognition(
        generation: Long,
        mode: RecognitionMode,
        biasingStrings: List<String>
    ) {
        var stream: OnlineStream? = null
        var recorder: AudioRecord? = null
        try {
            if (!isCurrent(generation)) return
            val localRecognizer = getOrCreateRecognizer()
            if (!isCurrent(generation)) return

            val hotwords = if (mode == RecognitionMode.KEYWORD) {
                biasingStrings.asSequence()
                    .map(String::trim)
                    .filter(String::isNotBlank)
                    .distinct()
                    .joinToString("\n")
            } else {
                ""
            }
            stream = localRecognizer.createStream(hotwords)
            recorder = createAudioRecord()
            synchronized(audioLock) {
                if (!isCurrent(generation)) return
                audioRecord = recorder
                recorder.startRecording()
            }
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("Микрофон не перешёл в режим записи")
            }
            postIfCurrent(generation) { it.onReadyForSpeech() }

            val samples = ShortArray(SAMPLES_PER_CHUNK)
            var lastText = ""
            var speechStarted = false
            val startedAt = SystemClock.elapsedRealtime()

            while (isCurrent(generation)) {
                val read = recorder.read(samples, 0, samples.size, AudioRecord.READ_BLOCKING)
                if (read < 0) throw IllegalStateException(audioReadError(read))
                if (read == 0) continue

                val floatSamples = FloatArray(read)
                var squareSum = 0.0
                for (index in 0 until read) {
                    val value = samples[index].toFloat() / Short.MAX_VALUE
                    floatSamples[index] = value
                    squareSum += value * value
                }
                val rms = sqrt(squareSum / read).toFloat()
                val displayLevel = if (rms <= 0f) 0f else {
                    (20f * log10(rms) + 60f).coerceIn(0f, 60f)
                }
                postIfCurrent(generation) { it.onRmsChanged(displayLevel) }

                stream.acceptWaveform(floatSamples, SAMPLE_RATE)
                while (localRecognizer.isReady(stream)) {
                    localRecognizer.decode(stream)
                }

                val text = localRecognizer.getResult(stream).text.trim()
                if (text.isNotBlank() && !speechStarted) {
                    speechStarted = true
                    postIfCurrent(generation) { it.onSpeechStarted() }
                }
                if (text.isNotBlank() && text != lastText) {
                    lastText = text
                    postIfCurrent(generation) { it.onPartialResults(text) }
                }

                if (localRecognizer.isEndpoint(stream)) {
                    if (text.isNotBlank()) {
                        postIfCurrent(generation) { it.onFinalResult(text) }
                        return
                    }
                    localRecognizer.reset(stream)
                    lastText = ""
                    speechStarted = false
                }

                if (mode == RecognitionMode.COMMAND &&
                    SystemClock.elapsedRealtime() - startedAt >= COMMAND_TIMEOUT_MS
                ) {
                    if (lastText.isNotBlank()) {
                        postIfCurrent(generation) { it.onFinalResult(lastText) }
                    } else {
                        postErrorIfCurrent(generation, ERROR_NO_SPEECH, "Речь не распознана")
                    }
                    return
                }
            }
        } catch (error: SecurityException) {
            Log.e(TAG, "Microphone permission error", error)
            postErrorIfCurrent(generation, ERROR_PERMISSION, "Требуется разрешение на микрофон")
        } catch (error: Throwable) {
            if (isCurrent(generation)) {
                Log.e(TAG, "Local recognition failed", error)
                val code = if (recognizer == null) ERROR_MODEL else ERROR_AUDIO
                val message = if (code == ERROR_MODEL) {
                    "Не удалось загрузить локальную модель речи"
                } else {
                    "Ошибка микрофона: ${error.message ?: "неизвестная ошибка"}"
                }
                postErrorIfCurrent(generation, code, message)
            }
        } finally {
            synchronized(audioLock) {
                if (audioRecord === recorder) audioRecord = null
            }
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            runCatching { stream?.release() }
        }
    }

    private fun getOrCreateRecognizer(): OnlineRecognizer {
        recognizer?.let { return it }

        val transducer = OnlineTransducerModelConfig().apply {
            encoder = "$MODEL_DIR/encoder.int8.onnx"
            decoder = "$MODEL_DIR/decoder.onnx"
            joiner = "$MODEL_DIR/joiner.int8.onnx"
        }
        val model = OnlineModelConfig().apply {
            this.transducer = transducer
            tokens = "$MODEL_DIR/tokens.txt"
            numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            provider = "cpu"
            modelType = "zipformer2"
            modelingUnit = "bpe"
            bpeVocab = "$MODEL_DIR/bpe.vocab"
            debug = false
        }
        val endpoint = EndpointConfig().apply {
            rule1 = EndpointRule(false, 2.4f, 0f)
            rule2 = EndpointRule(true, 0.9f, 0f)
            rule3 = EndpointRule(false, 0f, 25f)
        }
        val config = OnlineRecognizerConfig().apply {
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80, dither = 0f)
            modelConfig = model
            endpointConfig = endpoint
            enableEndpoint = true
            decodingMethod = "modified_beam_search"
            maxActivePaths = 4
        }

        return OnlineRecognizer(appContext.assets, config).also { recognizer = it }
    }

    private fun createAudioRecord(): AudioRecord {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("Разрешение на микрофон было отозвано")
        }
        val minBufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufferSize <= 0) {
            throw IllegalStateException("Неподдерживаемый формат записи: $minBufferSize")
        }
        return AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBufferSize, SAMPLES_PER_CHUNK * 4))
            .build()
    }

    private fun stopActiveRecorder() {
        synchronized(audioLock) {
            val current = audioRecord
            audioRecord = null
            runCatching { current?.stop() }
        }
    }

    private fun isCurrent(generation: Long): Boolean =
        !destroyed && sessionGeneration.get() == generation

    private fun postIfCurrent(generation: Long, action: (Listener) -> Unit) {
        mainHandler.post {
            if (isCurrent(generation)) listener?.let(action)
        }
    }

    private fun postErrorIfCurrent(generation: Long, code: Int, message: String) {
        mainHandler.post {
            if (isCurrent(generation)) listener?.onError(code, message)
        }
    }

    private fun postError(code: Int, message: String) {
        mainHandler.post { listener?.onError(code, message) }
    }

    private fun audioReadError(code: Int): String = when (code) {
        AudioRecord.ERROR_BAD_VALUE -> "неверные параметры записи"
        AudioRecord.ERROR_DEAD_OBJECT -> "аудиоустройство отключено"
        AudioRecord.ERROR_INVALID_OPERATION -> "микрофон недоступен"
        else -> "код чтения $code"
    }

    companion object {
        const val ERROR_AUDIO = 1
        const val ERROR_PERMISSION = 2
        const val ERROR_MODEL = 3
        const val ERROR_NO_SPEECH = 4

        private const val TAG = "SherpaSpeechRecognizer"
        private const val MODEL_DIR = "sherpa-onnx-streaming-zipformer-small-ru"
        private const val SAMPLE_RATE = 16_000
        private const val SAMPLES_PER_CHUNK = 1_600
        private const val COMMAND_TIMEOUT_MS = 25_000L
    }
}
