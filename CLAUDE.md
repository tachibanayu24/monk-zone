# CLAUDE.md

このファイルはClaude Codeがこのリポジトリで作業する際のガイダンスを提供します。

## プロジェクト概要

Monk ZoneはBLEビーコンを利用して特定の場所でスマホ使用をブロックするAndroidアプリです。ユーザーが設定した場所（風呂場、書斎など）に近づくと画面がブロックされ、音声認識で「ごめんなさい」と言うことで一時解除できます。

## ビルドコマンド

```bash
# ローカルにJDKがないため、Android Studioからビルドしてください
# Android StudioのJDKパスを指定する場合:
# export JAVA_HOME=/Applications/Android\ Studio.app/Contents/jbr/Contents/Home
# ./gradlew assembleDebug
```

## アーキテクチャ

### レイヤー構成

- **UI層**: Jetpack Compose + ViewModel (MVVM)
- **データ層**: Repository パターン
- **DI**: Hilt

### 主要コンポーネント

| コンポーネント | 役割 |
|--------------|------|
| `MonkZoneAccessibilityService` | BLE監視統括、オーバーレイ表示/非表示、キーイベント処理 |
| `BleDeviceMonitor` | 継続的BLEスキャン、RSSI監視、自動復旧 |
| `BlockOverlayManager` | オーバーレイUI管理、音声認識連携 |
| `SpeechRecognitionManager` | 音声認識の初期化・実行 |
| `RssiThresholdManager` | RSSI判定（ヒステリシス付き、平滑化） |
| `BleScanner` | デバイス検索用スキャン（ホーム画面） |
| `SwitchBotParser` | SwitchBotデバイスのBLEデータパース |

### 画面構成

- `OnboardingScreen`: 権限設定（マイク、ユーザー補助）
- `HomeScreen`: メイン画面（ステータス、スキャン、デバイス一覧）
- `SettingsScreen`: 設定画面（しきい値、メッセージ、脱出フレーズ）

## 重要な実装ポイント

### AccessibilityService

- `TYPE_ACCESSIBILITY_OVERLAY`を使用してシステムレベルのオーバーレイを表示
- `startForeground()`は使用不可（システム管理のサービスのため）
- 通知はブロック時のみ表示（常駐通知なし）

### BLE監視 (BleDeviceMonitor)

- **継続的スキャン**: 単一の継続スキャンを維持（インターバルスキャンは非推奨）
- **スキャンモード**: `SCAN_MODE_BALANCED`で電力とレスポンスのバランスを取る
- **フィルタリング**: `ScanFilter`は使わずコールバック内でMACアドレスフィルタ（デバイス互換性のため）
- **自動復旧**: スキャン失敗時は5秒後にリトライ、30秒のハートビートタイムアウトで再起動
- **ステータス**: IDLE → STARTING → ACTIVE → RECOVERING → ERROR

### SwitchBotパース

- SwitchBotデバイスはManufacturerData（Company ID: 0x0969）とServiceData（UUID: 0xFD3D）で識別
- デバイスタイプはServiceDataの1バイト目で判定（0x76=Hub2, 0x54=Meter, 0x77=Outdoor Meter, etc.）

### 音声認識

- `SpeechRecognizer`を使用
- 長押し中のみリスニング
- 3回失敗で緊急解除ボタン（3秒長押し）が有効化

### データベース

- Room使用
- スキーマ変更時は`AppDatabase`のversionを上げる
- 開発中は`fallbackToDestructiveMigration()`で対応

## 設定値

| 設定 | デフォルト値 | 保存先 |
|-----|------------|-------|
| RSSIしきい値 | -70 dBm | DataStore |
| 一時解除時間 | 5分 | DataStore |
| ブロックメッセージ | 「修行の時間です...」 | DataStore |
| 脱出フレーズ | 「ごめんなさい」 | DataStore |

## ファイル構成

```
app/src/main/
├── java/com/tachibanayu24/monkzone/
│   ├── MainActivity.kt
│   ├── MonkZoneApplication.kt
│   ├── ble/
│   │   ├── BleDeviceMonitor.kt     # 継続的BLE監視（Singleton）
│   │   ├── BleScanner.kt           # デバイス検索用スキャン
│   │   ├── RssiThresholdManager.kt # RSSI判定（ヒステリシス付き）
│   │   ├── ScannedDevice.kt        # スキャン結果データクラス
│   │   └── SwitchBotParser.kt      # SwitchBotデータパース
│   ├── data/
│   │   ├── AppDatabase.kt          # Room DB (version 3)
│   │   ├── dao/BleDeviceDao.kt
│   │   ├── entity/BleDevice.kt
│   │   └── repository/
│   │       ├── DeviceRepository.kt
│   │       └── SettingsRepository.kt
│   ├── di/
│   │   ├── DatabaseModule.kt
│   │   └── RepositoryModule.kt
│   ├── service/
│   │   ├── BlockOverlayManager.kt       # オーバーレイ管理
│   │   ├── EscapeSequenceDetector.kt    # キーシーケンス検出（未使用）
│   │   ├── MonkZoneAccessibilityService.kt
│   │   └── SpeechRecognitionManager.kt  # 音声認識
│   ├── ui/
│   │   ├── navigation/AppNavigation.kt
│   │   ├── screens/
│   │   │   ├── HomeScreen.kt
│   │   │   ├── OnboardingScreen.kt
│   │   │   └── SettingsScreen.kt
│   │   └── theme/
│   ├── util/RssiUtil.kt
│   └── viewmodel/
│       ├── HomeViewModel.kt
│       └── SettingsViewModel.kt
└── res/
    ├── drawable/         # アイコン、背景
    ├── layout/           # オーバーレイレイアウト（XMLベース）
    ├── values/           # 文字列、色
    └── xml/              # AccessibilityService設定
```

## バックグラウンド最適化

- **ログ削減**: 状態変化時のみログ出力（連続的なRSSI更新はログしない）
- **Flow最適化**: `distinctUntilChangedBy`でMACアドレス変更時のみ処理
- **スキャンモード**: `SCAN_MODE_BALANCED`で電力消費を抑制
- **通知**: 常駐通知なし、ブロック時のみ表示

## 注意点

- オーバーレイはXMLレイアウト（`overlay_block.xml`）を使用（AccessibilityService内でComposeが使えないため）
- ユーザー補助サービスの権限は手動で有効化が必要（システム設定画面に誘導）
- BLE信号強度は環境依存のため、しきい値調整が必要
- Androidはアプリ単位でBLEスキャン頻度を制限（30秒に5回まで）→ 継続スキャンで回避
- 設定画面の権限ステータスは`LifecycleEventObserver`で画面復帰時に更新
