package com.hanul.autocall

/**
 * 지도 칸 (약 250m, 2.3.0부터. 예전 500m 칸 하나 = 지금 4칸). 위도·경도를 일정한 간격으로 나눈 칸이고, 칸 이름은 "줄:칸" (assets/grid.html과 같은 셈).
 * 칠한 칸 = 가는 곳.
 */
object Grid {
    const val LAT0 = 36.0
    const val LON0 = 126.5
    /** 250m ≈ 위도 0.00225°, 경도(북위 36.6°) 0.0028°. */
    const val DLAT = 0.00225
    const val DLON = 0.0028

    fun id(lat: Double, lon: Double): String =
        "${Math.floor((lat - LAT0) / DLAT).toInt()}:${Math.floor((lon - LON0) / DLON).toInt()}"

    /** 예전 500m 칸 "줄:칸" → 지금 250m 칸 4개. */
    fun split(old: String): List<String> {
        val (r, c) = old.split(':').map { it.trim().toInt() }
        return listOf("${2 * r}:${2 * c}", "${2 * r}:${2 * c + 1}", "${2 * r + 1}:${2 * c}", "${2 * r + 1}:${2 * c + 1}")
    }
}
