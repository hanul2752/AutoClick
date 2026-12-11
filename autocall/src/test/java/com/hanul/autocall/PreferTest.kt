package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 선호도착지 추가 거리·할인 금액 (선우, 12-11): 최대 거리 + 0.5km, 계산 금액 − 800원. */
class PreferTest {
    private val dest = "청주시 흥덕구 복대동 1"
    private fun v(km: Double, min: Int, price: Int, c: Config, d: String = dest) =
        Judge.judge(null, Call(km, min, price, "출발", d, d), c, true).verdict

    private fun cfg() = Config.defaults().apply { maxStartKm = 3.0; preferred = "복대동"; preferKm = 0.5; preferPrice = 800 }

    @Test fun distance() {
        // 선호도착지는 3.5km까지, 아니면 3km까지
        assertEquals(Verdict.GRAB, v(3.4, 10, 14_400, cfg()))
        assertEquals(Verdict.SKIP, v(3.6, 10, 14_400, cfg()))
        assertEquals(Verdict.SKIP, v(3.4, 10, 14_400, cfg(), "청주시 상당구 용암동 1"))
        // 비우면 예전처럼 3km
        assertEquals(Verdict.SKIP, v(3.4, 10, 14_400, cfg().apply { preferKm = 0.0 }))
    }

    @Test fun price() {
        // 운행 24분 계산 20,000원 (할인 구간 밖) → 선호도착지 800원 싸게 19,200원 이상 수락
        assertEquals(Verdict.GRAB, v(1.0, 24, 19_200, cfg()))
        assertEquals(Verdict.OPEN, v(1.0, 24, 19_100, cfg()))
        // 선호도착지가 아니면 그대로 안 잡음
        assertEquals(Verdict.SKIP, v(1.0, 24, 19_200, cfg(), "청주시 상당구 용암동 1"))
        // 할인 금액 비우면 예전처럼 열어 두기
        assertEquals(Verdict.OPEN, v(1.0, 24, 19_200, cfg().apply { preferPrice = 0 }))
    }

    @Test fun notStacked() {
        // 운행 20분 계산 18,400원, 할인 구간 800원 + 선호 800원 → 더하지 않음: 17,600원 이상만
        assertEquals(Verdict.GRAB, v(1.0, 20, 17_600, cfg()))
        assertEquals(Verdict.OPEN, v(1.0, 20, 16_800, cfg()))
        // 선호 1,600원이 더 크면 그것만: 16,800원 이상
        assertEquals(Verdict.GRAB, v(1.0, 20, 16_800, cfg().apply { preferPrice = 1600 }))
        assertEquals(Verdict.OPEN, v(1.0, 20, 16_700, cfg().apply { preferPrice = 1600 }))
    }
}

/** 할인 구간 줄마다 적용 체크 (선우, 12-11). */
class DiscountOnTest {
    @Test fun offRowIgnored() {
        val list = listOf(Discount(6, 20, 800), Discount(15, 20, 800, on = false))
        assertEquals(800, Config.discountAt(list, 16))
        assertEquals(listOf(Discount(6, 20, 800)), Config.discountPlan(list))
    }
}
