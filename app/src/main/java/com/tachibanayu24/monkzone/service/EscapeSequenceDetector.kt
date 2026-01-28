package com.tachibanayu24.monkzone.service

import android.view.KeyEvent
import timber.log.Timber

enum class EscapeKey {
    VOLUME_UP,
    VOLUME_DOWN,
    POWER
}

class EscapeSequenceDetector(
    private val sequence: List<EscapeKey> = DEFAULT_SEQUENCE,
    private val timeoutMs: Long = 3000L,
    private val onEscapeTriggered: () -> Unit
) {
    private val inputBuffer = mutableListOf<Pair<EscapeKey, Long>>()

    fun onKeyEvent(keyCode: Int, action: Int): Boolean {
        if (action != KeyEvent.ACTION_DOWN) return false

        val escapeKey = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> EscapeKey.VOLUME_UP
            KeyEvent.KEYCODE_VOLUME_DOWN -> EscapeKey.VOLUME_DOWN
            KeyEvent.KEYCODE_POWER -> EscapeKey.POWER
            else -> return false
        }

        val currentTime = System.currentTimeMillis()

        // Remove expired entries
        inputBuffer.removeAll { currentTime - it.second > timeoutMs }

        // Add new input
        inputBuffer.add(escapeKey to currentTime)

        Timber.d("Escape input: $escapeKey, buffer size: ${inputBuffer.size}")

        // Check if sequence matches
        if (checkSequence()) {
            Timber.d("Escape sequence detected!")
            inputBuffer.clear()
            onEscapeTriggered()
            return true
        }

        return false
    }

    private fun checkSequence(): Boolean {
        if (inputBuffer.size < sequence.size) return false

        val recentInputs = inputBuffer.takeLast(sequence.size).map { it.first }
        return recentInputs == sequence
    }

    fun reset() {
        inputBuffer.clear()
    }

    companion object {
        // Default: Volume Up, Up, Down, Down, Power, Power
        val DEFAULT_SEQUENCE = listOf(
            EscapeKey.VOLUME_UP,
            EscapeKey.VOLUME_UP,
            EscapeKey.VOLUME_DOWN,
            EscapeKey.VOLUME_DOWN,
            EscapeKey.POWER,
            EscapeKey.POWER
        )
    }
}
