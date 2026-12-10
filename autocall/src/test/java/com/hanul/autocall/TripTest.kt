package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

class TripTest {
    @Test fun buttons() {
        assertEquals(TripButton.START, TripButton.of(listOf("운행 시작")))
        assertEquals(TripButton.START, TripButton.of(listOf("", "운행시작")))
        assertEquals(TripButton.DONE, TripButton.of(listOf("운행 완료")))
        assertEquals(TripButton.DONE, TripButton.of(listOf("운행완료하기")))
        assertEquals(TripButton.ACCEPT, TripButton.of(listOf("수락")))
        assertEquals(TripButton.ACCEPT, TripButton.of(listOf("콜 수락하기")))
        assertEquals(TripButton.ACCEPT, TripButton.of(listOf("콜수락")))
        assertEquals(null, TripButton.of(listOf("자동 수락")))
        assertEquals(null, TripButton.of(listOf("거절")))
        assertEquals(TripButton.ACCEPT, TripButton.of(listOf("콜 수락하기", "콜 수락하기")))
        // 콜 줄·카드를 누른 것 (안에 '수락' 글자가 있어도) 은 수락이 아님
        assertEquals(null, TripButton.of(listOf("0.1km", "서초동", "25,000", "수락")))
        // 긴 안내문 속 글자는 버튼이 아님
        assertEquals(null, TripButton.of(listOf("고객님을 태운 뒤 운행 시작 버튼을 눌러 주세요")))
    }
}
