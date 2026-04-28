package com.boatmonitor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.boatmonitor.ble.BleConstants
import com.boatmonitor.ble.BleManager
import com.boatmonitor.ble.BleState
import com.boatmonitor.ble.MotorController
import com.boatmonitor.ble.ScannedDevice
import com.boatmonitor.data.DataLogger
import com.boatmonitor.data.SensorData
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val ble    = BleManager(app)
    val logger = DataLogger(app)
    val motor  = MotorController(ble)

    val bleState:   StateFlow<BleState>        = ble.bleState
    val sensorData: StateFlow<SensorData>      = ble.sensorData
    val scanResults: StateFlow<List<ScannedDevice>> = ble.scanResults

    private val _isLogging   = MutableStateFlow(false)
    val isLogging: StateFlow<Boolean> = _isLogging.asStateFlow()

    private val _logPath = MutableStateFlow<String?>(null)
    val logPath: StateFlow<String?> = _logPath.asStateFlow()

    private val _logCount = MutableStateFlow(0)
    val logCount: StateFlow<Int> = _logCount.asStateFlow()

    init {
        // Append sensor data to CSV log while logging is active
        viewModelScope.launch {
            sensorData
                .filter { it.isValid }
                .collect { data ->
                    if (_isLogging.value) {
                        logger.append(data)
                        _logCount.value++
                    }
                }
        }
    }

    // ── Scan / connect ────────────────────────────────────────────────────────

    fun startScan()  = ble.startScan()
    fun stopScan()   = ble.stopScan()
    fun connectTo(device: ScannedDevice) = ble.connectTo(device)
    fun disconnect() = ble.disconnect()

    /** Called by MainActivity when system Bluetooth is turned off. */
    fun onBluetoothOff() {
        ble.onBluetoothOff()
    }

    /** Called by MainActivity when system Bluetooth turns back on. */
    fun clearBluetoothOffState() {
        ble.clearBluetoothOffState()
    }

    /** Called from the old TopBar toggle – keep scanning/disconnect behaviour. */
    fun toggleScan() {
        when (bleState.value) {
            is BleState.Idle         -> ble.startScan()
            is BleState.Scanning     -> ble.stopScan()
            is BleState.Connected    -> ble.disconnect()
            is BleState.BluetoothOff -> { /* handled by MainActivity via checkBluetoothEnabled() */ }
            else -> {}
        }
    }

    // ── Logging ───────────────────────────────────────────────────────────────

    fun toggleLogging() {
        if (_isLogging.value) {
            logger.stopLog()
            _isLogging.value = false
            ble.sendCommand(BleConstants.CMD_STOP)
        } else {
            val path = logger.startLog()
            _logPath.value  = path
            _logCount.value = 0
            _isLogging.value = true
            ble.sendCommand(BleConstants.CMD_START)
        }
    }

    override fun onCleared() {
        motor.stop()
        logger.stopLog()
        ble.disconnect()
        super.onCleared()
    }
}