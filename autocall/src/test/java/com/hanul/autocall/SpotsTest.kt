package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 내 위치별 도착지 금액표. */
class SpotsTest {
    private fun call(dest: String, price: Int?, min: Int? = 20, extra: String = "") =
        Call(2.0, min, price, "출발", dest, "$dest $extra")

    private fun cfg(here: String) = Config.defaults().apply { this.here = here }

    private fun v(here: String, dest: String, price: Int?, min: Int? = 20, final: Boolean = true) =
        Judge.judge(null, call(dest, price, min), cfg(here), final).verdict

    @Test fun token() {
        assertEquals("흥덕구 가경동", Spots.token("청주시 흥덕구 가경동"))
        assertEquals("청원구 오창읍 화산리", Spots.token("청주시 청원구 오창읍 화산리(花山)"))
        assertEquals("흥덕구 송절동", Spots.token("청주시 흥덕구 송절동 송절동"))
        assertEquals("진천군 덕산읍 두촌리", Spots.token("진천군 덕산읍 두촌리"))
    }

    @Test fun defaults() {
        val s = Spots.defaults()
        assertEquals(listOf("가경동", "복대동", "율량동", "산남동", "용암동", "분평동", "봉명동"), s.map { it.name })
        assertEquals(13600, s.first { it.name == "봉명동" }.prices["흥덕구 문암동"])
        val g = s.first { it.name == "가경동" }
        // 송절동 두 조각(15,200·16,000)은 하나로, 낮은 금액
        assertEquals(15200, g.prices["흥덕구 송절동"])
        assertEquals(12000, g.prices["흥덕구 가경동"])
        assertEquals(43000, g.prices["음성군 맹동면 쌍정리"])
        // 화산리(花山)·(華山)은 같은 글자로 합쳐짐
        assertEquals(93, s.first { it.name == "분평동" }.prices.size)
        assertEquals(12800, s.first { it.name == "분평동" }.prices["상당구 방서동"])
        assertEquals(93, s.first { it.name == "용암동" }.prices.size)
        assertEquals(12800, s.first { it.name == "용암동" }.prices["상당구 용암동"])
    }

    @Test fun find_longestFirst() {
        val g = Spots.defaults().first { it.name == "가경동" }
        assertEquals("상당구 영동", g.find("청주시상당구 영동 123")?.first)
        assertEquals("상당구 영운동", g.find("청주시상당구 영운동 12")?.first)
        assertNull(g.find("청주시상당구 운동동 12"))
        assertEquals("청원구 오창읍 양청리", g.find("청주시청원구 오창읍양청리 아파트")?.first)
    }

    @Test fun priced_grabAndSkip() {
        assertEquals(Verdict.GRAB, v("가경동", "청주시흥덕구 복대동", 12800))
        assertEquals(Verdict.SKIP, v("가경동", "청주시흥덕구 복대동", 12000))
        // 시간 요금이면 안 잡을 짧은 시간이어도, 금액표가 우선
        assertEquals(Verdict.GRAB, v("가경동", "청주시청원구 오창읍양청리", 21600, min = 40))
        assertEquals(Verdict.SKIP, v("가경동", "청주시청원구 오창읍양청리", 21000, min = 5))
        assertEquals(Verdict.GRAB, v("율량동", "청주시청원구 오창읍양청리", 20000))
        assertEquals(Verdict.SKIP, v("분평동", "청주시청원구 오창읍양청리", 20000))
    }

    @Test fun priced_outsideCallAreas() {
        // 쌍정리는 콜 선택 지역에 없지만 가경동 금액표에 있음 → 금액대로
        assertEquals(Verdict.GRAB, v("가경동", "충북 음성군 맹동면 쌍정리", 43000))
        assertEquals(Verdict.SKIP, v("가경동", "충북 음성군 맹동면 쌍정리", 40000))
        // 대표지역 외면 예전처럼 콜 선택 지역 밖
        assertEquals(Verdict.SKIP, v("", "충북 음성군 맹동면 쌍정리", 43000))
    }

    @Test fun unpriced_usesTimeFare() {
        // 대표지역 외 → 콜 선택 지역 + 운행 시간 요금 (20분 → 1.5분마다 → 20,000원)
        assertEquals(Verdict.SKIP, v("", "청주시청원구 오창읍양청리", 19200, min = 20))
        assertEquals(Verdict.GRAB, v("", "청주시청원구 오창읍양청리", 20000, min = 20))
        // 용암동 금액표 (오창 양청리 23,200원)
        assertEquals(Verdict.SKIP, v("용암동", "청주시청원구 오창읍양청리", 22400))
        assertEquals(Verdict.GRAB, v("용암동", "청주시청원구 오창읍양청리", 23200))
        // 산남동 금액표 (오창 양청리 22,400원)
        assertEquals(Verdict.SKIP, v("산남동", "청주시청원구 오창읍양청리", 21600))
        assertEquals(Verdict.GRAB, v("산남동", "청주시청원구 오창읍양청리", 22400))
        // 봉명동 금액표 (내수 23,200원)
        assertEquals(Verdict.SKIP, v("봉명동", "청주시청원구 내수읍내수리", 21600))
        assertEquals(Verdict.GRAB, v("봉명동", "청주시청원구 내수읍내수리", 23200))
        // 율량동 금액표 (오송 28,000원)
        assertEquals(Verdict.SKIP, v("율량동", "청주시흥덕구 오송읍연제리", 24000))
        assertEquals(Verdict.GRAB, v("율량동", "청주시흥덕구 오송읍연제리", 28000))
        // 복대동 금액표
        assertEquals(Verdict.GRAB, v("복대동", "청주시흥덕구 향정동", 12800))
        assertEquals(Verdict.SKIP, v("복대동", "청주시흥덕구 향정동", 12000))
        // 가경동에 있어도 금액 안 정한 곳(운동동)은 시간 요금
        assertEquals(Verdict.GRAB, v("가경동", "청주시상당구 운동동", 12000, min = 5))
    }

    @Test fun priced_priceUnknown_open() {
        assertEquals(Verdict.OPEN, v("가경동", "청주시흥덕구 복대동", null))
        assertEquals(Verdict.MAYBE, v("가경동", "청주시흥덕구 복대동", null, final = false))
    }

    @Test fun priced_openOnly() {
        // 제휴: 가경동에서 복대동 12,800 + 2,000 = 14,800 ≤ 20,000 → 잡음
        assertEquals(Verdict.GRAB, Judge.judge(null, call("청주시흥덕구 복대동", 20000, extra = "제휴"), cfg("가경동"), true).verdict)
        assertEquals(Verdict.SKIP, Judge.judge(null, call("청주시흥덕구 복대동", 14000, extra = "제휴"), cfg("가경동"), true).verdict)
        // 경유: 운행 20분 → 시간별 금액 (12,000 + 10단계 × 800 = 20,000) 이상이면 잡음
        assertEquals(Verdict.GRAB, Judge.judge(null, call("청주시흥덕구 복대동", 20000, extra = "경유"), cfg("가경동"), true).verdict)
        assertEquals(Verdict.SKIP, Judge.judge(null, call("청주시흥덕구 복대동", 19000, extra = "경유"), cfg("가경동"), true).verdict)
        // 제휴+경유: 시간별 금액 이상이면 열어 두기만
        assertEquals(Verdict.OPEN, Judge.judge(null, call("청주시흥덕구 복대동", 20000, extra = "제휴 경유"), cfg("가경동"), true).verdict)
        // 콜 선택 지역 밖(신성동)은 제휴·경유 모두 안 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, call("청주시흥덕구 신성동", 30000, extra = "경유"), cfg("가경동"), true).verdict)
    }

    @Test fun here_unknownName_outside() {
        assertNull(cfg("없는곳").spot())
        assertEquals(Spots.OUTSIDE, cfg("").hereLabel())
    }

    @Test fun fare_halfMinuteStep() {
        val c = Config.defaults().apply { stepMinutes = 1.5 }
        assertEquals(12000, c.needPrice(5))
        assertEquals(12800, c.needPrice(6))
        assertEquals(13600, c.needPrice(8))
        assertEquals(14400, c.needPrice(9))
    }

    @Test fun shortTrip_startDistance() {
        // 대표지역 외(운행 시간 요금): 5분 이내 12,000원 콜은 출발지 1.5km 안만
        val c = Config.defaults().apply { here = ""; baseMaxKm = 1.5 }
        fun j(km: Double, min: Int) = Judge.judge(null, Call(km, min, 12000, "출발", "청주시청원구 오창읍양청리", "청주시청원구 오창읍양청리"), c, true).verdict
        assertEquals(Verdict.GRAB, j(1.0, 5))
        assertEquals(Verdict.SKIP, j(2.0, 5))
        // 0이면 최대 출발지 거리(3km)만
        c.baseMaxKm = 0.0
        assertEquals(Verdict.GRAB, j(2.0, 5))
    }
}
