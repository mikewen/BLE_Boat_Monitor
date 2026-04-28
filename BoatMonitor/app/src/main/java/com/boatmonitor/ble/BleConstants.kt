package com.boatmonitor.ble

import java.util.UUID

object BleConstants {
    // ── Service UUIDs – scan accepts either AE00 or AE30 ─────────────────────
    val SERVICE_UUID_AE30: UUID    = UUID.fromString("0000AE30-0000-1000-8000-00805F9B34FB")
    val SERVICE_UUID_AE00: UUID    = UUID.fromString("0000AE00-0000-1000-8000-00805F9B34FB")
    /** All service UUIDs the scanner should look for. */
    val ALL_SERVICE_UUIDS          = listOf(SERVICE_UUID_AE30, SERVICE_UUID_AE00)
    /** Primary alias – used for GATT service lookup after connect. */
    val SERVICE_UUID: UUID         = SERVICE_UUID_AE30  // kept for compatibility
    val CHAR_NOTIFY_UUID: UUID   = UUID.fromString("0000AE02-0000-1000-8000-00805F9B34FB")
    val CHAR_CONTROL_UUID: UUID  = UUID.fromString("0000AE10-0000-1000-8000-00805F9B34FB")
    // AE03 – Motor Command (Write Without Response) used by ESC & BLDC devices
    val CHAR_MOTOR_UUID: UUID    = UUID.fromString("0000AE03-0000-1000-8000-00805F9B34FB")
    val CCCD_UUID: UUID          = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

    // ── AE02 sensor-stream packet (little-endian) ─────────────────────────────
    //  [0]    : packet type 0x01 = sensor data
    //  [1..2] : voltage  (uint16) × 100 → Volts
    //  [3..4] : current  (int16)  × 100 → Amps
    //  [5..6] : speed    (uint16) × 100 → knots
    //  [7..8] : course   (uint16) × 10  → degrees
    //  [9]    : reserved
    const val PKT_SENSOR: Byte = 0x01

    // ── AE10 generic control bytes ────────────────────────────────────────────
    val CMD_START     = byteArrayOf(0x01)
    val CMD_STOP      = byteArrayOf(0x00)
    val CMD_RESET_LOG = byteArrayOf(0x10)

    // ── AE10 motor-mode bytes (written to select ESC or BLDC on AC6328) ───────
    val CMD_MODE_ESC  = byteArrayOf(0x01)   // firmware switches to 50 Hz ESC mode
    val CMD_MODE_BLDC = byteArrayOf(0x02)   // firmware switches to 1 kHz BLDC mode

    // ── AE03 Motor-Command packet layout (5 bytes, Write Without Response) ────
    //  [0]    : CMD  0x01=ESC  0x02=BLDC  0xFF=STOP
    //  [1..2] : Port    value  (uint16 LE)  ESC=µs  BLDC=0-10000
    //  [3..4] : Starboard value (uint16 LE)
    object Ae03 {
        const val CMD_ESC:  Byte = 0x01
        const val CMD_BLDC: Byte = 0x02
        const val CMD_STOP: Byte = 0xFF.toByte()

        // ESC range used by this firmware (non-standard: 500–1000 µs)
        const val ESC_MIN_US  = 500
        const val ESC_MAX_US  = 1000
        const val ESC_IDLE_US = 750   // midpoint = no thrust

        // BLDC range: 0–10000 (0–100 % in units of 0.01 %)
        const val BLDC_MIN  = 0
        const val BLDC_MAX  = 10000

        /** Build a 5-byte AE03 ESC packet. portUs / stbdUs in µs [500..1000]. */
        fun buildEsc(portUs: Int, stbdUs: Int): ByteArray {
            val p = portUs.coerceIn(ESC_MIN_US, ESC_MAX_US)
            val s = stbdUs.coerceIn(ESC_MIN_US, ESC_MAX_US)
            return byteArrayOf(
                CMD_ESC,
                (p and 0xFF).toByte(), (p shr 8).toByte(),
                (s and 0xFF).toByte(), (s shr 8).toByte()
            )
        }

        /** Build a 5-byte AE03 BLDC packet. portDuty / stbdDuty in 0–10000. */
        fun buildBldc(portDuty: Int, stbdDuty: Int): ByteArray {
            val p = portDuty.coerceIn(BLDC_MIN, BLDC_MAX)
            val s = stbdDuty.coerceIn(BLDC_MIN, BLDC_MAX)
            return byteArrayOf(
                CMD_BLDC,
                (p and 0xFF).toByte(), (p shr 8).toByte(),
                (s and 0xFF).toByte(), (s shr 8).toByte()
            )
        }

        /** Build a STOP packet. */
        fun buildStop(): ByteArray = byteArrayOf(CMD_STOP, 0, 0, 0, 0)
    }

    // ── Motor type enum ───────────────────────────────────────────────────────
    enum class MotorType { ESC, BLDC, TORQEEDO }

    // ── Scan name prefixes – advertised names we recognise ───────────────────
    // Add / remove entries to match your device names.
    val SCAN_NAME_PREFIXES = listOf(
        "PWM",          // AC6328_PWM firmware default
        "ESC_PWM",
        "BLDC_PWM",
        "GPS_PWM",
        "AC6328_UART",        // Torqeedo Ultralight series
        "IMU_",
    )
}