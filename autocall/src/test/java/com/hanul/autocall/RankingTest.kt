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

    @Test fun preferred_withinMargin_wins() {
        val cfg = Config.defaults().apply { preferred = "흥덕구 복대동"; prefPriceMargin = 1000; prefKmMargin = 1.0 }
        val pref = c("청주시흥덕구 복대동", 2.5, 19000)
        val top = c("청주시서원구 산남동", 1.6, 20000)
        assertEquals(pref, Ranking.best(listOf(top to j, pref to j), cfg)!!.first)
    }

    @Test fun preferred_outsidePrice_loses() {
        val cfg = Config.defaults().apply { preferred = "흥덕구 복대동"; prefPriceMargin = 1000; prefKmMargin = 1.0 }
        val pref = c("청주시흥덕구 복대동", 1.0, 18000)
        val top = c("청주시서원구 산남동", 1.0, 20000)
        assertEquals(top, Ranking.best(listOf(top to j, pref to j), cfg)!!.first)
    }

    @Test fun preferred_outsideDistance_loses() {
        val cfg = Config.defaults().apply { preferred = "흥덕구 복대동"; prefPriceMargin = 1000; prefKmMargin = 1.0 }
        val pref = c("청주시흥덕구 복대동", 3.1, 20000)
        val top = c("청주시서원구 산남동", 2.0, 20000)
        assertEquals(top, Ranking.best(listOf(top to j, pref to j), cfg)!!.first)
    }

    @Test fun nearFirst_whenOrderChanged() {
        val cfg = Config.defaults().apply { order = "near,price" }
        val a = c("청주시흥덕구 복대동", 0.8, 16000)
        val b = c("청주시서원구 산남동", 2.0, 30000)
        assertEquals(a, Ranking.best(listOf(b to j, a to j), cfg)!!.first)
        assertEquals("출발지 가까운 순 → 금액 높은 순", Ranking.label(cfg))
    }

    @Test fun oldOrder_dropsPreferred() {
        val cfg = Config.defaults().apply { order = "preferred,near" }
        assertEquals(listOf("near", "price"), Ranking.order(cfg))
    }
}
