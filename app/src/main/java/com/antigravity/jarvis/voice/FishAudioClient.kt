package com.antigravity.jarvis.voice

import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class FishAudioClient {

    companion object {
        const val TAG = "FishAudioClient"
        const val TTS_ENDPOINT = "https://api.fish.audio/v1/tts"
        const val DEFAULT_MODEL = "s2.1-pro-free"
    }

    private val client = OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(5, 5, TimeUnit.MINUTES))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private data class Prosody(
        @SerializedName("speed") val speed: Float = 1.0f,
        @SerializedName("volume") val volume: Int = 0
    )

    private data class TtsRequest(
        @SerializedName("text") val text: String,
        @SerializedName("reference_id") val referenceId: String? = null,
        @SerializedName("format") val format: String = "mp3",
        @SerializedName("prosody") val prosody: Prosody? = null
    )

    private var activeCall: Call? = null

    suspend fun synthesize(
        text: String,
        apiKey: String,
        referenceId: String? = null,
        speed: Float = 1.0f,
        model: String = DEFAULT_MODEL
    ): ByteArray? = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            Log.w(TAG, "Fish Audio API key is not configured")
            return@withContext null
        }
        try {
            cancelCurrentCall()

            val clampedSpeed = speed.coerceIn(0.5f, 2.0f)
            val requestPayload = TtsRequest(
                text = text,
                referenceId = referenceId?.ifBlank { null },
                format = "mp3",
                prosody = Prosody(speed = clampedSpeed, volume = 0)
            )

            val requestBody = gson.toJson(requestPayload).toRequestBody(jsonMediaType)

            val request = Request.Builder()
                .url(TTS_ENDPOINT)
                .addHeader("Authorization", "Bearer $cleanKey")
                .addHeader("Content-Type", "application/json")
                .addHeader("model", model)
                .post(requestBody)
                .build()

            val call = client.newCall(request)
            activeCall = call

            val response = call.execute()
            if (!response.isSuccessful) {
                val errorBody = response.body?.string().orEmpty()
                Log.e(TAG, "Fish Audio TTS failed: code=${response.code}, message=${response.message}, body=$errorBody")
                return@withContext null
            }

            val audioBytes = response.body?.bytes()
            if (audioBytes == null || audioBytes.isEmpty()) {
                Log.e(TAG, "Fish Audio TTS returned empty audio bytes")
                return@withContext null
            }

            Log.d(TAG, "Fish Audio TTS success! Received ${audioBytes.size} bytes for text: \"${text.take(30)}...\"")
            audioBytes
        } catch (e: Exception) {
            if (e is IOException && e.message == "Canceled") {
                Log.d(TAG, "Fish Audio TTS request was canceled")
            } else {
                Log.e(TAG, "Fish Audio TTS network error: ${e.message}", e)
            }
            null
        } finally {
            activeCall = null
        }
    }

    fun cancelCurrentCall() {
        try {
            activeCall?.cancel()
        } catch (_: Exception) {}
        activeCall = null
    }
}
