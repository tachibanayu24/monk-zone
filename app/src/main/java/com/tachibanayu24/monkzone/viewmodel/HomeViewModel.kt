package com.tachibanayu24.monkzone.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tachibanayu24.monkzone.ble.BleScanner
import com.tachibanayu24.monkzone.ble.ScannedDevice
import com.tachibanayu24.monkzone.data.entity.BleDevice
import com.tachibanayu24.monkzone.data.repository.DeviceRepository
import com.tachibanayu24.monkzone.data.repository.SettingsRepository
import com.tachibanayu24.monkzone.service.MonkZoneAccessibilityService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val application: Application,
    private val bleScanner: BleScanner,
    private val deviceRepository: DeviceRepository,
    private val settingsRepository: SettingsRepository
) : AndroidViewModel(application) {

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scannedDevices = MutableStateFlow<Map<String, ScannedDevice>>(emptyMap())
    val scannedDevices: StateFlow<Map<String, ScannedDevice>> = _scannedDevices.asStateFlow()

    private val _currentRssi = MutableStateFlow<Int?>(null)
    val currentRssi: StateFlow<Int?> = _currentRssi.asStateFlow()

    val selectedDevice = deviceRepository.getSelectedDevice()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val savedDevices = deviceRepository.getAllDevices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rssiThreshold = settingsRepository.rssiThreshold
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), -70)

    private var scanJob: Job? = null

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
        _scannedDevices.value = emptyMap()

        scanJob = viewModelScope.launch {
            try {
                bleScanner.scanForDevices().collect { device ->
                    // Show all BLE devices (filter out unnamed devices to reduce noise)
                    if (device.name != null || device.isSwitchBot) {
                        val currentMap = _scannedDevices.value.toMutableMap()
                        currentMap[device.macAddress] = device
                        _scannedDevices.value = currentMap
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "Scan error")
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _isScanning.value = false
    }

    fun selectDevice(device: ScannedDevice) {
        viewModelScope.launch {
            // Save device to database
            val bleDevice = BleDevice(
                macAddress = device.macAddress,
                name = device.name,
                isSelected = true,
                lastSeenRssi = device.rssi,
                lastSeenTimestamp = System.currentTimeMillis()
            )
            deviceRepository.saveDevice(bleDevice)
            deviceRepository.selectDevice(device.macAddress)
            Timber.d("Device selected: ${device.macAddress}")
        }
    }

    fun selectSavedDevice(device: BleDevice) {
        viewModelScope.launch {
            deviceRepository.selectDevice(device.macAddress)
            Timber.d("Saved device selected: ${device.macAddress}")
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
    }
}
