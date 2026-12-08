package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 고정 금액 지역: 지역 안이면 금액 이상일 때 무조건 수락 (최대 출발지 거리만 봄). */
class FixedTest {
    private fun call(dest: String, price: Int, km: Double = 2.0, min: Int = 60, extra: String = "") =
        Call(km, min, price, "출발", dest, "$dest $extra")

    private fun cfg() = Config.defaults().apply {
        fixedAreas += FixedArea(name = "세종", places = "세종시", price = 30000)
        never = "대리"
        here = spots.first().name
    }

    private fun v(c: Call, cfg: Config = cfg()) = Judge.judge(null, c, cfg, true).verdict

    @Test fun overPrice_grab() = assertEquals(Verdict.GRAB, v(call("세종특별자치시 조치원읍 신안리", 30000)))

    @Test fun ignoresNeverWords() = assertEquals(Verdict.GRAB, v(call("세종 조치원읍", 30000, extra = "대리")))

    @Test fun maxStartKm_skip() = assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 50000, km = 5.0)))

    @Test fun underPrice_normal() {
        // 금액이 모자라면 일반 판단: 세종은 콜 선택 지역이 아니라 제외
        assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 29000)))
    }

    @Test fun via_switch() {
        assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 30000, extra = "경유")))
        assertEquals(Verdict.GRAB, v(call("세종 조치원읍", 30000, extra = "경유"), cfg().apply { fixedVia = true }))
    }

    @Test fun affVia_switch() {
        assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 30000, extra = "제휴 경유")))
        assertEquals(Verdict.GRAB, v(call("세종 조치원읍", 30000, extra = "제휴 경유"), cfg().apply { fixedAffVia = true }))
        // 경유 스위치만 켜면 제휴+경유는 아님
        assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 30000, extra = "제휴 경유"), cfg().apply { fixedVia = true }))
    }

    @Test fun affiliateOnly_noExtra() = assertEquals(Verdict.GRAB, v(call("세종 조치원읍", 30000, extra = "제휴")))

    @Test fun outside_switch() {
        // 켜면(기본) 대표지역 외에서도 적용
        assertEquals(Verdict.GRAB, v(call("세종특별자치시 조치원읍 신안리", 30000), cfg().apply { here = "" }))
        // 끄면 대표지역 외에서는 안 쓰고 일반 판단 (세종은 콜 선택 지역이 아니라 제외)
        assertEquals(Verdict.SKIP, v(call("세종특별자치시 조치원읍 신안리", 30000), cfg().apply { here = ""; fixedOutside = false }))
        // 꺼도 대표지역 안이면 적용
        assertEquals(Verdict.GRAB, v(call("세종특별자치시 조치원읍 신안리", 30000), cfg().apply { fixedOutside = false }))
    }

    @Test fun disabled_normal() =
        assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 30000), cfg().apply { fixedAreas[0].enabled = false }))
}
