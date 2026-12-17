package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 상세 설정 전체 스위치 (선우, 12-11). */
class DetailOffTest {
    private fun call(dest: String, price: Int, extra: String = "") = Call(1.0, 10, price, "출발", dest, "$dest $extra")

    @Test fun offIgnoresDetail() {
        val c = Config.defaults().apply {
            never = "탁송"; manualOpen = true
        }
        val f = Config.defaults().apply { fixedAreas += FixedArea(name = "청주시", places = "청주시", price = 10_000) }
        val d = "청주시 흥덕구 복대동 1"
        // 켜짐: 콜 제외 단어·오픈콜 수동 수락 적용 (귀환모드는 메인 박스로만 켜고 꺼서 상세 설정과 상관없음)
        assertEquals(Verdict.SKIP, Judge.judge(null, call(d, 14_400, "탁송"), c, true).verdict)
        assertEquals(Verdict.OPEN, Judge.judge(null, call(d, 14_400, "오픈콜"), c, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, call(d, 10_000), f, true).verdict)
        c.detailOn = false; f.detailOn = false
        // 꺼짐: 다 안 씀 → 보통 계산 (10분 14,400원 − 할인 800 = 13,600원)
        // '탁송'은 상세 설정을 꺼도 무조건 제외 (선우 12-11)
        assertEquals(Verdict.SKIP, Judge.judge(null, call(d, 14_400, "탁송"), c, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, call(d, 14_400, "오픈콜"), c, true).verdict)
        // 귀환모드는 상세 설정을 꺼도 그대로 (선우 12-18), 메인 귀환모드 박스(returnOn)를 꺼야 안 씀
        assertEquals(Verdict.GRAB, Judge.judge(null, call(d, 10_000), f, true).verdict)
        f.returnOn = false
        assertEquals(Verdict.SKIP, Judge.judge(null, call(d, 10_000), f, true).verdict)
    }

    @Test fun offKeepsOrder() {
        // 콜 우선순위는 기본 설정이라 상세를 꺼도 그대로 (선우)
        val c = Config.defaults().apply { order = "near,price"; detailOn = false }
        val j = Judgement(Verdict.GRAB, "")
        val near = Call(0.5, 15, 16_000, "출발", "청주시흥덕구 복대동", "")
        val rich = Call(2.0, 15, 30_000, "출발", "청주시서원구 산남동", "")
        assertEquals(near, Ranking.best(listOf(near to j, rich to j), c)!!.first)
    }
}

/** 상세 설정 끄면 선호도착지·비선호지역도 안 씀 (선우, 12-11). */
class DetailOffRegionTest {
    @Test fun preferAndDislikeOff() {
        val c = Config.defaults().apply {
            maxStartKm = 3.0; preferred = "복대동"; preferKm = 0.5
            dislikes.clear(); dislikes += FixedArea(name = "용암동", places = "용암동", price = 20_000)
        }
        val pref = Call(3.4, 10, 14_400, "출발", "청주시 흥덕구 복대동 1", "")
        val bad = Call(1.0, 10, 15_000, "출발", "청주시 상당구 용암동 1", "")
        assertEquals(Verdict.GRAB, Judge.judge(null, pref, c, true).verdict)
        assertEquals(Verdict.OPEN, Judge.judge(null, bad, c, true).verdict)
        c.detailOn = false
        assertEquals(Verdict.SKIP, Judge.judge(null, pref, c, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, bad, c, true).verdict)
    }
}
