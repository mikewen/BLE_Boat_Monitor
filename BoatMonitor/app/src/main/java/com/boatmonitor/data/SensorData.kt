package com.boatmonitor.data

data class SensorData(
    val timestampMs: Long   = System.currentTimeMillis(),
    val voltageV:    Float  = 0f,      // Volts
    val currentA:    Float  = 0f,      // Amps (positive = discharge)
    val speedKnots:  Float  = 0f,      // Knots
    val courseDeg:   Float  = 0f,      // Degrees true
    val latDeg:      Double? = null,   // Latitude  degrees (null = no fix)
    val lonDeg:      Double? = null,   // Longitude degrees (null = no fix)
    val gpsSource:   GpsSource = GpsSource.BLE,
) {
    val powerW: Float  get() = voltageV * currentA
    val isValid: Boolean get() = voltageV > 0f
    val hasLocation: Boolean get() = latDeg != null && lonDeg != null
}

enum class GpsSource { BLE, PHONE }

data class LogEntry(
    val timestampMs: Long,
    val voltageV:    Float,
    val currentA:    Float,
    val speedKnots:  Float,
    val courseDeg:   Float,
    val powerW:      Float,
    val latDeg:      Double?,
    val lonDeg:      Double?,
    val gpsSource:   String,
) {
    fun toCsv(): String {
        val lat = if (latDeg != null) "%.6f".format(latDeg) else ""
        val lon = if (lonDeg != null) "%.6f".format(lonDeg) else ""
        return "$timestampMs,%.2f,%.2f,%.2f,%.1f,%.2f,$lat,$lon,$gpsSource"
            .format(voltageV, currentA, speedKnots, courseDeg, powerW)
    }

    companion object {
        const val CSV_HEADER =
            "timestamp_ms,voltage_v,current_a,speed_kn,course_deg,power_w,lat_deg,lon_deg,gps_source"

        fun from(data: SensorData) = LogEntry(
            timestampMs = data.timestampMs,
            voltageV    = data.voltageV,
            currentA    = data.currentA,
            speedKnots  = data.speedKnots,
            courseDeg   = data.courseDeg,
            powerW      = data.powerW,
            latDeg      = data.latDeg,
            lonDeg      = data.lonDeg,
            gpsSource   = data.gpsSource.name,
        )
    }
}