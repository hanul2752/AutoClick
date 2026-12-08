package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** 1동·2동으로 나눈 동: 조각 찾기와 금액. */
class SplitsTest {
    private val table = File("src/main/assets/split.tsv").useLines { Splits.parse(it) }

    @Test fun road() = assertEquals("흥덕구 복대1동", Splits.piece(table, "청주시흥덕구 복대동 복대로 200", "복대로", 200))
    @Test fun road2() = assertEquals("흥덕구 복대2동", Splits.piece(table, "청주시흥덕구 복대동 복대로 120", "복대로", 120))
    @Test fun literal() = assertEquals("청원구 내덕2동", Splits.piece(null as Splits.Table?, "청주시청원구 내덕2동", null, null))
    @Test fun unknown() = assertEquals(null, Splits.piece(table, "청주시흥덕구 복대동", null, null))
    @Test fun notSplit() = assertEquals(null, Splits.piece(table, "청주시흥덕구 가경동", null, null))

    private val spot = Spot("가경동").apply {
        prices["흥덕구 복대1동"] = 12800
        prices["흥덕구 복대2동"] = 13600
        prices["흥덕구 가경동"] = 12000
    }

    @Test fun findPiece() = assertEquals(12800, spot.find("청주시흥덕구 복대동", "흥덕구 복대1동")!!.second)
    @Test fun findUnknownHigher() = assertEquals(13600, spot.find("청주시흥덕구 복대동")!!.second)
    @Test fun findOther() = assertEquals(12000, spot.find("청주시흥덕구 가경동")!!.second)

    @Test fun oldWholeKey() {
        val old = Spot("x").apply { prices["흥덕구 복대동"] = 15000 }
        assertEquals(15000, old.find("청주시흥덕구 복대동")!!.second)
    }

    @Test fun judgeUsesPiece() {
        val c = Config.defaults().apply { spots.clear(); spots += spot; here = "가경동" }
        fun v(dest: String, price: Int) = Judge.judge(null, Call(1.0, 10, price, "출발", dest, dest), c, true).verdict
        assertEquals(Verdict.GRAB, v("청주시흥덕구 복대1동", 12800))
        assertEquals(Verdict.SKIP, v("청주시흥덕구 복대동", 12800)) // 몰라서 높은 금액 13,600
        assertEquals(Verdict.GRAB, v("청주시흥덕구 복대동", 13600))
    }
}
