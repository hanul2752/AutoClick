package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 목록에서 '잡기'로 본 콜: 상세에서는 목록에 없던 글자만 본다. */
class QuickTest {
    private fun cfg() = Config.defaults()
    private val dest = "청주시흥덕구 가경동"
    private fun call(full: String, price: Int = 21000) = Call(1.0, 20, price, "출발", dest, "$dest $full")

    @Test fun sameTextGrabs() {
        assertNull(Judge.quick(null, call(""), call("카드결제"), cfg()))
    }

    @Test fun neverWordSkips() {
        val c = cfg().apply { never = "대리운전금지" }
        assertEquals(Verdict.SKIP, Judge.quick(null, call(""), call("대리운전금지"), c)!!.verdict)
    }

    @Test fun manualOpenWaits() {
        // 오픈콜 수동 수락: 목록엔 없던 '오픈콜'이 상세에 보이면 수락하지 않고 열어 둠
        val c = cfg().apply { manualOpen = true }
        assertEquals(Verdict.OPEN, Judge.quick(null, call(""), call("오픈콜"), c)!!.verdict)
    }

    @Test fun newViaOnAffiliateOpens() {
        // 목록엔 제휴만, 상세에서 경유가 보이면 제휴+경유 → 열기만
        assertEquals(Verdict.OPEN, Judge.quick(null, call("제휴"), call("제휴 경유"), cfg())!!.verdict)
    }

    @Test fun newAffiliateSameAsNormal() {
        // 제휴 추가 금액이 없어져 제휴 콜도 일반 콜과 같음
        assertNull(Judge.quick(null, call(""), call("제휴"), cfg()))
    }
}
