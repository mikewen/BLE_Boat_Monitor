# Boat Monitor

Android app (Kotlin / Jetpack Compose) that connects to an ESP32 BLE device via a custom GATT service, displays live boat telemetry, and controls ESC, BLDC, and Torqeedo motors.

---

## Features

| Tab | Description |
|---|---|
| **Scan** | Scan for AE30 BLE devices; shows device name, address, RSSI bars; tap to connect |
| **Dashboard** | Animated speed arc gauge, compass rose, Voltage / Current / Power tiles, power arc |
| **Motor** | Motor type selector (ESC / BLDC / Torqeedo) + throttle controls + emergency stop |
| **Logs** | Browse, preview, and share CSV log files via Android share sheet |

---

## BLE Protocol

### Service
| UUID | Role |
|---|---|
| `0000AE30-0000-1000-8000-00805F9B34FB` | Primary service |

### Characteristics
| UUID | Properties | Description |
|---|---|---|
| `0000AE02-…` | NOTIFY | Sensor data stream — see packet format below |
| `0000AE10-…` | READ / WRITE | Control / config / Torqeedo UART bridge |
| `0000AE03-…` | WRITE NO RESPONSE | Motor command — ESC and BLDC only |

### AE02 Sensor Packet (little-endian)

```
Byte  0     : packet type — 0x01 = sensor data
Bytes 1–2   : voltage  (uint16) × 100 → Volts
Bytes 3–4   : current  (int16)  × 100 → Amps  (negative = charging)
Bytes 5–6   : speed    (uint16) × 100 → knots
Bytes 7–8   : course   (uint16) × 10  → degrees true
Byte  9     : reserved
```

### AE10 Control Commands
| Byte | Command |
|---|---|
| `0x01` | Start data streaming |
| `0x00` | Stop data streaming |
| `0x10` | Reset log counter |
| `0x01` *(motor mode)* | Select ESC mode (50 Hz) on AC6328 firmware |
| `0x02` *(motor mode)* | Select BLDC mode (1 kHz) on AC6328 firmware |
| Raw Torqeedo frame | UART bridge write to Torqeedo motor bus |

---

## Motor Control

### ESC (via AE03)
Uses the AC6328_PWM firmware convention: `AE10 ← 0x01` selects ESC mode, then:

```
AE03 write [5 bytes, Write Without Response]:
  [0]    : 0x01 (ESC command)
  [1..2] : port  pulse width µs (uint16 LE) — range 500–1000, idle 750
  [3..4] : stbd  pulse width µs (uint16 LE)
```

Throttle −1.0…+1.0 maps linearly to 500…1000 µs.

### BLDC (via AE03)
`AE10 ← 0x02` selects BLDC mode, then:

```
AE03 write [5 bytes, Write Without Response]:
  [0]    : 0x02 (BLDC command)
  [1..2] : port  duty 0–10000 (uint16 LE, represents 0–100.00 %)
  [3..4] : stbd  duty 0–10000
```

BLDC is uni-directional; negative throttle clamps to 0.

### Torqeedo (via AE10 UART bridge)
No AE03 used. Drive frames are built by `TorqeedoProtocol.buildDrive(speed)` and written to **AE10**, which the ESP32 forwards to the Torqeedo UART bus.

```
AE10 write — Torqeedo drive frame:
  AC 30 82 01 <power%> <spd_H> <spd_L> <crc8> AD

  speed range : −1000 (full reverse) … +1000 (full forward)
  power%      : abs(speed) / 10
  crc8        : Dallas/Maxim CRC-8 over bytes [1..5]
```

Status query:
```
AE10 write — Torqeedo status query:
  AC 30 83 <crc8> AD
```

Status frames returned via AE02 NOTIFY are parsed by `TorqeedoProtocol` (A7 telemetry frames and legacy AC…AD frames).

#### Torqeedo A7 Telemetry Frame IDs
| ID | Field | Encoding |
|---|---|---|
| `0xC4` | RPM / Speed | inverse ÷ 10 |
| `0x60` | Battery voltage | inverse ÷ 59 |
| `0x40` | Bus voltage | inverse ÷ 59 |
| `0xB1` | Motor temperature | direct ÷ 1000 → °C |
| `0x62` | Current (A) | direct ÷ 1000 |
| `0x20` | System status / error | inverse > 2000 → error |

---

## Scan / Device Filter

The scanner filters by **advertised service UUID (AE30)** and by **device name prefix**. Recognised prefixes (edit `BleConstants.SCAN_NAME_PREFIXES` to customise):

```
PWM, ESC_PWM, BLDC_PWM, GPS_PWM, BLE_tiller, Torqeedo, ULTRA, IMU_
```

Results are displayed sorted by RSSI (strongest first). Tap any row to connect.

---

## CSV Log Format

Files saved to `Android/data/com.boatmonitor/files/BoatLogs/boat_log_YYYYMMDD_HHmmss.csv`:

```
timestamp_ms,voltage_v,current_a,speed_kn,course_deg,power_w
1700000000000,12.60,3.25,4.50,187.3,40.95
```

---

## Build & Run

### Requirements
- Android Studio Hedgehog (2023.1.1) or newer  
- Physical Android device with BLE, API 23+ (BLE does not work on most emulators)

### Steps
1. Clone the repo and open the `BoatMonitor/` folder in Android Studio  
2. Let Gradle sync  
3. Run on device — grant Bluetooth permissions on first launch  
4. **Scan** tab → tap SCAN → tap your device to connect  
5. **Dashboard** tab for live telemetry; **Motor** tab for control; **Logs** tab for CSV files

### Permissions requested
| Permission | Android version |
|---|---|
| `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` | Android 12+ |
| `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION` | Android < 12 |

---

## Project Structure

```
app/src/main/
├── java/com/boatmonitor/
│   ├── MainActivity.kt              Entry point, permission handling
│   ├── MainViewModel.kt             Bridges BLE ↔ UI ↔ Logger ↔ MotorController
│   ├── ble/
│   │   ├── BleConstants.kt          UUIDs, AE03 packet builders, MotorType enum, scan prefixes
│   │   ├── BleManager.kt            Scan (with name filter + result list), connect, GATT,
│   │   │                            AE02 parser, AE10 write, AE03 motor write, write queue
│   │   ├── MotorController.kt       Unified ESC / BLDC / Torqeedo abstraction
│   │   └── TorqeedoProtocol.kt      Torqeedo frame builder, parser, A7 telemetry, CRC-8
│   ├── data/
│   │   ├── SensorData.kt            Data model + LogEntry CSV serialisation
│   │   └── DataLogger.kt            Timestamped CSV writer to external storage
│   └── ui/
│       ├── AppNavHost.kt            Bottom nav: Scan / Dashboard / Motor / Logs
│       ├── ScanScreen.kt            Device list, RSSI bars, connect on tap
│       ├── MainScreen.kt            Live gauges: speed arc, compass, V/A/W, power arc
│       ├── MotorControlScreen.kt    ESC/BLDC dual levers + Torqeedo lever + E-stop
│       └── LogViewerScreen.kt       Browse, preview (colour-coded), share CSV
├── AndroidManifest.xml
└── res/
    ├── values/themes.xml            AppCompat NoActionBar (Compose handles the rest)
    └── xml/file_paths.xml           FileProvider paths for CSV sharing
```

---

## Adapting the Packet Format

To change the AE02 sensor layout edit `parseSensorPacket()` in `BleManager.kt`.  
To change ESC/BLDC packet layout edit `BleConstants.Ae03`.  
To change Torqeedo framing edit `TorqeedoProtocol.buildDrive()` / `parseFrame()`.  
The rest of the app (UI, logging, ViewModel) consumes `SensorData` / `MotorStatus` data classes and needs no changes.
