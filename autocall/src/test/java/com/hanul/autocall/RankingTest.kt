package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

class RankingTest {
    private fun c(dest: String, km: Double, price: Int) = Call(km, 15, price, "복대동", dest, dest)
    private val j = Judgement(Verdict.GRAB, "")

    @Test fun priceThenDistance() {
        val cfg = Config.defaults()
        val a = c("청주시흥덕구 복대동", 2.5, 16000)
        val b = c("청주시서원구 산남동", 2.0, 20000)
        val d = c("청주시청원구 율량동", 1.0, 20000)
        assertEquals(d, Ranking.best(listOf(a to j, b to j, d to j), cfg)!!.first)
    }

    @Test fun preferredFirst() {
        val cfg = Config.defaults().apply { preferred = "흥덕구 복대동" }
        val a = c("청주시흥덕구 복대동", 2.5, 16000)
        val b = c("청주시서원구 산남동", 1.0, 30000)
        assertEquals(a, Ranking.best(listOf(b to j, a to j), cfg)!!.first)
    }

    @Test fun nearFirst_whenOrderChanged() {
        val cfg = Config.defaults().apply { order = "near,price,preferred" }
        val a = c("청주시흥덕구 복대동", 0.8, 16000)
        val b = c("청주시서원구 산남동", 2.0, 30000)
        assertEquals(a, Ranking.best(listOf(b to j, a to j), cfg)!!.first)
        assertEquals("출발지 가까운 순 → 금액 높은 순 → 우선 선택 선호도착지", Ranking.label(cfg))
    }

    @Test fun badOrder_fillsMissing() {
        val cfg = Config.defaults().apply { order = "price" }
        assertEquals(listOf("price", "preferred", "near"), Ranking.order(cfg))
    }
}
