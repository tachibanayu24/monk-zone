package com.tachibanayu24.monkzone.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Robust BLE device monitor for continuous RSSI tracking.
 * Uses a single continuous scan with automatic recovery.
 */
@Singleton
class BleDeviceMonitor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        // If no update received for this long, force restart
        private const val HEARTBEAT_TIMEOUT_MS = 30000L

        // Delay before restarting scan after failure
        private const val RESTART_DELAY_MS = 5000L
    }

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val bluetoothAdapter: BluetoothAdapter? =
        bluetoothManager?.adapter

    private val bleScanner: BluetoothLeScanner?
        get() = bluetoothAdapter?.bluetoothLeScanner

    private val handler = Handler(Looper.getMainLooper())

    // Current monitoring state
    private var targetMacAddress: String? = null
    private var isMonitoring = false
    private var currentCallback: ScanCallback? = null
    private var lastUpdateTimestamp = 0L

    // State flows for observers
    private val _currentRssi = MutableStateFlow<Int?>(null)
    val currentRssi: StateFlow<Int?> = _currentRssi.asStateFlow()

    private val _monitoringStatus = MutableStateFlow(MonitoringStatus.IDLE)
    val monitoringStatus: StateFlow<MonitoringStatus> = _monitoringStatus.asStateFlow()

    private val _deviceUpdates = MutableSharedFlow<ScannedDevice>(replay = 1, extraBufferCapacity = 10)
    val deviceUpdates: SharedFlow<ScannedDevice> = _deviceUpdates.asSharedFlow()

    enum class MonitoringStatus {
        IDLE,           // Not monitoring
        STARTING,       // Starting scan
        ACTIVE,         // Actively receiving updates
        RECOVERING,     // Trying to recover from failure
        ERROR           // Failed to scan
    }

    val isBluetoothEnabled: Boolean
        get() = bluetoothAdapter?.isEnabled == true

    /**
     * Start monitoring a specific device by MAC address.
     */
    fun startMonitoring(macAddress: String) {
        Timber.d("startMonitoring: $macAddress")

        if (targetMacAddress == macAddress && isMonitoring && currentCallback != null) {
            Timber.d("Already monitoring this device")
            return
        }

        // Stop any existing monitoring
        stopMonitoring()

        targetMacAddress = macAddress
        isMonitoring = true
        lastUpdateTimestamp = System.currentTimeMillis()
        _currentRssi.value = null
        _monitoringStatus.value = MonitoringStatus.STARTING

        // Start continuous scan
        startScan()

        // Start heartbeat checker
        startHeartbeatChecker()
    }

    /**
     * Stop monitoring.
     */
    fun stopMonitoring() {
        Timber.d("stopMonitoring")

        isMonitoring = false
        targetMacAddress = null

        // Stop current scan
        stopScan()

        // Remove all callbacks
        handler.removeCallbacksAndMessages(null)

        _currentRssi.value = null
        _monitoringStatus.value = MonitoringStatus.IDLE
    }

    @SuppressLint("MissingPermission")
    private fun startScan() {
        if (!isMonitoring) return

        val mac = targetMacAddress
        if (mac == null) {
            Timber.e("No target MAC address set")
            _monitoringStatus.value = MonitoringStatus.ERROR
            return
        }

        val scanner = bleScanner
        if (scanner == null) {
            Timber.e("BLE Scanner not available")
            _monitoringStatus.value = MonitoringStatus.ERROR
            scheduleRestart()
            return
        }

        // Create callback - filter by MAC address in callback for compatibility
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                if (!isMonitoring) return

                val device = result.device
                // Filter by MAC address
                if (!device.address.equals(mac, ignoreCase = true)) return

                // Update timestamp
                lastUpdateTimestamp = System.currentTimeMillis()

                val rssi = result.rssi
                _currentRssi.value = rssi
                _monitoringStatus.value = MonitoringStatus.ACTIVE

                // Parse device info
                val scanRecord = result.scanRecord
                val isSwitchBot = SwitchBotParser.isSwitchBotDevice(scanRecord)
                val sensorData = if (isSwitchBot) {
                    SwitchBotParser.parseOutdoorMeter(scanRecord)
                } else null
                val deviceType = if (isSwitchBot) {
                    SwitchBotParser.getDeviceTypeName(scanRecord)
                } else {
                    "BLE Device"
                }

                val scannedDevice = ScannedDevice(
                    macAddress = device.address,
                    name = device.name ?: scanRecord?.deviceName,
                    rssi = rssi,
                    isSwitchBot = isSwitchBot,
                    deviceType = deviceType,
                    sensorData = sensorData
                )

                _deviceUpdates.tryEmit(scannedDevice)
            }

            override fun onScanFailed(errorCode: Int) {
                Timber.e("Scan failed: $errorCode")
                _monitoringStatus.value = MonitoringStatus.RECOVERING
                currentCallback = null
                scheduleRestart()
            }
        }
        currentCallback = callback

        // Use BALANCED mode to reduce battery usage while maintaining updates
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .setReportDelay(0)
            .build()

        try {
            scanner.startScan(null, settings, callback)
            Timber.d("Continuous scan started")

            if (_monitoringStatus.value != MonitoringStatus.ACTIVE) {
                _monitoringStatus.value = MonitoringStatus.STARTING
            }
        } catch (e: SecurityException) {
            Timber.e(e, "Permission denied for BLE scan")
            _monitoringStatus.value = MonitoringStatus.ERROR
        } catch (e: Exception) {
            Timber.e(e, "Failed to start scan")
            scheduleRestart()
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopScan() {
        val callback = currentCallback
        val scanner = bleScanner

        if (callback != null && scanner != null) {
            try {
                scanner.stopScan(callback)
                Timber.d("Scan stopped")
            } catch (e: Exception) {
                Timber.e(e, "Error stopping scan")
            }
        }
        currentCallback = null
    }

    private fun scheduleRestart() {
        if (!isMonitoring) return

        handler.postDelayed({
            if (isMonitoring && currentCallback == null) {
                Timber.d("Restarting scan after delay")
                startScan()
            }
        }, RESTART_DELAY_MS)
    }

    private fun startHeartbeatChecker() {
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (!isMonitoring) return

                val timeSinceUpdate = System.currentTimeMillis() - lastUpdateTimestamp

                if (timeSinceUpdate > HEARTBEAT_TIMEOUT_MS && _monitoringStatus.value == MonitoringStatus.ACTIVE) {
                    Timber.w("Heartbeat timeout - no update for ${timeSinceUpdate}ms")
                    _monitoringStatus.value = MonitoringStatus.RECOVERING

                    // Restart scan
                    stopScan()
                    handler.postDelayed({
                        if (isMonitoring) {
                            startScan()
                        }
                    }, RESTART_DELAY_MS)
                }

                // Schedule next check
                if (isMonitoring) {
                    handler.postDelayed(this, HEARTBEAT_TIMEOUT_MS / 2)
                }
            }
        }, HEARTBEAT_TIMEOUT_MS / 2)
    }
}
