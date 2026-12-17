package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** 15분 이후 요금 (선우 12-17): 기본 꺼짐이면 예전 계산 그대로, 켜면 15분 뒤 분당 단가·20분 뒤 할인율·30분 뒤 단가. */
class LateFareTest {
    @Test fun offKeepsOldFare() {
        val c = Config()
        assertFalse(c.lateOn)
        assertEquals(16_000, c.needPrice(15))
        assertEquals(20_000, c.needPrice(24))
        assertEquals(26_400, c.needPrice(40))
    }

    @Test fun onUpTo15IsUnchanged() {
        val c = Config().apply { lateOn = true }
        for (m in 0..15) assertEquals(Config().needPrice(m), c.needPrice(m))
    }

    @Test fun onAfter15() {
        val c = Config().apply { lateOn = true }
        assertEquals(16_700, c.needPrice(16))
        assertEquals(19_500, c.needPrice(20))
        assertEquals(21_400, c.needPrice(23))   // 19,500 + 3 x 630 = 21,390 → 100원 단위
        assertEquals(25_800, c.needPrice(30))   // 19,500 + 10 x 630
        assertEquals(27_100, c.needPrice(31))
        assertEquals(38_800, c.needPrice(40))
    }

    @Test fun late30ZeroKeepsCutFare() {
        val c = Config().apply { lateOn = true; late30Fare = 0 }
        assertEquals(26_400, c.needPrice(31))
    }

    @Test fun neverDropsAsMinutesGrow() {
        val c = Config().apply { lateOn = true }
        var prev = 0
        for (m in 0..120) { val v = c.needPrice(m)!!; assert(v >= prev) { "${m}분 $v < $prev" }; prev = v }
    }

    @Test fun jsonKeepsSettings() {
        val c = Config().apply { lateOn = true; lateFare = 650; lateRate = 12; late30Fare = 1_100 }
        val b = Config.fromJson(c.toJson())
        assertEquals(true, b.lateOn); assertEquals(650, b.lateFare); assertEquals(12, b.lateRate); assertEquals(1_100, b.late30Fare)
        assertFalse(Config.fromJson(Config().toJson()).lateOn)
    }
}
