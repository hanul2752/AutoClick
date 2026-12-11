package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 보고 닫은 콜 5분 기억 (선우 12-12). */
class SeenCallsTest {
    @Test fun keepsFiveMinutes() {
        assertEquals(300_000L, SeenCalls.KEEP_MS)
        val s = SeenCalls(null)
        assertFalse("a" in s)
        s.add("a")
        assertTrue("a" in s)
    }

    @Test fun savedTextRoundTrip() {
        val m = mapOf("오창읍|진천읍|21600" to 1234L, "x|y|" to 99L)
        assertEquals(m, SeenCalls.decode(SeenCalls.encode(m)))
        assertEquals(emptyMap<String, Long>(), SeenCalls.decode(""))
    }
}
