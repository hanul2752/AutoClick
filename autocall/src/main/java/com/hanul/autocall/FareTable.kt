package com.hanul.autocall

/**
 * 기준표 (선우 12-18): 운행 시간별 수락 기준 금액. 구간 할인·할증, 시외 할증은 이 금액에 더하고 뺀다.
 *  - 5~22분: 기본 12,000원 + 5분 뒤 2분마다 800원 (올림)
 *  - 23~26분: 카카오 대리 요금표 × 90%를 800원 단위로 내림
 *  - 27분부터: 26분 금액에서 1분마다 800원씩 (40분 넘어도 같은 규칙)
 * 카카오 요금표는 12~40분만 있다 (5~11분·41분 이후는 확인된 값 없음).
 */
object FareTable {
    private const val START = 12_000
    private const val STEP = 800
    private const val RATIO_FROM = 23
    private const val PER_MINUTE_FROM = 27

    /** 카카오 대리 요금표 (분 → 원). 선우가 올린 표 12~40분. */
    private val KAKAO = intArrayOf(
        16_000, 16_800, 17_200, 18_000, 18_800, 19_200, 20_000, 20_000, 21_600, 22_400, // 12~21분
        23_200, 24_000, 24_800, 25_600, 26_400, 32_000, 33_000, 34_000, 35_000, 36_000, // 22~31분
        37_000, 38_000, 39_000, 40_000, 42_000, 44_000, 46_000, 48_000, 50_000,          // 32~40분
    )

    /** 카카오 요금표 값. 표에 없는 분(11분 이하·41분 이상)은 null. */
    fun kakao(minutes: Int): Int? = KAKAO.getOrNull(minutes - 12).takeIf { minutes >= 12 }

    /** 운행 [minutes]분 콜의 기준 금액. */
    fun base(minutes: Int): Int = when {
        minutes <= 5 -> START
        minutes < RATIO_FROM -> START + STEP * ((minutes - 5 + 1) / 2)
        minutes < PER_MINUTE_FROM -> kakao(minutes)!! * 9 / 10 / STEP * STEP
        else -> base(PER_MINUTE_FROM - 1) + (minutes - (PER_MINUTE_FROM - 1)) * STEP
    }
}
