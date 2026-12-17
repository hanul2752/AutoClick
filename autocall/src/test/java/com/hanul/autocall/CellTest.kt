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
            청주시흥덕구	덕암로103번길	20	30	130:217
            청주시흥덕구	오송생명14로	217	217	138:147
            청주시상당구	상당로	100	100	129:220
            진천군	중앙로	1	1	160:180
        """.trimIndent().byteInputStream().use { CellBook.parseRoads(it) }
        val names = "청주시흥덕구\t오송역서한이다음노블리스\t138:147".byteInputStream().use { CellBook.parseNames(it) }
        CellBook.use(CellBook.Table(roads, names))
    }
    private val go = Config.defaults().apply { cells += listOf("130:217", "129:220") }
    private fun v(d: String, final: Boolean = true) = Judge.judge(null, Call(0.5, 20, 30_000, "", d, d), go, final).verdict

    @Test fun gridId() {
        assertEquals("280:346", Grid.id(36.63, 127.47))
    }

    @Test fun splitOld500m() {
        // 예전 500m 칸 140:173 → 250m 칸 4개 (예전 칸 안의 점은 그중 하나)
        assertEquals(listOf("280:346", "280:347", "281:346", "281:347"), Grid.split("140:173"))
    }

    @Test fun cellsFile() {
        // PC 칠하기 파일: '#' 설명 줄·빈 줄·잘못된 줄은 빼고, 같은 칸은 한 번만
        val l = Grid.parseFile("# 바로콜 칸 (250m) 3칸\r\n280:346\n\n281:347\nabc\n280:346\n 12:5 \n")
        assertEquals(listOf("280:346", "281:347", "12:5"), l)
        assertEquals("# 바로콜 칸 (250m) 3칸\n12:5\n280:346\n281:347\n", Grid.fileText(l))
        assertEquals(l.toSet(), Grid.parseFile(Grid.fileText(l)).toSet())
    }

    @Test fun paintedGrabs() {
        assertEquals(Verdict.GRAB, v("충북 청주시 흥덕구 덕암로103번길 28"))
        assertEquals(Verdict.GRAB, v("청주시 상당구 상당로 100"))
    }

    /** 21번: 안 칠한 곳은 조건이 맞아도 수락은 직접 (열어 둠). 금액이 모자라면 그대로 안 잡음. */
    @Test fun unpaintedInSameCityOpens() {
        assertEquals(Verdict.OPEN, v("충북 청주시 흥덕구 오송생명14로 217"))
        assertEquals(Verdict.OPEN, v("충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트"))
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(0.5, 20, 5_000, "", "충북 청주시 흥덕구 오송생명14로 217", ""), go, true).verdict)
    }

    @Test fun unknownCellInCity_opensOnDetail_opensOnList() {
        assertEquals(Verdict.OPEN, v("청주시 흥덕구 가경동 어딘가"))
        assertEquals(Verdict.MAYBE, v("청주시 흥덕구 가경동 어딘가", final = false))
    }

    /** 21번: 안 칠했지만 비선호지역이고 설정 금액 이상이면 자동 수락, 미만이면 열어 둠. */
    @Test fun unpaintedDislikeGrabsAtSetPrice() {
        val c = Config.defaults().apply { cells += listOf("130:217"); dislikes += FixedArea(name = "흥덕구", places = "흥덕구", price = 20_000) }
        fun j(price: Int) = Judge.judge(null, Call(0.5, 20, price, "", "충북 청주시 흥덕구 오송생명14로 217", ""), c, true).verdict
        assertEquals(Verdict.GRAB, j(20_000))
        assertEquals(Verdict.OPEN, j(19_000))
    }

    /** 21번: 칠한 칸이 하나도 없는 시·군(대전 등)도 안 칠한 곳이라 수락은 직접. */
    @Test fun cityWithoutPaintedCells_opens() {
        assertEquals(Verdict.OPEN, v("대전시 유성구 봉명동"))
    }

    @Test fun townOnlyOpensForManual() {
        // 읍·면까지만 나온 도착지: 상세면 열어 두고 직접, 목록이면 상세를 열어 본다 (선우 12-11)
        assertEquals(CellBook.TOWN, CellBook.judge(null, "충북 청주시 흥덕구 오송읍", go.cells))
        assertEquals(Verdict.OPEN, v("충북 청주시 흥덕구 오송읍"))
        assertEquals(Verdict.MAYBE, v("충북 청주시 흥덕구 오송읍", final = false))
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(0.5, 20, 5_000, "", "청주시 흥덕구 오송읍", ""), go, true).verdict)
    }

    @Test fun otherCityUnpainted_opens() {
        assertEquals(Verdict.OPEN, v("진천군 중앙로 1"))
        assertEquals(Verdict.OPEN, v("세종 조치원읍"))
    }

    @Test fun noCellsNoLimit() {
        val c = Config.defaults()
        assertEquals(Verdict.GRAB, Judge.judge(null, Call(0.5, 20, 30_000, "", "청주시 흥덕구 오송생명14로 217", ""), c, true).verdict)
    }

    /** 실제 자료(위치정보요약DB로 만든 assets). */
    @Test fun realData() {
        val t = CellBook.Table(
            File("src/main/assets/cells.tsv").inputStream().use { CellBook.parseRoads(it) },
            File("src/main/assets/cellnames.tsv").inputStream().use { CellBook.parseNames(it) })
        assertEquals("273:289", CellBook.find(t, "충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트")?.cell)
        assertEquals("273:289", CellBook.find(t, "충북 청주시 흥덕구 오송생명14로 217")?.cell)
        // 교서로 1 (청주 영동, 북위 36.637 동경 127.486)
        assertEquals(Grid.id(36.6369, 127.4861), CellBook.find(t, "청주시 상당구 교서로 1")?.cell)
        assertEquals(true, CellBook.find(t, "충북 청주시 흥덕구 덕암로103번길 28") != null)
    }
}
