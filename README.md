# Mesh Finder · Stock Heltec V3

Mesh Finder listens for public Meshtastic reports on a stock Heltec WiFi LoRa 32 V3. Its onboard OLED shows heard nodes, GPS status and radio activity. The companion Android app displays live status and nodes over Bluetooth Low Energy (BLE). This build does not start a Wi-Fi access point. It does not drive the external ST7789 screen used by the separate color build.

**BLE 1 is an initial hardware test build.** The firmware and Android app built successfully. A stock V3 booted with its OLED and radio healthy, paired with an Android phone, reconnected with the saved bond, and reported a public LongFast text sender indoors. GPS range and longer runs remain untested.

## What it shows

| View | Information |
| --- | --- |
| Home | Radio preset, node count, GPS state, battery voltage, privacy and BLE state |
| Unverified nodes | Up to 20 heard senders, age, report type and preset. With privacy off and a current local GPS fix, positioned nodes show distance and true bearing. |
| GPS | Receiver off, no data, searching or fix; satellite count, HDOP and fix age when available |
| Activity | Frames per minute for the last 15 minutes, plus session frame and position totals |
| Android app | Node list and summary refreshed about every three seconds over paired BLE |

Public-channel reports can be forged. The screen and app label them **unverified**. Packet IDs are remembered per node to reject recent repeats, but this does not authenticate a sender. Distances use reported coordinates and the Heltec's GPS fix, never signal strength. A relayed report may originate far away. Text content is discarded.

## Pairing with Android

Build `android-app` in Android Studio, or install its debug APK with ADB. On Android 12 and later, grant the Nearby devices permission when asked. On older Android releases, grant Location for BLE scanning. Bluetooth stays off on the Heltec until you start it.

1. Hold and release **PRG** after about one second to open Settings. Tap to **Bluetooth**, then hold and release to start it.
2. Leave the pairing code visible on the Heltec OLED. Open Mesh Finder on the phone and tap **Find Mesh Finder**.
3. Enter the six-digit OLED code in Android's pairing prompt. The app then shows live receiver status and nodes.
4. Hold briefly on the Bluetooth screen to stop BLE, or select Bluetooth in Settings again. A reboot also turns BLE off.

The BLE service is local to the board. It requires authenticated pairing and sends notifications to the authenticated connection. It does not transmit message text or raw coordinates. Turning Privacy on hides node names and bearings in both views. Previously shown readings cannot be recalled from a phone.

## Receiver and controls

For an indoor check, select **Radio → LongFast**. Send `hi` on the standard public LongFast channel from another node. No GPS lock is required to hear the sender. A decoded text adds one heard node and zero positions. A sender with a position report shows **Waiting for GPS** until this board obtains a fresh fix.

- **Tap PRG:** move through views or menu items.
- **Hold and release after 0.8 to under 2 seconds:** open Settings or apply the selected item.
- **Hold and release after 2 seconds:** return Home. The first press wakes a sleeping display.

Privacy, units, radio mode, expiry, screen timeout, brightness and GPS power settings survive a reboot. Node records and activity history stay in RAM. Privacy is on by default. BLE starts off after each reboot.

The receiver listens on the default US frequency slot for one preset at a time. Cycle includes LongFast, ShortTurbo, ShortFast, ShortSlow, MediumFast, MediumSlow, LongMod, LongSlow, legacy VLongSlow, MediumTurbo and LongTurbo. Cycling can miss packets; LongFast holds that preset continuously. LoRa is receive only. Frames count successful radio reads, including frames that cannot be decoded. Decoded public text broadcasts, NodeInfo short names and valid Position reports on the matching standard public AES-CTR channel update the list. Direct messages, nonstandard slots, private channels and AEAD are unsupported. A radio error triggers a retry every 30 seconds.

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

The checker validates the ESP32-S3 bootloader and application images, partition boundaries and version marker. Flash `.pio/build/stock_v3/firmware.factory.bin` at offset `0x0` only after backing up the specific board; a factory image can overwrite its settings. The Android project is in [android-app](android-app/README.md). The serial health log runs at 115200 baud and omits positions and passkeys.

The root `mesh-finder-merged.bin` is the unchanged legacy release. Its original source was unavailable. The [RC3 preview](preview/index.html) illustrates the old Wi-Fi version and is retained for reference; it does not represent this BLE build.

See [LICENSE](LICENSE).
