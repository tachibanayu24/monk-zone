package com.tachibanayu24.monkzone.ble

import timber.log.Timber

class RssiThresholdManager(
    private var threshold: Int = -70,
    private val hysteresis: Int = 5
) {
    private var isInZone = false
    private val rssiHistory = mutableListOf<Int>()
    private val maxHistorySize = 5

    fun updateThreshold(newThreshold: Int) {
        threshold = newThreshold
        Timber.d("RSSI threshold updated to: $newThreshold dBm")
    }

    fun update(rssi: Int): Boolean {
        // Add to history for smoothing
        rssiHistory.add(rssi)
        if (rssiHistory.size > maxHistorySize) {
            rssiHistory.removeAt(0)
        }

        // Use average RSSI for more stable detection
        // If history is empty (shouldn't happen but be safe), use the current RSSI
        val averageRssi = if (rssiHistory.isEmpty()) rssi else rssiHistory.average().toInt()

        val enterThreshold = threshold
        val exitThreshold = threshold - hysteresis

        val wasInZone = isInZone

        isInZone = when {
            averageRssi >= enterThreshold -> true
            averageRssi < exitThreshold -> false
            else -> isInZone  // Stay in current state (hysteresis zone)
        }

        if (wasInZone != isInZone) {
            Timber.d("Zone state changed: $wasInZone -> $isInZone (avgRSSI: $averageRssi, threshold: $threshold)")
        }

        return isInZone
    }

    fun reset() {
        Timber.d("RssiThresholdManager reset: wasInZone=$isInZone, historySize=${rssiHistory.size}")
        isInZone = false
        rssiHistory.clear()
    }

    fun isCurrentlyInZone(): Boolean = isInZone

    fun getCurrentThreshold(): Int = threshold
}
