package com.boatmonitor.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.util.Log
import com.boatmonitor.data.SensorData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque as JDeque

private const val TAG = "BleManager"

// ── Scan result entry ─────────────────────────────────────────────────────────

data class ScannedDevice(
    val name: String,
    val address: String,
    val rssi: Int,
    val device: BluetoothDevice,
)

// ── Connection state ──────────────────────────────────────────────────────────

sealed class BleState {
    object Idle         : BleState()
    object Scanning     : BleState()
    object BluetoothOff : BleState()
    data class Connecting(val name: String) : BleState()
    data class Connected(val name: String)  : BleState()
    data class Error(val msg: String)       : BleState()
}

// ── Manager ───────────────────────────────────────────────────────────────────

@SuppressLint("MissingPermission")
class BleManager(private val context: Context) {

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private var gatt: BluetoothGatt? = null

    private var notifyChar:  BluetoothGattCharacteristic? = null
    private var controlChar: BluetoothGattCharacteristic? = null  // AE10
    private var motorChar:   BluetoothGattCharacteristic? = null  // AE03

    // Serialised write queue
    private val writeQueue  = JDeque<() -> Unit>()
    private var writePending = false

    // ── Public state flows ────────────────────────────────────────────────────

    private val _bleState    = MutableStateFlow<BleState>(BleState.Idle)
    val bleState: StateFlow<BleState> = _bleState.asStateFlow()

    private val _sensorData  = MutableStateFlow(SensorData())
    val sensorData: StateFlow<SensorData> = _sensorData.asStateFlow()

    /** Devices found during the current scan, sorted by RSSI descending. */
    private val _scanResults = MutableStateFlow<List<ScannedDevice>>(emptyList())
    val scanResults: StateFlow<List<ScannedDevice>> = _scanResults.asStateFlow()

    // ── Scan ──────────────────────────────────────────────────────────────────

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val rawName = result.device.name ?: ""
            val addr    = result.device.address

            // Strict name filter: only accept devices whose advertised name
            // starts with a known prefix. Nameless devices are skipped —
            // we have no way to confirm they are ours.
            val nameMatches = rawName.isNotBlank() &&
                    BleConstants.SCAN_NAME_PREFIXES.any { prefix ->
                        rawName.startsWith(prefix, ignoreCase = true)
                    }
            if (!nameMatches) {
                Log.d(TAG, "Scan: skipped ($rawName) $addr")
                return
            }

            Log.d(TAG, "Scan: found $rawName  RSSI=${result.rssi}")

            _scanResults.update { current ->
                val list = current.toMutableList()
                val idx  = list.indexOfFirst { it.address == addr }
                val entry = ScannedDevice(rawName, addr, result.rssi, result.device)
                if (idx >= 0) list[idx] = entry else list += entry
                list.sortedByDescending { it.rssi }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _bleState.value = BleState.Error("Scan failed: $errorCode")
        }
    }

    /** Start scanning. Results accumulate in [scanResults]. Does NOT auto-connect. */
    fun startScan() {
        // ── Guard: adapter must be enabled ────────────────────────────────────
        if (adapter == null || !adapter.isEnabled) {
            _bleState.value = BleState.BluetoothOff
            return
        }
        val le = adapter.bluetoothLeScanner ?: run {
            _bleState.value = BleState.Error("BLE scanner unavailable")
            return
        }
        _scanResults.value = emptyList()
        _bleState.value    = BleState.Scanning

        // No service UUID filter — many ESP32 devices do NOT include the service
        // UUID in their advertisement packet (only exposed post-connection).
        // We filter by device name in onScanResult instead.
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        le.startScan(null, settings, scanCallback)
    }

    fun stopScan() {
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        if (_bleState.value is BleState.Scanning) _bleState.value = BleState.Idle
    }

    /** Connect to a specific device chosen from [scanResults]. */
    fun connectTo(device: ScannedDevice) {
        stopScan()
        _bleState.value = BleState.Connecting(device.name)
        gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            device.device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        else
            device.device.connectGatt(context, false, gattCallback)
    }

    fun disconnect() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
        notifyChar = null; controlChar = null; motorChar = null
        writeQueue.clear(); writePending = false
        _bleState.value = BleState.Idle
    }

    // ── GATT callbacks ────────────────────────────────────────────────────────

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    Log.d(TAG, "Connected, discovering services…")
                    g.discoverServices()
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    Log.d(TAG, "Disconnected (status=$status)")
                    gatt?.close(); gatt = null
                    notifyChar = null; controlChar = null; motorChar = null
                    writeQueue.clear(); writePending = false
                    _bleState.value = BleState.Idle
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _bleState.value = BleState.Error("Service discovery failed ($status)")
                return
            }
            // Try AE30 first, fall back to AE00
            val svc = BleConstants.ALL_SERVICE_UUIDS
                .firstNotNullOfOrNull { g.getService(it) }
                ?: run {
                    _bleState.value = BleState.Error("Neither AE30 nor AE00 service found")
                    return
                }
            notifyChar  = svc.getCharacteristic(BleConstants.CHAR_NOTIFY_UUID)
            controlChar = svc.getCharacteristic(BleConstants.CHAR_CONTROL_UUID)
            motorChar   = svc.getCharacteristic(BleConstants.CHAR_MOTOR_UUID)
            Log.d(TAG, "Service=${svc.uuid} AE02=${notifyChar!=null} AE10=${controlChar!=null} AE03=${motorChar!=null}")
            enqueueEnableNotify(g)
        }

        // Android < 13
        override fun onCharacteristicChanged(g: BluetoothGatt,
                                             characteristic: BluetoothGattCharacteristic) {
            handleNotify(characteristic.uuid, characteristic.value)
        }

        // Android 13+
        override fun onCharacteristicChanged(g: BluetoothGatt,
                                             characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            handleNotify(characteristic.uuid, value)
        }

        override fun onDescriptorWrite(g: BluetoothGatt,
                                       descriptor: BluetoothGattDescriptor, status: Int) {
            writePending = false
            val name = g.device.name ?: g.device.address
            _bleState.value = if (status == BluetoothGatt.GATT_SUCCESS)
                BleState.Connected(name)
            else
                BleState.Error("CCCD write failed ($status)")
            drainQueue()
        }

        override fun onCharacteristicWrite(g: BluetoothGatt,
                                           characteristic: BluetoothGattCharacteristic, status: Int) {
            writePending = false
            if (status != BluetoothGatt.GATT_SUCCESS)
                Log.w(TAG, "Write failed ${characteristic.uuid} status=$status")
            drainQueue()
        }
    }

    // ── Write queue ───────────────────────────────────────────────────────────

    private fun enqueueEnableNotify(g: BluetoothGatt) {
        val ch = notifyChar ?: return
        writeQueue.addLast {
            g.setCharacteristicNotification(ch, true)
            val desc = ch.getDescriptor(BleConstants.CCCD_UUID) ?: return@addLast
            @Suppress("DEPRECATION")
            desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(desc)
        }
        drainQueue()
    }

    private fun drainQueue() {
        if (writePending) return
        val next = writeQueue.pollFirst() ?: return
        writePending = true
        next()
    }

    private fun enqueueWrite(block: () -> Unit) {
        writeQueue.addLast(block)
        drainQueue()
    }

    // ── Incoming notifications ────────────────────────────────────────────────

    private fun handleNotify(uuid: java.util.UUID, value: ByteArray) {
        when (uuid) {
            BleConstants.CHAR_NOTIFY_UUID -> parseSensorPacket(value)
            else -> Log.d(TAG, "Notify from $uuid: ${value.size} bytes")
        }
    }

    // ── AE02 sensor packet parser ─────────────────────────────────────────────

    private fun parseSensorPacket(raw: ByteArray) {
        if (raw.size < 9) return
        if (raw[0] != BleConstants.PKT_SENSOR) return
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val voltageV   = (buf.getShort(1).toInt() and 0xFFFF) / 100f
        val currentA   = buf.getShort(3) / 100f
        val speedKnots = (buf.getShort(5).toInt() and 0xFFFF) / 100f
        val courseDeg  = (buf.getShort(7).toInt() and 0xFFFF) / 10f

        // Lat / lon present if packet is at least 17 bytes
        var latDeg: Double? = null
        var lonDeg: Double? = null
        if (raw.size >= 17) {
            val latRaw = buf.getInt(9)
            val lonRaw = buf.getInt(13)
            if (latRaw != BleConstants.GPS_INVALID && lonRaw != BleConstants.GPS_INVALID) {
                latDeg = latRaw / 1_000_000.0
                lonDeg = lonRaw / 1_000_000.0
            }
        }

        _sensorData.value = SensorData(
            voltageV   = voltageV,
            currentA   = currentA,
            speedKnots = speedKnots,
            courseDeg  = courseDeg,
            latDeg     = latDeg,
            lonDeg     = lonDeg,
        )
    }

    // ── AE10 control write (with response) ────────────────────────────────────

    fun sendControl(cmd: ByteArray) {
        val g  = gatt        ?: return
        val ch = controlChar ?: return
        enqueueWrite {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(ch, cmd, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            } else {
                @Suppress("DEPRECATION")
                ch.value = cmd
                @Suppress("DEPRECATION")
                ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                @Suppress("DEPRECATION")
                g.writeCharacteristic(ch)
            }
        }
    }

    /** Legacy alias so existing VM code compiles unchanged. */
    fun sendCommand(cmd: ByteArray) = sendControl(cmd)

    // ── AE03 motor command (write without response) ───────────────────────────

    /**
     * Write a motor command to AE03 (ESC/BLDC).
     * If AE03 is absent the packet is forwarded to AE10 (Torqeedo UART-bridge path).
     */
    fun sendMotorCommand(cmd: ByteArray) {
        val g  = gatt   ?: return
        val ch = motorChar ?: run { sendControl(cmd); return }
        enqueueWrite {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(ch, cmd, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
            } else {
                @Suppress("DEPRECATION")
                ch.value = cmd
                @Suppress("DEPRECATION")
                ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION")
                g.writeCharacteristic(ch)
            }
        }
    }

    val hasMotorChar: Boolean get() = motorChar != null

    /** Called when system BT turns off – disconnect and signal UI. */
    fun onBluetoothOff() {
        disconnect()
        _bleState.value = BleState.BluetoothOff
    }

    /** Called when system BT turns back on – return to Idle so scan works. */
    fun clearBluetoothOffState() {
        if (_bleState.value is BleState.BluetoothOff)
            _bleState.value = BleState.Idle
    }
}