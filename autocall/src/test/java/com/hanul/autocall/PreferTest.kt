package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 선호도착지 추가 거리 (선우, 12-11): 최대 거리 + 0.5km, 금액은 보통 콜과 같음. */
class PreferTest {
    private val dest = "청주시 흥덕구 복대동 1"
    private fun v(km: Double, min: Int, price: Int, c: Config, d: String = dest) =
        Judge.judge(null, Call(km, min, price, "출발", d, d), c, true).verdict

    private fun cfg() = Config.defaults().apply { maxStartKm = 3.0; preferred = "복대동"; preferKm = 0.5 }

    @Test fun distance() {
        // 선호도착지는 3.5km까지, 아니면 3km까지
        assertEquals(Verdict.GRAB, v(3.4, 10, 14_400, cfg()))
        assertEquals(Verdict.SKIP, v(3.6, 10, 14_400, cfg()))
        assertEquals(Verdict.SKIP, v(3.4, 10, 14_400, cfg(), "청주시 상당구 용암동 1"))
        // 비우면 예전처럼 3km
        assertEquals(Verdict.SKIP, v(3.4, 10, 14_400, cfg().apply { preferKm = 0.0 }))
    }

    @Test fun priceSameAsOthers() {
        // 선호도착지는 구간 할인·할증을 적용하지 않음(할인 요금과 겹치지 않게): 18,400원 미만은 창만
        val c = cfg().apply { discounts += Discount(6, 23, 800) }
        assertEquals(Verdict.OPEN, v(3.4, 20, 17_600, c))
        // 선호도착지 할인 요금이 없으면 구간 할인만 적용: 17,500원은 창만
        assertEquals(Verdict.GRAB, v(3.4, 20, 18_400, c))
        // 구간 할증도 선호도착지에는 더하지 않음
        assertEquals(Verdict.GRAB, v(3.4, 20, 18_400, cfg().apply { discounts += Discount(6, 23, 800, plus = true) }))
        assertEquals(Verdict.GRAB, v(3.4, 20, 18_400, cfg()))
        assertEquals(Verdict.OPEN, v(3.4, 20, 17_600, cfg()))
        // 선호도착지가 아니면 기준 금액 미만은 잡지 않음
        assertEquals(Verdict.SKIP, v(2.0, 20, 17_600, cfg(), "청주시 상당구 용암동 1"))
        // 기본요금 이하는 선호도착지여도 자동수락하지 않고 창만 (예전 기준 그대로)
        assertEquals(Verdict.OPEN, v(3.4, 20, 12_000, cfg()))
        // 최대 출발지 거리 + 추가 거리를 넘으면 금액이 높아도 안 잡음
        assertEquals(Verdict.SKIP, v(3.6, 20, 30_000, cfg()))
    }

    @Test fun discount() {
        // 선호도착지 할인 요금 (선우 12-18): 운행 20분 기준 18,400원, 할인 800원 → 17,600원부터 자동 수락
        val c = cfg().apply { preferDiscount = 800 }
        assertEquals(Verdict.GRAB, v(3.4, 20, 17_600, c))
        assertEquals(Verdict.OPEN, v(3.4, 20, 17_500, c))
        // 선우 12-19: 기준 16,000원(14분), 할인 요금 800원 → 15,200원은 자동수락, 14,400원은 창만
        val d = cfg().apply { preferDiscount = 800 }
        assertEquals(16_000, FareTable.base(14))
        assertEquals(Verdict.GRAB, v(3.4, 14, 15_200, d))
        assertEquals(Verdict.OPEN, v(3.4, 14, 15_100, d))
        assertEquals(Verdict.OPEN, v(3.4, 14, 14_400, d))
        // 구간 할인 800원이 있어도 겹치지 않음: 15,200원 자동수락, 14,400원 창만
        d.discounts += Discount(6, 23, 800)
        assertEquals(Verdict.GRAB, v(3.4, 14, 15_200, d))
        assertEquals(Verdict.OPEN, v(3.4, 14, 14_400, d))
        // 기본요금(12,000원) 이하는 할인 요금이 커도 자동수락 안 함
        assertEquals(Verdict.OPEN, v(3.4, 5, 12_000, cfg().apply { preferDiscount = 2400 }))
        // 선호도착지가 아니면 할인 없음
        assertEquals(Verdict.SKIP, v(2.0, 20, 17_600, c, "청주시 상당구 용암동 1"))
        assertEquals(Verdict.OPEN, v(3.4, 20, 17_600, cfg()))
    }

    @Test fun severalPlaces() {
        // 선호도착지는 쉼표(또는 줄바꿈)로 여러 개: 어느 하나에 들면 선호도착지 (선우)
        val c = cfg().apply { preferred = "가경동, 복대동\n봉명동" }
        assertEquals(Verdict.GRAB, v(3.4, 10, 14_400, c))
        assertEquals(Verdict.GRAB, v(3.4, 10, 14_400, c, "청주시 흥덕구 가경동 1"))
        assertEquals(Verdict.GRAB, v(3.4, 10, 14_400, c, "청주시 흥덕구 봉명동 1"))
        assertEquals(Verdict.SKIP, v(3.4, 10, 14_400, c, "청주시 상당구 용암동 1"))
    }
}

/** 구간 할인 줄마다 적용 체크 (선우, 12-11). */
class DiscountOnTest {
    @Test fun offRowIgnored() {
        val list = listOf(Discount(6, 20, 800), Discount(15, 20, 800, on = false))
        assertEquals(-800, Config.discountAt(list, 16))
        assertEquals(listOf(Discount(6, 20, 800)), Config.discountPlan(list))
    }
}
