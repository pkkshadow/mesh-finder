# Mesh Finder · Stock Heltec V3

Mesh Finder listens for public Meshtastic reports on a stock Heltec WiFi LoRa 32 V3. Its onboard OLED shows heard nodes, GPS status and radio activity. The companion Android app displays live status and nodes over Bluetooth Low Energy (BLE). This build does not start a Wi-Fi access point. It does not drive the external ST7789 screen used by the separate color build.

**Settings 2 extends the tested BLE build.** A stock V3 booted with its OLED and radio healthy, paired with an Android phone, reconnected with the saved bond, and reported a public LongFast text sender indoors. The app changed Privacy and node expiry through authenticated BLE and received confirmation. After a reboot, BLE started automatically and the chosen settings persisted. GPS range and longer runs remain untested.

**v1.4-details is a build candidate.** It adds full names, device role, hardware model, common telemetry, altitude, SNR and hop count to the paired app, plus a north-up radar, position tracking and navigation to a reported position. The Android app can still read Settings 2 snapshots, but new details require v1.4 firmware. This version has passed local builds but has not yet been flashed or checked on the Heltec.

## What it shows

| View | Information |
| --- | --- |
| Home | Radio preset, node count, GPS state, battery voltage, privacy and BLE state |
| Unverified nodes | Up to 20 heard senders, age, report type and preset. With privacy off and a current local GPS fix, positioned nodes show distance and true bearing. |
| GPS | Receiver off, no data, searching or fix; satellite count, HDOP and fix age when available |
| Activity | Frames per minute for the last 15 minutes, plus session frame and position totals |
| Android app | Node list, full details when reported, and summary refreshed over paired BLE |
| App Radar | Select one node to see its reported bearing relative to the Heltec, track changed reported positions, or open navigation to its last position |
| App Settings | Privacy, units, radio mode, node expiry, screen timeout, brightness and GPS power. Changes are confirmed from the Heltec and saved there. |

Public-channel reports can be forged. The screen and app label them **unverified**. Packet IDs are remembered per node to reject recent repeats, but this does not authenticate a sender. Distances use reported coordinates and the Heltec's GPS fix, never signal strength. A relayed report may originate far away. Text content is discarded.

## Pairing with Android

Build `android-app` in Android Studio, or install its debug APK with ADB. On Android 12 and later, grant the Nearby devices permission when asked. On older Android releases, grant Location for BLE scanning. Bluetooth starts when the Heltec boots.

1. Power on the Heltec. The Home screen shows its six-digit BLE pairing code. If Bluetooth was manually stopped, hold and release **PRG** after about one second to open Settings, tap to **Bluetooth**, then hold and release to start it.
2. Open Mesh Finder on the phone and tap **Find Mesh Finder**.
3. Enter the six-digit OLED code in Android's pairing prompt. The app then shows live receiver status and nodes.
4. Hold briefly on the Bluetooth screen to stop BLE, or select Bluetooth in Settings again. A reboot starts BLE again.

After pairing, tap **Settings** in the Android app to change the Heltec options. Tap a value to switch or cycle it. The app waits for the board to report the applied value. Restart the Heltec to start BLE again after manually stopping it. Older BLE 1 firmware remains viewable in the updated app; its settings buttons stay disabled.

The BLE service is local to the board. It requires authenticated pairing and sends notifications to the authenticated connection. It does not transmit message text. With Privacy off, v1.4 sends a node's reported coordinates and details to the paired phone. Privacy on hides node names, IDs, coordinates and bearings, and clears position tracks held by the app.

## Receiver and controls

For an indoor check, select **Radio → LongFast**. Send `hi` on the standard public LongFast channel from another node. No GPS lock is required to hear the sender. A decoded text adds one heard node and zero positions. A sender with a position report shows **Waiting for GPS** until this board obtains a fresh fix.

- **Tap PRG:** move through views or menu items.
- **Hold and release after 0.8 to under 2 seconds:** open Settings or apply the selected item.
- **Hold and release after 2 seconds:** return Home. The first press wakes a sleeping display.

Privacy, units, radio mode, expiry, screen timeout, brightness and GPS power settings survive a reboot. Node records and activity history stay in RAM. Privacy defaults to off and is switched off once when upgrading from an older build; later choices are saved. BLE starts on after each reboot.

The receiver listens on the default US frequency slot for one preset at a time. Cycle includes LongFast, ShortTurbo, ShortFast, ShortSlow, MediumFast, MediumSlow, LongMod, LongSlow, legacy VLongSlow, MediumTurbo and LongTurbo. Cycling can miss packets; LongFast holds that preset continuously. LoRa is receive only. Frames count successful radio reads, including frames that cannot be decoded. Decoded public text broadcasts, NodeInfo, valid Position reports and common Device/Environment telemetry on the matching standard public AES-CTR channel update the list. Direct messages, nonstandard slots, private channels, AEAD and radio traceroute are unsupported. A radio error triggers a retry every 30 seconds.

GPS fixes older than five seconds do not produce bearings. Battery voltage outside 2.8–4.35 V shows as unavailable; USB power can make the estimate misleading. No battery percentage is inferred.

## Hardware

| Connection | Stock Heltec WiFi LoRa 32 V3 |
| --- | --- |
| Onboard SSD1306 | SDA 17, SCL 18, reset 21, address 0x3C, Vext 36 active low |
| Onboard SX1262 | SCK 9, MISO 11, MOSI 10, CS 8, reset 12, DIO1 14, busy 13 |
| Button | PRG on GPIO 0 |
| Battery sense | GPIO 1, divider enabled by GPIO 37 low |
| GT-U7 power | VCC to 3.3 V, GPS ground to N-channel MOSFET drain |
| GPS UART | TXD to 48, RXD to 47 at 9600 baud |
| MOSFET | Source to board ground, gate to 46, high enables GPS |

Keep the switched GPS ground isolated from other ground paths. Check the lead order on the exact transistor. [2N7000](https://www.onsemi.com/download/data-sheet/pdf/2n7000ta-d.pdf) and [BS170](https://www.onsemi.com/download/data-sheet/pdf/mmbf170-d.pdf) can have different pinouts.

## Build

Run from this folder with PlatformIO Core and Python 3:

```sh
pio run -e stock_v3
python tools/check_image.py
```

The checker validates the ESP32-S3 bootloader and application images, partition boundaries and version marker. Flash `.pio/build/stock_v3/firmware.factory.bin` at offset `0x0` only after backing up the specific board; a factory image can overwrite its settings. For an existing BLE 1 installation with the same partition layout, flash `.pio/build/stock_v3/firmware.bin` at offset `0x10000` to retain settings and Bluetooth bonds. The Android project is in [android-app](android-app/README.md). The serial health log runs at 115200 baud and omits positions and passkeys.

The packaged [v1.4 details factory image](firmware/mesh-finder-stock-v3-1.4-details.bin) and the earlier [Settings 2 factory image](firmware/mesh-finder-stock-v3-1.3-settings2.bin) are listed in [SHA256SUMS](firmware/SHA256SUMS).

The root `mesh-finder-merged.bin` is the unchanged legacy release. Its original source was unavailable. The [RC3 preview](preview/index.html) illustrates the old Wi-Fi version and is retained for reference; it does not represent this BLE build.

## License

The original Mesh Finder source, preview, tools and documentation in this revision are licensed under [MITNC-1.0](LICENSE). Third-party libraries retain their own licenses.

The previously published `mesh-finder-merged.bin` and RC1–RC3 images in `firmware/` retain their [GPL-3.0 terms](firmware/LICENSE-GPL-3.0).
