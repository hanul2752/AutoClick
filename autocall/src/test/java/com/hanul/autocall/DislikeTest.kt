package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 비선호지역: 써서 넣은 지역명, 설정 금액 이상만 잡기. */
class DislikeTest {
    private fun cfg(p: Int) = Config.defaults().apply { dislikes += FixedArea(name = "용암동", places = "용암동", price = p) }
    private fun v(c: Config, dest: String, price: Int, min: Int = 10) =
        Judge.judge(null, Call(1.0, min, price, "출발", dest, dest), c, true).verdict

    @Test fun setPrice() {
        // 운행 10분 최소 수락 요금 14,400원, 용암동 설정 금액 20,000원
        // 계산 금액(14,400원)은 넘고 설정 금액 미만 → 수락하지 않고 열어 둠 (선우: 율량동→용암동 15,200원)
        assertEquals(Verdict.OPEN, v(cfg(20000), "청주시 상당구 용암동 123", 19900))
        assertEquals(Verdict.OPEN, v(cfg(20000), "청주시 상당구 용암동 123", 15200))
        // 계산 금액도 안 되면 안 잡음
        assertEquals(Verdict.SKIP, v(cfg(20000), "청주시 상당구 용암동 123", 14300))
        assertEquals(Verdict.GRAB, v(cfg(20000), "청주시 상당구 용암동 123", 20000))
        // 다른 동은 최소 수락 요금
        assertEquals(Verdict.GRAB, v(cfg(20000), "청주시 상당구 금천동 12", 14400))
    }

    @Test fun timeFareHigher() {
        // 운행 60분 최소 수락 요금 34,400원 > 설정 금액 → 최소 수락 요금
        assertEquals(Verdict.SKIP, v(cfg(20000), "청주시 상당구 용암동 1", 30000, min = 60))
    }

    @Test fun parseText() {
        val l = Config.parseDislikes("상당구 용암동 20000\n내수읍, 미원면 25,000원\n\n금액없음\n  금천동   18000  ")
        assertEquals(3, l.size)
        assertEquals("상당구 용암동", l[0].places); assertEquals(20000, l[0].price)
        assertEquals("내수읍, 미원면", l[1].places); assertEquals(25000, l[1].price)
        assertEquals("금천동", l[2].places); assertEquals(18000, l[2].price)
        assertEquals("상당구 용암동 20000\n내수읍, 미원면 25000\n금천동 18000", Config.dislikesText(l))
    }

    @Test fun defaultDislikeOnce() {
        // 한 번만 더하고, 이미 있으면 다시 안 더함 (업데이트 때 v14 미만이면 부름)
        val c = Config.defaults()
        Config.addDefaultDislike(c)
        assertEquals(1, c.dislikes.size)
        assertEquals(20000, c.dislikes[0].price)
        Config.addDefaultDislike(c)
        assertEquals(1, c.dislikes.size)
        // 용암동 15,200원(계산 14,400원) → 열어 두기, 효촌리도 비선호
        assertEquals(Verdict.OPEN, Judge.judge(null, Call(1.0, 10, 15200, "율량동", "청주시 상당구 용암동 1", "용암동"), c, true).verdict)
        assertEquals(Verdict.OPEN, Judge.judge(null, Call(1.0, 10, 15200, "율량동", "청주시 상당구 남일면 효촌리 1", "효촌리"), c, true).verdict)
    }

    @Test fun preferOpen() {
        val c = Config.defaults().apply { preferred = "복대동" }
        val low = Call(1.0, 10, 12000, "출발", "청주시 흥덕구 복대동 1", "복대동")
        // 꺼져 있으면 금액 미달은 안 잡음, 켜면 열어 두기
        assertEquals(Verdict.SKIP, Judge.judge(null, low, c, true).verdict)
        c.preferOpen = true
        assertEquals(Verdict.OPEN, Judge.judge(null, low, c, true).verdict)
        // 선호도착지가 아니면 그대로 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(1.0, 10, 12000, "출발", "청주시 흥덕구 가경동 1", "가경동"), c, true).verdict)
        // 출발지 거리가 멀면 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(9.0, 10, 12000, "출발", "청주시 흥덕구 복대동 1", "복대동"), c, true).verdict)
    }
}
