package com.antigravity.jarvis.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.antigravity.jarvis.R
import com.antigravity.jarvis.utils.TextFormatter

enum class HudState {
    LISTENING,
    THINKING,
    SPEAKING,
    IDLE
}

class OverlayHudManager(
    private val context: Context,
    private val onActionClick: (() -> Unit)? = null
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val visibilityPolicy = HudVisibilityPolicy()

    private var overlayView: View? = null
    private var isShowing = false

    private var coreIndicator: View? = null
    private var statusTextView: TextView? = null
    private var speechTextView: TextView? = null

    private var lastState: HudState = HudState.IDLE
    private var lastMessage: String = "Слушаю вас..."
    private var testHudDismissRunnable: Runnable? = null

    private fun getWindowManager(): WindowManager {
        return (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?: (context.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
    }

    fun show(isTest: Boolean = false) {
        if (!visibilityPolicy.canShow()) return
        val hasPermission = Settings.canDrawOverlays(context) || Settings.canDrawOverlays(context.applicationContext)
        if (!hasPermission) {
            Log.w("OverlayHudManager", "Cannot show HUD: overlay permission is not granted in system settings")
            if (isTest) {
                mainHandler.post {
                    Toast.makeText(context, "Включите разрешение «Отображение поверх других приложений» в настройках!", Toast.LENGTH_LONG).show()
                }
            }
        }

        mainHandler.post {
            if (!visibilityPolicy.canShow()) return@post
            try {
                if (overlayView != null && (overlayView?.isAttachedToWindow == true || overlayView?.parent != null)) {
                    isShowing = true
                    overlayView?.visibility = View.VISIBLE
                    applyState(lastState, lastMessage)
                    if (isTest) {
                        Toast.makeText(context, "HUD уже отображается на экране!", Toast.LENGTH_SHORT).show()
                    }
                    return@post
                }

                // Clean up any stale instances before adding
                safeRemoveOverlayInternal()

                val themedContext = ContextThemeWrapper(context, R.style.Theme_Jarvis)
                overlayView = createOverlayView(themedContext)

                val density = context.resources.displayMetrics.density
                val wm = getWindowManager()

                val layoutParams = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION")
                        WindowManager.LayoutParams.TYPE_PHONE
                    },
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    y = (40 * density).toInt() // Margin from bottom above navigation bar
                }

                wm.addView(overlayView, layoutParams)
                isShowing = true
                applyState(lastState.takeIf { it != HudState.IDLE } ?: HudState.LISTENING, lastMessage)
                if (isTest) {
                    Toast.makeText(context, "HUD успешно выведен на экран!", Toast.LENGTH_SHORT).show()
                }
                Log.d("OverlayHudManager", "Overlay HUD successfully displayed on screen")
            } catch (e: Exception) {
                Log.e("OverlayHudManager", "Failed to add overlay view to WindowManager: ${e.message}", e)
                safeRemoveOverlayInternal()
                mainHandler.post {
                    Toast.makeText(context, "Ошибка отображения HUD: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun showForNewInteraction(isTest: Boolean = false) {
        visibilityPolicy.beginInteraction()
        show(isTest)
    }

    fun hide() {
        mainHandler.post {
            cancelTestDismissTimer()
            safeRemoveOverlayInternal()
        }
    }

    private fun dismissByUser() {
        visibilityPolicy.dismissByUser()
        hide()
    }

    fun showTestHud(durationMs: Long = 6000L) {
        cancelTestDismissTimer()
        showForNewInteraction(isTest = true)
        updateState(HudState.LISTENING, "Тест HUD: Оверлей успешно отображается на экране!")
        mainHandler.postDelayed({
            if (isShowing) {
                updateState(HudState.SPEAKING, "Система Jarvis активна. Готов к выполнению команд.")
            }
        }, 2200L)
        testHudDismissRunnable = Runnable {
            hide()
        }.also { mainHandler.postDelayed(it, durationMs) }
    }

    private fun cancelTestDismissTimer() {
        testHudDismissRunnable?.let { mainHandler.removeCallbacks(it) }
        testHudDismissRunnable = null
    }

    private fun safeRemoveOverlayInternal() {
        try {
            if (overlayView != null) {
                val wm = getWindowManager()
                if (overlayView?.isAttachedToWindow == true || overlayView?.parent != null) {
                    wm.removeView(overlayView)
                }
            }
        } catch (_: Exception) {
            try {
                getWindowManager().removeViewImmediate(overlayView)
            } catch (_: Exception) {}
        } finally {
            overlayView = null
            isShowing = false
            coreIndicator = null
            statusTextView = null
            speechTextView = null
        }
    }

    fun updateState(state: HudState, message: String? = null) {
        lastState = state
        if (message != null) {
            lastMessage = message
        }
        mainHandler.post {
            applyState(state, message)
        }
    }

    private fun applyState(state: HudState, message: String? = null) {
        val (stateText, colorHex) = when (state) {
            HudState.LISTENING -> "СЛУШАЮ..." to "#00E5FF"
            HudState.THINKING -> "ОБРАБОТКА..." to "#FFB300"
            HudState.SPEAKING -> "ОТВЕТ" to "#00E676"
            HudState.IDLE -> "ОЖИДАНИЕ" to "#78909C"
        }

        val color = Color.parseColor(colorHex)
        statusTextView?.apply {
            text = stateText
            setTextColor(color)
        }

        coreIndicator?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }

        if (message != null) {
            speechTextView?.text = TextFormatter.formatForHud(message)
        }
    }

    fun updateRecognizedText(text: String) {
        lastMessage = text
        mainHandler.post {
            speechTextView?.text = text
        }
    }

    @SuppressLint("SetTextI18n")
    private fun createOverlayView(themedContext: Context): View {
        val density = themedContext.resources.displayMetrics.density
        fun dp(value: Float): Int = (value * density).toInt()

        // Root wrapper FrameLayout spanning MATCH_PARENT
        val root = FrameLayout(themedContext).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Floating Card inside root with side margins
        val card = LinearLayout(themedContext).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val cardParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = dp(16f)
                rightMargin = dp(16f)
                gravity = Gravity.CENTER_HORIZONTAL
            }
            layoutParams = cardParams
            setPadding(dp(18f), dp(14f), dp(18f), dp(16f))

            // Solid dark glass background with high contrast and bright cyan neon border
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F50B111E")) // 96% opacity dark background for full readability
                cornerRadius = dp(20f).toFloat()
                setStroke(dp(2f), Color.parseColor("#00E5FF")) // Bright cyan neon stroke
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                elevation = dp(10f).toFloat()
            }

            // The card acts like the in-app voice button, but never dismisses its own window.
            setOnClickListener {
                onActionClick?.invoke()
            }
        }

        // Header Row: Arc Indicator Dot + "JARVIS HUD" + Status Text + Close Icon
        val headerRow = LinearLayout(themedContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val dotSize = dp(10f)
        coreIndicator = View(themedContext).apply {
            layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                marginEnd = dp(8f)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00E5FF"))
            }
        }
        headerRow.addView(coreIndicator)

        val titleView = TextView(themedContext).apply {
            text = "⚡ JARVIS HUD"
            textSize = 12f
            setTextColor(Color.parseColor("#B0BEC5"))
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            setPadding(0, 0, dp(10f), 0)
        }
        headerRow.addView(titleView)

        statusTextView = TextView(themedContext).apply {
            text = "СЛУШАЮ..."
            textSize = 12f
            setTextColor(Color.parseColor("#00E5FF"))
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.1f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerRow.addView(statusTextView)

        // Close button: only clicking this explicitly hides the HUD
        val closeHint = TextView(themedContext).apply {
            text = "✕"
            textSize = 15f
            setTextColor(Color.parseColor("#B0BEC5"))
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12f), dp(4f), dp(8f), dp(4f))
            setOnClickListener {
                dismissByUser()
            }
        }
        headerRow.addView(closeHint)

        card.addView(headerRow)

        // Transcription / Response Text
        speechTextView = TextView(themedContext).apply {
            text = lastMessage.ifBlank { "Слушаю вас..." }
            textSize = 16f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(10f), 0, dp(4f))
            maxLines = 6
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        card.addView(speechTextView)

        root.addView(card)
        return root
    }
}
