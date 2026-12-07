package com.hanul.autocall

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.Locale

/** 지금 위치를 한 번만 받고, 주소와 좌표를 서로 바꾼다. */
object Gps {
    val PERMS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun allowed(c: Context) = PERMS.any { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** 지금 위치 한 번. 못 받으면 null (15초까지 기다림). 메인 스레드에서 부르고, 결과도 메인 스레드. */
    @SuppressLint("MissingPermission")
    fun once(c: Context, done: (Location?) -> Unit) {
        val lm = c.getSystemService(LocationManager::class.java)
        if (lm == null || !allowed(c)) { done(null); return }
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) { done(null); return }
        val main = Handler(Looper.getMainLooper())
        var finished = false
        val listeners = mutableListOf<LocationListener>()
        fun finish(l: Location?) {
            if (finished) return
            finished = true
            listeners.forEach { runCatching { lm.removeUpdates(it) } }
            done(l)
        }
        main.postDelayed({
            // 시간 안에 못 받으면 최근 위치라도 (2분 안의 것만)
            val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                .filter { System.currentTimeMillis() - it.time < 120_000 }.maxByOrNull { it.time }
            finish(last)
        }, 15_000)
        providers.forEach { p ->
            if (Build.VERSION.SDK_INT >= 30) {
                runCatching { lm.getCurrentLocation(p, null, c.mainExecutor) { l -> if (l != null) finish(l) } }
            } else {
                val l = LocationListener { loc -> finish(loc) }
                listeners += l
                @Suppress("DEPRECATION")
                runCatching { lm.requestSingleUpdate(p, l, Looper.getMainLooper()) }
            }
        }
    }

    /** 주소 → 좌표. 오래 걸릴 수 있어 따로 스레드에서. 결과는 메인 스레드. */
    fun find(c: Context, addr: String, done: (Pair<Double, Double>?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val r = runCatching {
                @Suppress("DEPRECATION")
                Geocoder(c, Locale.KOREA).getFromLocationName(addr, 1)?.firstOrNull()?.let { it.latitude to it.longitude }
            }.getOrNull()
            main.post { done(r) }
        }.start()
    }

    /** 좌표 → 주소 글자. 못 찾으면 null. */
    fun name(c: Context, lat: Double, lon: Double, done: (String?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val r = runCatching {
                @Suppress("DEPRECATION")
                Geocoder(c, Locale.KOREA).getFromLocation(lat, lon, 1)?.firstOrNull()?.getAddressLine(0)?.removePrefix("대한민국 ")
            }.getOrNull()
            main.post { done(r) }
        }.start()
    }

    /** 두 좌표 사이 거리 (m). */
    fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(a))
    }
}
