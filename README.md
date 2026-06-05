# Mesh Finder

A standalone passive Meshtastic node scanner built on the **Heltec WiFi LoRa 32 V3 (ESP32-S3)**. Mesh Finder listens for Meshtastic nodes on the US 915 MHz band and shows you where they are — bearing, distance, and coordinates — on an onboard OLED display.

---

## Overview

Mesh Finder continuously cycles through all 9 Meshtastic modem presets (Short Turbo through Very Long Slow), spending proportional dwell time on each channel so it can detect packets from any Meshtastic node regardless of its configuration. When a position packet is received, the device decrypts it using the Meshtastic default channel key, extracts the GPS coordinates, and stores the node.

Your own position is provided by an attached **GT-U7 GPS module**. Once you have a GPS fix and at least one detected node, Mesh Finder calculates the bearing and distance to each node and displays the results on the onboard SSD1306 OLED.

---

## Features

- **Passive scanning** across all 9 Meshtastic modem presets simultaneously
- **Decrypts position packets** using the Meshtastic default channel key
- **Bearing and distance** calculated from your current GPS position to each detected node
- **OLED display** showing node name, preset heard on, bearing (degrees + cardinal direction), distance (feet or miles), time since last heard, and raw GPS coordinates
- **No GPS fix required** to start — stored node info is available immediately on boot
- **Node cycling** via the PRG button to scroll through all detected nodes
- **Automatic node expiry** — nodes are removed after 10 minutes of silence
- **Up to 20 nodes** tracked simultaneously
- **Wi-Fi access point** (`MeshFinder`) with a web UI mirroring the OLED display, auto-refreshing every 2 seconds

---

## Hardware

| Component | Details |
|-----------|---------|
| Microcontroller | Heltec WiFi LoRa 32 V3 (ESP32-S3) |
| LoRa Radio | SX1262 (onboard) |
| Display | SSD1306 OLED (onboard) |
| GPS Module | GT-U7 |
| Frequency | 915 MHz (US ISM band) |

---

## Display

When a GPS fix is active and a node has been detected, the OLED shows:

- **Node short name**
- **Modem preset** the node was heard on
- **Bearing** in degrees with cardinal direction (e.g., `247° WSW`)
- **Distance** in feet or miles
- **Time since last heard**
- **Node GPS coordinates** (raw lat/lon)

Without a GPS fix, the display still shows stored node information: name, coordinates, age, and which preset it was heard on.

Press the **PRG button** to cycle through all detected nodes.

---

## Web Interface

Mesh Finder hosts an open Wi-Fi access point named **`MeshFinder`**.

1. Connect your phone or laptop to the `MeshFinder` network
2. Open a browser and navigate to **`192.168.4.1`**

The page mirrors exactly what the OLED is showing, with a green-on-black theme, and auto-refreshes every 2 seconds. Useful when the device is mounted in a bag or on a vehicle and you want to read it without looking directly at the screen.

---

## Node Tracking

- Nodes are stored when a valid decrypted position packet is received
- A node **expires and is removed** after **10 minutes** of no packets
- A maximum of **20 nodes** can be tracked at one time
- Nodes are accessible via the PRG button and web UI even before a GPS fix is acquired

---

## Channel Scanning

Mesh Finder cycles through all 9 Meshtastic modem presets:

| Preset | Notes |
|--------|-------|
| Short Turbo | Fastest, shortest range |
| Short Fast | |
| Short Slow | |
| Medium Fast | |
| Medium Slow | |
| Long Fast | Most common default |
| Long Moderate | |
| Long Slow | |
| Very Long Slow | Slowest, longest range |

Dwell time on each preset is proportional to its airtime, so slower presets get more listening time.

---

## Wiring

The GT-U7 GPS module is wired to the Heltec V3 using a through-hole N-channel MOSFET (e.g. **2N7000** or **BS170**) for firmware-controlled power management. The MOSFET switches the **low side** (ground) of the GPS module, allowing the firmware to cut power to the GPS when it isn't needed.

> ⚠️ Because the GPS ground is switched, **the GPS module's ground must not contact the Heltec board's ground** through any other path — including antenna shielding, battery connectors, or metal enclosures. Bridging the grounds will bypass the MOSFET entirely.

### Connections

| GPS Module Pin | Connect To |
|----------------|------------|
| VCC | 3.3V on Heltec |
| TXD | GPIO 48 on Heltec |
| RXD | GPIO 47 on Heltec |
| GND | MOSFET Drain (leg 3) |

| MOSFET Pin | Connect To |
|------------|------------|
| Source (leg 1) | GND on Heltec |
| Gate (leg 2) | GPIO 46 on Heltec |
| Drain (leg 3) | GND on GPS module |

> Pin numbers (GPIO 46, 47, 48) match the Meshtastic official wiring guide. Any available GPIO pins may be substituted as long as the firmware configuration is updated to match.

### Reference

Full wiring diagram and photographs:
[Heltec LoRa 32 Peripherals — Meshtastic Docs](https://meshtastic.org/docs/hardware/devices/heltec-automation/lora32/peripherals/)

---
## Flashing
 
The easiest way to flash Mesh Finder is through your browser using the ESP Web Flasher — no drivers or software install required.
 
1. Plug the Heltec V3 into USB
2. Put it in download mode: **hold BOOT, tap RST, release BOOT**
3. Go to [esp.huhn.me](https://esp.huhn.me/) and click **Connect**
4. Select the correct COM port from the list
5. Click **+ ADD FILE**, set the address to `0x0`, and select `mesh-finder-merged.bin`
6. Click **Program** and wait for it to complete
7. Press **RST** to reboot into Mesh Finder
> ℹ️ Use a known-good USB data cable — charge-only cables won't work. If no COM port appears, try a different cable or port first before installing drivers.
 


## License

See [LICENSE](LICENSE) for details.
