package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 선우 12-19: '오픈콜 적용'·'제휴콜 적용' 체크를 끄면 그 콜은 구간 할인·할증 없이 기준표로만 판정한다. 수동 수락과는 별개. */
class ApplyCheckTest {
    private val d = "청주시 흥덕구 복대동 1"
    private fun call(price: Int, extra: String) = Call(1.0, 15, price, "출발", d, "$d $extra")
    private fun cfg() = Config.defaults().apply {
        discounts += Discount(6, 20, 800)
    }

    @Test fun onByDefaultKeepsDiscount() {
        val c = cfg()
        val base = c.needPrice(15)!!
        assertEquals(Verdict.GRAB, Judge.judge(null, call(base - 800, "오픈콜"), c, true).verdict)
    }

    @Test fun offOpenCallIgnoresDiscount() {
        val c = cfg().apply { openApply = false }
        val base = c.needPrice(15)!!
        assertEquals(Verdict.SKIP, Judge.judge(null, call(base - 800, "오픈콜"), c, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, call(base, "오픈콜"), c, true).verdict)
        // 일반 콜은 그대로 구간 할인
        assertEquals(Verdict.GRAB, Judge.judge(null, call(base - 800, ""), c, true).verdict)
    }

    @Test fun offAffiliateIgnoresDiscount() {
        val c = cfg().apply { affiliateApply = false }
        val base = c.needPrice(15)!!
        assertEquals(Verdict.SKIP, Judge.judge(null, call(base - 800, "제휴콜"), c, true).verdict)
    }

    @Test fun savedAndLoaded() {
        val c = Config.defaults().apply { openApply = false }
        val r = Config.fromJson(c.toJson())
        assertEquals(false, r.openApply); assertEquals(true, r.affiliateApply)
    }
}
