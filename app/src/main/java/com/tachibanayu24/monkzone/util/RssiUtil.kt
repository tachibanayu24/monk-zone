package com.tachibanayu24.monkzone.util

object RssiUtil {
    fun getDistanceDescription(rssi: Int): String {
        return when {
            rssi >= -50 -> "非常に近い"
            rssi >= -60 -> "近い"
            rssi >= -70 -> "やや近い"
            rssi >= -80 -> "やや遠い"
            rssi >= -90 -> "遠い"
            else -> "非常に遠い"
        }
    }

    fun getDistanceDescriptionWithRssi(rssi: Int): String {
        val description = getDistanceDescription(rssi)
        return "$description ($rssi dBm)"
    }
}
