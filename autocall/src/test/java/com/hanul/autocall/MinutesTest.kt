package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 목록 줄에 '16분'만 따로 있는 경우 (제휴 표시가 없는 콜). */
class MinutesTest {
    private fun t(text: String, l: Int, top: Int, r: Int, b: Int) = Node("app", null, text, text, Box(l, top, r, b), false)

    @Test fun aloneMinutes() {
        val inside = listOf(
            t("1.9km", 20, 925, 135, 970), t("복대동", 20, 978, 130, 1022),
            t("충북 청주 청원구 내덕동", 230, 925, 625, 970), t("16분", 230, 978, 310, 1022),
            t("16,000", 650, 925, 775, 970), t("카드 | 확정", 650, 978, 822, 1022),
        )
        val row = Node("app", null, "", inside.joinToString(" ") { it.text }, Box(0, 885, 857, 1060), true)
        val c = CallReader.list(Snapshot(listOf(row) + inside, setOf("app")), listOf("새로고침")).single()
        assertEquals(16, c.minutes)
        assertEquals(1.9, c.startKm!!, 0.001)
        // 16분 → 16,800원 필요인데 16,000원 → 안 잡음 (한 단계 낮아도 수락을 끈 경우)
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { stepDownOn = false }, false).verdict)
    }

    @Test fun walkMinutesIgnored() {
        assertEquals(null, CallReader.minutes(listOf("도보 1.1km / 약 18분")))
        assertEquals(24, CallReader.minutes(listOf("도보 1.1km / 약 18분", "약 24분 운행")))
        assertEquals(11, CallReader.minutes(listOf("콜받도착 | 11분")))
    }

    @Test fun hoursToMinutes() {
        assertEquals(80, CallReader.minutes(listOf("약 1시간 20분 운행")))
        assertEquals(60, CallReader.minutes(listOf("1시간 운행")))
        assertEquals(65, CallReader.minutes(listOf("콜받도착 | 1시간 5분")))
        assertEquals(90, CallReader.minutes(listOf("1시간 30분")))
        // 예약콜 표시('2시간 후')는 운행 시간이 아니다.
        assertEquals(null, CallReader.minutes(listOf("예약 | 2시간 후")))
    }
}
