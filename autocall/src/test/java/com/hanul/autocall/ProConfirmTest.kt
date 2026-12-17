package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 12-17 21:40~21:41 기록: 프로 단독배정 팝업('단독배정 확인')을 못 알아봐 뒤이은 '도착지를 확인해주세요!' 창에서 금액·거리를 못 읽었다. */
class ProConfirmTest {
    private val pkg = "com.kakao.wheel.driver"
    private val popup = """
단독배정 확인 @526,1075,878,1162 #1
[누름] ⟨묶음⟩ 단독배정 확인 @324,1018,1080,1219 #1
넘기기 @78,1075,246,1162 #1
[누름] ⟨묶음⟩ 넘기기 @0,1018,324,1219 #1
프로 단독배정 @364,1255,716,1342 #1
도보 553m / 약 9분 @272,1426,809,1513 #1
가경동 @456,1537,624,1624 #1
힐스테이트청주센트럴2차아파트 @130,1648,951,1735 #1
충북 청주 청원구 주성동 @48,1879,1032,1957 #1
카드 | 확정 @108,2111,312,2176 #1
실제수익 @422,2111,590,2176 #1
16,000 @614,2087,912,2199 #1
콜밭도착 @844,1963,984,2018 #1
""".trim()
    private val detail = """
프로 단독배정 @364,858,716,945 #1
도착지를 확인해주세요! @244,1029,837,1116 #1
충북 청주 청원구 주성동 @120,1140,960,1227 #1
율량5단지선광로즈웰2차아파트 501동 @120,1251,960,1425 #1
약 21분 운행 @375,1449,705,1536 #1
닫기 @157,1641,269,1728 #1
[누름] ⟨묶음⟩ 닫기 @72,1584,353,1785 #1
단독배정 수락 @505,1641,857,1728 #1
[누름] ⟨묶음⟩ 단독배정 수락 @353,1584,1008,1785 #1
""".trim()

    @Test fun popupWithConfirmLabelIsRecognized() {
        val s = DumpTest.parse(popup, pkg)
        val b = Flow.popupButtons(s)
        assertNotNull(b)
        assertEquals("단독배정 확인", b!!.first.all)
        assertEquals("넘기기", b.second.all)
    }

    @Test fun plainConfirmStillWorks() {
        val s = DumpTest.parse(popup.replace("단독배정 확인", "확인"), pkg)
        assertEquals("확인", Flow.popupButtons(s)!!.first.all)
    }

    @Test fun noPopupWithoutPassButton() {
        val s = DumpTest.parse(detail, pkg)
        assertNull(Flow.popupButtons(s))
    }

    @Test fun detailFilledFromPopup() {
        val p = CallReader.popup(DumpTest.parse(popup, pkg))
        val d = CallReader.detail(DumpTest.parse(detail, pkg))
        assertNull(d.price)
        val m = CallReader.match(d, listOf(p))
        assertNotNull(m)
        val f = CallReader.fill(d, m!!)
        assertEquals(16000, f.price)
        assertEquals(21, f.minutes)
        assertEquals(0.553, f.startKm!!, 0.001)
    }
}
