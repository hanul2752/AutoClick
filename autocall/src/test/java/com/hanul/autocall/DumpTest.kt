package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 기록의 '화면 글자'를 다시 화면으로 읽어 검사에 쓸 수 있는지 확인. */
class DumpTest {
    companion object {
        private val LINE = Regex("""^(\[누름] )?(⟨묶음⟩ )?(.*) @(-?\d+),(-?\d+),(-?\d+),(-?\d+)(?: #(\d+))?$""")

        /** 보내 준 기록의 [화면 글자] 부분을 Snapshot으로 되돌린다. */
        fun parse(dump: String): Snapshot {
            val nodes = dump.lines().mapNotNull { l ->
                val m = LINE.find(l) ?: return@mapNotNull null
                val g = m.groupValues
                val click = g[1]; val group = g[2]; val text = g[3]
                val box = Box(g[4].toInt(), g[5].toInt(), g[6].toInt(), g[7].toInt())
                val w = g[8].toIntOrNull() ?: 0
                if (group.isNotEmpty()) Node("app", null, "", text, box, click.isNotEmpty(), w)
                else Node("app", null, text, text, box, click.isNotEmpty(), w)
            }
            return Snapshot(nodes, setOf("app"))
        }
    }

    @Test fun roundTrip() {
        val nodes = listOf(
            Node("app", null, "", "1.9km 강서제1동 청주시흥덕구 가경동 16,000", Box(0, 705, 857, 880), true),
            Node("app", null, "1.9km", "1.9km", Box(20, 745, 135, 790), false),
            Node("app", null, "강서제1동", "강서제1동", Box(20, 798, 190, 842), false),
            Node("app", null, "청주시흥덕구 가경동", "청주시흥덕구 가경동", Box(230, 745, 645, 790), false),
            Node("app", null, "16,000", "16,000", Box(650, 745, 775, 790), false),
        )
        val dump = Snapshot(nodes, setOf("app")).dump()
        assertTrue(dump.contains("[누름] ⟨묶음⟩ 1.9km"))
        val back = parse(dump)
        val c = CallReader.list(back, emptyList()).single()
        assertEquals("청주시흥덕구 가경동", c.dest)
        assertEquals(16000, c.price)
    }

    @Test fun practiceIsDefault() {
        assertTrue(Config.defaults().practice)
    }
}
