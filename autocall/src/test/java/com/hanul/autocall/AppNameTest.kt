package com.hanul.autocall

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 시작하기가 여는 앱: 이름이 정확히 '카카오 T 대리 기사용'인 앱만 (선우 12-19). */
class AppNameTest {
    @Test fun exactNameOnly() {
        assertTrue(CallApps.sameAppName("카카오 T 대리 기사용"))
        assertTrue(CallApps.sameAppName("카카오T 대리기사용"))
        assertFalse(CallApps.sameAppName("콜마너"))
        assertFalse(CallApps.sameAppName("카카오 T 대리"))
        assertFalse(CallApps.sameAppName("카카오 T 대리 기사용 베타"))
        assertFalse(CallApps.sameAppName("카카오톡"))
    }
}
