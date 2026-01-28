# Monk Zone - 実装プラン

## 概要

SwitchBot防水温湿度計のBLE信号を利用して、風呂場など特定エリアに近づくとスマホの操作をブロックするAndroidアプリ。

![ほこり](./hokori_transparent.png)

---

## 実現可能性調査結果

### ✅ 実現可能

| 機能 | 可否 | 方法 |
|------|------|------|
| SwitchBot防水温湿度計のBLEスキャン | ✅ | ManufacturerDataでアドバタイズを検出可能 |
| バックグラウンドでのBLEスキャン | ✅ | Foreground Service + BLE Scanner |
| 全画面オーバーレイでタッチブロック | ✅ | AccessibilityService + TYPE_ACCESSIBILITY_OVERLAY |
| 音量ボタン検出（緊急離脱用） | ✅ | AccessibilityServiceのonKeyEvent |
| MACアドレス取得機能 | ✅ | BLEスキャン結果から取得 |

### 技術的根拠

1. **SwitchBot防水温湿度計のBLEフォーマット**
   - 約2秒間隔でBLEアドバタイズを送信
   - ManufacturerData（Company ID: 0x0969）に温湿度データ格納
   - ServiceData（UUID: 0xFD3D）にバッテリー残量格納
   - [公式BLE API](https://github.com/OpenWonderLabs/SwitchBotAPI-BLE)で仕様公開済み

2. **オーバーレイによるタッチブロック**
   - Android 12以降、通常のオーバーレイ（TYPE_APPLICATION_OVERLAY）は信頼されないタッチをブロックされる
   - **AccessibilityServiceのTYPE_ACCESSIBILITY_OVERLAYは「信頼されたウィンドウ」として扱われ、制限を受けない**
   - これにより全画面オーバーレイでのタッチブロックが確実に動作

3. **緊急離脱機能**
   - AccessibilityServiceの`onKeyEvent()`で音量ボタン・電源ボタンを検出可能
   - コナミコマンド的なシーケンス検出を実装可能

---

## アーキテクチャ

```
┌─────────────────────────────────────────────────────────────┐
│                      Monk Zone App                          │
├─────────────────────────────────────────────────────────────┤
│  ┌─────────────────┐  ┌─────────────────┐                   │
│  │   MainActivity  │  │ SettingsActivity │                   │
│  │  - デバイス選択  │  │  - RSSI閾値設定  │                   │
│  │  - 状態表示     │  │  - 離脱コマンド  │                   │
│  └────────┬────────┘  └────────┬────────┘                   │
│           │                    │                             │
│           ▼                    ▼                             │
│  ┌─────────────────────────────────────────────┐            │
│  │           MonkZoneAccessibilityService       │            │
│  │  - BLEスキャン（Foreground Service）         │            │
│  │  - RSSI監視 → 閾値判定                       │            │
│  │  - オーバーレイ表示/非表示制御               │            │
│  │  - キーイベント監視（緊急離脱）              │            │
│  └─────────────────────────────────────────────┘            │
│                         │                                    │
│                         ▼                                    │
│  ┌─────────────────────────────────────────────┐            │
│  │           FullScreenOverlayView              │            │
│  │  - ほこり画像表示                            │            │
│  │  - タッチイベント消費（操作ブロック）        │            │
│  └─────────────────────────────────────────────┘            │
└─────────────────────────────────────────────────────────────┘
```

---

## 画面構成

### 1. メイン画面（MainActivity）
- **デバイススキャン**: 周囲のSwitchBotデバイスを検出
- **デバイス登録**: MACアドレスを保存
- **現在のRSSI値**: リアルタイム表示
- **ブロック状態**: ON/OFF表示
- **サービス開始/停止ボタン**

### 2. 設定画面（SettingsActivity）
- **RSSI閾値**: スライダーで調整（例: -70dBm）
  - 数値が大きい（-50に近い）ほど近くでON
  - 数値が小さい（-90に近い）ほど遠くでもON
- **離脱コマンド設定**: カスタマイズ可能
- **オーバーレイ画像選択**（オプション）

---

## 緊急離脱コマンド

デフォルト: `音量上 → 音量上 → 音量下 → 音量下 → 電源 → 電源`

```kotlin
enum class EscapeKey { VOLUME_UP, VOLUME_DOWN, POWER }

val DEFAULT_ESCAPE_SEQUENCE = listOf(
    EscapeKey.VOLUME_UP,
    EscapeKey.VOLUME_UP,
    EscapeKey.VOLUME_DOWN,
    EscapeKey.VOLUME_DOWN,
    EscapeKey.POWER,
    EscapeKey.POWER
)
```

- 入力タイムアウト: 3秒（リセット）
- 正しいシーケンス完了 → オーバーレイ一時解除（5分間）

---

## 必要な権限

```xml
<!-- Bluetooth -->
<uses-permission android:name="android.permission.BLUETOOTH"/>
<uses-permission android:name="android.permission.BLUETOOTH_ADMIN"/>
<uses-permission android:name="android.permission.BLUETOOTH_SCAN"/>
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT"/>

<!-- 位置情報（BLEスキャンに必要） -->
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>

<!-- Foreground Service -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"/>

<!-- 通知（Foreground Service用） -->
<uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
```

### AccessibilityService設定

```xml
<!-- res/xml/accessibility_service_config.xml -->
<accessibility-service
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityFlags="flagRequestFilterKeyEvents"
    android:canRequestFilterKeyEvents="true"
    android:settingsActivity=".SettingsActivity"
    android:description="@string/accessibility_description"/>
```

---

## 技術仕様

### SwitchBot防水温湿度計 BLEパースロジック

```kotlin
fun parseSwitchBotOutdoorMeter(scanRecord: ScanRecord): SensorData? {
    val manufacturerData = scanRecord.getManufacturerSpecificData(0x0969) // Company ID
    if (manufacturerData == null || manufacturerData.size < 13) return null

    // Device Type check (0x77 = Outdoor Meter)
    // ManufacturerData[0] should be device type

    // Temperature: bytes 10-11
    val tempDecimal = (manufacturerData[10].toInt() and 0x0F) * 0.1
    val tempInteger = manufacturerData[11].toInt() and 0x7F
    val isPositive = (manufacturerData[11].toInt() and 0x80) != 0
    val temperature = if (isPositive) tempInteger + tempDecimal else -(tempInteger + tempDecimal)

    // Humidity: byte 12
    val humidity = manufacturerData[12].toInt() and 0x7F

    return SensorData(temperature, humidity)
}
```

### RSSI判定ロジック

```kotlin
class RssiThresholdManager(
    private var threshold: Int = -70,  // dBm
    private val hysteresis: Int = 5    // ヒステリシス（チャタリング防止）
) {
    private var isInZone = false

    fun update(rssi: Int): Boolean {
        val enterThreshold = threshold
        val exitThreshold = threshold - hysteresis

        isInZone = when {
            rssi >= enterThreshold -> true
            rssi < exitThreshold -> false
            else -> isInZone  // ヒステリシス範囲内は状態維持
        }
        return isInZone
    }
}
```

---

## ファイル構成

```
app/
├── src/main/
│   ├── java/com/monkzone/
│   │   ├── MainActivity.kt              # メイン画面
│   │   ├── SettingsActivity.kt          # 設定画面
│   │   ├── service/
│   │   │   └── MonkZoneAccessibilityService.kt  # コアサービス
│   │   ├── ble/
│   │   │   ├── BleScanner.kt            # BLEスキャン
│   │   │   └── SwitchBotParser.kt       # SwitchBotデータパース
│   │   ├── overlay/
│   │   │   └── BlockOverlayManager.kt   # オーバーレイ管理
│   │   ├── escape/
│   │   │   └── EscapeSequenceDetector.kt # 緊急離脱検出
│   │   └── data/
│   │       ├── DeviceRepository.kt      # デバイス永続化
│   │       └── SettingsRepository.kt    # 設定永続化
│   ├── res/
│   │   ├── drawable/
│   │   │   └── hokori_overlay.png       # オーバーレイ画像
│   │   ├── layout/
│   │   │   ├── activity_main.xml
│   │   │   ├── activity_settings.xml
│   │   │   └── overlay_block.xml
│   │   ├── xml/
│   │   │   └── accessibility_service_config.xml
│   │   └── values/
│   │       └── strings.xml
│   └── AndroidManifest.xml
└── build.gradle.kts
```

---

## 実装手順

### Phase 1: 基盤構築
1. Android Studioプロジェクト作成（Kotlin, minSdk 26, targetSdk 34）
2. 必要な依存関係追加（Jetpack, DataStore）
3. パーミッションリクエストフロー実装

### Phase 2: BLEスキャン
4. BLEスキャナー実装
5. SwitchBotデバイス検出・パース実装
6. MACアドレス取得・保存機能
7. RSSI監視ロジック実装

### Phase 3: AccessibilityService
8. AccessibilityService基盤実装
9. TYPE_ACCESSIBILITY_OVERLAYでのオーバーレイ表示
10. タッチブロック動作確認
11. キーイベント監視実装

### Phase 4: 緊急離脱
12. コナミコマンド検出ロジック実装
13. 一時解除タイマー実装

### Phase 5: UI/UX
14. メイン画面UI実装
15. 設定画面UI実装
16. 通知チャンネル・Foreground Service通知

### Phase 6: テスト・調整
17. 実機テスト（風呂場でのRSSI計測）
18. 閾値の最適化
19. バッテリー消費の確認・最適化

---

## 注意事項

### AccessibilityServiceについて
- **Google Play非公開前提**であれば問題なし
- Play Storeに公開する場合は、アクセシビリティ用途の正当化が必要
- 自己署名APKでのサイドロードであれば制限なし

### バッテリー消費
- BLEスキャンは比較的低消費電力
- スキャン間隔を調整可能（推奨: 5-10秒間隔）
- Android 12以降のBLEスキャン制限に注意

### RSSIの安定性
- BLE RSSIは環境要因で変動が大きい
- ヒステリシス（履歴）で安定化
- 移動平均の採用も検討

---

## 参考資料

- [SwitchBot BLE API](https://github.com/OpenWonderLabs/SwitchBotAPI-BLE)
- [SwitchBot防水温湿度計 BLEフォーマット](https://zenn.dev/nanase_t/articles/a97dd951a4dc39)
- [Android AccessibilityService ドキュメント](https://developer.android.com/guide/topics/ui/accessibility/service)
- [TYPE_ACCESSIBILITY_OVERLAY](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY)
- [Untrusted Touch Events in Android](https://medium.com/androiddevelopers/untrusted-touch-events-2c0e0b9c374c)
