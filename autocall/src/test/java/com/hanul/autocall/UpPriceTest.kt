package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 업단가: 최소 수락 요금(운행 시간)에 더함. 고정 금액 지역은 빼고. */
class UpPriceTest {
    private fun cfg(up: Int) = Config.defaults().apply {
        upOn = up > 0; upTiers.forEach { it.price = up }
    }
    private fun v(c: Config, dest: String, price: Int, min: Int = 20, extra: String = "") =
        Judge.judge(null, Call(1.0, min, price, "출발", dest, "$dest $extra"), c, true).verdict

    @Test fun timeFare() {
        // 운행 20분 → 최소 수락 요금 18,400원(5분 12,000 + 2분마다 800) + 업단가 800원
        val c = cfg(800)
        val need = c.needPrice(20)!!
        assertEquals(18_400, need)
        assertEquals(Verdict.SKIP, v(c, "청주시흥덕구 복대동", need))
        assertEquals(Verdict.GRAB, v(c, "청주시흥덕구 복대동", need + 800))
    }

    @Test fun stepInSeconds() {
        // 그 뒤 시간을 초로: 90초(1.5분)마다 800원 → 운행 8분 = 12,000 + 800×2 = 13,600원
        val c = Config.defaults().apply { stepMinutes = 90 / 60.0 }
        assertEquals(13_600, c.needPrice(8))
        assertEquals(12_800, c.needPrice(6))
    }

    @Test fun fixedAreaNotAdded() {
        val c = cfg(800).apply { fixedAreas += FixedArea(name = "세종", places = "세종시", price = 30000) }
        assertEquals(Verdict.GRAB, v(c, "세종 조치원읍", 30000, min = 60))
    }

    @Test fun tiersByMinutes() {
        val c = cfg(0).apply {
            upOn = true
            upTiers[0].apply { maxMinutes = 20; price = 500 }
            upTiers[1].apply { maxMinutes = 40; price = 800 }
            upTiers[2].apply { price = 1000 }
        }
        assertEquals(500, c.upFor(20))
        assertEquals(800, c.upFor(21))
        assertEquals(800, c.upFor(40))
        assertEquals(1000, c.upFor(41))
        assertEquals(1000, c.upFor(null))
        c.upTiers[1].enabled = false
        assertEquals(0, c.upFor(30))
        c.upOn = false
        assertEquals(0, c.upFor(10))
        // 판정: 20분 콜은 1단계(+500)
        c.upOn = true
        assertEquals(Verdict.SKIP, v(c, "청주시흥덕구 가경동", 18_800, min = 20))
        assertEquals(Verdict.GRAB, v(c, "청주시흥덕구 가경동", 18_900, min = 20))
    }

    @Test fun moreTiers() {
        val c = cfg(0).apply {
            upOn = true
            upTiers[0].apply { maxMinutes = 20; price = 500 }
            upTiers[1].apply { maxMinutes = 40; price = 800 }
            upTiers[2].apply { maxMinutes = 60; price = 1000 }
            upTiers += UpTier(true, 80, 1200)
            upTiers += UpTier(true, 0, 1500)
        }
        assertEquals(1000, c.upFor(60))
        assertEquals(1200, c.upFor(61))
        assertEquals(1200, c.upFor(80))
        assertEquals(1500, c.upFor(81))
        assertEquals(5, c.upStep(200))
        assertEquals(1500, c.upFor(null))
    }
}
