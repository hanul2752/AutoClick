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

    // 쉼표 소수점: '11,2km'는 11.2km (예전엔 2.0km로 잘못 읽혀 최대 거리를 통과)
    @Test fun commaDecimal() = assertEquals(11.2, CallReader.km("11,2km")!!, 1e-9)
    @Test fun commaDecimal20() = assertEquals(20.2, CallReader.km("20,2km")!!, 1e-9)
    @Test fun commaDecimalSpaceWalk() = assertEquals(11.2, CallReader.km("도보 11,2 km")!!, 1e-9)
    @Test fun commaDecimalTwoDigits() = assertEquals(11.25, CallReader.km("11,25km")!!, 1e-9)
    @Test fun commaDecimalUpper() = assertEquals(11.2, CallReader.km("11,2KM")!!, 1e-9)

    // 기존 읽기는 그대로
    @Test fun dotKm() = assertEquals(11.2, CallReader.km("11.2km")!!, 1e-9)
    @Test fun intKm() = assertEquals(11.0, CallReader.km("11km")!!, 1e-9)
    @Test fun spaceKm() = assertEquals(11.5, CallReader.km("11.5 km")!!, 1e-9)
    @Test fun plainMeters() = assertEquals(11.2, CallReader.km("11200m")!!, 1e-9)
    @Test fun thousandsMeters() = assertEquals(11.2, CallReader.km("11,200m")!!, 1e-9)
    // 쉼표 뒤 세 자리 + km는 근거가 없어 현행 유지(1,200km)
    @Test fun thousandsKmUnchanged() = assertEquals(1200.0, CallReader.km("1,200km")!!, 1e-9)
    // 쉼표 소수점은 km에만 적용(m는 현행)
    @Test fun commaMetersUnchanged() = assertEquals(0.002, CallReader.km("11,2m")!!, 1e-9)
}
