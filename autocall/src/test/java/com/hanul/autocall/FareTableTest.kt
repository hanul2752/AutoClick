package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 기준표 (선우 12-18): 5~22분 현행 계산, 23~26분 카카오×90% 내림, 27분부터 1분마다 +800. 요금표 보기는 판정과 같은 함수. */
class FareTableTest {
    @Test fun baseTable() {
        val c = Config.defaults()
        // 5~22분: 12,000원 + 5분 뒤 2분마다 800원 (올림)
        assertEquals(12_000, c.needPrice(5))
        assertEquals(12_800, c.needPrice(6)); assertEquals(12_800, c.needPrice(7))
        assertEquals(13_600, c.needPrice(8)); assertEquals(13_600, c.needPrice(9))
        assertEquals(15_200, c.needPrice(12)); assertEquals(16_000, c.needPrice(15))
        assertEquals(19_200, c.needPrice(22))
        // 23~26분: 카카오 요금표 × 90%를 800원 단위로 내림
        assertEquals(21_600, c.needPrice(23)); assertEquals(21_600, c.needPrice(24))
        assertEquals(22_400, c.needPrice(25)); assertEquals(23_200, c.needPrice(26))
        // 27분부터 1분마다 +800 (40분 넘어도)
        assertEquals(24_000, c.needPrice(27)); assertEquals(26_400, c.needPrice(30))
        assertEquals(30_400, c.needPrice(35)); assertEquals(34_400, c.needPrice(40))
        assertEquals(38_400, c.needPrice(45)); assertEquals(50_400, c.needPrice(60))
        assertNull(c.needPrice(null))
    }

    @Test fun allMultiplesOf800() {
        for (m in 5..120) assertEquals("$m 분", 0, FareTable.base(m) % 800)
    }

    @Test fun neverGoesDown() {
        for (m in 6..120) assertEquals("$m 분", true, FareTable.base(m) >= FareTable.base(m - 1))
    }

    @Test fun kakaoValues() {
        assertNull(FareTable.kakao(11)); assertNull(FareTable.kakao(41))
        assertEquals(16_000, FareTable.kakao(12)); assertEquals(26_400, FareTable.kakao(26))
        assertEquals(32_000, FareTable.kakao(27)); assertEquals(50_000, FareTable.kakao(40))
        // 23~26분은 카카오의 약 90%
        for (m in 23..26) {
            val r = FareTable.base(m) * 100.0 / FareTable.kakao(m)!!
            assertEquals("$m 분 $r", true, r in 85.0..90.0)
        }
    }

    @Test fun defaultTable() {
        val t = Config.defaults().fareTable()
        assertEquals(5, t.first().minutes); assertEquals(60, t.last().minutes)
        assertEquals(12_000, t.first { it.minutes == 5 }.fare)
        assertEquals(0, t.first { it.minutes == 5 }.adjust)
        assertEquals(50_400, t.first { it.minutes == 60 }.fare)
        assertNull(t.first().ruralFare)
    }

    @Test fun sameAsJudgeFormula() {
        val c = Config.defaults().apply {
            ruralFareOn = true
            discounts += Discount(6, 15, 800)
            discounts += Discount(27, 40, 800, plus = true)
        }
        c.fareTable().forEach { r ->
            assertEquals(c.cityNeed(r.minutes), r.fare)
            assertEquals(c.needPrice(r.minutes)!! + c.bandAdjust(r.minutes), r.fare)
            assertEquals(c.needPrice(r.minutes)!! + c.ruralFare * r.minutes, r.ruralFare)
        }
    }

    @Test fun examplesUseNewTable() {
        val c = Config.defaults()
        val ex = c.fareExamples()
        assertEquals("5분: 기준 12,000원 = 12,000원 이상", ex[0])
        assertEquals("10분: 기준 14,400원 = 14,400원 이상", ex[1])
        assertEquals("20분: 기준 18,400원 = 18,400원 이상", ex[3])
    }
}
