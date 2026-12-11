package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 업단가: 최소 수락 요금(운행 시간)에 더함. 고정 금액 지역은 빼고. */
class UpPriceTest {
    private fun cfg(on: Boolean) = Config.defaults().apply { upOn = on }
    private fun v(c: Config, dest: String, price: Int, min: Int = 20, extra: String = "") =
        Judge.judge(null, Call(1.0, min, price, "출발", dest, "$dest $extra"), c, true).verdict

    @Test fun timeFare() {
        // 운행 20분 → 최소 수락 요금 18,400원(5분 12,000 + 2분마다 800) + 업단가 20분 × 150 = 3,000원
        val c = cfg(true).apply { stepDownOn = false }
        val need = c.needPrice(20)!!
        assertEquals(18_400, need)
        assertEquals(Verdict.SKIP, v(c, "청주시흥덕구 복대동", need + 2_999))
        assertEquals(Verdict.GRAB, v(c, "청주시흥덕구 복대동", need + 3_000))
        // 6~23분은 한 단계(800원) 낮아도 수락
        c.stepDownOn = true
        assertEquals(Verdict.SKIP, v(c, "청주시흥덕구 복대동", need + 2_199))
        assertEquals(Verdict.GRAB, v(c, "청주시흥덕구 복대동", need + 2_200))
    }

    @Test fun stepInSeconds() {
        // 그 뒤 시간을 초로: 90초(1.5분)마다 800원 → 운행 8분 = 12,000 + 800×2 = 13,600원
        val c = Config.defaults().apply { stepMinutes = 90 / 60.0 }
        assertEquals(13_600, c.needPrice(8))
        assertEquals(12_800, c.needPrice(6))
    }

    @Test fun fixedAreaNotAdded() {
        val c = cfg(true).apply { fixedAreas += FixedArea(name = "세종", places = "세종시", price = 30000) }
        assertEquals(Verdict.GRAB, v(c, "세종 조치원읍", 30000, min = 60))
    }

    @Test fun perMinute() {
        val c = cfg(true)
        assertEquals(2_250, c.upFor(15))
        assertEquals(0, c.upFor(null))
        assertEquals(0, cfg(false).upFor(15))
    }
}
