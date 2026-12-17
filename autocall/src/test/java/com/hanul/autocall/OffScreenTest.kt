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

    /** 3번: 카드가 밀려 들어오는 중(화면 밖에 '출발'·'도착')이면 새로고침을 잠깐 미룬다. */
    @Test
    fun arrivingCardDetected() {
        val sliding = listOf(t("출발", 1209, 329, 1301, 401), t("도착", 1209, 425, 1301, 497), t("새로고침", 749, 2265, 933, 2337))
        assertTrue(Snapshot.arriving(sliding, 1080))
        // 화면 안 카드·화면 밖 글자 하나만·폭 모름이면 아님
        assertEquals(false, Snapshot.arriving(listOf(t("출발", 20, 329, 100, 401), t("도착", 20, 425, 100, 497)), 1080))
        assertEquals(false, Snapshot.arriving(listOf(t("출발", 1209, 329, 1301, 401)), 1080))
        assertEquals(false, Snapshot.arriving(sliding, 0))
    }

    @Test
    fun onScreenNodesStay() {
        val shown = listOf(t("새로고침", 749, 2265, 933, 2337), t("정렬옵션", 0, 2226, 538, 2376, true), t("넓은 칸", -20, 0, 1119, 100))
        assertEquals(3, Snapshot.onScreen(shown, 1080).size)
        // 화면 폭을 모르면 그대로
        assertEquals(1, Snapshot.onScreen(listOf(t("x", 2000, 0, 2100, 50)), 0).size)
    }
}

/** 프로 단독배정 콜카드 ('실제 수익' 이름표, '확인'을 눌러야 상세): 12-11 22:41 기록 좌표를 화면 안으로 옮긴 것. */
class ProCardTest {
    private val pkg = "com.kakao.wheel.driver"
    private fun t(text: String, l: Int, top: Int, r: Int, b: Int, clickable: Boolean = false) =
        Node(pkg, null, text, text, Box(l, top, r, b), clickable)

    private val base = listOf(
        t("출발", 72, 329, 164, 401), t("분평동 404m", 194, 329, 482, 401),
        t("도착", 72, 425, 164, 497), t("충북 청주 서원구 분평동", 194, 425, 693, 497),
        t("약 6분 운행", 194, 497, 434, 569),
        t("실제 수익", 72, 569, 164, 713), t("카드 | 확정 | 12,800", 194, 569, 672, 641),
        t("콜밭도착", 230, 659, 370, 714), t("프로 단독배정", 415, 759, 704, 831),
        Node(pkg, null, "", "출발 분평동 404m 도착 충북 청주 서원구 분평동 약 6분 운행 실제 수익 카드 | 확정 | 12,800 콜밭도착 프로 단독배정", Box(36, 281, 1083, 846), true),
        t("출발지", 24, 831, 270, 903), t("도착지", 270, 828, 810, 900), t("실제수익", 810, 828, 1080, 900),
        t("새로고침", 749, 2265, 933, 2337, true),
    )

    @Test
    fun readsProCardAndWaitsForConfirm() {
        val card = CallReader.card(Snapshot(base, setOf(pkg)))!!
        assertEquals(12800, card.call.price)
        assertEquals(6, card.call.minutes)
        assertEquals(0.404, card.call.startKm!!, 0.001)
        assertTrue(card.waitConfirm)
    }

    @Test
    fun pressesConfirmWhenShown() {
        val ok = t("확인", 600, 870, 1040, 980, true)
        val card = CallReader.card(Snapshot(base + ok, setOf(pkg)))!!
        assertEquals(false, card.waitConfirm)
        assertEquals("확인", card.call.row!!.all)
    }
}
