# Boat Monitor

Android app (Kotlin / Jetpack Compose) that connects to an ESP32 BLE device, displays live boat telemetry, controls ESC / BLDC / Torqeedo motors, and logs all data to CSV.

## Related Firmware Repositories

| Repo | Description |
|---|---|
| [AC6328_PWM](https://github.com/mikewen/AC6328_PWM) | ESP32 firmware for ESC and BLDC motor control via BLE |
| [Torqeedo_BLE_controller](https://github.com/mikewen/Torqeedo_BLE_controller) | ESP32 firmware bridging Torqeedo UART protocol over BLE |

---

## Features

| Tab | Description |
|---|---|
| **Scan** | Scans by device name prefix (configurable); shows name, address, RSSI bars; tap to connect |
| **Dashboard** | Animated speed arc, compass rose, Voltage / Current / Power tiles, power arc, GPS toggle, CSV logger |
| **Motor** | Motor type selector + stepped throttle buttons + Emergency Stop |
| **Logs** | Browse, preview (colour-coded columns), and share CSV files |

---

## BLE Protocol

### Services
The app scans for and connects to either service UUID:

| UUID | Devices |
|---|---|
| `0000AE30-0000-1000-8000-00805F9B34FB` | AC6328_PWM, most devices |
| `0000AE00-0000-1000-8000-00805F9B34FB` | Some older devices |

### Characteristics
| UUID | Properties | Description |
|---|---|---|
| `0000AE02-…` | NOTIFY | Sensor data stream |
| `0000AE10-…` | READ / WRITE | Control / config / Torqeedo UART bridge |
| `0000AE03-…` | WRITE NO RESPONSE | Motor command — ESC and BLDC |

### AE02 Sensor Packet (17 bytes, little-endian)

```
Byte  0     : packet type — 0xAC
Bytes 1–2   : voltage   (uint16) × 100  → Volts
Bytes 3–4   : current   (int16)  × 100  → Amps  (negative = charging)
Bytes 5–6   : speed     (uint16) × 100  → knots
Bytes 7–8   : course    (uint16) × 10   → degrees true
Bytes 9–12  : latitude  (int32)  × 1e6  → degrees  (0x7FFFFFFF = no fix)
Bytes 13–16 : longitude (int32)  × 1e6  → degrees  (0x7FFFFFFF = no fix)
```

---

## Motor Control

### ESC  (via AE03, [AC6328_PWM](https://github.com/mikewen/AC6328_PWM))

- **Forward only** — no reverse
- 50 Hz PWM, duty cycle 0–10000 (0 = off, 10000 = 100%)
- `AE10 ← 0x01` selects ESC mode

```
AE03 write [5 bytes, Write Without Response]:
  [0]    : 0x01
  [1..2] : port  duty (uint16 LE)  0–10000
  [3..4] : stbd  duty (uint16 LE)  0–10000
```

### BLDC  (via AE03, [AC6328_PWM](https://github.com/mikewen/AC6328_PWM))

- **Bidirectional** — positive = forward, negative = reverse
- 1 kHz PWM, signed duty −10000..+10000
- `AE10 ← 0x02` selects BLDC mode

```
AE03 write [5 bytes, Write Without Response]:
  [0]    : 0x02
  [1..2] : port  duty (int16 LE)   -10000..+10000
  [3..4] : stbd  duty (int16 LE)
```

### Torqeedo  (via AE10 UART bridge, [Torqeedo_BLE_controller](https://github.com/mikewen/Torqeedo_BLE_controller))

- **Bidirectional** — positive = forward, negative = reverse
- The ESP32 forwards raw Torqeedo UART frames received on AE10 to the motor bus
- **Keep-alive required**: the app sends a drive frame every **200 ms** automatically; the Torqeedo controller cuts power if it stops receiving frames
- Throttle 0 sends one zero frame and stops the keep-alive loop

```
AE10 write — drive frame:
  AC 30 82 01 <power%> <spd_H> <spd_L> <crc8_maxim> AD

  speed   : -1000 (full reverse) … +1000 (full forward)
  power%  : abs(speed) / 10
  crc8    : Dallas/Maxim CRC-8 over bytes [1..5]

AE10 write — status query:
  AC 30 83 <crc8> AD
```

#### Torqeedo A7 Telemetry Frame IDs (received via AE02 NOTIFY)
| ID | Field | Encoding |
|---|---|---|
| `0xC4` | RPM | inverse ÷ 10 |
| `0x60` | Battery voltage | inverse ÷ 59 |
| `0x40` | Bus voltage | inverse ÷ 59 |
| `0xB1` | Motor temperature | direct ÷ 1000 → °C |
| `0x62` | Current | direct ÷ 1000 → A |
| `0x20` | Error status | inverse > 2000 → error |

### Throttle Buttons

Each motor channel shows:

```
 [ +  ] [ ++ ] [ +++ ]    (+2%, +5%, +10%)
 [      ZERO       ]
 [ −  ] [ −− ] [ −−− ]    (−2%, −5%, −10%)
```

BLDC and Torqeedo support negative throttle (reverse). ESC clamps to 0.
BOTH MOTORS row applies the same step to port and starboard simultaneously.

---

## GPS

Speed and course can come from two sources, switchable via the Dashboard toggle:

| Source | Description |
|---|---|
| BLE Device | Speed/course/lat/lon from the AE02 sensor packet |
| Phone GPS | Android `LocationManager` (GPS or Network provider) |

The active source is tagged in the CSV log as `BLE` or `PHONE`.

---

## Scan / Device Filter

Scans all BLE devices (no service UUID filter — many ESP32 devices don't advertise service UUIDs in the advertisement packet). Filters strictly by **device name prefix**:

```kotlin
"AC6328",    // AC6328_PWM, AC6328_UART, etc.
"PWM",
"ESC_PWM", "BLDC_PWM", "GPS_PWM",
"BLE_tiller",
"Torqeedo", "ULTRA",
"IMU_",
```

Edit `BleConstants.SCAN_NAME_PREFIXES` to add your own.

---

## CSV Log Format

Files: `Android/data/com.boatmonitor/files/BoatLogs/boat_log_YYYYMMDD_HHmmss.csv`

```
timestamp_ms,voltage_v,current_a,speed_kn,course_deg,power_w,lat_deg,lon_deg,gps_source
1700000000000,12.60,3.25,4.50,187.3,40.95,45.501234,-73.567890,BLE
```

Lat/lon columns are empty when no GPS fix is available.

---

## Build & Run

### Requirements
- Android Studio Hedgehog (2023.1.1) or newer
- Physical Android device, API 23+, with BLE (BLE does not work on most emulators)

### Steps
1. Clone and open `BoatMonitor/` in Android Studio
2. Sync Gradle
3. Run on device — grant Bluetooth + Location permissions on first launch
4. **Scan** tab → tap SCAN → tap your device
5. **Dashboard** for telemetry + logging; **Motor** for control

### Permissions
| Permission | Purpose |
|---|---|
| `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` | BLE scan + connect (Android 12+) |
| `BLUETOOTH`, `BLUETOOTH_ADMIN` | BLE (Android < 12) |
| `ACCESS_FINE_LOCATION` | BLE scan on Android < 12; phone GPS on all versions |

---

## Project Structure

```
app/src/main/java/com/boatmonitor/
├── MainActivity.kt              Permissions, BT enable request, BT state receiver
├── MainViewModel.kt             Merges BLE + phone GPS; wires BLE ↔ UI ↔ Logger ↔ Motor
├── ble/
│   ├── BleConstants.kt          UUIDs, packet format, AE03 builders, motor types, scan prefixes
│   ├── BleManager.kt            Scan (name filter), connect, GATT, write queue,
│   │                            AE02 parser (0xAC + lat/lon), AE10/AE03 writes
│   ├── MotorController.kt       ESC (fwd-only), BLDC (bidirectional),
│   │                            Torqeedo (keep-alive coroutine every 200 ms)
│   └── TorqeedoProtocol.kt      Frame builder/parser, A7 telemetry, CRC-8 Maxim
├── data/
│   ├── SensorData.kt            Data model with lat/lon + GpsSource; CSV serialisation
│   ├── DataLogger.kt            Timestamped CSV writer
│   └── PhoneGpsProvider.kt      LocationManager wrapper → speed/course/lat/lon
└── ui/
    ├── AppNavHost.kt            Bottom nav: Scan / Dashboard / Motor / Logs
    ├── ScanScreen.kt            Device list, RSSI bars, BT-off banner
    ├── MainScreen.kt            Gauges, GPS toggle switch, CSV logger card
    ├── MotorControlScreen.kt    Type selector, stepped buttons, Emergency Stop
    └── LogViewerScreen.kt       Browse, preview, share CSV
```
