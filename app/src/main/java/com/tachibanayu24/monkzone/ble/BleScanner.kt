package com.tachibanayu24.monkzone.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ScannedDevice(
    val macAddress: String,
    val name: String?,
    val rssi: Int,
    val isSwitchBot: Boolean,
    val deviceType: String,
    val sensorData: SwitchBotSensorData?
) {
    companion object {
        /**
         * Factory method to create ScannedDevice from BLE scan result.
         * Centralizes device parsing logic to avoid duplication.
         */
        fun fromScanResult(
            address: String,
            deviceName: String?,
            scanRecordDeviceName: String?,
            rssi: Int,
            scanRecord: android.bluetooth.le.ScanRecord?
        ): ScannedDevice {
            val isSwitchBot = SwitchBotParser.isSwitchBotDevice(scanRecord)
            val sensorData = if (isSwitchBot) {
                SwitchBotParser.parseOutdoorMeter(scanRecord)
            } else null
            val deviceType = if (isSwitchBot) {
                SwitchBotParser.getDeviceTypeName(scanRecord)
            } else {
                "BLE Device"
            }

            return ScannedDevice(
                macAddress = address,
                name = deviceName ?: scanRecordDeviceName,
                rssi = rssi,
                isSwitchBot = isSwitchBot,
                deviceType = deviceType,
                sensorData = sensorData
            )
        }
    }
}

@Singleton
class BleScanner @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val bluetoothAdapter: BluetoothAdapter? =
        bluetoothManager?.adapter

    private val bleScanner: BluetoothLeScanner?
        get() = bluetoothAdapter?.bluetoothLeScanner

    val isBluetoothEnabled: Boolean
        get() = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun scanForDevices(): Flow<ScannedDevice> = callbackFlow {
        val scanner = bleScanner
        if (scanner == null) {
            Timber.e("BLE Scanner not available")
            close()
            return@callbackFlow
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val scanRecord = result.scanRecord
                val scannedDevice = ScannedDevice.fromScanResult(
                    address = device.address,
                    deviceName = device.name,
                    scanRecordDeviceName = scanRecord?.deviceName,
                    rssi = result.rssi,
                    scanRecord = scanRecord
                )
                trySend(scannedDevice)
            }

            override fun onScanFailed(errorCode: Int) {
                Timber.e("BLE Scan failed with error code: $errorCode")
                close(Exception("Scan failed: $errorCode"))
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .setReportDelay(0)
            .build()

        // Scan for all devices to find SwitchBot devices
        // (SwitchBot uses manufacturer data, not a specific service UUID for advertising)
        try {
            scanner.startScan(null, settings, callback)
            Timber.d("BLE scan started")
        } catch (e: SecurityException) {
            Timber.e(e, "Permission denied for BLE scan")
            close(e)
            return@callbackFlow
        }

        awaitClose {
            try {
                scanner.stopScan(callback)
                Timber.d("BLE scan stopped")
            } catch (e: SecurityException) {
                Timber.e(e, "Permission denied when stopping scan")
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun scanForSpecificDevice(macAddress: String): Flow<ScannedDevice> = callbackFlow {
        val scanner = bleScanner
        if (scanner == null) {
            Timber.e("BLE Scanner not available")
            close()
            return@callbackFlow
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val scanRecord = result.scanRecord
                val scannedDevice = ScannedDevice.fromScanResult(
                    address = device.address,
                    deviceName = device.name,
                    scanRecordDeviceName = scanRecord?.deviceName,
                    rssi = result.rssi,
                    scanRecord = scanRecord
                )
                Timber.d("Device scanned: ${device.address}, RSSI: ${result.rssi}")
                trySend(scannedDevice)
            }

            override fun onScanFailed(errorCode: Int) {
                Timber.e("BLE Scan failed with error code: $errorCode")
                close(Exception("Scan failed: $errorCode"))
            }
        }

        // SCAN_MODE_LOW_LATENCY for real-time RSSI updates
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .build()

        // Filter by MAC address
        val filter = ScanFilter.Builder()
            .setDeviceAddress(macAddress)
            .build()

        try {
            scanner.startScan(listOf(filter), settings, callback)
            Timber.d("BLE scan started for device: $macAddress")
        } catch (e: SecurityException) {
            Timber.e(e, "Permission denied for BLE scan")
            close(e)
            return@callbackFlow
        }

        awaitClose {
            try {
                scanner.stopScan(callback)
                Timber.d("BLE scan stopped for device: $macAddress")
            } catch (e: SecurityException) {
                Timber.e(e, "Permission denied when stopping scan")
            }
        }
    }
}
