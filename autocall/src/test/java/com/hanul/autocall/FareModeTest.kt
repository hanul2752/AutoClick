package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 업단가·구간 할인 (선우, 12-12): 업단가 켜면 할인 꺼짐, 끄면 켜짐, 함께 안 켜짐, 둘 다 끄기는 됨. */
class FareModeTest {
    @Test fun upTurnsOffDiscount() {
        val c = Config()
        c.setUp(true)
        assertFalse(c.stepDownOn)
        assertEquals(0, c.stepDown(15))
        assertEquals(18_250, c.needPrice(15)!! + c.upFor(15))
    }

    @Test fun upOffTurnsDiscountOn() {
        val c = Config()
        c.setUp(true)
        c.setUp(false)
        assertTrue(c.stepDownOn)
        assertEquals(15_200, c.needPrice(15)!! - c.stepDown(15))
    }

    @Test fun discountTurnsOffUp() {
        val c = Config()
        c.setUp(true)
        c.setStepDown(true)
        assertFalse(c.upOn)
    }

    @Test fun bothOff() {
        val c = Config()
        c.setStepDown(false)
        assertFalse(c.upOn)
        assertFalse(c.stepDownOn)
    }

    @Test fun neverBoth() {
        val c = Config()
        for (a in listOf(true, false)) for (b in listOf(true, false)) {
            c.setUp(a); c.setStepDown(b)
            assertFalse(c.upOn && c.stepDownOn)
            c.setStepDown(b); c.setUp(a)
            assertFalse(c.upOn && c.stepDownOn)
        }
    }
}
