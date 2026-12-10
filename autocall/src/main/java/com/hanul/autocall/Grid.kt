package com.hanul.autocall

/**
 * 지도 칸 (약 500m). 위도·경도를 일정한 간격으로 나눈 칸이고, 칸 이름은 "줄:칸" (assets/grid.html과 같은 셈).
 * 칠한 칸 = 가는 곳.
 */
object Grid {
    const val LAT0 = 36.0
    const val LON0 = 126.5
    /** 500m ≈ 위도 0.0045°, 경도(북위 36.6°) 0.0056°. */
    const val DLAT = 0.0045
    const val DLON = 0.0056

    fun id(lat: Double, lon: Double): String =
        "${Math.floor((lat - LAT0) / DLAT).toInt()}:${Math.floor((lon - LON0) / DLON).toInt()}"
}
