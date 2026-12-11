package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 도착지가 번지 없이 동까지만 나올 때(카카오 목록 '충북 청주 서원구 수곡동'): 다 칠한 동은 잡고, 안 칠한 동은 안 잡고, 일부만 칠한 동은 열어 두고 직접. */
class DongCellTest {
    init {
        Korea.use(Korea.build(File("src/main/assets/korea.tsv").readLines()))
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
        val dongs = """
            청주시서원구	수곡동	1:1=99,1:2=1
            청주시흥덕구	가경동	1:1=50,9:9=50
            청주시상당구	영동	9:9=100
            청주시서원구	장성동	9:8=60,9:9=40,1:1=1
        """.trimIndent().byteInputStream().use { CellBook.parseDongs(it) }
        CellBook.use(CellBook.Table(emptyMap(), emptyList(), dongs))
    }
    private val go = Config.defaults().apply { cells += listOf("1:1") }
    private fun v(d: String, final: Boolean = true) = Judge.judge(null, Call(0.5, 20, 30_000, "", d, d), go, final).verdict

    @Test fun mostlyPaintedDongGrabs() {
        assertEquals(Verdict.GRAB, v("충북 청주 서원구 수곡동"))
        assertEquals("", CellBook.judge(null, "충북 청주 서원구 수곡동", go.cells))
    }

    @Test fun unpaintedDongSkips() {
        assertEquals("9:8", CellBook.judge(null, "충북 청주 서원구 장성동", go.cells))
        assertEquals(Verdict.SKIP, v("충북 청주 서원구 장성동"))
    }

    @Test fun partlyPaintedDongOpensForManual() {
        assertEquals(CellBook.PARTIAL, CellBook.judge(null, "충북 청주 흥덕구 가경동", go.cells))
        assertEquals(Verdict.OPEN, v("충북 청주 흥덕구 가경동"))
        // 목록에서는 상세를 열어 상세 주소로 본다
        assertEquals(Verdict.MAYBE, v("충북 청주 흥덕구 가경동", final = false))
        // 금액이 모자라면 열지 않는다
        assertEquals(Verdict.SKIP, Judge.judge(null, Call(0.5, 20, 5_000, "", "청주 흥덕구 가경동", ""), go, true).verdict)
    }

    @Test fun sameNameOtherCityIgnored() {
        // 영동군 영동읍의 '영동'을 청주 상당구 영동으로 보지 않는다
        assertNull(CellBook.dongShare(CellBook.table(null), "충북 영동 영동읍", go.cells))
        assertTrue(CellBook.dongShare(CellBook.table(null), "청주 상당구 영동", go.cells) != null)
    }

    /** 실제 자료(dongs.tsv) + 기본 칠한 칸 2,039칸. */
    @Test fun realSugokPainted() {
        val t = CellBook.Table(emptyMap(), emptyList(), File("src/main/assets/dongs.tsv").inputStream().use { CellBook.parseDongs(it) })
        val cells = Grid.parseFile(File("src/main/assets/default_cells.txt").readText()).toSet()
        val s = CellBook.dongShare(t, "충북 청주 서원구 수곡동", cells)!!
        assertEquals("수곡동", s.dong.name)
        assertTrue(s.painted >= CellBook.DONG_IN)
        assertTrue(CellBook.dongShare(t, "충북 청주 흥덕구 가경동", cells)!!.painted >= CellBook.DONG_IN)
        assertTrue(CellBook.dongShare(t, "충북 청주 흥덕구 강서1동", cells) != null)
    }

    /** 지번 주소(실제 jibun.tsv): 도로명과 같은 칸. */
    @Test fun realJibun() {
        val a = "src/main/assets/"
        val t = CellBook.Table(File(a + "cells.tsv").inputStream().use { CellBook.parseRoads(it) }, emptyList(), emptyList(),
            File(a + "jibun.tsv").inputStream().use { CellBook.parseRoads(it) })
        // 교서로 1 = 상당구 영동 87-4
        assertEquals(CellBook.find(t, "청주시 상당구 교서로 1")?.cell, CellBook.find(t, "충북 청주시 상당구 영동 87-4")?.cell)
        assertEquals(CellBook.find(t, "청주시 상당구 교서로 1")?.cell, CellBook.find(t, "청주 상당구영동 87")?.cell)
        // 아파트 동·호수는 지번으로 보지 않는다
        assertNull(CellBook.find(t, "청주 서원구 어느아파트 101동 1203호"))
    }
}
