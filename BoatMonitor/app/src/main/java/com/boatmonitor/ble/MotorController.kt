package com.boatmonitor.ble

import android.util.Log
import com.boatmonitor.ble.BleConstants.MotorType
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "MotorController"

// Torqeedo requires a keep-alive drive frame every ~200 ms or it cuts power.
private const val TORQ_INTERVAL_MS = 200L

class MotorController(private val ble: BleManager) {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var torqKeepAliveJob: Job? = null

    // ── State ─────────────────────────────────────────────────────────────────

    private val _motorType     = MutableStateFlow(MotorType.ESC)
    val motorType: StateFlow<MotorType> = _motorType.asStateFlow()

    private val _portThrottle  = MutableStateFlow(0f)   // -1..+1
    private val _stbdThrottle  = MutableStateFlow(0f)   // -1..+1
    private val _torqThrottle  = MutableStateFlow(0f)   // -1..+1
    val portThrottle: StateFlow<Float> = _portThrottle.asStateFlow()
    val stbdThrottle: StateFlow<Float> = _stbdThrottle.asStateFlow()
    val torqThrottle: StateFlow<Float> = _torqThrottle.asStateFlow()

    private val _torqStatus = MutableStateFlow<TorqeedoProtocol.MotorStatus?>(null)
    val torqStatus: StateFlow<TorqeedoProtocol.MotorStatus?> = _torqStatus.asStateFlow()

    // ── Mode selection ────────────────────────────────────────────────────────

    fun setMotorType(type: MotorType) {
        if (type != MotorType.TORQEEDO) stopTorqKeepAlive()
        _motorType.value = type
        when (type) {
            MotorType.ESC      -> ble.sendControl(BleConstants.CMD_MODE_ESC)
            MotorType.BLDC     -> ble.sendControl(BleConstants.CMD_MODE_BLDC)
            MotorType.TORQEEDO -> { /* keep-alive starts when throttle is set */ }
        }
        Log.d(TAG, "Motor type → $type")
    }

    // ── ESC / BLDC ────────────────────────────────────────────────────────────

    /**
     * ESC:  throttle 0..+1 only (no reverse). Negative clamped to 0.
     *       Maps 0..1 → duty 0..10000 (50 Hz PWM).
     * BLDC: throttle -1..+1 (reverse supported).
     *       Maps -1..+1 → duty -10000..+10000 (1 kHz PWM).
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
                // Forward only — clamp negatives to 0
                val pDuty = (p.coerceAtLeast(0f) * BleConstants.Ae03.ESC_MAX).toInt()
                val sDuty = (s.coerceAtLeast(0f) * BleConstants.Ae03.ESC_MAX).toInt()
                Log.d(TAG, "ESC port=$pDuty stbd=$sDuty /10000")
                BleConstants.Ae03.buildEsc(pDuty, sDuty)
            }
            MotorType.BLDC -> {
                // Bidirectional — negative = reverse
                val pDuty = (p * BleConstants.Ae03.BLDC_MAX).toInt()
                val sDuty = (s * BleConstants.Ae03.BLDC_MAX).toInt()
                Log.d(TAG, "BLDC port=$pDuty stbd=$sDuty /10000")
                BleConstants.Ae03.buildBldc(pDuty, sDuty)
            }
            MotorType.TORQEEDO -> return
        }
        ble.sendMotorCommand(cmd)
    }

    fun stop() {
        _portThrottle.value = 0f
        _stbdThrottle.value = 0f
        _torqThrottle.value = 0f
        when (_motorType.value) {
            MotorType.ESC, MotorType.BLDC -> ble.sendMotorCommand(BleConstants.Ae03.buildStop())
            MotorType.TORQEEDO            -> {
                // Send zero-speed frame then stop keep-alive
                val frame = TorqeedoProtocol.buildDrive(0)
                ble.sendControl(frame)
                stopTorqKeepAlive()
            }
        }
        Log.d(TAG, "STOP")
    }

    // ── Torqeedo ──────────────────────────────────────────────────────────────

    /**
     * Send a Torqeedo drive frame and start/update the keep-alive loop.
     * The Torqeedo controller cuts power if it doesn't receive a drive frame
     * every ~200 ms, so we repeat the last command automatically.
     *
     * @param throttle -1.0 (full reverse) .. +1.0 (full forward)
     */
    fun sendTorqeedoDrive(throttle: Float) {
        _torqThrottle.value = throttle.coerceIn(-1f, 1f)
        val speed = (_torqThrottle.value * 1000f).toInt().coerceIn(-1000, 1000)

        // Restart keep-alive with new speed
        stopTorqKeepAlive()

        if (speed == 0) {
            // Just send one zero frame — no need to loop
            ble.sendControl(TorqeedoProtocol.buildDrive(0))
            return
        }

        torqKeepAliveJob = scope.launch {
            Log.d(TAG, "Torqeedo keep-alive started speed=$speed")
            while (isActive) {
                val frame = TorqeedoProtocol.buildDrive(speed)
                ble.sendControl(frame)
                delay(TORQ_INTERVAL_MS)
            }
            Log.d(TAG, "Torqeedo keep-alive stopped")
        }
    }

    fun sendTorqeedoStatusQuery() {
        ble.sendControl(TorqeedoProtocol.buildStatusQuery())
    }

    fun onTorqeedoBytes(raw: ByteArray) {
        val status = TorqeedoProtocol.parseFullStatus(raw)
        if (status != null) _torqStatus.value = status
    }

    private fun stopTorqKeepAlive() {
        torqKeepAliveJob?.cancel()
        torqKeepAliveJob = null
    }

    fun destroy() {
        stopTorqKeepAlive()
        scope.cancel()
    }
}