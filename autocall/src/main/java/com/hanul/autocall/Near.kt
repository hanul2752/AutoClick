package com.hanul.autocall

import android.content.Context

/**
 * 인접동 규칙 (선우 12-17, 22번): 내 위치 근처로 가는 콜.
 * 내 위치는 폰의 마지막 위치(분 단위로 갱신)에서 동·리를 알아 두고, 콜 판정에서는 저장된 것만 본다 (판정이 늦어지지 않게).
 * 근처 = 내가 있는 동, 맞닿은 동, 또는 (운행 시간 [Config.nearMin]분 이내인 콜은) 직선거리 × 도로 비율이 반경 안.
 */
object Near {
    class Here(val lat: Double, val lon: Double, val cell: String, val dong: CellBook.Dong?, val at: Long)

    @Volatile var here: Here? = null
    private var lastRefresh = 0L
    /** 위치가 이 시간(ms)보다 오래됐으면 모르는 것으로 본다. */
    private const val STALE_MS = 15 * 60_000L
    private const val REFRESH_MS = 3 * 60_000L

    /** 3분에 한 번만: 폰이 가진 마지막 위치로 내 위치(칸·동)를 갱신. 권한이 없거나 못 읽으면 그대로. */
    fun refresh(context: Context, now: Long, cfg: Config) {
        if (cfg.nearPrice <= 0 || now - lastRefresh < REFRESH_MS) return
        lastRefresh = now
        runCatching {
            if (context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
            val lm = context.getSystemService(android.location.LocationManager::class.java)
            val loc = lm.getProviders(true).mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } ?: return
            if (System.currentTimeMillis() - loc.time > STALE_MS) return
            set(CellBook.table(context), loc.latitude, loc.longitude, System.currentTimeMillis())
        }
    }

    fun set(t: CellBook.Table, lat: Double, lon: Double, at: Long) {
        val cell = Grid.id(lat, lon)
        here = Here(lat, lon, cell, t.owner[cell], at)
    }

    /** 두 점의 직선거리(km). */
    fun km(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1); val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2).let { it * it } + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(a))
    }

    /** 도착지가 내 위치 근처면 그 설명(기록용), 아니면 null. 규칙이 꺼져 있거나 내 위치·도착지 칸을 모르면 null. */
    fun reason(context: Context?, dest: String, minutes: Int?, cfg: Config, now: Long = System.currentTimeMillis()): String? {
        if (cfg.nearPrice <= 0) return null
        val me = here?.takeIf { now - it.at <= STALE_MS } ?: return null
        val spot = CellBook.spot(context, dest) ?: return null
        val t = CellBook.table(context)
        val mine = me.dong
        val theirs = spot.dong
        if (mine != null && theirs != null) {
            if (theirs === mine || (theirs.sigungu == mine.sigungu && theirs.name == mine.name)) return "내가 있는 '${mine.name}'"
            if (t.adjacentOf(mine).any { it === theirs || (it.sigungu == theirs.sigungu && it.name == theirs.name) }) return "내 위치 '${mine.name}'과 맞닿은 '${theirs.name}'"
        }
        // 어림 거리: 직선 × 도로 비율, 운행 시간이 [Config.nearMin]분 이내인 콜만.
        if (cfg.nearRatio > 0 && cfg.nearKm > 0 && minutes != null && minutes <= cfg.nearMin) {
            val (lat, lon) = CellBook.center(spot.cell)
            val straight = km(me.lat, me.lon, lat, lon)
            val road = straight * cfg.nearRatio
            if (road <= cfg.nearKm) return "어림 %.1fkm(직선 %.1fkm × %s) ≤ %skm".format(road, straight, Text.km(cfg.nearRatio), Text.km(cfg.nearKm))
        }
        return null
    }
}
