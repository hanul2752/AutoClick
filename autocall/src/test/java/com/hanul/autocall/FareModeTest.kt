package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 요금 모드 (선우, 12-12): 평소·비·눈·탈출, 구간 할인과 업단가는 함께 안 켜짐. */
class FareModeTest {
    @Test fun normalByDefault() {
        val c = Config()
        assertEquals(FareMode.NORMAL, c.fareMode)
        assertTrue(c.stepDownOn)
        assertFalse(c.upOn)
    }

    @Test fun upTurnsOffDiscount() {
        val c = Config()
        c.setUp(true)
        assertEquals(FareMode.RAIN, c.fareMode)
        assertFalse(c.stepDownOn)
        // 15분 콜: 12,000 + 5단계×800 + 15×150, 할인 없음
        assertEquals(0, c.stepDown(15))
        assertEquals(18_250, c.needPrice(15)!! + c.upFor(15))
    }

    @Test fun discountTurnsOffUp() {
        val c = Config()
        c.setUp(true)
        c.setStepDown(true)
        assertEquals(FareMode.NORMAL, c.fareMode)
        assertFalse(c.upOn)
        assertEquals(15_200, c.needPrice(15)!! - c.stepDown(15))
    }

    @Test fun turningOffKeepsOther() {
        val c = Config()
        c.setStepDown(false)
        assertFalse(c.upOn)
        assertFalse(c.stepDownOn)
        assertEquals(FareMode.NORMAL, c.fareMode)
    }

    @Test fun upOffTurnsDiscountOn() {
        val c = Config()
        c.setUp(true)
        c.setUp(false)
        assertTrue(c.stepDownOn)
        assertEquals(FareMode.NORMAL, c.fareMode)
    }

    @Test fun ruralIsSeparate() {
        val c = Config()
        c.ruralFareOn = true
        c.setUp(true)
        assertTrue(c.ruralFareOn)
    }

    @Test fun escapeWins() {
        val c = Config()
        c.setUp(true)
        c.escapeOn = true
        assertEquals(FareMode.ESCAPE, c.fareMode)
        assertEquals(15_000, c.escapePrice(15))
    }
}
