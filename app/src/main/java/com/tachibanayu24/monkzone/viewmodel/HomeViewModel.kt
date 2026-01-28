package com.tachibanayu24.monkzone.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tachibanayu24.monkzone.ble.BleDeviceMonitor
import com.tachibanayu24.monkzone.ble.BleScanner
import com.tachibanayu24.monkzone.ble.ScannedDevice
import com.tachibanayu24.monkzone.data.entity.BleDevice
import com.tachibanayu24.monkzone.data.repository.DeviceRepository
import com.tachibanayu24.monkzone.data.repository.SettingsRepository
import com.tachibanayu24.monkzone.service.MonkZoneAccessibilityService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val application: Application,
    private val bleScanner: BleScanner,
    private val bleDeviceMonitor: BleDeviceMonitor,
    private val deviceRepository: DeviceRepository,
    private val settingsRepository: SettingsRepository
) : AndroidViewModel(application) {

    companion object {
        private const val SCAN_DURATION_MS = 3000L
        private const val PROGRESS_UPDATE_INTERVAL_MS = 100L
    }

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanProgress = MutableStateFlow(0f)
    val scanProgress: StateFlow<Float> = _scanProgress.asStateFlow()

    private val _scannedDevices = MutableStateFlow<Map<String, ScannedDevice>>(emptyMap())
    val scannedDevices: StateFlow<Map<String, ScannedDevice>> = _scannedDevices.asStateFlow()

    private val _currentRssi = MutableStateFlow<Int?>(null)
    val currentRssi: StateFlow<Int?> = _currentRssi.asStateFlow()

    private val _isBlocked = MutableStateFlow(false)
    val isBlocked: StateFlow<Boolean> = _isBlocked.asStateFlow()

    // Unlock status from service
    private val _isTemporarilyUnlocked = MutableStateFlow(false)
    val isTemporarilyUnlocked: StateFlow<Boolean> = _isTemporarilyUnlocked.asStateFlow()

    private val _unlockRemainingSeconds = MutableStateFlow(0L)
    val unlockRemainingSeconds: StateFlow<Long> = _unlockRemainingSeconds.asStateFlow()

    // Monitoring status
    private val _monitoringStatus = MutableStateFlow(BleDeviceMonitor.MonitoringStatus.IDLE)
    val monitoringStatus: StateFlow<BleDeviceMonitor.MonitoringStatus> = _monitoringStatus.asStateFlow()

    val selectedDevice = deviceRepository.getSelectedDevice()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val savedDevices = deviceRepository.getAllDevices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rssiThreshold = settingsRepository.rssiThreshold
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -70)

    private var scanJob: Job? = null
    private var progressJob: Job? = null
    private var statusUpdateJob: Job? = null
    private var rssiObserveJob: Job? = null
    private var monitoringStatusObserveJob: Job? = null

    init {
        // Start observing service status
        startStatusObservation()

        // Also observe the BleDeviceMonitor directly for faster updates
        observeDeviceMonitor()
    }

    private fun observeDeviceMonitor() {
        // Observe RSSI from monitor directly
        rssiObserveJob = viewModelScope.launch {
            bleDeviceMonitor.currentRssi.collect { rssi ->
                _currentRssi.value = rssi
            }
        }

        // Observe monitoring status from monitor directly
        monitoringStatusObserveJob = viewModelScope.launch {
            bleDeviceMonitor.monitoringStatus.collect { status ->
                _monitoringStatus.value = status
            }
        }
    }

    /**
     * Creates a flow that polls for the current service instance every 2 seconds.
     * This is necessary because the service is managed by the system and we need
     * to detect when it starts/stops.
     */
    private fun serviceInstanceFlow() = flow {
        while (true) {
            emit(MonkZoneAccessibilityService.instance)
            delay(2000)
        }
    }.distinctUntilChanged()

    private fun startStatusObservation() {
        // Observe service instance changes using flatMapLatest
        // When service instance changes, automatically cancel previous collectors
        statusUpdateJob = viewModelScope.launch {
            serviceInstanceFlow().collectLatest { service ->
                if (service != null) {
                    // Launch parallel collectors for all service status flows
                    // These will be automatically cancelled when service changes
                    launch {
                        service.isTemporarilyUnlockedFlow.collect { value ->
                            _isTemporarilyUnlocked.value = value
                        }
                    }
                    launch {
                        service.unlockRemainingSeconds.collect { value ->
                            _unlockRemainingSeconds.value = value
                        }
                    }
                    launch {
                        service.isBlocked.collect { value ->
                            _isBlocked.value = value
                        }
                    }
                } else {
                    // Service is null, reset all states
                    _isTemporarilyUnlocked.value = false
                    _unlockRemainingSeconds.value = 0
                    _isBlocked.value = false
                }
            }
        }
    }

    val isBluetoothEnabled: Boolean
        get() = bleScanner.isBluetoothEnabled

    fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponentName = ComponentName(
            application,
            MonkZoneAccessibilityService::class.java
        )

        val enabledServicesSetting = Settings.Secure.getString(
            application.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val colonSplitter = TextUtils.SimpleStringSplitter(':')
        colonSplitter.setString(enabledServicesSetting)

        while (colonSplitter.hasNext()) {
            val componentNameString = colonSplitter.next()
            val enabledComponent = ComponentName.unflattenFromString(componentNameString)
            if (enabledComponent != null && enabledComponent == expectedComponentName) {
                return true
            }
        }

        return false
    }

    fun startScan() {
        if (_isScanning.value) return

        _isScanning.value = true
        _scanProgress.value = 0f
        _scannedDevices.value = emptyMap()

        val startTime = System.currentTimeMillis()

        // Progress update job
        progressJob = viewModelScope.launch {
            while (_isScanning.value) {
                val elapsed = System.currentTimeMillis() - startTime
                _scanProgress.value = (elapsed.toFloat() / SCAN_DURATION_MS).coerceIn(0f, 1f)
                delay(PROGRESS_UPDATE_INTERVAL_MS)
            }
        }

        // Scan job
        scanJob = viewModelScope.launch {
            try {
                // Start collecting scan results
                val collectJob = launch {
                    bleScanner.scanForDevices().collect { device ->
                        // Show all BLE devices (filter out unnamed devices to reduce noise)
                        if (device.name != null || device.isSwitchBot) {
                            val currentMap = _scannedDevices.value.toMutableMap()
                            currentMap[device.macAddress] = device
                            _scannedDevices.value = currentMap
                        }
                    }
                }

                // Wait for scan duration
                delay(SCAN_DURATION_MS)

                // Stop scanning
                collectJob.cancel()
            } catch (e: Exception) {
                Timber.e(e, "Scan error")
            } finally {
                _scanProgress.value = 1f
                _isScanning.value = false
                progressJob?.cancel()
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        progressJob?.cancel()
        scanJob = null
        progressJob = null
        _isScanning.value = false
        _scanProgress.value = 0f
    }

    fun selectDevice(device: ScannedDevice) {
        viewModelScope.launch {
            Timber.d("Selecting device: ${device.macAddress}")

            // Preserve existing customName if device already exists
            val existingDevice = deviceRepository.getDeviceByMac(device.macAddress)

            // Save device to database
            val bleDevice = BleDevice(
                macAddress = device.macAddress,
                name = device.name,
                deviceType = device.deviceType,
                customName = existingDevice?.customName,
                isSelected = true,
                lastSeenRssi = device.rssi,
                lastSeenTimestamp = System.currentTimeMillis()
            )
            deviceRepository.saveDevice(bleDevice)
            deviceRepository.selectDevice(device.macAddress)

            // Clear scanned devices list after selection
            _scannedDevices.value = emptyMap()

            Timber.d("Device selected: ${device.macAddress}")
        }
    }

    fun selectSavedDevice(device: BleDevice) {
        viewModelScope.launch {
            deviceRepository.selectDevice(device.macAddress)
            Timber.d("Saved device selected: ${device.macAddress}")
        }
    }

    fun deleteDevice(device: BleDevice) {
        viewModelScope.launch {
            Timber.d("Deleting device: ${device.macAddress}, was selected: ${device.isSelected}")
            deviceRepository.deleteDevice(device.macAddress)
            Timber.d("Device deleted: ${device.macAddress}")
        }
    }

    fun renameDevice(device: BleDevice, newName: String) {
        viewModelScope.launch {
            val customName = newName.trim().ifEmpty { null }
            deviceRepository.updateCustomName(device.macAddress, customName)
            Timber.d("Device renamed: ${device.macAddress} -> $customName")
        }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    override fun onCleared() {
        super.onCleared()
        stopScan()
        statusUpdateJob?.cancel()
        rssiObserveJob?.cancel()
        monitoringStatusObserveJob?.cancel()
    }
}
