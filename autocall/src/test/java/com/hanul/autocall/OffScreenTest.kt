package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 화면 밖(옆에서 밀려 들어오는 중) 글자는 읽지 않는다: 12-11 22:41 기록 (화면 폭 1080). */
class OffScreenTest {
    private val pkg = "com.kakao.wheel.driver"
    private fun t(text: String, l: Int, top: Int, r: Int, b: Int, clickable: Boolean = false) =
        Node(pkg, null, text, text, Box(l, top, r, b), clickable)

    @Test
    fun slidingCardIsSkipped() {
        // 콜카드가 화면 오른쪽 밖에 있을 때 (x 1137~2256)
        val sliding = listOf(
            t("출발", 1209, 329, 1301, 401), t("분평동 404m", 1331, 329, 1619, 401),
            t("도착", 1209, 425, 1301, 497), t("충북 청주 서원구 분평동", 1331, 425, 1830, 497),
            Node(pkg, null, "", "출발 분평동 404m 도착 충북 청주 서원구 분평동 약 6분 운행 실제 수익 카드 | 확정 | 12,800", Box(1173, 281, 2220, 846), true),
            t("새로고침", 1915, 2249, 2099, 2321),
        )
        assertTrue(Snapshot.onScreen(sliding, 1080).isEmpty())
    }

    @Test
    fun onScreenNodesStay() {
        val shown = listOf(t("새로고침", 749, 2265, 933, 2337), t("정렬옵션", 0, 2226, 538, 2376, true), t("넓은 칸", -20, 0, 1119, 100))
        assertEquals(3, Snapshot.onScreen(shown, 1080).size)
        // 화면 폭을 모르면 그대로
        assertEquals(1, Snapshot.onScreen(listOf(t("x", 2000, 0, 2100, 50)), 0).size)
    }
}
