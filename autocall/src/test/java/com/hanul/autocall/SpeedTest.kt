package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 수락 속도 점검 (12-11): 빠르게 바꾼 찾기가 예전 결과와 같은지, 그리고 판정이 충분히 빠른지. */
class SpeedTest {
    private val names = File("src/main/assets/cellnames.tsv").inputStream().use { CellBook.parseNames(it) }

    @Test fun nameIndexSameAsScan() {
        val idx = Substrings(names) { it.first }
        val dests = listOf("청주시서원구산남동지웰시티", "청주상당구용암동현대아파트", "오창읍양청리45", "아무것도없음", "", "가")
        for (d in dests) assertEquals(d, names.filter { d.contains(it.first) }, idx.within(d))
    }

    @Test fun shortNamesStillFound() {
        val idx = Substrings(listOf("가", "가나", "나다라")) { it }
        assertEquals(listOf("가", "가나", "나다라"), idx.within("가나다라"))
        assertEquals(emptyList<String>(), idx.within("라"))
    }

    @Test fun limitedFollowsCellChanges() {
        val t = CellBook.Table(mapOf("가경로" to listOf(CellBook.Range(1, 9, CellBook.Hit("청주시흥덕구", "1:1")), CellBook.Range(10, 20, CellBook.Hit("증평군", "2:2")))), emptyList())
        val cells = mutableSetOf("1:1")
        assertEquals(setOf("청주시"), CellBook.limited(t, cells))
        cells.remove("1:1"); cells += "2:2"
        assertEquals(setOf("증평군"), CellBook.limited(t, cells))
    }

    @Test fun limitedNotFooledBySameHash() {
        // 크기·해시가 같은 다른 칸 묶음 (리뷰에서 찾은 예)
        val a = setOf("420:423", "427:341"); val b = setOf("421:424", "426:340")
        assertEquals(a.hashCode(), b.hashCode())
        val t = CellBook.Table(mapOf("가로" to listOf(CellBook.Range(1, 1, CellBook.Hit("청주시흥덕구", "420:423")), CellBook.Range(2, 2, CellBook.Hit("증평군", "421:424")))), emptyList())
        assertEquals(setOf("청주시"), CellBook.limited(t, a))
        assertEquals(setOf("증평군"), CellBook.limited(t, b))
    }

    @Test fun cellJudgeIsFast() {
        val roads = File("src/main/assets/cells.tsv").inputStream().use { CellBook.parseRoads(it) }
        val t = CellBook.Table(roads, names)
        val cells = File("src/main/assets/default_cells.txt").readLines().map { it.trim() }.filter { ':' in it }.toSet()
        repeat(200) { CellBook.find(t, "충북 청주 서원구 산남동 지웰시티"); CellBook.limited(t, cells) }
        val s = System.nanoTime()
        repeat(1000) { CellBook.find(t, "충북 청주 서원구 산남동 지웰시티"); CellBook.limited(t, cells) }
        val ms = (System.nanoTime() - s) / 1000 / 1e6
        // 예전(건물 이름 12,000개 훑기 + 칠한 칸 2,000칸 다시 셈)은 이 컴퓨터에서 0.3ms쯤. 넉넉히 잡아 1ms.
        assertTrue("칸 판단 ${ms}ms", ms < 1.0)
    }
}
