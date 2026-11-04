package com.example.bns_ride

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.SystemClock
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private var pending: MethodChannel.Result? = null

    override fun configureFlutterEngine(engine: FlutterEngine) {
        super.configureFlutterEngine(engine)
        MethodChannel(engine.dartExecutor.binaryMessenger, "bns/meeting-point").setMethodCallHandler { call, result ->
            if (call.method != "locate") result.notImplemented()
            else if (pending != null) result.error("busy", "Location request in progress", null)
            else if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) locate(result)
            else {
                pending = result
                requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 710)
            }
        }
    }
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(code, permissions, grants)
        if (code == 710) {
            val result = pending ?: return
            pending = null
            if (grants.firstOrNull() == PackageManager.PERMISSION_GRANTED) locate(result)
            else result.success(null)
        }
    }
    private fun locate(result: MethodChannel.Result) {
        val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val point = manager.getProviders(true).mapNotNull { provider ->
            try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
        }.filter { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 300_000_000_000L }
            .maxByOrNull { it.elapsedRealtimeNanos }
        result.success(point?.let { listOf(it.latitude, it.longitude) })
    }
}
