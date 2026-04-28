package com.boatmonitor.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "PhoneGpsProvider"
private const val MIN_TIME_MS   = 1_000L   // 1 s
private const val MIN_DIST_M    = 1f        // 1 m

/** Provides speed (knots) and course (degrees) from the phone's GPS. */
class PhoneGpsProvider(private val context: Context) {

    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val _location = MutableStateFlow<PhoneLocation?>(null)
    val location: StateFlow<PhoneLocation?> = _location.asStateFlow()

    private val listener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            val speedKnots = if (loc.hasSpeed()) loc.speed * 1.94384f else 0f
            val course     = if (loc.hasBearing()) loc.bearing else 0f
            _location.value = PhoneLocation(
                speedKnots = speedKnots,
                courseDeg  = course,
                latDeg     = loc.latitude,
                lonDeg     = loc.longitude,
                accuracyM  = loc.accuracy
            )
            Log.d(TAG, "GPS %.6f,%.6f  speed=%.1f kn  course=%.1f°"
                .format(loc.latitude, loc.longitude, speedKnots, course))
        }
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String)  {}
        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    fun start() {
        try {
            val provider = when {
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER)     -> LocationManager.GPS_PROVIDER
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                else -> { Log.w(TAG, "No location provider available"); return }
            }
            lm.requestLocationUpdates(provider, MIN_TIME_MS, MIN_DIST_M, listener)
            Log.d(TAG, "Started on provider: $provider")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start GPS", e)
        }
    }

    fun stop() {
        try { lm.removeUpdates(listener) } catch (_: Exception) {}
        _location.value = null
        Log.d(TAG, "Stopped")
    }
}

data class PhoneLocation(
    val speedKnots: Float,
    val courseDeg:  Float,
    val latDeg:     Double,
    val lonDeg:     Double,
    val accuracyM:  Float,
)