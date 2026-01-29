package com.tachibanayu24.monkzone.service

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.tachibanayu24.monkzone.R
import timber.log.Timber

class BlockOverlayManager(
    private val service: AccessibilityService,
    private val onEscapeTriggered: () -> Unit
) {
    private var overlayView: View? = null
    private val windowManager: WindowManager =
        service.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager

    private var speechRecognitionManager: SpeechRecognitionManager? = null
    private var currentEscapePhrase: String = "ごめんなさい"
    private var currentMessage: String = "修行の時間です"
    private var failureCount: Int = 0

    // Cached UI elements (cleared when overlay is hidden)
    private var cachedMessageView: TextView? = null
    private var cachedEscapeHint: TextView? = null
    private var cachedMicButton: ImageButton? = null
    private var cachedEmergencySection: LinearLayout? = null

    // Handler for emergency button long press
    private val emergencyHandler = Handler(Looper.getMainLooper())
    private var emergencyLongPressRunnable: Runnable? = null

    companion object {
        private const val MAX_FAILURES_BEFORE_FALLBACK = 3
        private const val LONG_PRESS_DURATION_MS = 3000L
    }

    private val layoutParams = WindowManager.LayoutParams().apply {
        type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        format = PixelFormat.TRANSLUCENT
        flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        width = WindowManager.LayoutParams.MATCH_PARENT
        height = WindowManager.LayoutParams.MATCH_PARENT
        gravity = Gravity.CENTER
    }

    fun updateSettings(message: String, escapePhrase: String) {
        currentMessage = message
        currentEscapePhrase = escapePhrase

        // Update UI if overlay is shown (use cached views)
        cachedMessageView?.text = message
        cachedEscapeHint?.text = "ボタンを長押ししながら\n「$escapePhrase」と言ってください"
    }

    fun showOverlay() {
        if (overlayView != null) {
            Timber.d("Overlay already shown")
            return
        }

        try {
            overlayView = LayoutInflater.from(service).inflate(R.layout.overlay_block, null)

            // Cache UI elements
            cachedMessageView = overlayView?.findViewById(R.id.overlay_message)
            cachedEscapeHint = overlayView?.findViewById(R.id.escape_hint)
            cachedMicButton = overlayView?.findViewById(R.id.mic_button)
            cachedEmergencySection = overlayView?.findViewById(R.id.emergency_escape_section)

            // Set the hokori image
            overlayView?.findViewById<ImageView>(R.id.overlay_image)?.apply {
                setImageResource(R.drawable.hokori_overlay)
            }

            // Set message
            cachedMessageView?.text = currentMessage

            // Set escape hint
            cachedEscapeHint?.text = "ボタンを長押ししながら\n「$currentEscapePhrase」と言ってください"

            // Reset failure count
            failureCount = 0

            // Setup mic button for voice recognition
            setupMicButton()

            // Setup emergency escape button (hidden initially)
            setupEmergencyEscapeButton()

            // Consume all touch events to block interaction (except for buttons)
            overlayView?.setOnTouchListener { _, _ -> true }

            windowManager.addView(overlayView, layoutParams)
            Timber.d("Block overlay shown")
        } catch (e: Exception) {
            Timber.e(e, "Failed to show overlay")
        }
    }

    private fun setupMicButton() {
        val micButton = cachedMicButton ?: return
        val listeningIndicator = overlayView?.findViewById<TextView>(R.id.listening_indicator)
        val escapeHint = cachedEscapeHint

        // Initialize speech recognition
        speechRecognitionManager = SpeechRecognitionManager(
            context = service,
            onResult = { recognizedText ->
                Timber.d("Recognized: $recognizedText, target: $currentEscapePhrase")
                if (SpeechRecognitionManager.checkPhraseMatch(recognizedText, currentEscapePhrase)) {
                    Timber.d("Escape phrase matched!")
                    failureCount = 0
                    onEscapeTriggered()
                } else {
                    // Show feedback that phrase didn't match
                    failureCount++
                    Timber.d("Phrase not matched, failure count: $failureCount")
                    handleFailure(escapeHint, "「$recognizedText」と聞こえました")
                }
            },
            onListeningStateChanged = { isListening ->
                if (isListening) {
                    listeningIndicator?.visibility = View.VISIBLE
                    escapeHint?.visibility = View.GONE
                    micButton.setBackgroundResource(R.drawable.mic_button_listening)
                } else {
                    listeningIndicator?.visibility = View.GONE
                    escapeHint?.visibility = View.VISIBLE
                    micButton.setBackgroundResource(R.drawable.mic_button_background)
                }
            },
            onError = { errorMessage ->
                Timber.e("Speech error: $errorMessage")
                failureCount++
                val userMessage = when {
                    errorMessage.contains("No speech") -> "音声が聞き取れませんでした"
                    errorMessage.contains("timeout") -> "タイムアウトしました"
                    errorMessage.contains("permission") -> "マイク権限がありません"
                    errorMessage.contains("Network") -> "ネットワークエラー"
                    errorMessage.contains("busy") -> "認識サービスがビジー"
                    else -> "エラー: $errorMessage"
                }
                handleFailure(escapeHint, userMessage)
            }
        )

        val initSuccess = try {
            speechRecognitionManager?.initialize() ?: false
        } catch (e: Exception) {
            Timber.e(e, "Exception during speech recognition initialization")
            false
        }

        if (!initSuccess) {
            Timber.e("Failed to initialize speech recognition")
            escapeHint?.text = "音声認識が利用できません"
            // Clean up failed speech recognition manager to prevent resource leak
            speechRecognitionManager?.destroy()
            speechRecognitionManager = null
            // Show emergency escape immediately if speech recognition fails
            showEmergencyEscapeSection()
        }

        // Long press to listen - release to stop
        micButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    speechRecognitionManager?.startListening()
                    true
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    speechRecognitionManager?.stopListening()
                    true
                }
                else -> false
            }
        }
    }

    private fun setupEmergencyEscapeButton() {
        val emergencyButton = overlayView?.findViewById<Button>(R.id.emergency_escape_button) ?: return
        val emergencyProgress = overlayView?.findViewById<ProgressBar>(R.id.emergency_progress)
        val emergencyCountdown = overlayView?.findViewById<TextView>(R.id.emergency_countdown)

        var progressUpdateRunnable: Runnable? = null
        var startTime = 0L

        emergencyButton.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startTime = System.currentTimeMillis()
                    emergencyButton.text = "押し続けてください..."
                    emergencyProgress?.visibility = View.VISIBLE
                    emergencyProgress?.progress = 0
                    emergencyCountdown?.visibility = View.VISIBLE

                    // Start progress animation
                    progressUpdateRunnable = object : Runnable {
                        override fun run() {
                            val elapsed = System.currentTimeMillis() - startTime
                            val progress = ((elapsed.toFloat() / LONG_PRESS_DURATION_MS) * 100).toInt().coerceIn(0, 100)
                            emergencyProgress?.progress = progress

                            val remainingSeconds = ((LONG_PRESS_DURATION_MS - elapsed) / 1000.0).coerceAtLeast(0.0)
                            emergencyCountdown?.text = String.format("あと %.1f 秒", remainingSeconds)

                            if (elapsed < LONG_PRESS_DURATION_MS) {
                                emergencyHandler.postDelayed(this, 50)
                            }
                        }
                    }
                    emergencyHandler.post(progressUpdateRunnable!!)

                    // Schedule unlock
                    emergencyLongPressRunnable = Runnable {
                        Timber.d("Emergency long press escape triggered!")
                        emergencyCountdown?.text = "解除しました"
                        onEscapeTriggered()
                    }
                    emergencyHandler.postDelayed(emergencyLongPressRunnable!!, LONG_PRESS_DURATION_MS)
                    true
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    emergencyButton.text = "緊急解除（3秒長押し）"
                    emergencyProgress?.visibility = View.INVISIBLE
                    emergencyProgress?.progress = 0
                    emergencyCountdown?.visibility = View.GONE
                    emergencyCountdown?.text = ""
                    progressUpdateRunnable?.let { emergencyHandler.removeCallbacks(it) }
                    emergencyLongPressRunnable?.let { emergencyHandler.removeCallbacks(it) }
                    true
                }
                else -> false
            }
        }
    }

    private fun handleFailure(escapeHint: TextView?, message: String) {
        if (failureCount >= MAX_FAILURES_BEFORE_FALLBACK) {
            escapeHint?.text = "$message\n\nこの場所を離れるか、下の緊急ボタンを使用してください"
            showEmergencyEscapeSection()
            Timber.d("Emergency escape shown after $failureCount failures")
        } else {
            val remaining = MAX_FAILURES_BEFORE_FALLBACK - failureCount
            escapeHint?.text = "$message\nボタンを長押ししながら「$currentEscapePhrase」と言ってください\n(あと${remaining}回で緊急解除が有効)"
        }
    }

    private fun showEmergencyEscapeSection() {
        cachedEmergencySection?.visibility = View.VISIBLE
    }

    fun hideOverlay() {
        overlayView?.let { view ->
            try {
                // Clear handler callbacks to prevent leaks
                emergencyLongPressRunnable?.let { emergencyHandler.removeCallbacks(it) }
                emergencyLongPressRunnable = null

                speechRecognitionManager?.destroy()
                speechRecognitionManager = null
                windowManager.removeView(view)
                overlayView = null
                // Clear cached UI elements
                cachedMessageView = null
                cachedEscapeHint = null
                cachedMicButton = null
                cachedEmergencySection = null
                Timber.d("Block overlay hidden")
            } catch (e: Exception) {
                Timber.e(e, "Failed to hide overlay")
            }
        }
    }

    fun isOverlayShown(): Boolean = overlayView != null

    fun destroy() {
        // hideOverlay() already handles speechRecognitionManager cleanup
        hideOverlay()
    }
}
