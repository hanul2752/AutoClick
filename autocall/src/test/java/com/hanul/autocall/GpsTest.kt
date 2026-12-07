package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

class GpsTest {
    @Test fun meters() {
        // 위도 0.01도 ≈ 1.11km
        assertEquals(1112.0, Gps.meters(36.60, 127.40, 36.61, 127.40), 2.0)
        assertEquals(0.0, Gps.meters(36.6, 127.4, 36.6, 127.4), 0.001)
    }
}
