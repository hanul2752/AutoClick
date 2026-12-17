package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** 인접동 규칙 (22번): 칠한 곳 + 내 위치 근처면 계산 금액보다 낮아도 정한 금액 이상이면 수락. */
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

    private fun me(cell: String) {
        val (lat, lon) = CellBook.center(cell)
        Near.set(t, lat, lon, System.currentTimeMillis())
    }

    private fun cfg() = Config.defaults().apply {
        cells += listOf("100:100", "100:101", "100:110")
        stepDownOn = false; tmapPractice = false; practice = false
        nearPrice = 13_600
    }

    private fun v(dest: String, price: Int, c: Config = cfg(), min: Int = 20) =
        Judge.judge(null, Call(0.5, min, price, "", dest, dest), c, true)

    @Test fun ownAndAdjacentDong_grabsAtNearPrice() {
        me("100:100")
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 가경동", 13_600).verdict)   // 내가 있는 동
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 봉명동", 13_600).verdict)   // 맞닿은 동
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_500).verdict)   // 정한 금액 미만
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 복대동", 13_600).verdict)   // 멀리 있는 동
    }

    @Test fun adjacentEvenWhenLongTrip() {
        me("100:100")
        // 퇴근길 막힘으로 운행 시간이 길어도 인접동이면 적용 (A안)
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 봉명동", 13_600, min = 45).verdict)
    }

    @Test fun offOrUnknownLocation() {
        me("100:100")
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, cfg().apply { nearPrice = 0 }).verdict)
        Near.here = null
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600).verdict)
    }

    @Test fun dislikeAndUnpaintedKeepMinPrice() {
        me("100:100")
        // 비선호지역은 이 규칙을 쓰지 않는다 (기존 최저 요금)
        val d = cfg().apply { dislikes += FixedArea(name = "봉명동", places = "봉명동", price = 20_000) }
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, d).verdict)
        // 안 칠한 곳도 쓰지 않는다
        val u = cfg().apply { cells.remove("100:101") }
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 봉명동", 13_600, u).verdict)
    }

    @Test fun roughDistanceOnlyShortTrips() {
        // 가경동 가운데에서 복대동 칸 가운데까지 10칸 ≈ 2.5km 직선. 비율 1.3 → 약 3.3km
        me("100:100")
        val on = cfg().apply { nearRatio = 1.3; nearKm = 4.0; nearMin = 10 }
        assertNotNull(Near.reason(null, "청주시 흥덕구 복대동", 8, on))
        // 운행 시간이 10분을 넘으면 거리 방식은 안 쓴다 (맞닿은 동도 아님)
        assertNull(Near.reason(null, "청주시 흥덕구 복대동", 15, on))
        // 반경 밖
        assertNull(Near.reason(null, "청주시 흥덕구 복대동", 8, on.apply { nearKm = 3.0 }))
        // 비율을 비우면 거리 방식은 꺼짐
        assertNull(Near.reason(null, "청주시 흥덕구 복대동", 8, on.apply { nearKm = 4.0; nearRatio = 0.0 }))
    }

    /** 동 지역에서만: 군·읍·면·리가 출발이나 도착에 있으면(시외 할증 대상) 쓰지 않는다. */
    @Test fun dongAreaOnly() {
        me("100:100")
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 봉명동", 13_600).verdict)
        val far = Judge.judge(null, Call(0.5, 20, 13_600, "청주시 청원구 오창읍 양청리", "청주시 흥덕구 봉명동", "청주시 흥덕구 봉명동"), cfg(), true)
        assertEquals(Verdict.SKIP, far.verdict)
    }

    @Test fun adjacency() {
        assertEquals(true, t.adjacentOf(a).contains(b))
        assertEquals(false, t.adjacentOf(a).contains(c))
    }
}
