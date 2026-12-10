package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 탈출 모드: 동 도착만, 기본 금액 + 기본 시간 뒤 1분당 200원 (평소 단계·업단가·할증·비선호 무시). */
class EscapeTest {
    private fun cfg() = Config.defaults().apply { escapeOn = true }
    private fun v(c: Config, dest: String, price: Int, min: Int = 20) =
        Judge.judge(null, Call(1.0, min, price, "출발", dest, dest), c, true).verdict

    @Test fun price() {
        val c = cfg()
        // 기본 5분 12,000원, 그 뒤 15분 × 200 = 3,000 → 15,000원
        assertEquals(15_000, c.escapePrice(20))
        assertEquals(12_000, c.escapePrice(4))
        assertEquals(Verdict.SKIP, v(c, "청주시 흥덕구 복대동 1", 14_900))
        assertEquals(Verdict.GRAB, v(c, "청주시 흥덕구 복대동 1", 15_000))
    }

    @Test fun dongOnly() {
        val c = cfg()
        assertEquals(Verdict.SKIP, v(c, "청주시 청원구 오창읍 양청리 1", 30_000))
        assertEquals(Verdict.SKIP, v(c, "청주시 상당구 남일면 효촌리 1", 30_000))
        // 아파트 동 번호는 동이 아님
        assertEquals(null, Judge.dong(null, "현대아파트 102동"))
        assertEquals("가경1동", Judge.dong(null, "청주시 흥덕구 가경1동"))
    }

    @Test fun ignoresDislikeAndUp() {
        val c = cfg().apply {
            upOn = true
            dislikes += FixedArea(name = "용암동", places = "용암동", price = 20_000)
        }
        assertEquals(Verdict.GRAB, v(c, "청주시 상당구 용암동 1", 15_000))
        c.escapeOn = false
        assertEquals(Verdict.SKIP, v(c, "청주시 상당구 용암동 1", 15_000))
    }
}
