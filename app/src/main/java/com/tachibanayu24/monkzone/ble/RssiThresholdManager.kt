package com.tachibanayu24.monkzone.ble

import timber.log.Timber

class RssiThresholdManager(
    private var threshold: Int = -70,
    private val hysteresis: Int = 5
) {
    private var isInZone = false
    private val rssiHistory = mutableListOf<Int>()
    private val maxHistorySize = 3  // Smaller for faster exit detection

    fun updateThreshold(newThreshold: Int) {
        threshold = newThreshold
        Timber.d("RSSI threshold updated to: $newThreshold dBm")
    }

    fun update(rssi: Int): Boolean {
        // Add to history for smoothing (used for exit detection only)
        rssiHistory.add(rssi)
        if (rssiHistory.size > maxHistorySize) {
            rssiHistory.removeAt(0)
        }

        val enterThreshold = threshold
        val exitThreshold = threshold - hysteresis

        val wasInZone = isInZone

        // Enter zone: use current RSSI for immediate response
        // Exit zone: use average RSSI to prevent flickering
        val averageRssi = if (rssiHistory.isEmpty()) rssi else rssiHistory.average().toInt()

        isInZone = when {
            // Immediate block when current RSSI exceeds threshold
            rssi >= enterThreshold -> true
            // Delayed unblock using average RSSI
            averageRssi < exitThreshold -> false
            else -> isInZone  // Stay in current state (hysteresis zone)
        }

        // Only log when zone state actually changes (reduces log spam)
        if (wasInZone != isInZone) {
            Timber.d("Zone: ${if (isInZone) "ENTERED" else "EXITED"} (current: $rssi, avg: $averageRssi, threshold: $threshold)")
        }

        return isInZone
    }

    fun reset() {
        isInZone = false
        rssiHistory.clear()
    }

    fun isCurrentlyInZone(): Boolean = isInZone

    fun getCurrentThreshold(): Int = threshold
}
