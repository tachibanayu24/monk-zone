package com.tachibanayu24.monkzone.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tachibanayu24.monkzone.R
import com.tachibanayu24.monkzone.ble.BleDeviceMonitor
import com.tachibanayu24.monkzone.ble.ScannedDevice
import com.tachibanayu24.monkzone.data.entity.BleDevice
import com.tachibanayu24.monkzone.ui.theme.BlockedRed
import com.tachibanayu24.monkzone.ui.theme.SafeGreen
import com.tachibanayu24.monkzone.util.RssiUtil
import com.tachibanayu24.monkzone.viewmodel.HomeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onNavigateToSettings: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val isScanning by viewModel.isScanning.collectAsState()
    val scanProgress by viewModel.scanProgress.collectAsState()
    val scannedDevices by viewModel.scannedDevices.collectAsState()
    val selectedDevice by viewModel.selectedDevice.collectAsState()
    val savedDevices by viewModel.savedDevices.collectAsState()
    val rssiThreshold by viewModel.rssiThreshold.collectAsState()

    // Unlock status
    val isTemporarilyUnlocked by viewModel.isTemporarilyUnlocked.collectAsState()
    val unlockRemainingSeconds by viewModel.unlockRemainingSeconds.collectAsState()
    val tempUnlockMinutes by viewModel.tempUnlockMinutes.collectAsState()

    var hasPermissions by remember { mutableStateOf(false) }
    var isAccessibilityEnabled by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasPermissions = permissions.values.all { it }
    }

    LaunchedEffect(Unit) {
        val permissions = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionLauncher.launch(permissions.toTypedArray())
    }

    LaunchedEffect(Unit) {
        isAccessibilityEnabled = viewModel.isAccessibilityServiceEnabled()
    }

    // Get status from ViewModel (which observes service flows)
    val currentRssi by viewModel.currentRssi.collectAsState()
    val isBlocked by viewModel.isBlocked.collectAsState()
    val monitoringStatus by viewModel.monitoringStatus.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_monk),
                            contentDescription = "Monk",
                            modifier = Modifier.size(32.dp),
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Monk Zone")
                    }
                },
                actions = {
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Unlock Status Card (shown when temporarily unlocked)
            if (isTemporarilyUnlocked) {
                item {
                    UnlockStatusCard(
                        remainingSeconds = unlockRemainingSeconds,
                        totalSeconds = tempUnlockMinutes * 60L
                    )
                }
            }

            // Status Card
            item {
                StatusCard(
                    isAccessibilityEnabled = isAccessibilityEnabled,
                    selectedDevice = selectedDevice,
                    currentRssi = currentRssi,
                    rssiThreshold = rssiThreshold,
                    isBlocked = isBlocked,
                    monitoringStatus = monitoringStatus,
                    onOpenAccessibilitySettings = {
                        viewModel.openAccessibilitySettings(context)
                    }
                )
            }

            // Scan Section
            item {
                ScanSection(
                    isScanning = isScanning,
                    scanProgress = scanProgress,
                    isBluetoothEnabled = viewModel.isBluetoothEnabled,
                    onStartScan = { viewModel.startScan() }
                )
            }

            // Scanned Devices
            if (scannedDevices.isNotEmpty()) {
                item {
                    Text(
                        text = "検出されたBLEデバイス",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(scannedDevices.values.sortedByDescending { it.rssi }) { device ->
                    ScannedDeviceItem(
                        device = device,
                        isSelected = device.macAddress == selectedDevice?.macAddress,
                        onClick = { viewModel.selectDevice(device) }
                    )
                }
            }

            // Saved Devices
            if (savedDevices.isNotEmpty()) {
                item {
                    Text(
                        text = "保存済みデバイス",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(savedDevices) { device ->
                    SavedDeviceItem(
                        device = device,
                        onClick = { viewModel.selectSavedDevice(device) },
                        onDelete = { viewModel.deleteDevice(device) },
                        onRename = { newName -> viewModel.renameDevice(device, newName) }
                    )
                }
            }
        }
    }
}

@Composable
private fun UnlockStatusCard(
    remainingSeconds: Long,
    totalSeconds: Long
) {
    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    val progress = if (totalSeconds > 0) {
        (remainingSeconds.toFloat() / totalSeconds).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "一時解除中",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = String.format("%d:%02d", minutes, seconds),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "残り時間",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f)
            )

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.tertiary,
                trackColor = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.2f)
            )
        }
    }
}

@Composable
private fun StatusCard(
    isAccessibilityEnabled: Boolean,
    selectedDevice: BleDevice?,
    currentRssi: Int?,
    rssiThreshold: Int,
    isBlocked: Boolean,
    monitoringStatus: BleDeviceMonitor.MonitoringStatus,
    onOpenAccessibilitySettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isBlocked) BlockedRed.copy(alpha = 0.1f)
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            // Accessibility Service Status
            if (!isAccessibilityEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .clickable { onOpenAccessibilitySettings() }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "ユーザー補助サービスが無効です",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "タップして設定を開く",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Block Status with Monitoring Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (isBlocked) BlockedRed else SafeGreen)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBlocked) "ブロック中" else "監視中",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isBlocked) BlockedRed else SafeGreen
                    )
                }

                // Monitoring status indicator (small colored dot)
                if (selectedDevice != null) {
                    val statusColor = when (monitoringStatus) {
                        BleDeviceMonitor.MonitoringStatus.ACTIVE -> SafeGreen
                        BleDeviceMonitor.MonitoringStatus.ERROR -> BlockedRed
                        BleDeviceMonitor.MonitoringStatus.RECOVERING -> MaterialTheme.colorScheme.tertiary
                        BleDeviceMonitor.MonitoringStatus.STARTING -> MaterialTheme.colorScheme.primary
                        BleDeviceMonitor.MonitoringStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                    }
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Selected Device
            if (selectedDevice != null) {
                Text(
                    text = "監視デバイス: ${selectedDevice.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                selectedDevice.deviceType?.let { type ->
                    Text(
                        text = type,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = "MAC: ${selectedDevice.macAddress}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "デバイスが選択されていません",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Distance visualization (only show when device is selected)
            if (selectedDevice != null) {
                Spacer(modifier = Modifier.height(12.dp))

                ProximityIndicator(
                    currentRssi = currentRssi,
                    rssiThreshold = rssiThreshold,
                    isBlocked = isBlocked
                )
            }
        }
    }
}

@Composable
private fun ProximityIndicator(
    currentRssi: Int?,
    rssiThreshold: Int,
    isBlocked: Boolean
) {
    val rssiMin = -95f
    val rssiMax = -35f

    // Calculate positions (0 = far/left, 1 = near/right)
    fun rssiToPosition(rssi: Int): Float {
        return ((rssi - rssiMin) / (rssiMax - rssiMin)).coerceIn(0f, 1f)
    }

    val thresholdPosition = rssiToPosition(rssiThreshold)
    val currentPosition = currentRssi?.let { rssiToPosition(it) }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "遠い",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "近い",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Track with hokori
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            val trackWidth = constraints.maxWidth
            val density = LocalDensity.current
            val thresholdOffsetPx = (trackWidth * thresholdPosition).toInt()

            // Safe zone (left of threshold) - green
            Box(
                modifier = Modifier
                    .fillMaxWidth(thresholdPosition)
                    .height(8.dp)
                    .align(Alignment.CenterStart)
                    .clip(RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp))
                    .background(SafeGreen.copy(alpha = 0.3f))
            )

            // Block zone (right of threshold) - red
            Box(
                modifier = Modifier
                    .fillMaxWidth(1f - thresholdPosition)
                    .height(8.dp)
                    .align(Alignment.CenterEnd)
                    .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                    .background(BlockedRed.copy(alpha = 0.3f))
            )

            // Threshold marker (vertical line)
            Box(
                modifier = Modifier
                    .offset { IntOffset(thresholdOffsetPx - with(density) { 1.dp.roundToPx() }, 0) }
                    .width(2.dp)
                    .height(16.dp)
                    .align(Alignment.CenterStart)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant)
            )

            // Hokori icon at current position
            currentPosition?.let { pos ->
                val hokoriOffsetPx = (trackWidth * pos).toInt()
                val hokoriSize = if (isBlocked) 36.dp else 28.dp

                Image(
                    painter = painterResource(id = R.drawable.hokori_overlay),
                    contentDescription = "Current position",
                    modifier = Modifier
                        .offset { IntOffset(hokoriOffsetPx - with(density) { (hokoriSize / 2).roundToPx() }, 0) }
                        .size(hokoriSize)
                        .align(Alignment.CenterStart),
                    colorFilter = if (isBlocked) ColorFilter.tint(BlockedRed) else null
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Current RSSI value
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = currentRssi?.let { "$it dBm" } ?: "検出中...",
                style = MaterialTheme.typography.bodySmall,
                color = if (isBlocked) BlockedRed else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ScanSection(
    isScanning: Boolean,
    scanProgress: Float,
    isBluetoothEnabled: Boolean,
    onStartScan: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (isScanning) Icons.Default.BluetoothSearching else Icons.Default.Bluetooth,
                        contentDescription = null,
                        tint = if (isBluetoothEnabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isScanning) "スキャン中..." else "デバイススキャン",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                if (isScanning) {
                    Text(
                        text = "${(scanProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (isScanning) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { scanProgress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onStartScan,
                enabled = isBluetoothEnabled && !isScanning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isScanning) "スキャン中..." else "スキャン開始")
            }

            if (!isBluetoothEnabled) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Bluetoothを有効にしてください",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun ScannedDeviceItem(
    device: ScannedDevice,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name ?: "Unknown Device",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = device.deviceType,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (device.isSwitchBot) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = device.macAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                device.sensorData?.let { data ->
                    Text(
                        text = "温度: ${data.temperature}°C / 湿度: ${data.humidity}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = RssiUtil.getDistanceDescription(device.rssi),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${device.rssi} dBm",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isSelected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedDeviceItem(
    device: BleDevice,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onRename: (String) -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var editedName by remember(device) { mutableStateOf(device.customName ?: "") }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("デバイスを削除") },
            text = { Text("「${device.displayName}」を削除しますか？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete()
                        showDeleteDialog = false
                    }
                ) {
                    Text("削除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("キャンセル")
                }
            }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("デバイス名を変更") },
            text = {
                Column {
                    Text(
                        text = "MAC: ${device.macAddress}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = editedName,
                        onValueChange = { editedName = it },
                        label = { Text("カスタム名") },
                        placeholder = { Text(device.name ?: "名前を入力") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "空欄にすると元の名前に戻ります",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(editedName)
                        showRenameDialog = false
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("キャンセル")
                }
            }
        )
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (device.isSelected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                device.deviceType?.let { type ->
                    Text(
                        text = type,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (device.customName != null && device.name != null) {
                    Text(
                        text = "元の名前: ${device.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = device.macAddress,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (device.isSelected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(onClick = { showRenameDialog = true }) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = "Rename",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(onClick = { showDeleteDialog = true }) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
