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
import com.boatmonitor.data.GpsSource
import com.boatmonitor.data.PhoneGpsProvider
import com.boatmonitor.data.SensorData
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val ble      = BleManager(app)
    val logger   = DataLogger(app)
    val motor    = MotorController(ble)
    val phoneGps = PhoneGpsProvider(app)

    val bleState:    StateFlow<BleState>             = ble.bleState
    val bleSensor:   StateFlow<SensorData>           = ble.sensorData
    val scanResults: StateFlow<List<ScannedDevice>>  = ble.scanResults

    // ── GPS source toggle ─────────────────────────────────────────────────────

    private val _usePhoneGps = MutableStateFlow(false)
    val usePhoneGps: StateFlow<Boolean> = _usePhoneGps.asStateFlow()

    /** The merged sensor data exposed to the UI: BLE data + GPS overlay if enabled. */
    val sensorData: StateFlow<SensorData> = combine(
        bleSensor, phoneGps.location, _usePhoneGps
    ) { ble, phoneLoc, usePhone ->
        if (usePhone && phoneLoc != null) {
            ble.copy(
                speedKnots = phoneLoc.speedKnots,
                courseDeg  = phoneLoc.courseDeg,
                latDeg     = phoneLoc.latDeg,
                lonDeg     = phoneLoc.lonDeg,
                gpsSource  = GpsSource.PHONE,
            )
        } else {
            ble
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SensorData())

    fun setUsePhoneGps(enabled: Boolean) {
        _usePhoneGps.value = enabled
        if (enabled) phoneGps.start() else phoneGps.stop()
    }

    // ── Logging ───────────────────────────────────────────────────────────────

    private val _isLogging = MutableStateFlow(false)
    val isLogging: StateFlow<Boolean> = _isLogging.asStateFlow()

    private val _logPath = MutableStateFlow<String?>(null)
    val logPath: StateFlow<String?> = _logPath.asStateFlow()

    private val _logCount = MutableStateFlow(0)
    val logCount: StateFlow<Int> = _logCount.asStateFlow()

    init {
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

    // ── Scan / connect ────────────────────────────────────────────────────────

    fun startScan()  = ble.startScan()
    fun stopScan()   = ble.stopScan()
    fun connectTo(device: ScannedDevice) = ble.connectTo(device)
    fun disconnect() = ble.disconnect()

    fun onBluetoothOff()        = ble.onBluetoothOff()
    fun clearBluetoothOffState() = ble.clearBluetoothOffState()

    fun toggleScan() {
        when (bleState.value) {
            is BleState.Idle         -> ble.startScan()
            is BleState.Scanning     -> ble.stopScan()
            is BleState.Connected    -> ble.disconnect()
            is BleState.BluetoothOff -> {}
            else -> {}
        }
    }

    override fun onCleared() {
        motor.stop()
        motor.destroy()
        logger.stopLog()
        phoneGps.stop()
        ble.disconnect()
        super.onCleared()
    }
}