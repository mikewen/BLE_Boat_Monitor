package com.boatmonitor

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.core.content.ContextCompat
import com.boatmonitor.ble.BleState
import com.boatmonitor.ui.AppNavHost

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }

    // ── Permission launcher ───────────────────────────────────────────────────

    private val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION,  // phone GPS
        )
    } else {
        arrayOf(
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN,
            Manifest.permission.ACCESS_FINE_LOCATION,
        )
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            checkBluetoothEnabled()
        } else {
            Toast.makeText(this, "Bluetooth permissions are required", Toast.LENGTH_LONG).show()
        }
    }

    // ── BLE enable launcher ───────────────────────────────────────────────────

    private val enableBleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (bluetoothAdapter?.isEnabled == true) {
            // BLE now on – clear the BluetoothOff state so scan button works
            if (vm.bleState.value is BleState.BluetoothOff)
                vm.clearBluetoothOffState()
        } else {
            Toast.makeText(this, "Bluetooth is required to scan for devices", Toast.LENGTH_LONG).show()
        }
    }

    // ── BLE state change receiver ─────────────────────────────────────────────

    private val bleStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                    BluetoothAdapter.STATE_OFF -> vm.onBluetoothOff()
                    BluetoothAdapter.STATE_ON  -> {
                        if (vm.bleState.value is BleState.BluetoothOff)
                            vm.clearBluetoothOffState()
                    }
                }
            }
        }
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        registerReceiver(
            bleStateReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        )

        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permLauncher.launch(missing.toTypedArray())
        } else {
            checkBluetoothEnabled()
        }

        setContent {
            MaterialTheme {
                AppNavHost(vm)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(bleStateReceiver)
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    fun checkBluetoothEnabled() {
        if (bluetoothAdapter?.isEnabled == false) {
            enableBleLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }
}