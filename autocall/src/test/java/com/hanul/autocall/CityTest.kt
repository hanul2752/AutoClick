package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 시내로 보기 (선우 12-12): 넣은 지역명 + 칠한 칸에 정확히 맞으면 시내 동처럼. */
class CityTest {
    init {
        Korea.use(Korea.build(File("src/main/assets/korea.tsv").readLines()))
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
        val roads = """
            청주시서원구	가마로	10	10	265:346
            청주시서원구	가마로	90	90	270:350
        """.trimIndent().byteInputStream().use { CellBook.parseRoads(it) }
        val names = "청주시서원구\t가마힐데스하임\t265:346".byteInputStream().use { CellBook.parseNames(it) }
        CellBook.use(CellBook.Table(roads, names))
    }

    private fun cfg(city: String) = Config.defaults().apply {
        cells += listOf("265:346", "270:350")
        ruralFareOn = true
        dislikes += FixedArea(name = "남이면", places = "남이면", price = 20_000)
        this.city = city
    }
    // 운행 10분: 기본 12,000원/5분, 이후 2분마다 800원 → 14,400원
    private fun v(c: Config, dest: String, price: Int) = Judge.judge(null, Call(1.0, 10, price, "출발", dest, dest), c, true).verdict

    @Test fun paintedCityLikeTown() {
        val d = "청주시 서원구 남이면 가마리 가마로 10"
        // 시내로 보기 없으면: 비선호 2만원 미만 → 열어 두기
        assertEquals(Verdict.OPEN, v(cfg(""), d, 16_000))
        // 시내로 보기 '가마리': 시외 할증·비선호·군읍면 대기 없음 → 계산 금액 이상이면 수락
        assertEquals(Verdict.GRAB, v(cfg("가마리"), d, 16_000))
        assertEquals(Verdict.SKIP, v(cfg("가마리"), d, 13_000))
        assertTrue(Judge.city(null, d, cfg("가마리")))
    }

    @Test fun nameOnlyOrOtherWordNotCity() {
        // 번지 없이 '가마리'만: 칸에 정확히 맞지 않아 평소대로
        assertFalse(Judge.city(null, "청주시 서원구 남이면 가마리", cfg("가마리")))
        // 넣은 지역명이 없는 곳
        assertFalse(Judge.city(null, "청주시 서원구 남이면 가마리 가마로 10", cfg("외천리")))
    }

    @Test fun detailOffNotCity() {
        val c = cfg("가마리").apply { detailOn = false }
        assertFalse(Judge.city(null, "청주시 서원구 남이면 가마리 가마로 10", c))
    }
}
