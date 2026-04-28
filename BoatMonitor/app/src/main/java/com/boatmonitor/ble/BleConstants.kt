package com.boatmonitor.ble

import java.util.UUID

object BleConstants {
    // ── Service UUIDs – scan accepts either AE00 or AE30 ─────────────────────
    val SERVICE_UUID_AE30: UUID = UUID.fromString("0000AE30-0000-1000-8000-00805F9B34FB")
    val SERVICE_UUID_AE00: UUID = UUID.fromString("0000AE00-0000-1000-8000-00805F9B34FB")
    val ALL_SERVICE_UUIDS       = listOf(SERVICE_UUID_AE30, SERVICE_UUID_AE00)
    val SERVICE_UUID: UUID      = SERVICE_UUID_AE30  // compat alias

    val CHAR_NOTIFY_UUID:  UUID = UUID.fromString("0000AE02-0000-1000-8000-00805F9B34FB")
    val CHAR_CONTROL_UUID: UUID = UUID.fromString("0000AE10-0000-1000-8000-00805F9B34FB")
    val CHAR_MOTOR_UUID:   UUID = UUID.fromString("0000AE03-0000-1000-8000-00805F9B34FB")
    val CCCD_UUID:         UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

    // ── AE02 sensor-stream packet (little-endian, 17 bytes) ──────────────────
    //  [0]     : packet type  0xAC = sensor data
    //  [1..2]  : voltage   (uint16) × 100  → Volts
    //  [3..4]  : current   (int16)  × 100  → Amps
    //  [5..6]  : speed     (uint16) × 100  → knots
    //  [7..8]  : course    (uint16) × 10   → degrees
    //  [9..12] : latitude  (int32)  × 1e6  → degrees  (0x7FFFFFFF = invalid)
    //  [13..16]: longitude (int32)  × 1e6  → degrees  (0x7FFFFFFF = invalid)
    const val PKT_SENSOR:    Byte = 0xAC.toByte()
    const val GPS_INVALID:   Int  = 0x7FFFFFFF   // sentinel for no GPS fix

    // ── AE10 generic control bytes ────────────────────────────────────────────
    val CMD_START     = byteArrayOf(0x01)
    val CMD_STOP      = byteArrayOf(0x00)
    val CMD_RESET_LOG = byteArrayOf(0x10)

    // ── AE10 motor-mode bytes (AC6328 firmware) ───────────────────────────────
    val CMD_MODE_ESC  = byteArrayOf(0x01)   // 50 Hz PWM, forward only
    val CMD_MODE_BLDC = byteArrayOf(0x02)   // 1 kHz PWM, bidirectional

    // ── AE03 Motor-Command packet (5 bytes, Write Without Response) ───────────
    //
    //  ESC  (forward only, 50 Hz):
    //    [0]    : 0x01
    //    [1..2] : port  duty (uint16 LE)  0–10000  (0=off, 10000=100%)
    //    [3..4] : stbd  duty (uint16 LE)
    //    NOTE: ESC has no reverse. Negative throttle is clamped to 0.
    //
    //  BLDC (bidirectional, 1 kHz):
    //    [0]    : 0x02
    //    [1..2] : port  duty (int16  LE)  -10000..+10000
    //    [3..4] : stbd  duty (int16  LE)
    //    Negative = reverse direction.
    //
    //  STOP:
    //    [0]    : 0xFF  (all other bytes 0)
    object Ae03 {
        const val CMD_ESC:  Byte = 0x01
        const val CMD_BLDC: Byte = 0x02
        const val CMD_STOP: Byte = 0xFF.toByte()

        // ESC: 50 Hz PWM duty, 0–10000, forward only (no reverse)
        const val ESC_MIN   = 0
        const val ESC_MAX   = 10000
        const val ESC_IDLE  = 0      // 0 = motor off

        // BLDC: 1 kHz PWM duty, signed -10000..+10000
        const val BLDC_MAX  = 10000
        const val BLDC_MIN  = -10000

        /** Build ESC packet. duty 0–10000, no reverse. */
        fun buildEsc(portDuty: Int, stbdDuty: Int): ByteArray {
            val p = portDuty.coerceIn(ESC_MIN, ESC_MAX)
            val s = stbdDuty.coerceIn(ESC_MIN, ESC_MAX)
            return byteArrayOf(
                CMD_ESC,
                (p and 0xFF).toByte(), (p shr 8).toByte(),
                (s and 0xFF).toByte(), (s shr 8).toByte()
            )
        }

        /**
         * Build BLDC packet. duty -10000..+10000.
         * Positive = forward, negative = reverse.
         */
        fun buildBldc(portDuty: Int, stbdDuty: Int): ByteArray {
            val p = portDuty.coerceIn(BLDC_MIN, BLDC_MAX)
            val s = stbdDuty.coerceIn(BLDC_MIN, BLDC_MAX)
            // int16 little-endian – and() with 0xFFFF handles sign extension
            return byteArrayOf(
                CMD_BLDC,
                (p and 0xFF).toByte(), ((p shr 8) and 0xFF).toByte(),
                (s and 0xFF).toByte(), ((s shr 8) and 0xFF).toByte()
            )
        }

        fun buildStop(): ByteArray = byteArrayOf(CMD_STOP, 0, 0, 0, 0)
    }

    // ── Motor type enum ───────────────────────────────────────────────────────
    enum class MotorType { ESC, BLDC, TORQEEDO }

    // ── Scan name prefixes ────────────────────────────────────────────────────
    val SCAN_NAME_PREFIXES = listOf(
        "AC6328_",       // AC6328_PWM, AC6328_UART, etc.
        "PWM",          // AC6328_PWM firmware default
        "ESC_PWM",
        "BLDC_PWM",
        "GPS_PWM",
        "IMU_",
    )
}

