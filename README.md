# Monk Zone

特定の場所でスマホの使用をブロックし、集中を促すAndroidアプリ。

BLEビーコン（SwitchBotデバイスなど）を利用して、デバイスに近づくと画面をブロックし、スマホ操作を一時的に制限します。

## 機能

- **BLEビーコン検出**: SwitchBot温湿度計などのBLEデバイスを検出し、RSSI（信号強度）で距離を推定
- **画面ブロック**: 設定したしきい値以上の信号強度になると、フルスクリーンオーバーレイで画面をブロック
- **音声認識による緊急脱出**: 設定したフレーズ（デフォルト:「ごめんなさい」）を声に出すことで一時解除
- **リアルタイム距離表示**: ホーム画面でデバイスとの距離をビジュアルで確認
- **カスタマイズ可能なメッセージ**: ブロック画面に表示するメッセージを自由に設定
- **デバイス管理**: 複数デバイスの保存、カスタム名の設定、削除
- **権限状態表示**: 設定画面で必要な権限の状態を確認

## 使用例

- 風呂場: お風呂中のスマホ使用を防止
- 書斎: 作業中の集中力維持
- 瞑想スペース: マインドフルネスの時間確保
- 寝室: 就寝前のスマホ依存対策

## 必要な権限

- **Bluetooth**: BLEデバイスのスキャン
- **位置情報**: BLEスキャンに必要（Android要件）
- **マイク**: 音声認識による緊急脱出
- **ユーザー補助サービス**: 画面ブロックオーバーレイの表示
- **通知** (Android 13+): ブロック時の通知表示

## セットアップ

### 1. ビルド

```bash
# Android Studioで開く、または
./gradlew assembleDebug
```

### 2. インストール

Android Studioからデバッグビルドを実機にインストール

### 3. 初期設定

1. アプリ起動時にマイク権限を許可
2. ユーザー補助サービスを有効化（設定画面に誘導されます）
3. BLEデバイスをスキャンして選択
4. RSSIしきい値を調整（デバイスに近づいた時にブロックされるように）

## 緊急脱出

ブロック画面が表示されたら:

1. マイクボタンを長押し
2. 脱出フレーズ（デフォルト:「ごめんなさい」）を声に出す
3. 認識されると設定した時間（デフォルト: 5分）一時解除

音声認識が3回失敗すると、緊急解除ボタン（3秒長押し）が表示されます。

## 技術スタック

- **言語**: Kotlin
- **UI**: Jetpack Compose + Material 3
- **DI**: Hilt
- **データベース**: Room
- **設定保存**: DataStore
- **BLE**: Android Bluetooth LE API
- **音声認識**: Android SpeechRecognizer
- **オーバーレイ**: AccessibilityService (TYPE_ACCESSIBILITY_OVERLAY)

## アーキテクチャ

```
app/src/main/java/com/tachibanayu24/monkzone/
├── ble/                  # BLEスキャン・監視、SwitchBotパース
├── data/
│   ├── dao/              # Room DAO
│   ├── entity/           # Room Entity
│   └── repository/       # Repository
├── di/                   # Hilt DI modules
├── service/              # AccessibilityService、オーバーレイ管理
├── ui/
│   ├── navigation/       # Navigation
│   ├── screens/          # Compose画面
│   └── theme/            # テーマ
├── util/                 # ユーティリティ
└── viewmodel/            # ViewModel
```

## 注意事項

- このアプリは個人使用を想定しています
- Play Store公開は想定していません（AccessibilityService使用のため審査が厳しい）
- BLEの信号強度は環境によって変動するため、しきい値の調整が必要です
- バックグラウンドで常駐するため、電力消費を考慮した実装になっています

## ライセンス

Private - 個人使用のみ
