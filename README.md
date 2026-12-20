# Mesh Finder · Stock Heltec V3

**1.1 RC3 is a review build.** The onboard 128 × 64 SSD1306, SX1262 and GT-U7 wiring were exercised with RC2 on a stock Heltec V3. RC3 adds replay protection and unverified labels. RC3 has passed software tests and has not been flashed. It does not drive an ST7789.

[Download the interactive preview](preview/index.html) and open the saved HTML file locally. Tap the simulated PRG button, try losing GPS, or reveal the example positions. The phone view uses the same renderer as the firmware. The OLED is an illustration. No board, network connection or live coordinates are needed.

![Stock V3 sample screens](preview/stock-v3.png)

## What changes

| View | What it shows |
| --- | --- |
| Home | Radio mode and current preset, active nodes, GPS status, battery voltage, privacy and Wi-Fi state |
| Unverified nodes | Up to 20 reported senders, last heard age, packet type and preset. Text-only senders show No position. Turn privacy off to see the short name or ID, coordinates and, with a fresh GPS fix, true bearing and distance. |
| GPS | Distinguishes receiver off, no data, searching and a current fix. Shows satellite count, HDOP and fix age when available. |
| Activity | Frames per minute for the last 15 minutes including the current minute, plus session totals for frames and accepted position updates |
| Phone | Read-only overview and list of all active entries, refreshed every two seconds. No internet or external assets needed. |

Bearing is measured clockwise from true north. It is not a turn instruction. A relayed report can come from far away. The OLED and dashboard label node reports as unverified. The public channel key is known, so an attacker can forge a sender or coordinates. Recent packet IDs are remembered per node to reject repeated packets. This memory is limited to 32 IDs per node and cannot authenticate a sender or prevent every older replay. Treat positions as possibly delayed or deliberately imprecise. The timestamp is the time of receipt. Distance uses GPS coordinates, never signal strength.

## Indoor check

Choose Radio in Settings and select LongFast. Send a public channel text such as **hi** on the standard LongFast channel. No GPS fix is required on either device. A decoded text should add one heard node and zero positions. Further texts from the same sender update the same entry. Privacy mode masks the name but still counts the node. A sender with a current position shows Waiting for GPS until the receiver gets a fix with privacy off.

## Using PRG

* **Tap** to move through the views and each active position.
* **Hold for 0.8 to under 2 seconds and release** to open settings. Tap to move the cursor and hold to apply.
* **Hold for at least 2 seconds and release** to return home. A sleeping display consumes the first press to wake.
* In settings choose WiFi, then hold to start a ten-minute session. Connect to MeshFinder using the new 12-character password shown on the OLED. Open [the dashboard](http://192.168.4.1). Tap to return home or hold briefly to stop the session. Use WiFi in settings to stop it later. Restart it for a new password.

Privacy is on by default. It hides names, IDs, coordinates and directions on the OLED and omits those values from the dashboard response. The dashboard never sends raw coordinates, even when names and bearings are visible. The local HTTP page uses the wireless network for access control. Anyone with the session password can see the current view. Turning privacy on cannot recall prior readings. Wi-Fi starts off after every reboot.

The following settings survive a reboot. Node records, names and activity history stay in RAM.

| Setting | Default | Alternatives |
| --- | --- | --- |
| Privacy | On | Off |
| Units | US | Metric |
| Radio | Cycle | LongFast only |
| Expiry | 10 minutes | 5, 30 or 60 minutes |
| Screen | 60 seconds | 30 seconds, 120 seconds or always on |
| Light | Normal | Dim |
| GPS power | On | Off |

A stale GPS fix stops bearing and distance calculations after five seconds. No battery percentage is inferred from USB voltage. The voltage estimate can be affected by charging. Readings outside 2.8–4.35 V display as unavailable. Low voltage is marked below 3.5 V.

## Receiver limits

The radio listens on the default US frequency slot for one preset at a time. Cycle includes LongFast, ShortTurbo, ShortFast, ShortSlow, MediumFast, MediumSlow, LongMod, LongSlow, legacy VLongSlow, MediumTurbo and LongTurbo. Cycling can miss packets. Select LongFast to stay there continuously. LoRa is receive-only. Enabling the local Wi-Fi dashboard does transmit Wi-Fi traffic.

Frames count successful radio reads, including frames that cannot be decoded. Only decoded public text broadcasts, NodeInfo with a short name and valid Position reports on the matching standard public AES-CTR channel update the node list. Text content is discarded. Direct messages, nonstandard slots, private channels and AEAD are unsupported. The name comes from a separate NodeInfo report. A text or NodeInfo update refreshes the node age without refreshing its position. Expired coordinates disappear even if the sender is still active. Repeating any of the last 32 packet IDs for a node does not refresh its activity or position age. When full, the least recently heard sender is replaced. A radio error leaves the display available and triggers a retry every 30 seconds.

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

Keep the switched GPS ground isolated from other ground paths. Check the lead order on the exact part. [2N7000](https://www.onsemi.com/download/data-sheet/pdf/2n7000ta-d.pdf) and [BS170](https://www.onsemi.com/download/data-sheet/pdf/mmbf170-d.pdf) can have different pinouts.

See the [Heltec V3 board definitions](https://github.com/meshtastic/firmware/blob/develop/variants/esp32s3/heltec_v3/variant.h), [Meshtastic radio presets](https://github.com/meshtastic/firmware/blob/develop/src/mesh/MeshRadio.h), [slot selection](https://github.com/meshtastic/firmware/blob/develop/src/mesh/RadioInterface.cpp) and [message definitions](https://github.com/meshtastic/protobufs/blob/master/meshtastic/mesh.proto).

## Build and verify without flashing

Use PlatformIO Core and Python 3. Run these commands from this folder.

```sh
pio run -e stock_v3
python tools/check_image.py
```

The build embeds the phone page without the demo controls or sample data. The checker validates both ESP32-S3 images, partition boundaries and the embedded app. The build produces `.pio/build/stock_v3/firmware.factory.bin` for offset 0x0. A factory image can overwrite existing firmware and settings. Back up the specific board before any future installation.

* [Stock V3 review image](firmware/mesh-finder-stock-v3-1.1-rc3.bin) and [SHA-256](firmware/SHA256SUMS) are for this branch.
* The root `mesh-finder-merged.bin` is the unchanged legacy release. Its original source was unavailable. RC3 is a reimplementation and needs hardware validation.

For host tests compile `tests/core.cpp` with a C++17 compiler and `include` on the include path, then run the executable. With Python Playwright and Chrome installed, run `python tests/preview.py` after building. The browser test intercepts dashboard requests locally.

Before promoting RC3, check the onboard screen, PRG wake and menu, GPS acquisition and loss, one known public report, expiry, power cycling, battery readings and dashboard shutdown on a stock V3. The serial health log uses 115200 baud and omits position data and passwords.

## License

The original Mesh Finder source, preview, tools and documentation in this revision are licensed under [MITNC-1.0](LICENSE). Third-party libraries retain their own licenses.

The previously published `mesh-finder-merged.bin` and RC1–RC3 images in `firmware/` retain their [GPL-3.0 terms](firmware/LICENSE-GPL-3.0).
