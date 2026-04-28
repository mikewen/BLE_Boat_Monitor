package com.boatmonitor.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.boatmonitor.MainViewModel
import com.boatmonitor.ble.BleConstants.MotorType
import com.boatmonitor.ble.BleState
import kotlin.math.abs
import kotlin.math.roundToInt

// ── Colours ───────────────────────────────────────────────────────────────────
private val NavyDeep  = Color(0xFF0A1628)
private val NavyMid   = Color(0xFF112240)
private val NavyLight = Color(0xFF1B3A6B)
private val Cyan      = Color(0xFF00D4FF)
private val Amber     = Color(0xFFFFB347)
private val Red       = Color(0xFFFF4D4D)
private val Green     = Color(0xFF00E676)
private val TextPrime = Color(0xFFE8F4FD)
private val TextDim   = Color(0xFF7AADCF)

// Step sizes for +/- buttons
private const val STEP_SMALL  = 0.02f   // 2 %
private const val STEP_MEDIUM = 0.05f   // 5 %
private const val STEP_LARGE  = 0.10f   // 10 %

// ── Screen ────────────────────────────────────────────────────────────────────

@Composable
fun MotorControlScreen(vm: MainViewModel) {
    val bleState  by vm.bleState.collectAsState()
    val motorType by vm.motor.motorType.collectAsState()
    val connected  = bleState is BleState.Connected

    Surface(color = NavyDeep, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("MOTOR CONTROL", color = Cyan,
                fontWeight = FontWeight.Black, fontSize = 16.sp)

            if (!connected) {
                DisconnectedBanner()
                return@Column
            }

            MotorTypeSelector(motorType) { vm.motor.setMotorType(it) }

            when (motorType) {
                MotorType.ESC,
                MotorType.BLDC     -> EscBldcControl(vm, motorType)
                MotorType.TORQEEDO -> TorqeedoControl(vm)
            }

            // ── Emergency stop ────────────────────────────────────────────────
            OutlinedButton(
                onClick  = { vm.motor.stop() },
                modifier = Modifier.fillMaxWidth().height(60.dp),
                shape    = RoundedCornerShape(12.dp),
                border   = BorderStroke(2.dp, Red.copy(alpha = 0.8f)),
                colors   = ButtonDefaults.outlinedButtonColors(
                    containerColor = Red.copy(alpha = 0.15f),
                    contentColor   = Red,
                )
            ) {
                Icon(Icons.Filled.Stop, contentDescription = null,
                    tint = Red, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("EMERGENCY STOP", color = Red,
                    fontWeight = FontWeight.Black, fontSize = 16.sp)
            }
        }
    }
}

// ── Motor type selector ───────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MotorTypeSelector(current: MotorType, onSelect: (MotorType) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MotorType.values().forEach { type ->
            val selected = type == current
            val label = when (type) {
                MotorType.ESC      -> "ESC"
                MotorType.BLDC     -> "BLDC"
                MotorType.TORQEEDO -> "Torqeedo"
            }
            val color = when (type) {
                MotorType.ESC      -> Cyan
                MotorType.BLDC     -> Green
                MotorType.TORQEEDO -> Amber
            }
            FilterChip(
                selected = selected,
                onClick  = { onSelect(type) },
                label    = {
                    Text(label,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                },
                modifier = Modifier.weight(1f),
                colors   = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = color.copy(alpha = 0.2f),
                    selectedLabelColor     = color,
                    containerColor         = NavyMid,
                    labelColor             = TextDim,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    borderColor         = NavyLight,
                    selectedBorderColor = color.copy(alpha = 0.6f),
                    borderWidth         = 1.dp,
                    selectedBorderWidth = 1.dp,
                )
            )
        }
    }
}

// ── ESC / BLDC ────────────────────────────────────────────────────────────────

@Composable
fun EscBldcControl(vm: MainViewModel, motorType: MotorType) {
    val port by vm.motor.portThrottle.collectAsState()
    val stbd by vm.motor.stbdThrottle.collectAsState()

    val color        = if (motorType == MotorType.ESC) Cyan else Green
    val bidirectional = motorType == MotorType.ESC   // ESC: fwd+rev; BLDC: 0..100 % only

    // Protocol info
    ProtocolInfoCard(motorType, color)

    // Two throttle columns side by side
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ThrottleColumn(
            label         = "PORT",
            value         = port,
            color         = color,
            bidirectional = bidirectional,
            modifier      = Modifier.weight(1f),
            onSet         = { vm.motor.setDualThrottle(it, stbd) }
        )
        ThrottleColumn(
            label         = "STBD",
            value         = stbd,
            color         = color,
            bidirectional = bidirectional,
            modifier      = Modifier.weight(1f),
            onSet         = { vm.motor.setDualThrottle(port, it) }
        )
    }

    // Both-motors row: +/- same amount to both simultaneously
    BothMotorsRow(
        color         = color,
        bidirectional = bidirectional,
        portValue     = port,
        stbdValue     = stbd,
        onSet         = { p, s -> vm.motor.setDualThrottle(p, s) }
    )

    // Stop both motors immediately (sends AE03 STOP packet + zeros throttle)
    OutlinedButton(
        onClick  = { vm.motor.stop() },
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape    = RoundedCornerShape(12.dp),
        border   = BorderStroke(2.dp, Red.copy(alpha = 0.8f)),
        colors   = ButtonDefaults.outlinedButtonColors(
            containerColor = Red.copy(alpha = 0.12f),
            contentColor   = Red,
        )
    ) {
        Icon(Icons.Filled.Stop, contentDescription = null,
            tint = Red, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("STOP MOTORS", color = Red,
            fontWeight = FontWeight.Black, fontSize = 15.sp)
    }
}

// ── Torqeedo ──────────────────────────────────────────────────────────────────

@Composable
fun TorqeedoControl(vm: MainViewModel) {
    val throttle by vm.motor.torqThrottle.collectAsState()
    val status   by vm.motor.torqStatus.collectAsState()

    ProtocolInfoCard(MotorType.TORQEEDO, Amber)

    // Status tiles
    status?.let { s ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TorqTile("RPM",   "${s.rpm}",                  Amber, Modifier.weight(1f))
            TorqTile("VOLTS", "%.1fV".format(s.voltage),  Cyan,  Modifier.weight(1f))
            TorqTile("AMPS",  "%.1fA".format(s.current),  Red,   Modifier.weight(1f))
            TorqTile("TEMP",  "${s.tempC}°C",              Green, Modifier.weight(1f))
        }
        if (s.hasError)
            Text("⚠ ${s.errorDescription}", color = Red,
                fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }

    // Single throttle column (bidirectional: -1..+1)
    ThrottleColumn(
        label         = "THRUST",
        value         = throttle,
        color         = Amber,
        bidirectional = true,
        modifier      = Modifier.fillMaxWidth(),
        onSet         = { vm.motor.sendTorqeedoDrive(it) }
    )

    OutlinedButton(
        onClick  = { vm.motor.sendTorqeedoStatusQuery() },
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(8.dp),
        colors   = ButtonDefaults.outlinedButtonColors(contentColor = Amber),
        border   = BorderStroke(1.dp, Amber.copy(alpha = 0.4f))
    ) {
        Text("REQUEST STATUS  (AC 30 83 … AD)", fontSize = 12.sp, color = Amber)
    }
}

// ── ThrottleColumn – bar + value + 3×+/- buttons + ZERO ──────────────────────

@Composable
fun ThrottleColumn(
    label:         String,
    value:         Float,
    color:         Color,
    bidirectional: Boolean,
    modifier:      Modifier = Modifier,
    onSet:         (Float) -> Unit,
) {
    val animVal by animateFloatAsState(value, tween(120), label = "tv")
    val pct = (value * 100).roundToInt()
    val minVal = if (bidirectional) -1f else 0f

    Card(
        modifier = modifier,
        shape    = RoundedCornerShape(14.dp),
        colors   = CardDefaults.cardColors(containerColor = NavyMid),
        border   = BorderStroke(1.dp, color.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(8.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Label
            Text(label, color = TextDim,
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

            // Numeric readout – prominent, always visible
            Text(
                "${if (pct > 0) "+" else ""}$pct%",
                color    = if (abs(pct) > 2) color else TextDim,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )

            // Value bar – compact
            ThrottleBar(animVal, color, bidirectional,
                modifier = Modifier.fillMaxWidth().height(32.dp))

            // + ++ +++ buttons  (= +2, +5, +10 %)
            StepButtonRow(
                isPositive = true,
                color      = color,
                enabled    = value < 1f,
                onSmall    = { onSet((value + STEP_SMALL ).coerceIn(minVal, 1f)) },
                onMedium   = { onSet((value + STEP_MEDIUM).coerceIn(minVal, 1f)) },
                onLarge    = { onSet((value + STEP_LARGE ).coerceIn(minVal, 1f)) },
            )

            // ZERO button
            Button(
                onClick  = { onSet(0f) },
                modifier = Modifier.fillMaxWidth().height(38.dp),
                shape    = RoundedCornerShape(8.dp),
                colors   = ButtonDefaults.buttonColors(
                    containerColor = if (abs(pct) > 2) color.copy(alpha = 0.15f)
                    else NavyLight.copy(alpha = 0.5f)
                )
            ) {
                Text("ZERO", color = if (abs(pct) > 2) color else TextDim,
                    fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }

            // − −− −−− buttons  (= −2, −5, −10 %)
            StepButtonRow(
                isPositive = false,
                color      = color,
                enabled    = value > minVal,
                onSmall    = { onSet((value - STEP_SMALL ).coerceIn(minVal, 1f)) },
                onMedium   = { onSet((value - STEP_MEDIUM).coerceIn(minVal, 1f)) },
                onLarge    = { onSet((value - STEP_LARGE ).coerceIn(minVal, 1f)) },
            )
        }
    }
}

// ── Both motors row ───────────────────────────────────────────────────────────

@Composable
fun BothMotorsRow(
    color:         Color,
    bidirectional: Boolean,
    portValue:     Float,
    stbdValue:     Float,
    onSet:         (Float, Float) -> Unit,
) {
    val minVal = if (bidirectional) -1f else 0f

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(14.dp),
        colors   = CardDefaults.cardColors(containerColor = NavyMid),
        border   = BorderStroke(1.dp, color.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("BOTH MOTORS", color = TextDim,
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

            StepButtonRow(
                isPositive = true,
                color      = color,
                enabled    = portValue < 1f || stbdValue < 1f,
                onSmall  = { onSet((portValue + STEP_SMALL ).coerceIn(minVal,1f),
                    (stbdValue + STEP_SMALL ).coerceIn(minVal,1f)) },
                onMedium = { onSet((portValue + STEP_MEDIUM).coerceIn(minVal,1f),
                    (stbdValue + STEP_MEDIUM).coerceIn(minVal,1f)) },
                onLarge  = { onSet((portValue + STEP_LARGE ).coerceIn(minVal,1f),
                    (stbdValue + STEP_LARGE ).coerceIn(minVal,1f)) },
            )
            StepButtonRow(
                isPositive = false,
                color      = color,
                enabled    = portValue > minVal || stbdValue > minVal,
                onSmall  = { onSet((portValue - STEP_SMALL ).coerceIn(minVal,1f),
                    (stbdValue - STEP_SMALL ).coerceIn(minVal,1f)) },
                onMedium = { onSet((portValue - STEP_MEDIUM).coerceIn(minVal,1f),
                    (stbdValue - STEP_MEDIUM).coerceIn(minVal,1f)) },
                onLarge  = { onSet((portValue - STEP_LARGE ).coerceIn(minVal,1f),
                    (stbdValue - STEP_LARGE ).coerceIn(minVal,1f)) },
            )
        }
    }
}

// ── Step button row  top: + ++ +++  bottom: - -- --- ─────────────────────────
// Symbols avoid width overflow in narrow columns.
// Both rows run small→large left to right (+2,+5,+10 / −2,−5,−10).

@Composable
fun StepButtonRow(
    isPositive: Boolean,
    color:      Color,
    enabled:    Boolean,
    onSmall:    () -> Unit,
    onMedium:   () -> Unit,
    onLarge:    () -> Unit,
) {
    val buttons = if (isPositive)
        listOf("+" to onSmall, "++" to onMedium, "+++" to onLarge)
    else
        listOf("−" to onSmall, "−−" to onMedium, "−−−" to onLarge)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        buttons.forEach { (symbol, action) ->
            OutlinedButton(
                onClick  = action,
                enabled  = enabled,
                modifier = Modifier.weight(1f).height(44.dp),
                shape    = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(0.dp),
                border   = BorderStroke(1.dp,
                    if (enabled) color.copy(alpha = 0.6f) else NavyLight),
                colors   = ButtonDefaults.outlinedButtonColors(
                    containerColor         = color.copy(alpha = 0.1f),
                    contentColor           = color,
                    disabledContainerColor = NavyLight.copy(alpha = 0.15f),
                    disabledContentColor   = TextDim.copy(alpha = 0.3f),
                )
            ) {
                Text(symbol, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 1)
            }
        }
    }
}

// ── Throttle fill bar ─────────────────────────────────────────────────────────

@Composable
fun ThrottleBar(value: Float, color: Color, bidirectional: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(NavyLight.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .border(1.dp, color.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
    ) {
        if (bidirectional) {
            // Centre out: positive fills right half, negative fills left half
            val fraction = (value / 2f)             // -0.5..+0.5
            val startFrac  = if (fraction < 0) 0.5f + fraction else 0.5f
            val widthFrac  = abs(fraction)
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(widthFrac.coerceAtLeast(0f))
                    .align(if (value >= 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .let { m ->
                        if (value >= 0) m else m  // alignment handles direction
                    }
            ) { }
            // Simpler: just use a horizontal gradient fill anchored at centre
            val fillFraction = abs(value).coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fillFraction / 2f)
                    .align(if (value >= 0) Alignment.CenterStart.let {
                        // offset to centre
                        Alignment.CenterEnd
                    } else Alignment.CenterStart)
            ) {}
            // Cleaner implementation:
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = if (value >= 0)
                                arrayOf(0.5f to Color.Transparent,
                                    0.5f to color.copy(alpha = 0.15f),
                                    (0.5f + abs(value) / 2f).coerceAtMost(1f) to color.copy(alpha = 0.5f),
                                    1f   to Color.Transparent)
                            else
                                arrayOf(0f   to Color.Transparent,
                                    (0.5f - abs(value) / 2f).coerceAtLeast(0f) to color.copy(alpha = 0.5f),
                                    0.5f to color.copy(alpha = 0.15f),
                                    0.5f to Color.Transparent)
                        ),
                        RoundedCornerShape(8.dp)
                    )
            )
            // Centre tick
            Box(
                Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(color.copy(alpha = 0.4f))
                    .align(Alignment.Center)
            )
        } else {
            // Unidirectional: fill from left
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .background(
                        Brush.horizontalGradient(
                            listOf(color.copy(alpha = 0.4f), color.copy(alpha = 0.7f))
                        ),
                        RoundedCornerShape(8.dp)
                    )
            )
        }
    }
}

// ── Shared sub-components ─────────────────────────────────────────────────────

@Composable
fun ProtocolInfoCard(motorType: MotorType, color: Color) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(12.dp),
        colors   = CardDefaults.cardColors(containerColor = NavyMid)
    ) {
        Column(Modifier.padding(12.dp)) {
            val title = when (motorType) {
                MotorType.ESC      -> "ESC PWM"
                MotorType.BLDC     -> "BLDC DUTY"
                MotorType.TORQEEDO -> "TORQEEDO UART BRIDGE"
            }
            Text(title, color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(2.dp))
            when (motorType) {
                MotorType.ESC ->  {
                    Text("AE10 mode=0x01  •  AE03 [0x01, portµs_L, portµs_H, stbdµs_L, stbdµs_H]",
                        color = TextDim, fontSize = 10.sp)
                    Text("Range 500–1000 µs  •  Idle 750 µs  •  Step: 5/10/25 %",
                        color = TextDim, fontSize = 10.sp)
                }
                MotorType.BLDC -> {
                    Text("AE10 mode=0x02  •  AE03 [0x02, portDuty_L, portDuty_H, stbd_L, stbd_H]",
                        color = TextDim, fontSize = 10.sp)
                    Text("Range 0–10000  •  Uni-directional  •  Step: 5/10/25 %",
                        color = TextDim, fontSize = 10.sp)
                }
                MotorType.TORQEEDO -> {
                    Text("AE10 → [AC 30 82 flags %pwr spd_H spd_L crc AD]",
                        color = TextDim, fontSize = 10.sp)
                    Text("Speed −1000..+1000  •  Step: 5/10/25 %",
                        color = TextDim, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
fun TorqTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Card(modifier.height(60.dp), shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = NavyMid),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))) {
        Column(
            Modifier.fillMaxSize().padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(label, color = TextDim, fontSize = 9.sp)
            Text(value,  color = color,  fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun DisconnectedBanner() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .background(NavyMid, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("⚓", fontSize = 40.sp)
            Spacer(Modifier.height(8.dp))
            Text("Connect to a device first",
                color = TextDim, textAlign = TextAlign.Center)
        }
    }
}