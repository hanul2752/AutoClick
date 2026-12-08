package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 출발지 거리: km와 m 모두 읽는다. */
class DistanceTest {
    @Test fun km() = assertEquals(1.2, CallReader.km("도보 1.2km")!!, 1e-9)
    @Test fun kmUpper() = assertEquals(3.0, CallReader.km("3 KM")!!, 1e-9)
    @Test fun meters() = assertEquals(0.85, CallReader.km("도보 850m")!!, 1e-9)
    @Test fun metersComma() = assertEquals(1.2, CallReader.km("1,200m")!!, 1e-9)
    @Test fun metersSpace() = assertEquals(0.5, CallReader.km("500 m")!!, 1e-9)
    @Test fun none() = assertNull(CallReader.km("운행 15분"))
    @Test fun notWord() = assertNull(CallReader.km("5mart"))
}
