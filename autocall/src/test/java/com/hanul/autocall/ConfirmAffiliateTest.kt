package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 선우 12-12: '도착지를 확인해주세요!' 창이 뜨면 제휴콜 → '제휴콜 수동 수락'이 똑같이 적용. */
class ConfirmAffiliateTest {
    private val sejong = """
도착지를 확인해주세요! @244,966,837,1053 #1
세종 조치원읍 @120,1077,960,1164 #1
세종e편한세상아파트 @271,1188,809,1275 #1
약 25분 운행 @375,1299,705,1386 #1
닫기 @157,1491,269,1578 #1
[누름] ⟨묶음⟩ 닫기 @72,1434,353,1635 #1
수락 @625,1491,737,1578 #1
[누름] ⟨묶음⟩ 수락 @353,1434,1008,1635 #1
""".trim()

    @Test fun confirmDialogIsAffiliate() {
        val c = CallReader.detail(DumpTest.parse(sejong))
        assertTrue(c.full, Judge.affiliate(c))
        val cfg = Config.defaults()
        assertEquals(null, Judge.manual(c, cfg))
        cfg.manualAffiliate = true
        assertEquals("제휴콜", Judge.manual(c, cfg))
    }
}
