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
    }

    private fun v(c: Call, cfg: Config = cfg()) = Judge.judge(null, c, cfg, true).verdict

    @Test fun overPrice_grab() = assertEquals(Verdict.GRAB, v(call("세종특별자치시 조치원읍 신안리", 30000)))

    /** 콜 제외 단어는 귀환모드보다 먼저 (선우 12-11: 탁송 등은 어떤 콜이든 제외). */
    @Test fun neverWordsFirst() = assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 30000, extra = "대리")))

    @Test fun maxStartKm_skip() = assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 50000, km = 5.0)))

    @Test fun underPrice_normal() {
        // 금액이 모자라면 일반 판단: 운행 60분 최소 수락 요금(41,600원)보다 적어 안 잡음
        assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 29000)))
    }

    @Test fun viaAndAffiliate_priceOnly() {
        // 고정 금액 지역은 제휴·경유와 상관없이 금액만 맞으면 수락
        assertEquals(Verdict.GRAB, v(call("세종 조치원읍", 30000, extra = "경유")))
        assertEquals(Verdict.GRAB, v(call("세종 조치원읍", 30000, extra = "제휴 경유")))
    }

    @Test fun affiliateOnly_noExtra() = assertEquals(Verdict.GRAB, v(call("세종 조치원읍", 30000, extra = "제휴")))

    @Test fun disabled_normal() =
        assertEquals(Verdict.SKIP, v(call("세종 조치원읍", 30000), cfg().apply { fixedAreas[0].enabled = false }))

    @Test fun regionNameCoversEverythingInside() {
        // 지역 목록을 읽어 둔 상태: '청주시' 하나로 구·동·읍·면·리 모두 (도착지에 청주시가 안 보여도)
        Regions.use(Regions.build(java.io.File("src/main/assets/regions.tsv").readLines()))
        val c = Config.defaults().apply { fixedAreas += FixedArea(name = "청주", places = "청주시", price = 30000) }
        fun g(dest: String) = Judge.judge(null, Call(2.0, 60, 30000, "출발", dest, dest), c, true).verdict
        assertEquals(Verdict.GRAB, g("청주시 상당구 용암동"))
        assertEquals(Verdict.GRAB, g("청원구 오창읍 여천리"))      // 윗단계 없이 읍·리만
        assertEquals(Verdict.GRAB, g("흥덕구 강내면 사인리"))      // 구 아래 면
        assertEquals(Verdict.GRAB, g("상당구 미원면"))
        assertEquals(Verdict.SKIP, g("진천군 진천읍"))             // 다른 군
        assertEquals(Verdict.SKIP, g("충주시 연수동"))
        // '진천읍'만 넣으면 진천읍만 (덕산읍은 아님)
        val c2 = Config.defaults().apply { fixedAreas += FixedArea(name = "진천읍", places = "진천읍", price = 30000) }
        fun g2(dest: String) = Judge.judge(null, Call(2.0, 60, 30000, "출발", dest, dest), c2, true).verdict
        assertEquals(Verdict.GRAB, g2("진천군 진천읍 교성리"))
        assertEquals(Verdict.SKIP, g2("진천군 덕산읍 두촌리"))
    }

    @Test fun nameWithoutSiGunAndMetro() {
        Regions.use(Regions.build(java.io.File("src/main/assets/regions.tsv").readLines()))
        fun g(places: String, dest: String): Verdict {
            val c = Config.defaults().apply { fixedAreas += FixedArea(name = "x", places = places, price = 30000) }
            return Judge.judge(null, Call(2.0, 60, 30000, "출발", dest, dest), c, true).verdict
        }
        // 시·군 글자 없이: '청주'·'진천'·'증평'도 '청주시'처럼
        assertEquals(Verdict.GRAB, g("청주", "청원구 오창읍 여천리"))
        assertEquals(Verdict.GRAB, g("청주", "청주시 흥덕구 봉명동"))
        assertEquals(Verdict.GRAB, g("진천", "진천군 덕산읍 두촌리"))
        assertEquals(Verdict.GRAB, g("증평", "증평군 증평읍 사곡리"))
        assertEquals(Verdict.SKIP, g("청주", "충주시 연수동"))
        // 대전은 '대전'·'대전시'·'대전광역시' 어느 쪽이든 (도착지에 대전이 보일 때)
        for (w in listOf("대전", "대전시", "대전광역시")) {
            assertEquals(w, Verdict.GRAB, g(w, "대전 서구 둔산동"))
            assertEquals(w, Verdict.GRAB, g(w, "대전광역시 유성구 봉명동"))
            assertEquals(w, Verdict.SKIP, g(w, "청주시 흥덕구 봉명동"))
        }
    }

    /** 귀환모드는 전국 어디든 같게 (선우 12-19): 시·도 이름 하나로 그 안의 모든 구·동·읍·면·리. 콜수락지역 지도와는 별개. */
    @Test fun nationwideRegionNames() {
        Regions.use(Regions.build(java.io.File("src/main/assets/regions.tsv").readLines()))
        Korea.use(Korea.build(java.io.File("src/main/assets/korea.tsv").readLines()))
        fun g(place: String, dest: String): Verdict {
            val c = Config.defaults().apply { fixedAreas += FixedArea(name = place, places = place, price = 30000) }
            return Judge.judge(null, Call(2.0, 60, 30000, "출발", dest, dest), c, true).verdict
        }
        assertEquals(Verdict.GRAB, g("부산시", "부산 해운대구 우동"))
        assertEquals(Verdict.GRAB, g("부산광역시", "부산광역시 기장군 기장읍"))
        assertEquals(Verdict.GRAB, g("경기도", "경기 수원시 영통구 매탄동"))
        assertEquals(Verdict.GRAB, g("전남", "전라남도 순천시 조례동"))
        assertEquals(Verdict.GRAB, g("대전시", "대전 서구 둔산동"))
        assertEquals(Verdict.SKIP, g("부산시", "대전 서구 둔산동"))
        assertEquals(Verdict.SKIP, g("대전시", "광주 서구 치평동"))
    }
}
