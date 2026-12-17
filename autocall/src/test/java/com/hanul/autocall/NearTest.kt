package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** 인접동 규칙 (22번): 칠한 곳 + 출발지 동과 같거나 맞닿은 동이면 계산 금액보다 낮아도 정한 금액 이상이면 수락. */
class NearTest {
    private val a = CellBook.Dong("청주시흥덕구", "가경동", mapOf("100:100" to 10))
    private val b = CellBook.Dong("청주시흥덕구", "봉명동", mapOf("100:101" to 10))      // 가경동과 맞닿음
    private val c = CellBook.Dong("청주시흥덕구", "복대동", mapOf("100:110" to 10))      // 멂
    private val t = CellBook.Table(emptyMap(), emptyList(), listOf(a, b, c))

    init {
        Korea.use(Korea.build(File("src/main/assets/korea.tsv").readLines()))
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
        CellBook.use(t)
    }

    private fun cfg() = Config.defaults().apply {
        cells += listOf("100:100", "100:101", "100:110")
        stepDownOn = false; tmapPractice = false; practice = false
        nearPrice = 13_600
    }

    private val home = "청주시 흥덕구 가경동"
    private fun v(dest: String, price: Int, c: Config = cfg(), min: Int = 20, start: String = home) =
        Judge.judge(null, Call(0.5, min, price, start, dest, dest), c, true)

    @Test fun ownAndAdjacentDong_grabsAtNearPrice() {
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 가경동", 13_600).verdict)   // 내가 있는 동
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 봉명동", 13_600).verdict)   // 맞닿은 동
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_500).verdict)   // 정한 금액 미만
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 복대동", 13_600).verdict)   // 멀리 있는 동
    }

    @Test fun startDongDecides() {
        // 출발지가 봉명동이면 가경동·봉명동은 인접, 복대동은 아님
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 가경동", 13_600, start = "청주시 흥덕구 봉명동").verdict)
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 복대동", 13_600, start = "청주시 흥덕구 봉명동").verdict)
    }

    @Test fun twoDongsInStart_anyOneCounts() {
        // 출발지가 '봉명2.송정동'처럼 동 둘로 보이면 어느 하나라도 맞으면 인접 (봉명동은 가경동과 맞닿음)
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 가경동", 13_600, start = "송정동.봉명동").verdict)
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 가경동", 13_600, start = "봉명동.송정동").verdict)
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 복대동", 13_600, start = "송정동.봉명동").verdict)
    }

    @Test fun adjacentEvenWhenLongTrip() {
        // 퇴근길 막힘으로 운행 시간이 길어도 인접동이면 적용 (A안)
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 봉명동", 13_600, min = 45).verdict)
    }

    @Test fun offOrUnknownLocation() {
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, cfg().apply { nearPrice = 0 }).verdict)
        // 적용 체크를 끄면 금액이 있어도 쓰지 않는다 (선우)
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, cfg().apply { nearOn = false }).verdict)
        assertEquals(true, Config.fromJson(Config().toJson()).nearOn)
        assertEquals(false, Config.fromJson(Config().apply { nearOn = false }.toJson()).nearOn)
        // 출발지 동을 모르면 쓰지 않는다
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, start = "").verdict)
    }

    @Test fun dislikeAndUnpaintedKeepMinPrice() {
        // 비선호지역은 이 규칙을 쓰지 않는다 (기존 최저 요금)
        val d = cfg().apply { dislikes += FixedArea(name = "봉명동", places = "봉명동", price = 20_000) }
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, d).verdict)
        // 안 칠한 곳도 쓰지 않는다
        val u = cfg().apply { cells.remove("100:101") }
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, u).verdict)
    }

    /** 동 지역에서만: 군·읍·면·리가 출발이나 도착에 있으면(시외 할증 대상) 쓰지 않는다. */
    @Test fun dongAreaOnly() {
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 봉명동", 13_600).verdict)
        val far = Judge.judge(null, Call(0.5, 20, 13_600, "청주시 청원구 오창읍 양청리", "청주시 흥덕구 봉명동", "청주시 흥덕구 봉명동"), cfg(), true)
        assertEquals(Verdict.SKIP, far.verdict)
    }

    @Test fun adjacency() {
        assertEquals(true, t.adjacentOf(a).contains(b))
        assertEquals(false, t.adjacentOf(a).contains(c))
    }
}
