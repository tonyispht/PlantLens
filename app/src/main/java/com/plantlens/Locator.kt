package com.plantlens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.util.Log

/** A rough position from the phone's own location providers. No Google services, no network use by us. */
class Locator(private val context: Context, private val onFix: () -> Unit) {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val prefs = context.getSharedPreferences("where", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) { prefs.edit().putBoolean("enabled", v).apply(); if (v) start() else stop() }

    /** Latitude to longitude; remembered between runs because a first GPS fix can be slow. */
    val position: Pair<Double, Double>?
        get() = if (!enabled || !prefs.contains("lat")) null
        else prefs.getFloat("lat", 0f).toDouble() to prefs.getFloat("lng", 0f).toDouble()

    val allowed get() = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) { take(location); stop() }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("needed on Android 10")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private fun take(l: Location) {
        prefs.edit().putFloat("lat", l.latitude.toFloat()).putFloat("lng", l.longitude.toFloat()).apply()
        onFix()
    }

    fun start() {
        if (!enabled || !allowed) return
        stop()
        val providers = try { manager.getProviders(true) } catch (e: Exception) { return }
        var newest: Location? = null
        for (p in providers) {
            try {
                val last = manager.getLastKnownLocation(p)
                if (last != null && last.time > (newest?.time ?: 0L)) newest = last
            } catch (e: SecurityException) { Log.d("PlantLens", "no last fix from $p") }
        }
        newest?.let { take(it) }
        for (p in providers) {
            if (p == LocationManager.PASSIVE_PROVIDER) continue
            try { manager.requestLocationUpdates(p, 5000L, 0f, listener, Looper.getMainLooper()) }
            catch (e: Exception) { Log.d("PlantLens", "cannot use $p: $e") }
        }
    }

    fun stop() { manager.removeUpdates(listener) }
}
