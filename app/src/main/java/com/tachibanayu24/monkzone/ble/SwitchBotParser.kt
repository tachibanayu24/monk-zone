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

    fun parseSensorData(scanRecord: ScanRecord?): SwitchBotSensorData? {
        if (scanRecord == null) return null

        // Try parsing from ServiceData first (standard Meter, Meter Plus)
        val serviceDataResult = parseFromServiceData(scanRecord)
        if (serviceDataResult != null && isValidSensorData(serviceDataResult)) {
            return serviceDataResult
        }

        // Try parsing from ManufacturerData (Outdoor Meter)
        val manufacturerData = scanRecord.getManufacturerSpecificData(SWITCHBOT_COMPANY_ID)
        if (manufacturerData != null && manufacturerData.size >= 6) {
            val result = parseFromManufacturerData(manufacturerData, scanRecord)
            if (result != null && isValidSensorData(result)) {
                return result
            }
        }

        return null
    }

    // Keep old method name for compatibility
    fun parseOutdoorMeter(scanRecord: ScanRecord?): SwitchBotSensorData? = parseSensorData(scanRecord)

    private fun parseFromServiceData(scanRecord: ScanRecord): SwitchBotSensorData? {
        try {
            val serviceData = scanRecord.serviceData
            serviceData?.forEach { (uuid, data) ->
                if (uuid.uuid.toString().startsWith("0000fd3d") && data.size >= 6) {
                    // Check device type (byte 0)
                    val deviceType = data[0]
                    // Only parse Meter (0x54='T'), Meter Plus (0x69='i'), Hub 2 (0x76='v')
                    if (deviceType != DEVICE_TYPE_METER &&
                        deviceType != DEVICE_TYPE_METER_PLUS &&
                        deviceType != DEVICE_TYPE_HUB2) {
                        Timber.d("Skipping non-meter device type: 0x${String.format("%02X", deviceType)}")
                        return@forEach
                    }

                    // ServiceData format for Meter/Meter Plus
                    // Byte 0: Device type
                    // Byte 1: Status/flags
                    // Byte 2: Battery (lower 7 bits)
                    // Byte 3: Temperature decimal (lower nibble)
                    // Byte 4: Temperature integer (lower 7 bits) + sign (bit 7)
                    // Byte 5: Humidity (lower 7 bits)
                    val byte3 = data[3].toInt() and 0xFF
                    val byte4 = data[4].toInt() and 0xFF
                    val byte5 = data[5].toInt() and 0xFF

                    val tempDecimal = (byte3 and 0x0F) * 0.1f
                    val tempInteger = byte4 and 0x7F
                    val isPositive = (byte4 and 0x80) != 0
                    val humidity = byte5 and 0x7F

                    val temperature = if (isPositive) {
                        tempInteger + tempDecimal
                    } else {
                        -(tempInteger + tempDecimal)
                    }

                    val battery = if (data.size >= 3) data[2].toInt() and 0x7F else null

                    Timber.d("SwitchBot ServiceData: temp=$temperature, humidity=$humidity, battery=$battery, raw=${data.toHexString()}")
                    return SwitchBotSensorData(temperature, humidity, battery)
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse ServiceData")
        }
        return null
    }

    private fun parseFromManufacturerData(
        manufacturerData: ByteArray,
        scanRecord: ScanRecord
    ): SwitchBotSensorData? {
        try {
            Timber.d("ManufacturerData raw: ${manufacturerData.toHexString()}")

            // Try multiple offsets as format varies by device
            val offsets = listOf(3, 8, 10)
            for (offset in offsets) {
                if (manufacturerData.size >= offset + 3) {
                    val byte0 = manufacturerData[offset].toInt() and 0xFF
                    val byte1 = manufacturerData[offset + 1].toInt() and 0xFF
                    val byte2 = manufacturerData[offset + 2].toInt() and 0xFF

                    val tempDecimal = (byte0 and 0x0F) * 0.1f
                    val tempInteger = byte1 and 0x7F
                    val isPositive = (byte1 and 0x80) != 0
                    val humidity = byte2 and 0x7F

                    val temperature = if (isPositive) {
                        tempInteger + tempDecimal
                    } else {
                        -(tempInteger + tempDecimal)
                    }

                    // Validate the result
                    if (isValidSensorData(SwitchBotSensorData(temperature, humidity, null))) {
                        val battery = parseBatteryFromServiceData(scanRecord)
                        Timber.d("SwitchBot ManufacturerData (offset=$offset): temp=$temperature, humidity=$humidity")
                        return SwitchBotSensorData(temperature, humidity, battery)
                    }
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to parse ManufacturerData")
        }

        return null
    }

    private fun isValidSensorData(data: SwitchBotSensorData): Boolean {
        // Temperature: -40 to 60°C is reasonable
        // Humidity: 0 to 100%
        return data.temperature >= -40f && data.temperature <= 60f &&
               data.humidity >= 0 && data.humidity <= 100
    }

    private fun ByteArray.toHexString(): String =
        joinToString(" ") { String.format("%02X", it) }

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

        val serviceData = scanRecord.serviceData

        // ServiceData (UUID: 0xFD3D) contains device type in first byte - this is the reliable source
        serviceData?.forEach { (uuid, data) ->
            if (uuid.uuid.toString().startsWith("0000fd3d") && data.isNotEmpty()) {
                val deviceType = data[0]
                return when (deviceType) {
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
                    else -> "SwitchBot (0x${String.format("%02X", deviceType)})"
                }
            }
        }

        // Fallback: check if we have SwitchBot manufacturer data
        val manufacturerData = scanRecord.getManufacturerSpecificData(SWITCHBOT_COMPANY_ID)
        if (manufacturerData != null) {
            return "SwitchBot Device"
        }

        return "BLE Device"
    }
}
