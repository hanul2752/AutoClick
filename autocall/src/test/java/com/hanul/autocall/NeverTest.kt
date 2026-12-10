package com.hanul.autocall

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** 콜 제외 단어: 기본값 '탁송', 예전 설정에도 한 번 넣기, 목록에서 안 누르기. */
class NeverTest {
    @Test fun defaultHasTakSong() {
        assertEquals("탁송", Config.defaults().never)
    }

    @Test fun oldConfigGetsTakSong() {
        val o = JSONObject().put("v", 9).put("never", "예약")
        assertEquals("예약, 탁송", Config.fromJson(o).never)
        assertEquals("탁송", Config.fromJson(JSONObject().put("v", 9)).never)
        assertEquals("예약, 탁송", Config.fromJson(JSONObject().put("v", 9).put("never", "예약, 탁송")).never)
    }

    @Test fun removedStaysRemoved() {
        val c = Config.defaults().apply { never = "예약" }
        assertEquals("예약", Config.fromJson(c.toJson()).never)
    }

    @Test fun listRowWithTakSongSkips() {
        val c = Call(1.0, 20, 50_000, "가경동", "청주시흥덕구 복대동", "가경동 청주시흥덕구 복대동 탁송 50,000원")
        val j = Judge.judge(null, c, Config.defaults(), false)
        assertEquals(Verdict.SKIP, j.verdict)
    }
}
