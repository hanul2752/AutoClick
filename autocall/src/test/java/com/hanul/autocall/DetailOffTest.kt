package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 상세 설정 전체 스위치 (선우, 12-11). */
class DetailOffTest {
    private fun call(dest: String, price: Int, extra: String = "") = Call(1.0, 10, price, "출발", dest, "$dest $extra")

    @Test fun offIgnoresDetail() {
        val c = Config.defaults().apply {
            never = "탁송"; excludeTmap = true
        }
        val f = Config.defaults().apply { fixedAreas += FixedArea(name = "청주시", places = "청주시", price = 10_000) }
        val d = "청주시 흥덕구 복대동 1"
        // 켜짐: 콜 제외 단어·티맵콜 제외·귀환모드 적용
        assertEquals(Verdict.SKIP, Judge.judge(null, call(d, 14_400, "탁송"), c, true).verdict)
        assertEquals(Verdict.SKIP, Judge.judge(null, call(d, 14_400, "티맵콜"), c, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, call(d, 10_000), f, true).verdict)
        c.detailOn = false; f.detailOn = false
        // 꺼짐: 다 안 씀 → 보통 계산 (10분 14,400원 − 할인 800 = 13,600원)
        assertEquals(Verdict.GRAB, Judge.judge(null, call(d, 14_400, "탁송"), c, true).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, call(d, 14_400, "티맵콜"), c, true).verdict)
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

/** 상세 설정 끄면 5. 앱 동작도 기본값 (선우, 12-11). */
class DetailOffAppTest {
    @Test fun appDefaultsWhenOff() {
        val c = Config.defaults().apply { closeSec = 10; autoReturn = true; refreshApps = "both" }
        assertEquals(10, c.activeCloseSec); assertEquals(true, c.activeAutoReturn); assertEquals("both", c.activeRefreshApps)
        c.detailOn = false
        assertEquals(3, c.activeCloseSec); assertEquals(false, c.activeAutoReturn); assertEquals("kakao", c.activeRefreshApps)
    }
}
