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

    @Test fun preferred_alwaysFirst() {
        val cfg = Config.defaults().apply { preferred = "흥덕구 복대동" }
        val pref = c("청주시흥덕구 복대동", 2.9, 15000)
        val top = c("청주시서원구 산남동", 1.0, 25000)
        assertEquals(pref, Ranking.best(listOf(top to j, pref to j), cfg)!!.first)
    }

    @Test fun preferred_bestAmongPreferred() {
        val cfg = Config.defaults().apply { preferred = "흥덕구 복대동" }
        val p1 = c("청주시흥덕구 복대동", 2.0, 15000)
        val p2 = c("청주시흥덕구 복대동", 2.0, 18000)
        val top = c("청주시서원구 산남동", 1.0, 25000)
        assertEquals(p2, Ranking.best(listOf(top to j, p1 to j, p2 to j), cfg)!!.first)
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
