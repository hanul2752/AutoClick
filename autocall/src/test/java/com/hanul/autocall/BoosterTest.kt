package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/** 6번: 티맵 부스터 콜 — '부스터 콜 수락'을 수락 버튼으로 알아보고 '거절'은 절대 안 누른다. 18번: 법인콜을 제휴콜로 오인하지 않는다. */
class BoosterTest {
    private val pkg = "com.skt.tmap.ku"
    private fun t(text: String, l: Int, top: Int, r: Int, b: Int, clickable: Boolean = false) = Node(pkg, null, text, text, Box(l, top, r, b), clickable)

    private fun detail(acceptText: String) = Snapshot(listOf(
        t("출발", 20, 300, 100, 340), t("청주시 흥덕구 가경동", 120, 300, 600, 340),
        t("도착", 20, 400, 100, 440), t("청주시 흥덕구 복대동", 120, 400, 600, 440),
        t("2.0km", 20, 500, 200, 540), t("약 10분 운행", 220, 500, 400, 540), t("P 20,000", 420, 500, 600, 540),
        t("거절", 20, 900, 300, 1000, true), t(acceptText, 320, 900, 700, 1000, true),
    ), setOf(pkg))

    @Test fun boosterAcceptRecognized() {
        for (w in listOf("부스터 콜 수락", "15 부스터 콜 수락", "(15초) 부스터 콜 수락")) {
            val s = detail(w)
            assertNotNull(w, Flow.accept(s))
            assertEquals(w, true, Flow.booster(Flow.accept(s)))
        }
    }

    @Test fun boosterNeverPressesReject() {
        val s = detail("15 부스터 콜 수락")
        // 닫기가 없으면 null (Engine이 뒤로 가기로 닫음). '거절'은 고르지 않는다.
        assertNull(Flow.close(s, Flow.accept(s), true))
    }

    @Test fun oldTmapDetailKeepsReject() {
        val s = detail("콜수락")
        val close = Flow.close(s, Flow.accept(s), true)
        assertEquals("거절", close?.text)
    }

    @Test fun corporateWordNotAffiliate() {
        fun c(full: String) = Call(1.0, 10, 15_000, "", "청주시 흥덕구 가경동", full)
        assertEquals(false, Judge.affiliate(c("출발 도착 법인 제휴법인 서비스")))
        assertEquals(true, Judge.affiliate(c("제휴 | 20분")))
        assertEquals(true, Judge.affiliate(c("제휴콜 12,000원")))
        assertEquals(true, Judge.affiliate(c("도착지를 확인해주세요!")))
        assertEquals(false, Judge.affiliate(c("법인콜 15,000원")))
    }
}
