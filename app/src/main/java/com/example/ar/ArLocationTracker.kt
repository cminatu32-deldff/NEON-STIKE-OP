package com.example.ar

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import com.example.model.GeoMath
import kotlin.math.sqrt

/**
 * Accuracy-weighted real-world GPS + Network + Passive location tracker.
 * Filters indoor drift while smoothly applying real-world outdoor/yard displacements.
 */
class ArLocationTracker(
    context: Context,
    private val onWorldDelta: (eastMeters: Float, southMeters: Float, accuracyM: Float, speedMps: Float, stepM: Float) -> Unit
) : LocationListener {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private var lastLat: Double? = null
    private var lastLng: Double? = null
    private var lastTimeMs: Long = 0L
    private var running = false

    @Volatile
    var lastAccuracyM: Float = -1f
        private set

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        return try {
            val hasGps = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
            val hasNet = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            val hasPassive = runCatching {
                locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER)
            }.getOrDefault(false)
            if (!hasGps && !hasNet && !hasPassive) return false

            val mainLooper = Looper.getMainLooper()
            var seeded: Location? = null
            if (hasGps) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 200L, 0.15f, this, mainLooper)
                seeded = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            }
            if (hasNet) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 450L, 0.4f, this, mainLooper)
                if (seeded == null) seeded = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            }
            if (hasPassive) {
                runCatching {
                    locationManager.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 450L, 0.4f, this, mainLooper)
                    if (seeded == null) seeded = locationManager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                }
            }
            seeded?.let {
                val acc = if (it.hasAccuracy()) it.accuracy else -1f
                if (acc > 0f) lastAccuracyM = acc
                lastLat = it.latitude
                lastLng = it.longitude
                lastTimeMs = System.currentTimeMillis()
                onWorldDelta(0f, 0f, acc, 0f, 0f)
            }
            running = true
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    fun stop() {
        if (!running) return
        try {
            locationManager.removeUpdates(this)
        } catch (_: Throwable) {
        }
        running = false
        lastLat = null
        lastLng = null
        lastTimeMs = 0L
    }

    override fun onLocationChanged(location: Location) {
        val acc = if (location.hasAccuracy()) location.accuracy else 99f
        lastAccuracyM = acc
        if (acc > 65f) {
            onWorldDelta(0f, 0f, acc, 0f, 0f)
            return
        }

        val nowMs = System.currentTimeMillis()
        val prevLat = lastLat
        val prevLng = lastLng
        val prevTime = lastTimeMs

        // Smooth Kalman-like blending toward higher-accuracy fixes
        val blendWeight = (1f / (1f + acc * 0.08f)).coerceIn(0.28f, 0.92f)
        val newLat = if (prevLat != null && acc > 6f) prevLat + (location.latitude - prevLat) * blendWeight else location.latitude
        val newLng = if (prevLng != null && acc > 6f) prevLng + (location.longitude - prevLng) * blendWeight else location.longitude
        lastLat = newLat
        lastLng = newLng
        lastTimeMs = nowMs

        if (prevLat != null && prevLng != null && acc <= 28f) {
            val (dx, dz) = GeoMath.metersOffset(prevLat, prevLng, newLat, newLng)
            val step = sqrt(dx * dx + dz * dz)
            val dtSec = ((nowMs - prevTime) / 1000f).coerceAtLeast(0.18f)
            val speed = if (location.hasSpeed() && location.speed > 0.1f) location.speed else (step / dtSec)
            // Ignore static GPS jitter (<0.28m) and impossible teleports (>16m)
            if (step in 0.28f..16f) {
                onWorldDelta(dx, dz, acc, speed.coerceIn(0f, 12f), step)
            } else {
                onWorldDelta(0f, 0f, acc, 0f, 0f)
            }
        } else {
            onWorldDelta(0f, 0f, acc, 0f, 0f)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    override fun onProviderEnabled(provider: String) = Unit
    override fun onProviderDisabled(provider: String) = Unit
}
