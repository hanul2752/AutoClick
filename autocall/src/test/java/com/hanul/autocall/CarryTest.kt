package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 목록에서 읽은 거리를 상세 화면에 이어 쓰기 (상세 지도 글자는 못 읽을 수 있음). */
class CarryTest {
    @Test fun sameDest_truncatedList() {
        assertTrue(CallReader.sameDest("청주시청원구 내수읍내…", "청주시청원구 내수읍내수리 삼일아파트"))
        assertTrue(CallReader.sameDest("충북 청주 상당구 용담동", "충북 청주 상당구 용담동 OO아파트"))
        assertTrue(CallReader.sameDest("청주시흥덕구 송절동 8…", "청주시흥덕구 송절동 812"))
        assertFalse(CallReader.sameDest("청주시흥덕구 송절동 8…", "청주시서원구 성화동 청주성화2다안채6단지아파트"))
    }

    @Test fun detailWithoutKm_usesListKm_thenJudged() {
        // 운행 25분 → 운행 시간별 금액 23,200원 이상이면 잡음.
        val detail = Call(null, 25, 24000, "청주시흥덕구 강서동", "충북 청주 상당구 용담동", "충북 청주 상당구 용담동 25분 카드 | 확정 | 24,000")
        val filled = detail.withStartKm(2.8)
        assertEquals(2.8, filled.startKm!!, 0.001)
        assertEquals(Verdict.GRAB, Judge.judge(null, filled, Config.defaults(), true).verdict)
        // 3km 넘는 거리였으면 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, detail.withStartKm(3.4), Config.defaults(), true).verdict)
    }
}
