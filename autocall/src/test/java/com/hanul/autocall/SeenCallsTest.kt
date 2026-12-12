package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 보고 닫은 콜 5분 기억 (선우 12-12): 출발지·도착지·운행 시간이 같으면 같은 콜, 금액이 오르면만 다시 연다. */
class SeenCallsTest {
    private fun call(price: Int?, minutes: Int? = 23, dest: String = "충북 진천군 진천읍") =
        Call(0.56, minutes, price, "오창읍", dest, "")

    @Test fun keepsFiveMinutes() = assertEquals(300_000L, SeenCalls.KEEP_MS)

    @Test fun priceUpOpensAgainSameOrDownDoesNot() {
        val s = SeenCalls(null)
        assertFalse(s.seen(call(21600)))
        s.add(call(21600))
        assertTrue(s.seen(call(21600)))      // 같은 금액 → 안 엶
        assertTrue(s.seen(call(20000)))      // 떨어짐 → 안 엶
        assertFalse(s.seen(call(22600)))     // 오름 → 다시 엶
        assertFalse(s.seen(call(21600, minutes = 30)))           // 운행 시간 다름 → 다른 콜
        assertFalse(s.seen(call(21600, dest = "충북 청주시 흥덕구")))  // 도착지 다름 → 다른 콜
    }

    @Test fun textKeys() {
        val s = SeenCalls(null)
        assertFalse("팝업" in s)
        s.add("팝업")
        assertTrue("팝업" in s)
    }

    @Test fun savedTextRoundTrip() {
        val m = mapOf("C:오창읍|진천읍|23" to (1234L to 21600L), "팝업글자" to (99L to -1L))
        assertEquals(m, SeenCalls.decode(SeenCalls.encode(m)))
        assertEquals(emptyMap<String, Pair<Long, Long>>(), SeenCalls.decode(""))
    }

    /** 12-13 01:01 기록: 팝업→'도착지를 확인해주세요!' 상세에서 닫은 지동동 콜을 20초 뒤 목록에서 다시 열었다. */
    @Test fun sameCallWrittenDifferently() {
        val s = SeenCalls(null)
        s.add(Call(0.285, 12, 18400, "", "충북 청주 흥덕구 지동동 충북 청주시 흥덕구 고락로 33", ""))
        s.add(Call(0.285, 12, 18400, "청주시흥덕구 봉명동 일품대패", "충북 청주시 흥덕구 고락로 33", ""))
        assertTrue(s.seen(Call(0.4, 12, 18400, "봉명동", "충북 청주 흥덕구 지동동", "")))
        // 금액이 오르면 다시 연다
        assertFalse(s.seen(Call(0.4, 12, 19400, "봉명동", "충북 청주 흥덕구 지동동", "")))
        // 운행 시간·도착지·출발지가 다르면 다른 콜
        assertFalse(s.seen(Call(0.4, 13, 18400, "봉명동", "충북 청주 흥덕구 지동동", "")))
        assertFalse(s.seen(Call(0.4, 12, 18400, "봉명동", "충북 청주 흥덕구 복대동", "")))
        // 다른 글자 모양에 더 높은 금액으로 본 적 있으면 그보다 낮은 금액에 다시 안 엶 (Codex 리뷰)
        val u = SeenCalls(null)
        u.add(Call(0.4, 12, 18400, "봉명동", "충북 청주 흥덕구 지동동", ""))
        u.add(Call(0.4, 12, 20000, "", "충북 청주 흥덕구 지동동 고락로 33", ""))
        assertTrue(u.seen(Call(0.4, 12, 19000, "봉명동", "충북 청주 흥덕구 지동동", "")))
        val t = SeenCalls(null)
        t.add(Call(0.4, 12, 18400, "봉명동", "충북 청주 흥덕구 지동동", ""))
        assertFalse(t.seen(Call(0.4, 12, 18400, "사창동", "충북 청주 흥덕구 지동동", "")))
    }
}

/** 탁송·예약은 늘 제외 (선우 12-12): 설정에서 지우거나 상세 설정을 꺼도. */
class AlwaysNeverTest {
    @Test fun takSongAndReservedAlways() {
        val cfg = Config.defaults().apply { never = ""; detailOn = false }
        val words = Text.words(cfg.activeNever)
        assertTrue(words.contains("탁송"))
        assertTrue(words.contains("예약"))
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(0.5, 20, 30000, "오창읍", "청주시 흥덕구 복대동", "0.5km 오창읍 예약 30,000"), cfg, false).verdict)
    }

}
