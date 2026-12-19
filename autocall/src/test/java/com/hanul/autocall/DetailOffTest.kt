package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 상세 설정은 늘 켜짐 (선우 12-19: 끄기 삭제): 콜 제외 단어·오픈콜 수동 수락·선호도착지·비선호지역이 늘 적용된다. */
class DetailAlwaysOnTest {
    private fun call(dest: String, price: Int, extra: String = "") = Call(1.0, 10, price, "출발", dest, "$dest $extra")

    @Test fun detailApplies() {
        val c = Config.defaults().apply {
            never = "탁송"; manualOpen = true
        }
        val d = "청주시 흥덕구 복대동 1"
        assertEquals(Verdict.SKIP, Judge.judge(null, call(d, 14_400, "탁송"), c, true).verdict)
        assertEquals(Verdict.OPEN, Judge.judge(null, call(d, 14_400, "오픈콜"), c, true).verdict)
    }

    @Test fun fixedAreaStillWorks() {
        val f = Config.defaults().apply { fixedAreas += FixedArea(name = "청주시", places = "청주시", price = 10_000) }
        val d = "청주시 흥덕구 복대동 1"
        assertEquals(Verdict.GRAB, Judge.judge(null, call(d, 10_000), f, true).verdict)
        f.returnOn = false
        assertEquals(Verdict.SKIP, Judge.judge(null, call(d, 10_000), f, true).verdict)
    }

    @Test fun preferAndDislikeApply() {
        val c = Config.defaults().apply {
            maxStartKm = 3.0; preferred = "복대동"; preferKm = 0.5
            dislikes.clear(); dislikes += FixedArea(name = "용암동", places = "용암동", price = 20_000)
        }
        val pref = Call(3.4, 10, 14_400, "출발", "청주시 흥덕구 복대동 1", "")
        val bad = Call(1.0, 10, 15_000, "출발", "청주시 상당구 용암동 1", "")
        assertEquals(Verdict.GRAB, Judge.judge(null, pref, c, true).verdict)
        assertEquals(Verdict.OPEN, Judge.judge(null, bad, c, true).verdict)
    }
}
