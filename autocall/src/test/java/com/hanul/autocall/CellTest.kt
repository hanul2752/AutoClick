package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** 지도 칸: 칠한 칸이 있는 시·군에서는 칠한 칸(가는 곳)으로 가는 콜만. */
class CellTest {
    init {
        Korea.use(Korea.build(File("src/main/assets/korea.tsv").readLines()))
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
        val roads = """
            청주시흥덕구	덕암로103번길	28	130:217
            청주시흥덕구	오송생명14로	217	138:147
            청주시상당구	상당로	100	129:220
            진천군	중앙로	1	160:180
        """.trimIndent().byteInputStream().use { CellBook.parseRoads(it) }
        val names = "청주시흥덕구\t오송역서한이다음노블리스\t138:147".byteInputStream().use { CellBook.parseNames(it) }
        CellBook.use(CellBook.Table(roads, names))
    }
    private val go = Config.defaults().apply { cells += listOf("130:217", "129:220") }
    private fun v(d: String, final: Boolean = true) = Judge.judge(null, Call(0.5, 20, 30_000, "", d, d), go, final).verdict

    @Test fun gridId() {
        assertEquals("140:173", Grid.id(36.63, 127.47))
    }

    @Test fun paintedGrabs() {
        assertEquals(Verdict.GRAB, v("충북 청주시 흥덕구 덕암로103번길 28"))
        assertEquals(Verdict.GRAB, v("청주시 상당구 상당로 100"))
    }

    @Test fun unpaintedInSameCitySkips() {
        assertEquals(Verdict.SKIP, v("충북 청주시 흥덕구 오송생명14로 217"))
        assertEquals(Verdict.SKIP, v("충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트"))
    }

    @Test fun unknownCellInCity_skipsOnDetail_opensOnList() {
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 가경동 어딘가"))
        assertEquals(Verdict.MAYBE, v("청주시 흥덕구 가경동 어딘가", final = false))
    }

    @Test fun otherCityUnaffected() {
        assertEquals(Verdict.GRAB, v("진천군 중앙로 1"))
        assertEquals(Verdict.GRAB, v("세종 조치원읍"))
    }

    @Test fun noCellsNoLimit() {
        val c = Config.defaults()
        assertEquals(Verdict.GRAB, Judge.judge(null, Call(0.5, 20, 30_000, "", "청주시 흥덕구 오송생명14로 217", ""), c, true).verdict)
    }
}
