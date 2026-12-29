<p align="center">
  <img src="docs/hokori_transparent.png" width="160" alt="Pixel art of a white and gray lop-eared rabbit, the picture shown on the block screen">
</p>

<h1 align="center">Monk Zone</h1>

<p align="center">
  <strong>Block your phone in the places where you don't want to use it.</strong><br>
  An Android app that covers the screen while the phone is near a Bluetooth device you choose, such as a sensor in the bathroom or the bedroom.
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License: MIT"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0+">
</p>

## Features

- **Blocks by place, not by app or schedule.** Put a Bluetooth Low Energy (BLE) device where you want to stay off your phone. When its signal is strong enough, a full-screen overlay appears and takes every touch.
- **Unblocks when you leave.** Walk away from the device and the overlay goes away by itself.
- **A way out that you have to say out loud.** Hold the microphone button and say your phrase (「ごめんなさい」, "I'm sorry", by default) to unlock the phone for a few minutes.
- **A fallback when speech doesn't work.** After three failed attempts, or if the phone has no speech recognition, a button appears that unlocks when held for three seconds.
- **Works with devices you may already have.** Any BLE device that keeps the same address can be the marker. SwitchBot devices are recognized by model, and their meters also show temperature and humidity in the scan results.
- **See where the line is.** The home screen shows the live signal strength against your threshold, so you can adjust it to the room.
- **Your own words.** Change the message on the block screen and the phrase that unlocks it.

## Install

There is no prebuilt APK. You need Android Studio with Android SDK 35, a phone with Android 8.0 or later, and a BLE device to use as the marker.

```sh
git clone https://github.com/tachibanayu24/monk-zone.git
```

Open the folder in Android Studio and run the `app` configuration on your phone. To build from a terminal instead, see [Development](#development).

### Permissions

On first launch the app asks for the first two, and then for the rest on the home screen.

| Permission | Used for |
|---|---|
| Microphone | Hearing the unlock phrase |
| Accessibility service | Drawing the overlay above other apps and ignoring hardware keys while blocked. Turn on **Monk Zone** in Android's accessibility settings; the app takes you there |
| Nearby devices (Android 12+) | Scanning for the BLE device |
| Location | BLE scanning on Android 11 and earlier. The app asks for it on every version and never reads your position |
| Notifications (Android 13+) | A notification while the phone is blocked |

The accessibility service is declared without access to window content, and the app does nothing with the accessibility events it receives.

## Usage

The app's interface is in Japanese. The labels below are the ones on screen.

### Set up a place

1. Put the BLE device where you want the phone blocked.
2. On the home screen, tap **スキャン開始** (start scan). It scans for three seconds and lists what it found, strongest signal first.
3. Tap the device to select it. Monitoring starts right away.
4. Stand where the block should begin, read the signal strength on the home screen, and set the threshold in the settings (gear icon) to about that value.

Selected devices are saved. You can rename or delete them, and tap another one to switch to it.

### When the phone is blocked

| To | Do this |
|---|---|
| Unblock | Move away from the device |
| Unlock for a while | Hold the microphone button, say the phrase, and release |
| Unlock without speech | Hold **緊急解除** (emergency unlock) for three seconds. It appears after three failed attempts |

A temporary unlock lasts five minutes by default, with a countdown on the home screen. If you are still near the device when it ends, the phone is blocked again.

### Settings

| Setting | Default | Range |
|---|---|---|
| ブロック時のメッセージ (block message) | 修行の時間です。スマホを置いて、今この瞬間に集中しましょう ("Time for training. Put down your phone and focus on this moment") | Any text |
| 脱出フレーズ (unlock phrase) | ごめんなさい | Any text; speech is recognized as Japanese |
| RSSIしきい値 (signal threshold) | -70 dBm | -90 dBm (blocks from farther away) to -40 dBm (only up close) |
| 一時解除時間 (temporary unlock) | 5 minutes | 1 to 30 minutes |
| スキャンモード (scan mode) | 高速 (fast) | 省電力 (low power), バランス (balanced), 高速 (fast; reacts soonest, uses the most battery) |

The top of the settings screen also shows which permissions are missing.

## How it works

```mermaid
flowchart LR
  D["BLE device"] -- "advertisements" --> M["BleDeviceMonitor"]
  M -- "signal strength" --> T["RssiThresholdManager"]
  T -- "in / out of the zone" --> S["MonkZoneAccessibilityService"]
  S -- "show / hide" --> O["BlockOverlayManager"]
  O -- "phrase or long press" --> S
```

- **Entering.** One reading at or above the threshold is enough to block.
- **Leaving.** The block ends when the average of the last three readings is more than 5 dB below the threshold, so it doesn't flicker at the edge.
- **Losing the device.** If the device isn't heard for about 30 seconds while the phone is blocked (a dead battery, for example), the block is lifted.
- **Matching the phrase.** The recognized text only has to contain the phrase. Spaces and letter case are ignored.

| | |
|---|---|
| `ble/` | Scanning, monitoring the selected device, the threshold, and reading SwitchBot data |
| `service/` | The accessibility service, the overlay and speech recognition |
| `data/` | Saved devices (Room) and settings (DataStore) |
| `ui/`, `viewmodel/` | The onboarding, home and settings screens (Jetpack Compose) |

### Privacy

The app has no internet permission, so it can't send anything over the network itself. Two things happen outside it:

- Speech is handled by the phone's own speech recognition service, which may process audio online.
- Android's backup is allowed for the app, so saved devices and settings can be included in your phone's backup.

## Limitations

- **There are no exceptions.** No app is allowed through while the phone is blocked, and incoming calls aren't treated differently. Keep the unlock phrase easy to say.
- **It is a nudge, not a lock.** Turning off Bluetooth or the accessibility service stops the blocking.
- **Signal strength isn't distance.** Walls, bodies and the way you hold the phone change it, so expect to adjust the threshold.
- **One device at a time.** You can save several, but only the selected one is monitored.
- **The device must keep its address.** Devices that change their Bluetooth address for privacy, as many phones do, stop being recognized.
- **Japanese only.** The interface and speech recognition are both in Japanese.
- **An outdated description.** Android's accessibility settings describe an emergency exit using the volume and power buttons. It isn't implemented; use the phrase or the emergency button.

## Development

Written in Kotlin with Jetpack Compose and Hilt. The app targets Android 15 (API 35).

The repository has no `gradlew` script, so building from a terminal needs [Gradle 8.10.2](https://gradle.org/releases/) on your `PATH`, and `ANDROID_HOME` pointing to the Android SDK. On macOS you can use the JDK that comes with Android Studio:

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
gradle assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

There are no automated tests yet.

## License

[MIT](LICENSE).

SwitchBot is a trademark of its owner. This project isn't affiliated with or endorsed by it.
