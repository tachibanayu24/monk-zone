package com.tachibanayu24.monkzone.ui.screens

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.tachibanayu24.monkzone.service.MonkZoneAccessibilityService
import com.tachibanayu24.monkzone.ui.theme.BlockedRed
import com.tachibanayu24.monkzone.ui.theme.SafeGreen
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.tachibanayu24.monkzone.data.repository.SettingsRepository
import com.tachibanayu24.monkzone.viewmodel.SettingsViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val rssiThreshold by viewModel.rssiThreshold.collectAsState()
    val tempUnlockMinutes by viewModel.tempUnlockMinutes.collectAsState()
    val overlayMessage by viewModel.overlayMessage.collectAsState()
    val escapePhrase by viewModel.escapePhrase.collectAsState()
    val scanMode by viewModel.scanMode.collectAsState()

    // Check permissions
    var permissionStates by remember { mutableStateOf(checkAllPermissions(context)) }

    // Refresh permissions when screen is resumed (e.g., after returning from system settings)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStates = checkAllPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Local state for text fields to avoid lag from DataStore writes on every keystroke
    var localOverlayMessage by remember { mutableStateOf(overlayMessage) }
    var localEscapePhrase by remember { mutableStateOf(escapePhrase) }

    // Flows for debouncing
    val overlayMessageFlow = remember { MutableStateFlow(overlayMessage) }
    val escapePhraseFlow = remember { MutableStateFlow(escapePhrase) }

    // Sync local state when DataStore value changes (initial load)
    LaunchedEffect(overlayMessage) {
        localOverlayMessage = overlayMessage
        overlayMessageFlow.value = overlayMessage
    }
    LaunchedEffect(escapePhrase) {
        localEscapePhrase = escapePhrase
        escapePhraseFlow.value = escapePhrase
    }

    // Debounced save: auto-save 500ms after user stops typing
    LaunchedEffect(Unit) {
        overlayMessageFlow
            .debounce(500)
            .collect { value ->
                if (value != overlayMessage) {
                    viewModel.setOverlayMessage(value)
                }
            }
    }
    LaunchedEffect(Unit) {
        escapePhraseFlow
            .debounce(500)
            .collect { value ->
                if (value != escapePhrase) {
                    viewModel.setEscapePhrase(value)
                }
            }
    }

    // Save immediately when leaving the screen (swipe back, etc.)
    DisposableEffect(Unit) {
        onDispose {
            if (localOverlayMessage != overlayMessage) {
                viewModel.setOverlayMessage(localOverlayMessage)
            }
            if (localEscapePhrase != escapePhrase) {
                viewModel.setEscapePhrase(localEscapePhrase)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("設定") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Permissions Status Card
            PermissionsCard(
                permissionStates = permissionStates,
                onRefresh = { permissionStates = checkAllPermissions(context) },
                onOpenSettings = { openAppSettings(context) },
                onOpenAccessibilitySettings = { openAccessibilitySettings(context) }
            )

            // Overlay Message Setting
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "ブロック時のメッセージ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "ブロック中に表示されるメッセージを設定します。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedTextField(
                        value = localOverlayMessage,
                        onValueChange = {
                            localOverlayMessage = it
                            overlayMessageFlow.value = it
                        },
                        label = { Text("メッセージ") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                }
            }

            // Escape Phrase Setting
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "脱出フレーズ",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "この言葉を声に出して言うとブロックが一時的に解除されます。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedTextField(
                        value = localEscapePhrase,
                        onValueChange = {
                            localEscapePhrase = it
                            escapePhraseFlow.value = it
                        },
                        label = { Text("フレーズ") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }

            // RSSI Threshold Setting
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "RSSIしきい値",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "デバイスからの信号強度がこの値以上になるとブロックを開始します。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "現在値",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "$rssiThreshold dBm",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Slider(
                        value = rssiThreshold.toFloat(),
                        onValueChange = { viewModel.setRssiThreshold(it.roundToInt()) },
                        valueRange = -90f..-40f,
                        steps = 49
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "-90 dBm",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                text = "遠くでもON",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "-40 dBm",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                text = "近くでON",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Temporary Unlock Duration
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "一時解除時間",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "脱出フレーズを言った後、この時間ブロックを解除します。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "現在値",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "$tempUnlockMinutes 分",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Slider(
                        value = tempUnlockMinutes.toFloat(),
                        onValueChange = { viewModel.setTempUnlockMinutes(it.roundToInt()) },
                        valueRange = 1f..30f,
                        steps = 28
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "1分",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            text = "30分",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // Scan Mode Setting
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "スキャンモード",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "BLEスキャンの頻度を設定します。高速ほど反応が良くなりますが、バッテリー消費が増加します。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    ScanModeOption(
                        label = "省電力",
                        description = "バッテリー消費を最小限に抑えます",
                        isSelected = scanMode == SettingsRepository.SCAN_MODE_LOW_POWER,
                        onClick = { viewModel.setScanMode(SettingsRepository.SCAN_MODE_LOW_POWER) }
                    )
                    ScanModeOption(
                        label = "バランス",
                        description = "反応速度とバッテリーのバランスを取ります",
                        isSelected = scanMode == SettingsRepository.SCAN_MODE_BALANCED,
                        onClick = { viewModel.setScanMode(SettingsRepository.SCAN_MODE_BALANCED) }
                    )
                    ScanModeOption(
                        label = "高速",
                        description = "最速の反応速度（デフォルト）",
                        isSelected = scanMode == SettingsRepository.SCAN_MODE_LOW_LATENCY,
                        onClick = { viewModel.setScanMode(SettingsRepository.SCAN_MODE_LOW_LATENCY) }
                    )
                }
            }

            // Voice Escape Info
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "緊急脱出の使い方",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = """
                            1. ブロック画面が表示されたら、マイクボタンを長押し
                            2. 押したまま脱出フレーズを声に出して言う
                            3. 指を離すと認識処理→一時的にブロック解除

                            ※ 静かな環境で、はっきりと発音してください
                        """.trimIndent(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // About
            Card(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "使い方",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = """
                            1. ホーム画面でBLEデバイスをスキャン
                            2. 集中したい場所に設置したデバイスを選択
                            3. RSSIしきい値を調整（その場所に入った時にブロックされるように）
                            4. ユーザー補助サービスを有効化

                            デバイスに近づくと画面がブロックされ、スマホを操作できなくなります。

                            例: 風呂場、書斎、瞑想スペースなど
                        """.trimIndent(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionsCard(
    permissionStates: PermissionStates,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    val allGranted = permissionStates.allGranted

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (allGranted) SafeGreen.copy(alpha = 0.1f)
            else BlockedRed.copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "権限の状態",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (allGranted) "すべて許可済み" else "要確認",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (allGranted) SafeGreen else BlockedRed,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Permission items
            PermissionItem(
                name = "ユーザー補助サービス",
                isGranted = permissionStates.accessibilityService,
                onClick = onOpenAccessibilitySettings
            )
            PermissionItem(
                name = "Bluetooth",
                isGranted = permissionStates.bluetooth,
                onClick = onOpenSettings
            )
            PermissionItem(
                name = "位置情報",
                isGranted = permissionStates.location,
                onClick = onOpenSettings
            )
            PermissionItem(
                name = "マイク",
                isGranted = permissionStates.microphone,
                onClick = onOpenSettings
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionItem(
                    name = "通知",
                    isGranted = permissionStates.notifications,
                    onClick = onOpenSettings
                )
            }

            if (!allGranted) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "タップして設定を開く",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PermissionItem(
    name: String,
    isGranted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = !isGranted) { onClick() }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isGranted) Icons.Default.Check else Icons.Default.Close,
            contentDescription = null,
            tint = if (isGranted) SafeGreen else BlockedRed,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isGranted) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ScanModeOption(
    label: String,
    description: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                else MaterialTheme.colorScheme.surface
            )
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isSelected) Icons.Default.Check else Icons.Default.Close,
            contentDescription = null,
            tint = if (isSelected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class PermissionStates(
    val accessibilityService: Boolean,
    val bluetooth: Boolean,
    val location: Boolean,
    val microphone: Boolean,
    val notifications: Boolean
) {
    val allGranted: Boolean
        get() = accessibilityService && bluetooth && location && microphone &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notifications)
}

private fun checkAllPermissions(context: Context): PermissionStates {
    return PermissionStates(
        accessibilityService = isAccessibilityServiceEnabled(context),
        bluetooth = checkBluetoothPermissions(context),
        location = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED,
        microphone = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED,
        notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    )
}

private fun checkBluetoothPermissions(context: Context): Boolean {
    // Check if Bluetooth is enabled
    val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val bluetoothEnabled = bluetoothManager?.adapter?.isEnabled == true

    // Check if app has Bluetooth permissions
    val hasPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true // Legacy Bluetooth permissions are granted at install time
    }

    // Both must be true
    return bluetoothEnabled && hasPermissions
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expectedComponentName = ComponentName(
        context,
        MonkZoneAccessibilityService::class.java
    )

    val enabledServicesSetting = Settings.Secure.getString(
        context.contentResolver,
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

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = android.net.Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

private fun openAccessibilitySettings(context: Context) {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
