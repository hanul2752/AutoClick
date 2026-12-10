package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

class TripTest {
    @Test fun buttons() {
        assertEquals(TripButton.START, TripButton.of(listOf("운행 시작")))
        assertEquals(TripButton.START, TripButton.of(listOf("", "운행시작")))
        assertEquals(TripButton.DONE, TripButton.of(listOf("운행 완료")))
        assertEquals(TripButton.DONE, TripButton.of(listOf("운행완료하기")))
        assertEquals(null, TripButton.of(listOf("수락")))
        // 긴 안내문 속 글자는 버튼이 아님
        assertEquals(null, TripButton.of(listOf("고객님을 태운 뒤 운행 시작 버튼을 눌러 주세요")))
    }
}
