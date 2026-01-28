package com.tachibanayu24.monkzone.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import android.widget.Toast
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import com.tachibanayu24.monkzone.MainActivity
import com.tachibanayu24.monkzone.R
import com.tachibanayu24.monkzone.ble.BleDeviceMonitor
import com.tachibanayu24.monkzone.ble.RssiThresholdManager
import com.tachibanayu24.monkzone.ble.ScannedDevice
import com.tachibanayu24.monkzone.data.repository.DeviceRepository
import com.tachibanayu24.monkzone.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class MonkZoneAccessibilityService : AccessibilityService() {

    @Inject
    lateinit var bleDeviceMonitor: BleDeviceMonitor

    @Inject
    lateinit var deviceRepository: DeviceRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var deviceUpdateJob: Job? = null
    private var monitoringStatusJob: Job? = null
    private var tempUnlockJob: Job? = null
    private var deviceLostCheckJob: Job? = null
    private var lastDeviceUpdateTimestamp = 0L

    companion object {
        private const val CHANNEL_ID = "monk_zone_service"
        private const val NOTIFICATION_ID = 1
        private const val DEVICE_LOST_TIMEOUT_MS = 30_000L // 30 seconds

        var instance: MonkZoneAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    private lateinit var overlayManager: BlockOverlayManager
    private val rssiThresholdManager = RssiThresholdManager()

    private var isTemporarilyUnlocked = false
    private var selectedDeviceMac: String? = null

    private val _currentRssi = MutableStateFlow<Int?>(null)
    val currentRssi = _currentRssi.asStateFlow()

    private val _isBlocked = MutableStateFlow(false)
    val isBlocked = _isBlocked.asStateFlow()

    private val _isTemporarilyUnlockedFlow = MutableStateFlow(false)
    val isTemporarilyUnlockedFlow = _isTemporarilyUnlockedFlow.asStateFlow()

    private val _unlockRemainingSeconds = MutableStateFlow(0L)
    val unlockRemainingSeconds = _unlockRemainingSeconds.asStateFlow()

    private val _monitoringStatus = MutableStateFlow<BleDeviceMonitor.MonitoringStatus>(
        BleDeviceMonitor.MonitoringStatus.IDLE
    )
    val monitoringStatus = _monitoringStatus.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        Timber.d("MonkZoneAccessibilityService created")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Timber.d("MonkZoneAccessibilityService connected")

        // Configure service
        serviceInfo = serviceInfo?.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }

        overlayManager = BlockOverlayManager(
            service = this,
            onEscapeTriggered = { onEscapeSequenceDetected() }
        )

        createNotificationChannel()

        // Initialize settings and start monitoring
        serviceScope.launch {
            initializeSettings()
            startObservingMonitor()
        }

        instance = this
    }

    private suspend fun initializeSettings() {
        // Load threshold from settings
        val threshold = settingsRepository.rssiThreshold.first()
        rssiThresholdManager.updateThreshold(threshold)

        // Load overlay settings
        val message = settingsRepository.overlayMessage.first()
        val escapePhrase = settingsRepository.escapePhrase.first()
        overlayManager.updateSettings(message, escapePhrase)

        // Observe threshold changes
        serviceScope.launch {
            settingsRepository.rssiThreshold.collectLatest { newThreshold ->
                rssiThresholdManager.updateThreshold(newThreshold)
            }
        }

        // Observe scan mode changes
        serviceScope.launch {
            settingsRepository.scanMode.collectLatest { mode ->
                bleDeviceMonitor.setScanMode(mode)
            }
        }

        // Observe overlay settings changes (combine both to avoid partial updates)
        serviceScope.launch {
            combine(
                settingsRepository.overlayMessage,
                settingsRepository.escapePhrase
            ) { msg, phrase -> Pair(msg, phrase) }
                .collectLatest { (msg, phrase) ->
                    overlayManager.updateSettings(msg, phrase)
                }
        }

        // Observe selected device changes (only react to MAC address changes, not RSSI updates)
        serviceScope.launch {
            deviceRepository.getSelectedDevice()
                .distinctUntilChangedBy { it?.macAddress }
                .collectLatest { device ->
                    val previousMac = selectedDeviceMac
                    selectedDeviceMac = device?.macAddress

                    // Only act if device actually changed
                    if (previousMac != device?.macAddress) {
                        rssiThresholdManager.reset()
                        _currentRssi.value = null
                        lastDeviceUpdateTimestamp = 0L

                        if (device != null) {
                            bleDeviceMonitor.startMonitoring(device.macAddress)
                        } else {
                            bleDeviceMonitor.stopMonitoring()

                            // Hide overlay and reset state when device is deselected
                            if (_isBlocked.value) {
                                _isBlocked.value = false
                                overlayManager.hideOverlay()
                                cancelNotification()
                            }
                        }
                    }
                }
        }
    }

    private fun startObservingMonitor() {
        // Observe RSSI updates from monitor (also updates _currentRssi in onDeviceScanned)
        deviceUpdateJob?.cancel()
        deviceUpdateJob = serviceScope.launch {
            bleDeviceMonitor.deviceUpdates.collect { device ->
                onDeviceScanned(device)
            }
        }

        // Observe monitoring status
        monitoringStatusJob?.cancel()
        monitoringStatusJob = serviceScope.launch {
            bleDeviceMonitor.monitoringStatus.collect { status ->
                _monitoringStatus.value = status
                Timber.d("Monitoring status changed: $status")
            }
        }

        // Check for device lost (no updates for 30 seconds while blocked)
        deviceLostCheckJob?.cancel()
        deviceLostCheckJob = serviceScope.launch {
            while (true) {
                delay(5000) // Check every 5 seconds

                if (_isBlocked.value && lastDeviceUpdateTimestamp > 0) {
                    val timeSinceLastUpdate = System.currentTimeMillis() - lastDeviceUpdateTimestamp
                    if (timeSinceLastUpdate > DEVICE_LOST_TIMEOUT_MS) {
                        Timber.d("Device lost (no update for ${timeSinceLastUpdate}ms), unblocking")
                        _isBlocked.value = false
                        overlayManager.hideOverlay()
                        cancelNotification()
                        rssiThresholdManager.reset()
                        _currentRssi.value = null
                    }
                }
            }
        }
    }

    private fun onDeviceScanned(device: ScannedDevice) {
        // Update timestamp for device lost detection
        lastDeviceUpdateTimestamp = System.currentTimeMillis()

        // Log for debugging background operation
        Timber.d("Device scanned in background: ${device.macAddress}, RSSI: ${device.rssi}")

        // Update current RSSI for UI
        _currentRssi.value = device.rssi

        // Update RSSI in database
        serviceScope.launch {
            deviceRepository.updateRssi(device.macAddress, device.rssi)
        }

        // Check if we should block
        val shouldBlock = rssiThresholdManager.update(device.rssi)

        if (shouldBlock && !isTemporarilyUnlocked) {
            if (!_isBlocked.value) {
                _isBlocked.value = true
                overlayManager.showOverlay()
                showBlockedNotification()
            }
        } else {
            if (_isBlocked.value) {
                _isBlocked.value = false
                overlayManager.hideOverlay()
                cancelNotification()
            }
        }
    }

    private fun onEscapeSequenceDetected() {
        isTemporarilyUnlocked = true
        _isTemporarilyUnlockedFlow.value = true
        _isBlocked.value = false
        overlayManager.hideOverlay()
        cancelNotification()

        // Cancel any existing unlock timer
        tempUnlockJob?.cancel()

        // Start new unlock timer and show feedback
        tempUnlockJob = serviceScope.launch {
            val unlockMinutes = settingsRepository.tempUnlockMinutes.first()
            val totalSeconds = unlockMinutes * 60L

            // Show feedback
            showUnlockFeedback(unlockMinutes)

            // Countdown timer
            for (remaining in totalSeconds downTo 0) {
                _unlockRemainingSeconds.value = remaining
                delay(1000L)
            }

            isTemporarilyUnlocked = false
            _isTemporarilyUnlockedFlow.value = false
            _unlockRemainingSeconds.value = 0

            // Re-evaluate block state based on current RSSI
            checkAndReblock()
        }
    }

    private fun checkAndReblock() {
        // Check if we should block based on current RSSI state
        val shouldBlock = rssiThresholdManager.isCurrentlyInZone()

        if (shouldBlock && !isTemporarilyUnlocked) {
            _isBlocked.value = true
            overlayManager.showOverlay()
            showBlockedNotification()
        }
    }

    private fun showUnlockFeedback(unlockMinutes: Int) {
        // Vibration feedback
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Success pattern: short-pause-long
                val pattern = longArrayOf(0, 100, 50, 200)
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 100, 50, 200), -1)
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to vibrate")
        }

        // Toast message
        val message = "一時解除しました（${unlockMinutes}分間）"
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()

        // Open the app
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Timber.e(e, "Failed to open app")
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // Consume all key events when overlay is shown to prevent interaction
        if (overlayManager.isOverlayShown()) {
            return true
        }
        return super.onKeyEvent(event)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not used, but required override
    }

    override fun onInterrupt() {
        Timber.d("MonkZoneAccessibilityService interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        Timber.d("MonkZoneAccessibilityService destroyed")

        // Stop monitoring
        bleDeviceMonitor.stopMonitoring()

        // Cancel all jobs
        deviceUpdateJob?.cancel()
        monitoringStatusJob?.cancel()
        tempUnlockJob?.cancel()
        deviceLostCheckJob?.cancel()
        serviceScope.cancel()

        overlayManager.destroy()
        instance = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_description)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun showBlockedNotification() {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text_blocked))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun cancelNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.cancel(NOTIFICATION_ID)
    }
}
