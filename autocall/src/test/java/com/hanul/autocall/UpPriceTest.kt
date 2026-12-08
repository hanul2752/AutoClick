package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 업단가: 금액 지도·운행 시간 금액에 더함. 고정 금액 지역은 빼고. */
class UpPriceTest {
    private fun cfg(up: Int) = Config.defaults().apply {
        spots.clear(); spots += Spot("율량동").apply { prices["흥덕구 가경동"] = 16800 }; here = "율량동"
        upOn = up > 0; upTiers.forEach { it.price = up }
    }
    private fun v(c: Config, dest: String, price: Int, min: Int = 20, extra: String = "") =
        Judge.judge(null, Call(1.0, min, price, "출발", dest, "$dest $extra"), c, true).verdict

    @Test fun priceMap() {
        assertEquals(Verdict.GRAB, v(cfg(0), "청주시흥덕구 가경동", 16800))
        assertEquals(Verdict.SKIP, v(cfg(800), "청주시흥덕구 가경동", 16800))
        assertEquals(Verdict.GRAB, v(cfg(800), "청주시흥덕구 가경동", 17600))
    }

    @Test fun timeFare() {
        // 대표지역 외: 운행 20분 → 시간별 금액 + 800
        val c = cfg(800).apply { here = "" }
        val need = c.needPrice(20)!!
        assertEquals(Verdict.SKIP, v(c, "청주시흥덕구 복대동", need))
        assertEquals(Verdict.GRAB, v(c, "청주시흥덕구 복대동", need + 800))
    }

    @Test fun stacksWithAffiliate() {
        val c = cfg(800).apply { affiliateOn = true; affiliateExtra = 2000 }
        assertEquals(Verdict.SKIP, v(c, "청주시흥덕구 가경동", 19500, extra = "제휴"))
        assertEquals(Verdict.GRAB, v(c, "청주시흥덕구 가경동", 19600, extra = "제휴"))
    }

    @Test fun fixedAreaNotAdded() {
        val c = cfg(800).apply { fixedAreas += FixedArea(name = "세종", places = "세종시", price = 30000) }
        assertEquals(Verdict.GRAB, v(c, "세종 조치원읍", 30000))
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
        assertEquals(Verdict.SKIP, v(c, "청주시흥덕구 가경동", 17200, min = 20))
        assertEquals(Verdict.GRAB, v(c, "청주시흥덕구 가경동", 17300, min = 20))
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
        // 저장했다 다시 읽어도 5단계 그대로
        val back = Config.fromJson(c.toJson())
        assertEquals(5, back.upTiers.size)
        assertEquals(1500, back.upFor(81))
    }
}
