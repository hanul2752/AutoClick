package com.hanul.autocall

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 거리를 못 읽어 연 콜이 상세에서 출발지 거리 초과면 바로 닫기 (바로콜이 방금 연 상세만). */
class FarCloseTest {
    private val dest = "청주시흥덕구 가경동"
    private fun call(km: Double?) = Call(km, 20, 21000, "출발", dest, dest)
    private val far = Judgement(Verdict.SKIP, "출발지 5km (3km 초과)")
    private val other = Judgement(Verdict.SKIP, "금액 부족")

    @Test fun autoOpenedFarClosesAtOnce() = assertTrue(Judge.closeAtOnce(call(null), call(5.0), far, true))

    @Test fun userOpenedKeepsThreeSeconds() {
        // 바로콜이 연 콜이 아니거나(src 없음), 방금 누른 것이 아니면(fresh=false) 기존대로 3초
        assertFalse(Judge.closeAtOnce(null, call(5.0), far, true))
        assertFalse(Judge.closeAtOnce(call(null), call(5.0), far, false))
    }

    @Test fun otherCasesUnchanged() {
        assertFalse(Judge.closeAtOnce(call(null), call(5.0), other, true)) // 다른 SKIP 사유
        assertFalse(Judge.closeAtOnce(call(2.0), call(5.0), far, true)) // 목록에서 거리를 이미 읽음
        assertFalse(Judge.closeAtOnce(call(null), call(null), far, true)) // 상세에서도 못 읽음
        assertFalse(Judge.closeAtOnce(call(null), call(5.0), Judgement(Verdict.OPEN, "출발지 5km"), true))
    }
}
