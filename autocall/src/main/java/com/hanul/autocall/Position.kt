package com.hanul.autocall

import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper

/**
 * 내 위치 조회 (선우): 운행 중에는 조회하지 않고, 운행이 끝나면 바로 한 번 조회한 뒤 3분마다 조회한다.
 * 권한이 없거나 위치를 못 얻으면 아무것도 하지 않고(기존 동작 그대로) 다음 주기에 다시 시도한다.
 */
class Position(private val context: Context) {
    companion object {
        const val INTERVAL_MS = 3 * 60_000L
        /** 가장 최근에 얻은 위치 (없으면 null). */
        @Volatile var last: Location? = null
            private set

        /** 최근(10분 안)에 얻은 위치만, 없으면 null (오래된 위치는 쓰지 않는다). */
        fun fresh(): Location? = last?.takeIf { System.currentTimeMillis() - it.time < 10 * 60_000L }
    }

    private val main = Handler(Looper.getMainLooper())
    private var active = false
    private var listener: LocationListener? = null
    private val tick = Runnable { poll() }

    /** 조회를 시작한다: 지금 한 번, 이후 3분마다. */
    fun start() {
        if (active) return
        active = true
        main.removeCallbacks(tick)
        main.post(tick)
    }

    /** 조회를 멈춘다 (운행 중). 기다리던 조회도 취소한다. */
    fun stop() {
        active = false
        main.removeCallbacks(tick)
        cancelPending()
    }

    private fun poll() {
        if (!active) return
        query()
        main.postDelayed(tick, INTERVAL_MS)
    }

    private fun cancelPending() {
        val l = listener ?: return
        listener = null
        runCatching { context.getSystemService(LocationManager::class.java).removeUpdates(l) }
    }

    @Suppress("DEPRECATION")
    private fun query() {
        if (context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        cancelPending()
        val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return
        val l = object : LocationListener {
            override fun onLocationChanged(loc: Location) { if (active) last = loc; if (listener === this) listener = null }
        }
        listener = l
        runCatching { lm.requestSingleUpdate(provider, l, Looper.getMainLooper()) }.onFailure { listener = null }
    }
}
