package com.boatmonitor.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.boatmonitor.MainActivity
import com.boatmonitor.MainViewModel
import com.boatmonitor.ble.BleState
import com.boatmonitor.ble.ScannedDevice

private val NavyDeep  = Color(0xFF0A1628)
private val NavyMid   = Color(0xFF112240)
private val NavyLight = Color(0xFF1B3A6B)
private val Cyan      = Color(0xFF00D4FF)
private val Amber     = Color(0xFFFFB347)
private val Red       = Color(0xFFFF4D4D)
private val Green     = Color(0xFF00E676)
private val TextPrime = Color(0xFFE8F4FD)
private val TextDim   = Color(0xFF7AADCF)

@Composable
fun ScanScreen(vm: MainViewModel) {
    val bleState    by vm.bleState.collectAsState()
    val scanResults by vm.scanResults.collectAsState()

    Surface(color = NavyDeep, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── Header ────────────────────────────────────────────────────────
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "⚓ BOAT MONITOR",
                    color = Cyan, fontWeight = FontWeight.Black, fontSize = 18.sp,
                    modifier = Modifier.weight(1f)
                )
                ScanButton(bleState, vm)
            }

            // ── State banner ──────────────────────────────────────────────────
            StateBanner(bleState)

            // ── Connected: show "go to dashboard" hint ────────────────────────
            if (bleState is BleState.Connected) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape  = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyMid),
                    border = BorderStroke(1.dp, Green.copy(alpha = 0.4f))
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Bluetooth, contentDescription = null,
                            tint = Green, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Connected to ${(bleState as BleState.Connected).name}",
                            color = Green, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }

            // ── Device list ───────────────────────────────────────────────────
            if (bleState is BleState.BluetoothOff) {
                BluetoothOffBanner()
            } else if (scanResults.isEmpty() && bleState is BleState.Scanning) {
                ScanningPlaceholder()
            } else if (scanResults.isNotEmpty()) {
                Text(
                    "${scanResults.size} device${if (scanResults.size > 1) "s" else ""} found",
                    color = TextDim, fontSize = 12.sp
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(scanResults, key = { it.address }) { device ->
                        DeviceRow(device, bleState) { vm.connectTo(device) }
                    }
                }
            } else if (bleState is BleState.Idle) {
                EmptyPlaceholder()
            }
        }
    }
}

@Composable
private fun ScanButton(state: BleState, vm: MainViewModel) {
    val context = LocalContext.current
    val (label, color) = when (state) {
        is BleState.Idle         -> "SCAN"          to Cyan
        is BleState.Scanning     -> "STOP SCAN"     to Amber
        is BleState.Connecting   -> "CONNECTING…"   to Amber
        is BleState.Connected    -> "DISCONNECT"    to Red
        is BleState.BluetoothOff -> "ENABLE BT"     to Amber
        is BleState.Error        -> "RETRY"         to Red
    }
    Button(
        onClick = {
            if (state is BleState.BluetoothOff) {
                (context as? MainActivity)?.checkBluetoothEnabled()
            } else {
                vm.toggleScan()
            }
        },
        colors = ButtonDefaults.buttonColors(containerColor = NavyLight),
        shape  = RoundedCornerShape(8.dp)
    ) {
        Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StateBanner(state: BleState) {
    when (state) {
        is BleState.Error        -> Text("⚠ ${state.msg}", color = Red, fontSize = 12.sp)
        is BleState.BluetoothOff -> Text("⚠ Bluetooth is off", color = Amber, fontSize = 12.sp)
        else                     -> {}
    }
}

@Composable
private fun DeviceRow(
    device:   ScannedDevice,
    bleState: BleState,
    onTap:    () -> Unit
) {
    val isConnecting = bleState is BleState.Connecting &&
            (bleState as BleState.Connecting).name == device.name
    val isConnected  = bleState is BleState.Connected &&
            (bleState as BleState.Connected).name == device.name

    val accentColor = when {
        isConnected  -> Green
        isConnecting -> Amber
        else         -> NavyLight
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavyMid, RoundedCornerShape(12.dp))
            .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable(enabled = bleState is BleState.Scanning || bleState is BleState.Idle,
                onClick = onTap)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.BluetoothSearching,
            contentDescription = null,
            tint = if (isConnected) Green else Cyan,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(device.name, color = TextPrime,
                fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(device.address, color = TextDim, fontSize = 10.sp)
        }
        // RSSI bar
        RssiIndicator(device.rssi)
        Spacer(Modifier.width(8.dp))
        Text("${device.rssi} dBm", color = TextDim, fontSize = 10.sp)

        if (isConnecting) {
            Spacer(Modifier.width(8.dp))
            CircularProgressIndicator(
                color = Amber, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        if (isConnected) {
            Spacer(Modifier.width(8.dp))
            Text("●", color = Green, fontSize = 12.sp)
        }
    }
}

@Composable
private fun RssiIndicator(rssi: Int) {
    // -50 excellent .. -90 poor
    val bars = when {
        rssi >= -60 -> 4
        rssi >= -70 -> 3
        rssi >= -80 -> 2
        else        -> 1
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        (1..4).forEach { i ->
            val height = (4 + i * 4).dp
            Box(
                Modifier
                    .width(4.dp)
                    .height(height)
                    .background(
                        if (i <= bars) Cyan else NavyLight,
                        RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

@Composable
private fun ScanningPlaceholder() {
    val alpha by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a"
    )
    Box(
        Modifier.fillMaxWidth().height(200.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.BluetoothSearching, contentDescription = null,
                tint = Cyan.copy(alpha = alpha), modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text("Scanning for AE00 / AE30 devices…", color = TextDim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun BluetoothOffBanner() {
    val context = LocalContext.current
    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.BluetoothDisabled, contentDescription = null,
                tint = Amber, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text("Bluetooth is off", color = Amber,
                fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Enable Bluetooth to scan for devices",
                color = TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { (context as? MainActivity)?.checkBluetoothEnabled() },
                colors  = ButtonDefaults.buttonColors(containerColor = Amber.copy(alpha = 0.2f)),
                shape   = RoundedCornerShape(8.dp)
            ) {
                Text("TURN ON BLUETOOTH", color = Amber, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EmptyPlaceholder() {
    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("📡", fontSize = 40.sp)
            Spacer(Modifier.height(8.dp))
            Text("Tap SCAN to find devices", color = TextDim, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text("Scanning for service UUID AE00 or AE30",
                color = TextDim.copy(alpha = 0.6f), fontSize = 11.sp)
        }
    }
}