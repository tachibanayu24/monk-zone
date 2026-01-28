package com.tachibanayu24.monkzone.ble

import android.bluetooth.le.ScanRecord
import timber.log.Timber

data class SwitchBotSensorData(
    val temperature: Float,
    val humidity: Int,
    val battery: Int?
)

object SwitchBotParser {
    // SwitchBot Company ID
    private const val SWITCHBOT_COMPANY_ID = 0x0969

    // SwitchBot Service Data UUID (first 2 bytes: FD 3D)
    private const val SWITCHBOT_SERVICE_UUID_SHORT = 0xFD3D

    // Device types (from SwitchBot BLE API)
    private const val DEVICE_TYPE_BOT = 0x48.toByte()           // 'H' - Bot
    private const val DEVICE_TYPE_METER = 0x54.toByte()         // 'T' - Meter (Temperature/Humidity)
    private const val DEVICE_TYPE_METER_PLUS = 0x69.toByte()    // 'i' - Meter Plus
    private const val DEVICE_TYPE_OUTDOOR_METER = 0x77.toByte() // 'w' - Outdoor Meter (Waterproof)
    private const val DEVICE_TYPE_CURTAIN = 0x63.toByte()       // 'c' - Curtain
    private const val DEVICE_TYPE_CURTAIN3 = 0x7B.toByte()      // '{' - Curtain 3
    private const val DEVICE_TYPE_MOTION_SENSOR = 0x73.toByte() // 's' - Motion Sensor
    private const val DEVICE_TYPE_CONTACT_SENSOR = 0x64.toByte()// 'd' - Contact Sensor
    private const val DEVICE_TYPE_PLUG_MINI = 0x67.toByte()     // 'g' - Plug Mini (US)
    private const val DEVICE_TYPE_PLUG_MINI_JP = 0x6A.toByte()  // 'j' - Plug Mini (JP)
    private const val DEVICE_TYPE_COLOR_BULB = 0x75.toByte()    // 'u' - Color Bulb
    private const val DEVICE_TYPE_HUMIDIFIER = 0x65.toByte()    // 'e' - Humidifier
    private const val DEVICE_TYPE_LOCK = 0x6F.toByte()          // 'o' - Lock
    private const val DEVICE_TYPE_HUB2 = 0x76.toByte()          // 'v' - Hub 2
    private const val DEVICE_TYPE_BLIND_TILT = 0x78.toByte()    // 'x' - Blind Tilt

    fun isSwitchBotDevice(scanRecord: ScanRecord?): Boolean {
        if (scanRecord == null) return false

        // Check for SwitchBot manufacturer data
        val manufacturerData = scanRecord.getManufacturerSpecificData(SWITCHBOT_COMPANY_ID)
        if (manufacturerData != null) {
            return true
        }

        // Also check service data for older devices
        val serviceData = scanRecord.serviceData
        serviceData?.forEach { (uuid, _) ->
            if (uuid.uuid.toString().startsWith("0000fd3d")) {
                return true
            }
        }

        return false
    }

    fun parseOutdoorMeter(scanRecord: ScanRecord?): SwitchBotSensorData? {
        if (scanRecord == null) return null

        val manufacturerData = scanRecord.getManufacturerSpecificData(SWITCHBOT_COMPANY_ID)

        if (manufacturerData != null && manufacturerData.size >= 13) {
            return parseFromManufacturerData(manufacturerData, scanRecord)
        }

        return null
    }

    private fun parseFromManufacturerData(
        manufacturerData: ByteArray,
        scanRecord: ScanRecord
    ): SwitchBotSensorData? {
        try {
            // Parse temperature from bytes 10-11 (0-indexed)
            // Note: The index may vary depending on the exact format
            // Based on the research, trying multiple offsets
            val tempDecimal: Float
            val tempInteger: Int
            val isPositive: Boolean
            val humidity: Int

            // Try standard outdoor meter format
            if (manufacturerData.size >= 6) {
                // Compact format: temperature at bytes 3-4, humidity at byte 5
                val byte3 = manufacturerData[3].toInt() and 0xFF
                val byte4 = manufacturerData[4].toInt() and 0xFF
                val byte5 = manufacturerData[5].toInt() and 0xFF

                tempDecimal = (byte3 and 0x0F) * 0.1f
                tempInteger = byte4 and 0x7F
                isPositive = (byte4 and 0x80) != 0
                humidity = byte5 and 0x7F

                val temperature = if (isPositive) {
                    tempInteger + tempDecimal
                } else {
                    -(tempInteger + tempDecimal)
                }

                // Parse battery from service data if available
                val battery = parseBatteryFromServiceData(scanRecord)

                Timber.d("SwitchBot Outdoor Meter: temp=$temperature, humidity=$humidity, battery=$battery")
                return SwitchBotSensorData(temperature, humidity, battery)
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse SwitchBot outdoor meter data")
        }

        return null
    }

    private fun parseBatteryFromServiceData(scanRecord: ScanRecord): Int? {
        val serviceData = scanRecord.serviceData
        serviceData?.forEach { (uuid, data) ->
            if (uuid.uuid.toString().startsWith("0000fd3d") && data.size >= 5) {
                // Battery is typically in the last byte
                return data[data.size - 1].toInt() and 0xFF
            }
        }
        return null
    }

    fun getDeviceTypeName(scanRecord: ScanRecord?): String {
        if (scanRecord == null) return "Unknown"

        val manufacturerData = scanRecord.getManufacturerSpecificData(SWITCHBOT_COMPANY_ID)
        if (manufacturerData != null && manufacturerData.isNotEmpty()) {
            return when (manufacturerData[0]) {
                DEVICE_TYPE_BOT -> "SwitchBot Bot"
                DEVICE_TYPE_METER -> "SwitchBot Meter"
                DEVICE_TYPE_METER_PLUS -> "SwitchBot Meter Plus"
                DEVICE_TYPE_OUTDOOR_METER -> "SwitchBot Outdoor Meter"
                DEVICE_TYPE_CURTAIN -> "SwitchBot Curtain"
                DEVICE_TYPE_CURTAIN3 -> "SwitchBot Curtain 3"
                DEVICE_TYPE_MOTION_SENSOR -> "SwitchBot Motion Sensor"
                DEVICE_TYPE_CONTACT_SENSOR -> "SwitchBot Contact Sensor"
                DEVICE_TYPE_PLUG_MINI -> "SwitchBot Plug Mini (US)"
                DEVICE_TYPE_PLUG_MINI_JP -> "SwitchBot Plug Mini (JP)"
                DEVICE_TYPE_COLOR_BULB -> "SwitchBot Color Bulb"
                DEVICE_TYPE_HUMIDIFIER -> "SwitchBot Humidifier"
                DEVICE_TYPE_LOCK -> "SwitchBot Lock"
                DEVICE_TYPE_HUB2 -> "SwitchBot Hub 2"
                DEVICE_TYPE_BLIND_TILT -> "SwitchBot Blind Tilt"
                else -> "SwitchBot Device (${String.format("0x%02X", manufacturerData[0])})"
            }
        }

        // Check service data for devices that only advertise via service data
        val serviceData = scanRecord.serviceData
        serviceData?.forEach { (uuid, _) ->
            if (uuid.uuid.toString().startsWith("0000fd3d")) {
                return "SwitchBot Device"
            }
        }

        return "SwitchBot Device"
    }
}
