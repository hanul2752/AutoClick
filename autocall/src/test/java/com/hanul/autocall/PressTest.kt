package com.hanul.autocall

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 누른 뒤 눌렸는지 확인 (선우 12-11: 안 눌리면 바로 다시). */
class PressTest {
    @Test fun clickEventConfirms() {
        val c = PressCheck()
        val t = c.start("com.kakao.driver")
        assertTrue(c.confirm("com.kakao.driver"))
        assertFalse(c.missed(t))
    }

    @Test fun noEventIsMissed() {
        val c = PressCheck()
        val t = c.start("com.kakao.driver")
        assertTrue(c.missed(t))
    }

    @Test fun otherAppDoesNotConfirm() {
        val c = PressCheck()
        val t = c.start("com.kakao.driver")
        assertFalse(c.confirm("com.android.systemui"))
        assertTrue(c.missed(t))
    }

    @Test fun newerPressReplacesOlder() {
        val c = PressCheck()
        val old = c.start("com.kakao.driver")
        val now = c.start("com.kakao.driver")
        assertFalse(c.missed(old))
        assertTrue(c.missed(now))
        c.clear()
        assertFalse(c.missed(now))
    }
}
