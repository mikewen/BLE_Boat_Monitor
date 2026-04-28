package com.boatmonitor.data

data class SensorData(
    val timestampMs: Long = System.currentTimeMillis(),
    val voltageV: Float = 0f,      // Volts
    val currentA: Float = 0f,      // Amps (positive = discharge)
    val speedKnots: Float = 0f,    // Knots
    val courseDeg: Float = 0f,     // Degrees true
) {
    val powerW: Float get() = voltageV * currentA
    val isValid: Boolean get() = voltageV > 0f
}

data class LogEntry(
    val timestampMs: Long,
    val voltageV: Float,
    val currentA: Float,
    val speedKnots: Float,
    val courseDeg: Float,
    val powerW: Float,
) {
    fun toCsv(): String =
        "$timestampMs,%.2f,%.2f,%.2f,%.1f,%.2f".format(
            voltageV, currentA, speedKnots, courseDeg, powerW
        )

    companion object {
        const val CSV_HEADER = "timestamp_ms,voltage_v,current_a,speed_kn,course_deg,power_w"

        fun from(data: SensorData) = LogEntry(
            timestampMs = data.timestampMs,
            voltageV    = data.voltageV,
            currentA    = data.currentA,
            speedKnots  = data.speedKnots,
            courseDeg   = data.courseDeg,
            powerW      = data.powerW,
        )
    }
}
