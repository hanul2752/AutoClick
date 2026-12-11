package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 할인 구간 (선우, 12-11): 운행 6~23분(기본)이면 800원(기본) 싸도 수락. 기본요금 이하는 수락은 직접. */
class StepDownTest {
    private fun v(min: Int, price: Int, c: Config = Config.defaults(), dest: String = "청주시 흥덕구 복대동 1") =
        Judge.judge(null, Call(1.0, min, price, "출발", dest, dest), c, true).verdict

    @Test fun oneStepLower() {
        // 운행 10분 계산 14,400원 → 13,600원 이상 수락
        assertEquals(Verdict.GRAB, v(10, 13600))
        assertEquals(Verdict.SKIP, v(10, 13500))
        // 운행 20분 계산 18,400원 → 17,600원
        assertEquals(Verdict.GRAB, v(20, 17600))
        // 운행 23분 계산 19,200원 (구간 끝 포함) → 18,400원
        assertEquals(Verdict.GRAB, v(23, 18400))
        // 운행 24분 계산 20,000원 → 구간 밖이라 그대로
        assertEquals(Verdict.SKIP, v(24, 19200))
        assertEquals(Verdict.GRAB, v(24, 20000))
        // 운행 5분 → 구간 밖 (기본요금 그대로)
        assertEquals(Verdict.SKIP, v(5, 11200))
    }

    @Test fun noDiscountToRural() {
        // 시외 할증이 붙는 콜(출발·도착 중 하나라도 군·읍·면·리)은 할인 구간을 쓰지 않는다 (선우 12-11): 10분 계산 14,400원 그대로
        assertEquals(Verdict.SKIP, v(10, 13600, dest = "충북 청주시 흥덕구 오송읍 오송생명1로 1"))
        assertEquals(Verdict.SKIP, v(10, 13600, dest = "충북 진천군 덕산읍"))
        // 시외에서 시내로 들어오는 콜도 (시외 할증과 같은 조건)
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(1.0, 10, 13600, "충북 청주시 흥덕구 오송읍", "청주시 흥덕구 복대동 1", "청주시 흥덕구 복대동 1"), Config.defaults(), true).verdict)
    }

    @Test fun ruralFareBothWaysNoDiscount() {
        // 시외 할증 켬: 10분 14,400 + 할증 10×150 = 15,900원. 양방향 모두 할인 없이 할증만.
        val c = Config.defaults().apply { ruralFareOn = true }
        fun j(start: String, dest: String, price: Int) = Judge.judge(null, Call(1.0, 10, price, start, dest, dest), c, true).verdict
        val city = "청주시 흥덕구 복대동 1"; val far = "충북 청주시 흥덕구 오송읍 오송생명1로 1"
        // 나가는 콜 (금액은 통과, 군·읍·면 2만원 미만이라 열어 두고 직접)
        assertEquals(Verdict.OPEN, j(city, far, 15_900))
        assertEquals(Verdict.SKIP, j(city, far, 15_800))
        // 들어오는 콜
        assertEquals(Verdict.GRAB, j(far, city, 15_900))
        assertEquals(Verdict.SKIP, j(far, city, 15_800))
        // 시내 → 시내는 할인 그대로 (14,400 - 800)
        assertEquals(Verdict.GRAB, j(city, city, 13_600))
    }

    @Test fun rangeAndOff() {
        val c = Config.defaults().apply { discounts.clear(); discounts += Discount(8, 12, 800) }
        assertEquals(Verdict.GRAB, v(10, 13600, c))
        // 14분 → 구간 밖이라 낮춰 주지 않음 (계산 16,000원)
        assertEquals(Verdict.SKIP, v(14, 15200, c))
        // 6분 → 구간 밖 (계산 12,800원)
        assertEquals(Verdict.SKIP, v(6, 12000, c))
        assertEquals(Verdict.SKIP, v(10, 13600, Config.defaults().apply { stepDownOn = false }))
    }

    @Test fun customPrice() {
        // 할인 금액 1,600원, 구간 6~30분: 30분 계산 22,400원 → 20,800원 이상
        val c = Config.defaults().apply { discounts.clear(); discounts += Discount(6, 30, 1600) }
        assertEquals(Verdict.GRAB, v(30, 20800, c))
        assertEquals(Verdict.SKIP, v(30, 20700, c))
        assertEquals(Verdict.GRAB, v(10, 12800, c))
    }

    @Test fun severalZones() {
        // 겹치면 더함 (선우): 6~20분 800원 + 15~20분 800원 → 6~14분 800원, 15~20분 1,600원
        val c = Config.defaults().apply { discounts.clear(); discounts += Discount(6, 20, 800); discounts += Discount(15, 20, 800) }
        assertEquals(800, c.stepDown(14))
        assertEquals(1600, c.stepDown(15))
        assertEquals(1600, c.stepDown(20))
        assertEquals(0, c.stepDown(21))
        assertEquals(0, c.stepDown(5))
        assertEquals("6~14분 800원 · 15~20분 1,600원", Config.discountPlan(c.discounts).joinToString(" · ") { it.text() })
        // 18분 계산 17,600원 → 16,000원 이상
        assertEquals(Verdict.GRAB, v(18, 16000, c))
        assertEquals(Verdict.SKIP, v(18, 15900, c))
        assertEquals(Verdict.SKIP, v(21, 17600, c))
    }

    @Test fun basePriceOrLowerOpens() {
        // 운행 6분 계산 12,800원 → 800원 할인하면 12,000원이지만 기본요금 이하라 열어 두기
        assertEquals(Verdict.OPEN, v(6, 12000))
        assertEquals(Verdict.OPEN, v(4, 12000))
        assertEquals(Verdict.GRAB, v(4, 12800))
    }

    @Test fun dislikeNotLowered() {
        // 비선호지역은 따로 판단: 할인 안 함
        val c = Config.defaults().apply { dislikes += FixedArea(name = "용암동", places = "용암동", price = 20000) }
        assertEquals(Verdict.SKIP, v(10, 13600, c, "청주시 상당구 용암동 1"))
        assertEquals(Verdict.OPEN, v(10, 14400, c, "청주시 상당구 용암동 1"))
        assertEquals(Verdict.GRAB, v(10, 13600, c))
    }

    @Test fun withUpFare() {
        // 업단가: 운행 10분 14,400 + 1,500 = 15,900원 → 15,100원 이상
        val c = Config.defaults().apply { upOn = true }
        assertEquals(Verdict.GRAB, v(10, 15100, c))
        assertEquals(Verdict.SKIP, v(10, 15000, c))
    }

    @Test fun escapeUnchanged() {
        // 탈출모드는 자기 금액 그대로 (10분 12,000 + 5분 × 300 = 13,500원)
        val c = Config.defaults().apply { escapeOn = true }
        assertEquals(Verdict.SKIP, v(10, 13400, c))
    }
}
