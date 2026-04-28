package com.boatmonitor.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.boatmonitor.MainViewModel
import com.boatmonitor.ble.BleState
import com.boatmonitor.data.SensorData
import kotlin.math.*

// ── Colour tokens ─────────────────────────────────────────────────────────────

private val NavyDeep  = Color(0xFF0A1628)
private val NavyMid   = Color(0xFF112240)
private val NavyLight = Color(0xFF1B3A6B)
private val Cyan      = Color(0xFF00D4FF)
private val CyanDim   = Color(0xFF0090AA)
private val Amber     = Color(0xFFFFB347)
private val Red       = Color(0xFFFF4D4D)
private val Green     = Color(0xFF00E676)
private val TextPrime = Color(0xFFE8F4FD)
private val TextDim   = Color(0xFF7AADCF)

// ── Main screen ───────────────────────────────────────────────────────────────

@Composable
fun MainScreen(vm: MainViewModel) {
    val bleState    by vm.bleState.collectAsState()
    val sensor      by vm.sensorData.collectAsState()
    val isLogging   by vm.isLogging.collectAsState()
    val logCount    by vm.logCount.collectAsState()
    val logPath     by vm.logPath.collectAsState()
    val usePhoneGps by vm.usePhoneGps.collectAsState()

    val connected = bleState is BleState.Connected

    Surface(color = NavyDeep, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TopBar(bleState, vm::toggleScan)

            if (connected) {
                // Row 1 – Speed & Course compass
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SpeedGauge(sensor.speedKnots, modifier = Modifier.weight(1f))
                    CompassCard(sensor.courseDeg, modifier = Modifier.weight(1f))
                }
                // Row 2 – Voltage, Current, Power
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricTile("VOLTS",   "%.2fV".format(sensor.voltageV), Cyan,
                        modifier = Modifier.weight(1f))
                    MetricTile("AMPS",    "%.2fA".format(sensor.currentA),
                        if (sensor.currentA > 0) Red else Green,
                        modifier = Modifier.weight(1f))
                    MetricTile("WATTS",   "%.1fW".format(sensor.powerW),  Amber,
                        modifier = Modifier.weight(1f))
                }
                // Row 3 – Power arc gauge
                PowerArc(sensor.powerW, maxW = 500f,
                    modifier = Modifier.fillMaxWidth().height(130.dp))

                // GPS source toggle
                GpsSourceCard(
                    usePhoneGps = usePhoneGps,
                    gpsSource   = sensor.gpsSource.name,
                    onToggle    = { vm.setUsePhoneGps(it) }
                )
            } else {
                IdlePlaceholder(bleState)
            }

            if (connected) {
                LoggingCard(
                    isLogging = isLogging,
                    logCount  = logCount,
                    logPath   = logPath,
                    onToggle  = vm::toggleLogging
                )
            }
        }
    }
}

// ── Top bar ───────────────────────────────────────────────────────────────────

@Composable
fun TopBar(state: BleState, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "⚓ BOAT MONITOR",
            color = Cyan,
            fontWeight = FontWeight.Black,
            fontSize = 18.sp,
            modifier = Modifier.weight(1f)
        )
        val (label, color) = when (state) {
            is BleState.Idle         -> "SCAN"          to Cyan
            is BleState.Scanning     -> "SCANNING…"     to Amber
            is BleState.Connecting   -> "CONNECTING…"   to Amber
            is BleState.Connected    -> "DISCONNECT"    to Red
            is BleState.BluetoothOff -> "BT OFF"        to Amber
            is BleState.Error        -> "RETRY"         to Red
        }
        Button(
            onClick = onToggle,
            colors  = ButtonDefaults.buttonColors(containerColor = NavyLight),
            shape   = RoundedCornerShape(8.dp)
        ) {
            Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
    if (state is BleState.Connected)
        Text("● ${state.name}", color = Green, fontSize = 12.sp)
    if (state is BleState.Error)
        Text("⚠ ${state.msg}", color = Red, fontSize = 12.sp)
}

// ── Speed arc gauge ───────────────────────────────────────────────────────────

@Composable
fun SpeedGauge(knots: Float, modifier: Modifier = Modifier) {
    val maxKnots = 20f
    val animVal  by animateFloatAsState(
        targetValue = knots.coerceIn(0f, maxKnots),
        animationSpec = tween(400), label = "speed"
    )
    Card(modifier, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavyMid)) {
        Column(
            Modifier.padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("SPEED", color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Canvas(modifier = Modifier.size(110.dp)) {
                val stroke = 12.dp.toPx()
                val inset  = stroke / 2
                val rect   = androidx.compose.ui.geometry.Rect(
                    inset, inset, size.width - inset, size.height - inset)
                // Background arc
                drawArc(color = NavyLight, startAngle = 135f, sweepAngle = 270f,
                    useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round),
                    topLeft = Offset(rect.left, rect.top),
                    size    = Size(rect.width, rect.height))
                // Value arc
                val sweep = (animVal / maxKnots) * 270f
                drawArc(
                    brush = Brush.sweepGradient(listOf(Cyan, CyanDim, Cyan)),
                    startAngle = 135f, sweepAngle = sweep.coerceAtLeast(0f),
                    useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round),
                    topLeft = Offset(rect.left, rect.top),
                    size    = Size(rect.width, rect.height))
            }
            Text("%.1f".format(knots), color = TextPrime,
                fontSize = 28.sp, fontWeight = FontWeight.Black)
            Text("knots", color = TextDim, fontSize = 12.sp)
        }
    }
}

// ── Compass card ──────────────────────────────────────────────────────────────

@Composable
fun CompassCard(course: Float, modifier: Modifier = Modifier) {
    val animAngle by animateFloatAsState(
        targetValue = course,
        animationSpec = tween(500), label = "course"
    )
    Card(modifier, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavyMid)) {
        Column(
            Modifier.padding(16.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("COURSE", color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Box(contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(110.dp)
                    .clip(CircleShape)
                    .background(NavyLight)) {
                // Compass rose tick marks
                Canvas(modifier = Modifier.size(110.dp)) {
                    val cx = size.width / 2; val cy = size.height / 2; val r = size.width / 2 - 6.dp.toPx()
                    for (i in 0 until 36) {
                        val a = Math.toRadians(i * 10.0)
                        val tickLen = if (i % 9 == 0) 10.dp.toPx() else 5.dp.toPx()
                        val x1 = cx + r * sin(a).toFloat(); val y1 = cy - r * cos(a).toFloat()
                        val x2 = cx + (r - tickLen) * sin(a).toFloat()
                        val y2 = cy - (r - tickLen) * cos(a).toFloat()
                        drawLine(color = if (i % 9 == 0) Cyan else CyanDim,
                            start = Offset(x1, y1), end = Offset(x2, y2),
                            strokeWidth = if (i % 9 == 0) 2.dp.toPx() else 1.dp.toPx())
                    }
                    // N marker
                    val nx = cx; val ny = cy - r + 18.dp.toPx()
                    drawCircle(color = Red, radius = 5.dp.toPx(), center = Offset(nx, ny))
                }
                // Needle
                Box(modifier = Modifier
                    .size(110.dp)
                    .rotate(animAngle)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cx = size.width / 2; val cy = size.height / 2
                        val needleLen = size.height / 2 - 20.dp.toPx()
                        // North (red)
                        drawLine(color = Red,
                            start = Offset(cx, cy),
                            end   = Offset(cx, cy - needleLen),
                            strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                        // South (white)
                        drawLine(color = TextDim,
                            start = Offset(cx, cy),
                            end   = Offset(cx, cy + needleLen * 0.6f),
                            strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(color = Cyan, radius = 4.dp.toPx(), center = Offset(cx, cy))
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text("%.1f°".format(course), color = TextPrime,
                fontSize = 20.sp, fontWeight = FontWeight.Black)
            Text(headingLabel(course), color = Cyan, fontSize = 12.sp)
        }
    }
}

private fun headingLabel(deg: Float): String = when ((deg + 360) % 360) {
    in 337.5f..360f, in 0f..22.5f -> "N"
    in 22.5f..67.5f  -> "NE"
    in 67.5f..112.5f -> "E"
    in 112.5f..157.5f -> "SE"
    in 157.5f..202.5f -> "S"
    in 202.5f..247.5f -> "SW"
    in 247.5f..292.5f -> "W"
    else -> "NW"
}

// ── Metric tile ───────────────────────────────────────────────────────────────

@Composable
fun MetricTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Card(modifier.height(80.dp), shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = NavyMid),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))) {
        Column(
            Modifier.fillMaxSize().padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(label, color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Text(value, color = accent,  fontSize = 18.sp, fontWeight = FontWeight.Black)
        }
    }
}

// ── Power arc ─────────────────────────────────────────────────────────────────

@Composable
fun PowerArc(watts: Float, maxW: Float, modifier: Modifier = Modifier) {
    val animW by animateFloatAsState(
        targetValue = watts.coerceIn(0f, maxW),
        animationSpec = tween(400), label = "power"
    )
    Card(modifier, shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavyMid)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                val stroke = 14.dp.toPx()
                val inset  = stroke / 2
                val topLeft = Offset(inset, inset)
                val arcSize = Size(size.width - stroke, size.height * 1.8f - stroke)
                drawArc(color = NavyLight, startAngle = 180f, sweepAngle = 180f,
                    useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round),
                    topLeft = topLeft, size = arcSize)
                val sweep = (animW / maxW) * 180f
                drawArc(
                    brush = Brush.horizontalGradient(listOf(Green, Amber, Red)),
                    startAngle = 180f, sweepAngle = sweep,
                    useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round),
                    topLeft = topLeft, size = arcSize)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp)) {
                Text("POWER", color = TextDim, fontSize = 11.sp)
                Text("%.0fW".format(watts), color = Amber,
                    fontSize = 32.sp, fontWeight = FontWeight.Black)
            }
        }
    }
}

// ── Logging card ──────────────────────────────────────────────────────────────

@Composable
fun LoggingCard(
    isLogging: Boolean,
    logCount:  Int,
    logPath:   String?,
    onToggle:  () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(16.dp),
        colors   = CardDefaults.cardColors(containerColor = NavyMid),
        border   = BorderStroke(
            width = if (isLogging) 2.dp else 1.dp,
            color = if (isLogging) Red.copy(alpha = 0.8f) else Cyan.copy(alpha = 0.4f)
        )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Title row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isLogging) "● RECORDING" else "CSV LOGGER",
                    color      = if (isLogging) Red else Cyan,
                    fontSize   = 14.sp,
                    fontWeight = FontWeight.Black,
                    modifier   = Modifier.weight(1f)
                )
                if (isLogging)
                    Text("$logCount samples", color = TextDim, fontSize = 12.sp)
            }

            // Subtitle / hint
            Text(
                if (isLogging)
                    logPath?.substringAfterLast('/') ?: "Logging…"
                else
                    "Tap START to record voltage, current, speed & course to a CSV file.\nView files in the Logs tab.",
                color    = TextDim,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )

            // Big start/stop button
            Button(
                onClick  = onToggle,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape    = RoundedCornerShape(10.dp),
                colors   = ButtonDefaults.buttonColors(
                    containerColor = if (isLogging) Red.copy(alpha = 0.25f)
                    else Cyan.copy(alpha = 0.25f)
                )
            ) {
                Icon(
                    imageVector = if (isLogging) Icons.Filled.Stop
                    else Icons.Filled.FiberManualRecord,
                    contentDescription = null,
                    tint     = if (isLogging) Red else Cyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isLogging) "STOP LOGGING" else "START LOGGING",
                    color      = if (isLogging) Red else Cyan,
                    fontWeight = FontWeight.Black,
                    fontSize   = 15.sp
                )
            }
        }
    }
}

// ── GPS source card ───────────────────────────────────────────────────────────

@Composable
fun GpsSourceCard(
    usePhoneGps: Boolean,
    gpsSource:   String,
    onToggle:    (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(16.dp),
        colors   = CardDefaults.cardColors(containerColor = NavyMid),
        border   = BorderStroke(1.dp,
            if (usePhoneGps) Green.copy(alpha = 0.5f) else CyanDim.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "GPS SOURCE",
                    color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                )
                Text(
                    if (usePhoneGps) "📱 Phone GPS" else "📡 BLE Device",
                    color = if (usePhoneGps) Green else Cyan,
                    fontSize = 14.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    if (usePhoneGps) "Speed & course from phone location"
                    else "Speed & course from BLE device",
                    color = TextDim, fontSize = 10.sp
                )
            }
            Switch(
                checked         = usePhoneGps,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor   = Green,
                    checkedTrackColor   = Green.copy(alpha = 0.3f),
                    uncheckedThumbColor = Cyan,
                    uncheckedTrackColor = NavyLight,
                )
            )
        }
    }
}

// ── Idle placeholder ──────────────────────────────────────────────────────────

@Composable
fun IdlePlaceholder(state: BleState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(300.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(NavyMid),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("⚓", fontSize = 48.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                when (state) {
                    is BleState.Scanning   -> "Scanning for AE30 device…"
                    is BleState.Connecting -> "Connecting to ${state.name}…"
                    else                   -> "Tap SCAN to connect"
                },
                color = TextDim, textAlign = TextAlign.Center, fontSize = 15.sp
            )
            if (state is BleState.Scanning || state is BleState.Connecting) {
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator(color = Cyan, modifier = Modifier.size(32.dp))
            }
        }
    }
}