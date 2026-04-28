package com.boatmonitor.ble

import android.util.Log
import com.boatmonitor.ble.BleConstants.MotorType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "MotorController"

/**
 * Unified motor controller that abstracts ESC, BLDC, and Torqeedo drive packets.
 *
 * ── ESC (AC6328 firmware) ──────────────────────────────────────────────────
 *  AE10 write 0x01  → select ESC mode (50 Hz)
 *  AE03 write       → 5-byte [0x01, portUs_L, portUs_H, stbdUs_L, stbdUs_H]
 *  Throttle -1..+1 mapped to ESC_MIN_US .. ESC_MAX_US
 *
 * ── BLDC (AC6328 firmware) ────────────────────────────────────────────────
 *  AE10 write 0x02  → select BLDC mode (1 kHz)
 *  AE03 write       → 5-byte [0x02, portDuty_L, portDuty_H, stbd_L, stbd_H]
 *  Throttle 0..1 mapped to 0..10000
 *
 * ── Torqeedo (UART-bridge via BLE) ────────────────────────────────────────
 *  AE10 write       → raw Torqeedo frame (TorqeedoProtocol.buildDrive)
 *  Speed -1000..+1000 mapped from throttle -1..+1
 */
class MotorController(private val ble: BleManager) {

    // ── State ─────────────────────────────────────────────────────────────────

    private val _motorType  = MutableStateFlow(MotorType.ESC)
    val motorType: StateFlow<MotorType> = _motorType.asStateFlow()

    private val _portThrottle  = MutableStateFlow(0f)   // -1..+1 (ESC/BLDC port)
    private val _stbdThrottle  = MutableStateFlow(0f)   // -1..+1 (ESC/BLDC starboard)
    private val _torqThrottle  = MutableStateFlow(0f)   // -1..+1 (Torqeedo)
    val portThrottle:  StateFlow<Float> = _portThrottle.asStateFlow()
    val stbdThrottle:  StateFlow<Float> = _stbdThrottle.asStateFlow()
    val torqThrottle:  StateFlow<Float> = _torqThrottle.asStateFlow()

    /** Torqeedo motor status parsed from AE02 notify stream. */
    private val _torqStatus = MutableStateFlow<TorqeedoProtocol.MotorStatus?>(null)
    val torqStatus: StateFlow<TorqeedoProtocol.MotorStatus?> = _torqStatus.asStateFlow()

    // ── Mode selection ────────────────────────────────────────────────────────

    /**
     * Switch motor type and inform the firmware via AE10.
     * For ESC/BLDC this sends the mode byte; for Torqeedo nothing extra is needed.
     */
    fun setMotorType(type: MotorType) {
        _motorType.value = type
        when (type) {
            MotorType.ESC      -> ble.sendControl(BleConstants.CMD_MODE_ESC)
            MotorType.BLDC     -> ble.sendControl(BleConstants.CMD_MODE_BLDC)
            MotorType.TORQEEDO -> { /* Torqeedo drive frames go directly to AE10 */ }
        }
        Log.d(TAG, "Motor type → $type")
    }

    // ── ESC / BLDC dual-motor command ─────────────────────────────────────────

    /**
     * Set port + starboard throttle for ESC or BLDC mode.
     * @param port  -1.0 (full reverse) .. +1.0 (full forward)
     * @param stbd  same range
     */
    fun setDualThrottle(port: Float, stbd: Float) {
        _portThrottle.value = port.coerceIn(-1f, 1f)
        _stbdThrottle.value = stbd.coerceIn(-1f, 1f)
        sendDualPacket()
    }

    private fun sendDualPacket() {
        val p = _portThrottle.value
        val s = _stbdThrottle.value
        val cmd = when (_motorType.value) {
            MotorType.ESC -> {
                val pUs = throttleToEscUs(p)
                val sUs = throttleToEscUs(s)
                Log.d(TAG, "ESC port=$pUs stbd=$sUs µs")
                BleConstants.Ae03.buildEsc(pUs, sUs)
            }
            MotorType.BLDC -> {
                // BLDC is uni-directional (0..1); negative throttle → 0
                val pDuty = (p.coerceAtLeast(0f) * BleConstants.Ae03.BLDC_MAX).toInt()
                val sDuty = (s.coerceAtLeast(0f) * BleConstants.Ae03.BLDC_MAX).toInt()
                Log.d(TAG, "BLDC port=$pDuty stbd=$sDuty /10000")
                BleConstants.Ae03.buildBldc(pDuty, sDuty)
            }
            MotorType.TORQEEDO -> return  // handled separately
        }
        ble.sendMotorCommand(cmd)
    }

    /** Emergency stop – works for all motor types. */
    fun stop() {
        _portThrottle.value = 0f
        _stbdThrottle.value = 0f
        _torqThrottle.value = 0f
        when (_motorType.value) {
            MotorType.ESC, MotorType.BLDC -> ble.sendMotorCommand(BleConstants.Ae03.buildStop())
            MotorType.TORQEEDO            -> sendTorqeedoDrive(0f)
        }
        Log.d(TAG, "STOP sent")
    }

    // ── Torqeedo command ──────────────────────────────────────────────────────

    /**
     * Send a Torqeedo drive frame via the BLE UART-bridge (AE10 characteristic).
     * The frame is built by [TorqeedoProtocol.buildDrive] and forwarded to AE10;
     * the ESP32 / bridge device passes it on to the Torqeedo UART bus.
     *
     * @param throttle -1.0 (full reverse) .. +1.0 (full forward)
     */
    fun sendTorqeedoDrive(throttle: Float) {
        _torqThrottle.value = throttle.coerceIn(-1f, 1f)
        val speed = (throttle * 1000f).toInt().coerceIn(-1000, 1000)
        val frame = TorqeedoProtocol.buildDrive(speed)
        Log.d(TAG, "Torqeedo drive speed=$speed  frame=${frame.joinToString(" ") { "%02X".format(it) }}")
        ble.sendControl(frame)          // AE10 = UART-bridge write path
    }

    /** Send a Torqeedo status query (AC 30 83 … AD). */
    fun sendTorqeedoStatusQuery() {
        val frame = TorqeedoProtocol.buildStatusQuery()
        ble.sendControl(frame)
    }

    /**
     * Feed raw bytes received from AE02 notify into the Torqeedo parser.
     * Call this from the ViewModel when [motorType] == TORQEEDO.
     */
    fun onTorqeedoBytes(raw: ByteArray) {
        val status = TorqeedoProtocol.parseFullStatus(raw)
        if (status != null) _torqStatus.value = status
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun throttleToEscUs(t: Float): Int {
        // Map -1..+1 → ESC_MIN_US..ESC_MAX_US
        val range = BleConstants.Ae03.ESC_MAX_US - BleConstants.Ae03.ESC_MIN_US
        return (BleConstants.Ae03.ESC_MIN_US + ((t + 1f) / 2f) * range).toInt()
            .coerceIn(BleConstants.Ae03.ESC_MIN_US, BleConstants.Ae03.ESC_MAX_US)
    }
}
