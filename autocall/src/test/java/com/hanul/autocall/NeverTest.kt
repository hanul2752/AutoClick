package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 콜 제외 단어: 기본값 '탁송', 예전 설정에도 한 번 넣기, 목록에서 안 누르기. */
class NeverTest {
    @Test fun defaultHasTakSong() {
        assertEquals("탁송", Config.defaults().never)
    }

    /** 예전 설정(v9 이하)에 한 번 붙이는 규칙. (안드로이드 단위 테스트에선 JSONObject가 빈 껍데기라 addWord만 본다) */
    @Test fun addWordOnce() {
        assertEquals("예약, 탁송", Config.addWord("예약", "탁송"))
        assertEquals("탁송", Config.addWord("", "탁송"))
        assertEquals("예약, 탁송", Config.addWord("예약, 탁송", "탁송"))
        assertEquals("예약, 탁송", Config.addWord("예약,", "탁송"))
    }

    @Test fun listRowWithTakSongSkips() {
        val c = Call(1.0, 20, 50_000, "가경동", "청주시흥덕구 복대동", "가경동 청주시흥덕구 복대동 탁송 50,000원")
        val j = Judge.judge(null, c, Config.defaults(), false)
        assertEquals(Verdict.SKIP, j.verdict)
    }

    /** '탁송'은 설정에서 지워도, 상세 설정을 꺼도, 귀환모드여도 무조건 제외 (선우 12-11). */
    @Test fun takSongAlwaysSkips() {
        val c = Call(1.0, 20, 50_000, "가경동", "청주시흥덕구 복대동", "가경동 청주시흥덕구 복대동 탁송 50,000원")
        val cfg = Config.defaults().apply { never = "" }
        assertEquals(Verdict.SKIP, Judge.judge(null, c, cfg, true).verdict)
        cfg.detailOn = false
        assertEquals(Verdict.SKIP, Judge.judge(null, c, cfg, true).verdict)
        cfg.detailOn = true
        cfg.fixedAreas += FixedArea(name = "청주", places = "청주시", price = 10_000)
        assertEquals(Verdict.SKIP, Judge.judge(null, c, cfg, true).verdict)
    }
}
