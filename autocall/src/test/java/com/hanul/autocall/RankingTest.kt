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

    @Test fun preferred_followsOrder() {
        // 선우(12-11): 더 비싼 일반 콜이 있으면 일반 콜
        val cfg = Config.defaults().apply { preferred = "흥덕구 복대동" }
        val pref = c("청주시흥덕구 복대동", 2.9, 15000)
        val top = c("청주시서원구 산남동", 1.0, 25000)
        assertEquals(top, Ranking.best(listOf(top to j, pref to j), cfg)!!.first)
        // 선호도착지가 더 비싸면 선호도착지
        val pref2 = c("청주시흥덕구 복대동", 2.9, 26000)
        assertEquals(pref2, Ranking.best(listOf(top to j, pref2 to j), cfg)!!.first)
        // 선우 예: 선호도착지 12,000원 vs 일반 20,000원 → 20,000원
        val p12 = c("청주시흥덕구 복대동", 1.0, 12000)
        val n20 = c("청주시청원구 율량동", 2.0, 20000)
        assertEquals(n20, Ranking.best(listOf(p12 to j, n20 to j), cfg)!!.first)
    }

    @Test fun preferred_beatsDislike() {
        // 맨 앞이 비선호지역 도착이면 선호도착지 콜
        val cfg = Config.defaults().apply {
            preferred = "흥덕구 복대동"
            dislikes += FixedArea(name = "산남동", places = "산남동", price = 20000)
        }
        val pref = c("청주시흥덕구 복대동", 2.9, 15000)
        val bad = c("청주시서원구 산남동", 1.0, 25000)
        assertEquals(pref, Ranking.best(listOf(bad to j, pref to j), cfg)!!.first)
        // 선호도착지 콜이 없으면 그대로
        val other = c("청주시청원구 율량동", 1.0, 16000)
        assertEquals(bad, Ranking.best(listOf(bad to j, other to j), cfg)!!.first)
    }

    @Test fun grabBeforeOpen() {
        // 선우(12-11): 자동 수락 콜이 열어 두기 콜보다 먼저 (금액이 낮아도)
        val cfg = Config.defaults()
        val open = c("청주시서원구 산남동", 1.0, 30000)
        val grab = c("청주시청원구 율량동", 2.0, 16000)
        val o = Judgement(Verdict.OPEN, "")
        assertEquals(grab, Ranking.best(listOf(open to o, grab to j), cfg)!!.first)
        // 자동 수락 콜이 없으면 열어 두기 콜
        assertEquals(open, Ranking.best(listOf(open to o), cfg)!!.first)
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
