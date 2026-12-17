package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 구간 할인·할증 (선우, 12-11·12-18): 운행 시간이 구간 안이면 기준표 금액에서 할인은 빼고 할증은 더한다.
 * 기본은 줄 없음. 기본요금 이하는 수락은 직접, 기본요금 밑으로는 안 내려감.
 */
class StepDownTest {
    private fun cfg(vararg d: Discount) = Config.defaults().apply { discounts += d }
    private fun v(min: Int, price: Int, c: Config = Config.defaults(), dest: String = "청주시 흥덕구 복대동 1") =
        Judge.judge(null, Call(1.0, min, price, "출발", dest, dest), c, true).verdict

    @Test fun noLinesByDefault() {
        // 줄이 없으면 기준표 그대로: 10분 14,400원
        assertEquals(Verdict.GRAB, v(10, 14400))
        assertEquals(Verdict.SKIP, v(10, 13600))
    }

    @Test fun discountLowersNeed() {
        val c = cfg(Discount(6, 23, 800))
        assertEquals(Verdict.GRAB, v(10, 13600, c))
        assertEquals(Verdict.SKIP, v(10, 13500, c))
        assertEquals(Verdict.GRAB, v(20, 17600, c))
        // 23분 기준 21,600원 (구간 끝 포함) → 20,800원
        assertEquals(Verdict.GRAB, v(23, 20800, c))
        // 24분은 구간 밖이라 기준표 그대로 (21,600원)
        assertEquals(Verdict.SKIP, v(24, 20800, c))
        assertEquals(Verdict.GRAB, v(24, 21600, c))
        // 5분은 구간 밖
        assertEquals(Verdict.SKIP, v(5, 11200, c))
    }

    @Test fun surchargeRaisesNeed() {
        // 27~40분 할증 800원: 30분 기준 26,400원 → 27,200원 이상
        val c = cfg(Discount(27, 40, 800, plus = true))
        assertEquals(Verdict.GRAB, v(30, 27200, c))
        assertEquals(Verdict.SKIP, v(30, 26400, c))
        // 구간 밖(26분)은 기준표 그대로
        assertEquals(Verdict.GRAB, v(26, 23200, c))
        assertEquals(Verdict.GRAB, v(41, 35200, c))
    }

    @Test fun surchargeAndDiscountAdd() {
        // 겹치면 모두 합산: 할인 1,600 + 할증 800 = −800
        val c = cfg(Discount(10, 20, 1600), Discount(15, 20, 800, plus = true))
        assertEquals(-1600, c.bandAdjust(12))
        assertEquals(-800, c.bandAdjust(15))
        assertEquals(0, c.bandAdjust(21))
        assertEquals("10~14분 −1,600원 · 15~20분 −800원", Config.discountPlan(c.discounts).joinToString(" · ") { it.text() })
        // 합이 0이면 줄에서 빠짐: 할인 800 + 할증 800
        val z = cfg(Discount(10, 20, 800), Discount(10, 20, 800, plus = true))
        assertEquals(0, z.bandAdjust(15)); assertEquals(emptyList<Discount>(), Config.discountPlan(z.discounts))
    }

    @Test fun severalZones() {
        // 겹치면 더함 (선우): 6~20분 800원 + 15~20분 800원 → 6~14분 800원, 15~20분 1,600원
        val c = cfg(Discount(6, 20, 800), Discount(15, 20, 800))
        assertEquals(-800, c.bandAdjust(14)); assertEquals(-1600, c.bandAdjust(15))
        assertEquals(-1600, c.bandAdjust(20)); assertEquals(0, c.bandAdjust(21)); assertEquals(0, c.bandAdjust(5))
        assertEquals("6~14분 −800원 · 15~20분 −1,600원", Config.discountPlan(c.discounts).joinToString(" · ") { it.text() })
        // 18분 기준 17,600원 → 16,000원 이상
        assertEquals(Verdict.GRAB, v(18, 16000, c))
        assertEquals(Verdict.SKIP, v(18, 15900, c))
        assertEquals(Verdict.SKIP, v(21, 17600, c))
    }

    @Test fun lineSwitchAndAllSwitch() {
        // 줄마다 적용 체크, 전체 스위치
        val c = cfg(Discount(8, 12, 800, on = false))
        assertEquals(Verdict.SKIP, v(10, 13600, c))
        val d = cfg(Discount(8, 12, 800))
        assertEquals(Verdict.GRAB, v(10, 13600, d))
        d.stepDownOn = false
        assertEquals(Verdict.SKIP, v(10, 13600, d))
    }

    @Test fun noAdjustToRural() {
        // 시외 콜(출발·도착 중 하나라도 군·읍·면·리)은 구간 조정을 쓰지 않는다: 10분 기준 14,400원 그대로
        val c = cfg(Discount(6, 23, 800))
        assertEquals(Verdict.SKIP, v(10, 13600, c, "충북 청주시 흥덕구 오송읍 오송생명1로 1"))
        assertEquals(Verdict.SKIP, v(10, 13600, c, "충북 진천군 덕산읍"))
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(1.0, 10, 13600, "충북 청주시 흥덕구 오송읍", "청주시 흥덕구 복대동 1", "청주시 흥덕구 복대동 1"), c, true).verdict)
        // 할증 줄도 시외 콜에는 안 붙음
        val s = cfg(Discount(6, 23, 800, plus = true))
        assertEquals(Verdict.GRAB, v(10, 14400, s, "충북 진천군 덕산읍").let { if (it == Verdict.OPEN) Verdict.GRAB else it }.let { it })
    }

    @Test fun ruralFareBothWaysNoBand() {
        // 시외 할증 켬(기본 1분당 100원): 10분 14,400 + 1,000 = 15,400원. 양방향 모두 구간 조정 없이 할증만.
        val c = cfg(Discount(6, 23, 800)).apply { ruralFareOn = true }
        fun j(start: String, dest: String, price: Int) = Judge.judge(null, Call(1.0, 10, price, start, dest, dest), c, true).verdict
        val city = "청주시 흥덕구 복대동 1"; val far = "충북 청주시 흥덕구 오송읍 오송생명1로 1"
        assertEquals(Verdict.GRAB, j(city, far, 15_400)); assertEquals(Verdict.SKIP, j(city, far, 15_300))
        assertEquals(Verdict.GRAB, j(far, city, 15_400)); assertEquals(Verdict.SKIP, j(far, city, 15_300))
        // 시내 → 시내는 구간 할인 그대로 (14,400 − 800)
        assertEquals(Verdict.GRAB, j(city, city, 13_600))
    }

    @Test fun ruralFareDefaultAndSetting() {
        val c = Config.defaults().apply { ruralFareOn = true }
        assertEquals(100, c.ruralFare)
        assertEquals(15_400, c.farNeed(10))
        c.ruralFare = 150
        assertEquals(15_900, c.farNeed(10))
        c.ruralFareOn = false
        assertEquals(14_400, c.farNeed(10))
    }

    @Test fun neverBelowBasePrice() {
        // 5분 기준 12,000원에서 800원 할인해도 기본요금(12,000원) 밑으로는 안 내려감
        val c = cfg(Discount(5, 10, 1600))
        assertEquals(12_000, c.cityNeed(5))
        assertEquals(12_800, c.cityNeed(10)) // 14,400 − 1,600
    }

    @Test fun basePriceOrLowerOpens() {
        // 기본요금(12,000원) 이하 콜은 조건이 맞아도 열어 두고 직접 수락
        assertEquals(Verdict.OPEN, v(5, 12000))
        assertEquals(Verdict.OPEN, v(4, 12000))
        assertEquals(Verdict.GRAB, v(4, 12800))
        assertEquals(Verdict.GRAB, v(6, 12800))
    }

    @Test fun dislikeNotAdjusted() {
        // 비선호지역은 따로 판단: 구간 조정 안 함
        val c = cfg(Discount(6, 23, 800)).apply { dislikes += FixedArea(name = "용암동", places = "용암동", price = 20000) }
        assertEquals(Verdict.SKIP, v(10, 13600, c, "청주시 상당구 용암동 1"))
        assertEquals(Verdict.OPEN, v(10, 14400, c, "청주시 상당구 용암동 1"))
        assertEquals(Verdict.GRAB, v(10, 13600, c))
    }

    @Test fun escapeUnchanged() {
        // 탈출모드는 자기 금액 그대로 (10분 12,000 + 5분 × 300 = 13,500원)
        val c = Config.defaults().apply { escapeOn = true }
        assertEquals(Verdict.SKIP, v(10, 13400, c))
    }
}
