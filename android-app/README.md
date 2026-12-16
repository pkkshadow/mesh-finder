# Mesh Finder Android companion

Open this folder in Android Studio and run the `app` configuration on an Android 8.0 or newer phone. The app uses BLE to display the stock Heltec V3 receiver's current status and unverified node list. It does not need Wi-Fi or internet. It does not send Meshtastic messages; the receiver firmware is listen only.

To build from a terminal on Windows with the Android SDK and JDK 17 or newer installed:

```powershell
.\gradlew.bat :app:assembleDebug
```

The APK appears at `app/build/outputs/apk/debug/app-debug.apk`. Install it with Android Studio or `adb install -r` while the phone is connected by USB. If only one USB port is available, switch the cable to the Heltec for flashing; afterward the Heltec can use a USB charger or power bank for the wireless pairing test.

Power on the Heltec and tap **Find Mesh Finder** in the app. Bluetooth starts automatically in Settings 2. Enter the six-digit code shown on the OLED when Android asks. Grant Android's Bluetooth permission when prompted. The app shows node ages, report types, radio preset, signal strength and distance or bearing when available. GPS distance requires a fresh fix on the Heltec. Privacy on the Heltec masks node names and directions in the app.

Tap the app's **Settings** tab to change privacy, units, radio mode, node expiry, screen timeout, brightness or GPS power. Each value is confirmed by the Heltec's next status update, usually within three seconds. A save failure is shown in the app. The buttons stay disabled with older BLE 1 firmware; install Settings 2 on the Heltec to enable them. If BLE was manually stopped, restart the Heltec or use PRG to start it again.

This first app build uses a small versioned text protocol over a custom authenticated GATT service. The service UUID and characteristic UUIDs are defined in `MainActivity.java` and `src/BleLink.h`. A new firmware protocol version should update both ends together. The Android debug APK is signed with a development key; release distribution needs a private signing key and a release build.
