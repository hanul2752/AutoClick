package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 목록에서 '잡기'로 본 콜: 상세에서는 목록에 없던 글자만 본다. */
class QuickTest {
    private fun cfg() = Config.defaults().apply {
        spots.clear(); spots += Spot("율량동").apply { prices["흥덕구 가경동"] = 16800 }; here = "율량동"
    }
    private val dest = "청주시흥덕구 가경동"
    private fun call(full: String, price: Int = 17000) = Call(1.0, 20, price, "출발", dest, "$dest $full")

    @Test fun sameTextGrabs() {
        assertNull(Judge.quick(null, call(""), call("카드결제"), cfg()))
    }

    @Test fun neverWordSkips() {
        val c = cfg().apply { never = "대리운전금지" }
        assertEquals(Verdict.SKIP, Judge.quick(null, call(""), call("대리운전금지"), c)!!.verdict)
    }

    @Test fun excludedSkips() {
        val c = cfg().apply { excludeOpen = true }
        assertEquals(Verdict.SKIP, Judge.quick(null, call(""), call("오픈콜"), c)!!.verdict)
    }

    @Test fun newViaOnAffiliateOpens() {
        // 목록엔 제휴만, 상세에서 경유가 보이면 제휴+경유 → 열기만
        assertEquals(Verdict.OPEN, Judge.quick(null, call("제휴"), call("제휴 경유"), cfg().apply { affiliateOn = false })!!.verdict)
    }

    @Test fun newAffiliateRejudges() {
        // 상세에서 제휴가 보이고 제휴 추가 금액 때문에 모자라면 안 잡음
        val c = cfg().apply { affiliateOn = true; affiliateExtra = 2000 }
        assertEquals(Verdict.SKIP, Judge.quick(null, call(""), call("제휴"), c)!!.verdict)
        assertNull(Judge.quick(null, call("", 19000), call("제휴", 19000), c))
    }

    @Test fun openWordOpens() {
        val c = cfg().apply { openOnly = "주소확인필요" }
        assertEquals(Verdict.OPEN, Judge.quick(null, call(""), call("주소확인필요"), c)!!.verdict)
    }
}
