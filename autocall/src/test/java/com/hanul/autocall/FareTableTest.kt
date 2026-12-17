package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 현재 요금표 보기 (선우 12-17): 표 값은 판정이 쓰는 needPrice·upFor·stepDown과 같아야 한다. */
class FareTableTest {
    @Test fun defaultTable() {
        val t = Config.defaults().fareTable()
        assertEquals(5, t.first().minutes); assertEquals(40, t.last().minutes)
        assertEquals(12_000, t.first { it.minutes == 5 }.fare)
        assertEquals("기본", t.first { it.minutes == 5 }.setting)
        // 6분: 추가 800 − 할인 800
        assertEquals(12_000, t.first { it.minutes == 6 }.fare)
        assertEquals("추가 +800 · 할인 −800", t.first { it.minutes == 6 }.setting)
        assertEquals(12_000 + 18 * 800, t.first { it.minutes == 40 }.fare)
        assertNull(t.first().ruralFare)
    }

    @Test fun sameAsJudgeFormula() {
        val c = Config.defaults().apply { ruralFareOn = true }
        c.fareTable().forEach { r ->
            assertEquals(c.needPrice(r.minutes)!! + c.upFor(r.minutes) - c.stepDown(r.minutes), r.fare)
            assertEquals(c.needPrice(r.minutes)!! + c.upFor(r.minutes) + c.ruralFare * r.minutes, r.ruralFare)
        }
    }

    @Test fun upFareTurnsOffDiscount() {
        val c = Config.defaults().apply { setUp(true) }
        val r = c.fareTable().first { it.minutes == 10 }
        assertTrue(r.setting.contains("업단가") && !r.setting.contains("할인"))
        assertEquals(c.needPrice(10)!! + 10 * c.upFare, r.fare)
    }
}
