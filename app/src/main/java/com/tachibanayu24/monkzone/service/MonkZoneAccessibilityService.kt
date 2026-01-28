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

    companion object {
        private const val CHANNEL_ID = "monk_zone_service"
        private const val NOTIFICATION_ID = 1

        var instance: MonkZoneAccessibilityService? = null
            private set

        fun isRunning(): Boolean = instance != null
    }

    private lateinit var overlayManager: BlockOverlayManager
    private lateinit var escapeDetector: EscapeSequenceDetector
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
        escapeDetector = EscapeSequenceDetector(
            onEscapeTriggered = { onEscapeSequenceDetected() }
        )

        createNotificationChannel()
        showStatusNotification()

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

        // Observe selected device changes
        serviceScope.launch {
            deviceRepository.getSelectedDevice().collectLatest { device ->
                val previousMac = selectedDeviceMac
                selectedDeviceMac = device?.macAddress

                // Reset RSSI state when device changes
                if (previousMac != device?.macAddress) {
                    Timber.d("Device changed: $previousMac -> ${device?.macAddress}")
                    rssiThresholdManager.reset()
                    _currentRssi.value = null
                }

                if (device != null) {
                    Timber.d("Starting monitoring for device: ${device.macAddress}")
                    bleDeviceMonitor.startMonitoring(device.macAddress)
                } else {
                    Timber.d("No device selected, stopping monitoring")
                    bleDeviceMonitor.stopMonitoring()

                    // Hide overlay and reset state when device is deselected
                    if (_isBlocked.value) {
                        _isBlocked.value = false
                        overlayManager.hideOverlay()
                        updateNotification(false)
                        Timber.d("Overlay hidden due to device deselection")
                    }
                }
            }
        }
    }

    private fun startObservingMonitor() {
        // Observe RSSI updates from monitor
        deviceUpdateJob?.cancel()
        deviceUpdateJob = serviceScope.launch {
            bleDeviceMonitor.deviceUpdates.collect { device ->
                onDeviceScanned(device)
            }
        }

        // Also observe direct RSSI updates for faster UI response
        serviceScope.launch {
            bleDeviceMonitor.currentRssi.collect { rssi ->
                _currentRssi.value = rssi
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
    }

    private fun onDeviceScanned(device: ScannedDevice) {
        // Update RSSI in database
        serviceScope.launch {
            deviceRepository.updateRssi(device.macAddress, device.rssi)
        }

        // Check if we should block
        val shouldBlock = rssiThresholdManager.update(device.rssi)

        if (shouldBlock && !isTemporarilyUnlocked) {
            if (!_isBlocked.value) {
                Timber.d("Showing overlay - RSSI: ${device.rssi}")
                _isBlocked.value = true
                overlayManager.showOverlay()
                updateNotification(true)
            }
        } else {
            if (_isBlocked.value) {
                Timber.d("Hiding overlay - RSSI: ${device.rssi}")
                _isBlocked.value = false
                overlayManager.hideOverlay()
                updateNotification(false)
            }
        }
    }

    private fun onEscapeSequenceDetected() {
        Timber.d("Escape sequence detected - temporarily unlocking")
        isTemporarilyUnlocked = true
        _isTemporarilyUnlockedFlow.value = true
        _isBlocked.value = false
        overlayManager.hideOverlay()
        updateNotification(false)

        // Cancel any existing unlock timer
        tempUnlockJob?.cancel()

        // Start new unlock timer and show feedback
        tempUnlockJob = serviceScope.launch {
            val unlockMinutes = settingsRepository.tempUnlockMinutes.first()
            val totalSeconds = unlockMinutes * 60L
            Timber.d("Temporary unlock for $unlockMinutes minutes")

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
            Timber.d("Temporary unlock expired")

            // Re-evaluate block state based on current RSSI
            checkAndReblock()
        }
    }

    private fun checkAndReblock() {
        // Check if we should block based on current RSSI state
        val shouldBlock = rssiThresholdManager.isCurrentlyInZone()
        Timber.d("Re-evaluating block state: shouldBlock=$shouldBlock, isTemporarilyUnlocked=$isTemporarilyUnlocked")

        if (shouldBlock && !isTemporarilyUnlocked) {
            _isBlocked.value = true
            overlayManager.showOverlay()
            updateNotification(true)
            Timber.d("Re-blocked after temporary unlock expired")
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
        // Only intercept keys when overlay is actually shown (single source of truth)
        if (overlayManager.isOverlayShown()) {
            escapeDetector.onKeyEvent(event.keyCode, event.action)
            // Always consume key events when blocked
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

    private fun showStatusNotification() {
        val notification = buildNotification(false)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun updateNotification(isBlocked: Boolean) {
        val notification = buildNotification(isBlocked)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(isBlocked: Boolean): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = if (isBlocked) {
            getString(R.string.notification_text_blocked)
        } else {
            selectedDeviceMac?.let { mac ->
                getString(R.string.notification_text_monitoring, mac.takeLast(8))
            } ?: "待機中"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
