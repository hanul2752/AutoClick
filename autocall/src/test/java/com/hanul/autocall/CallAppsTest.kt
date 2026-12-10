package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 카카오·티맵을 같이 띄웠을 때 새로고침 고르기, 콜 제외 버튼. */
class CallAppsTest {
    private val kakao = "com.kakao.driver"
    private val tmap = "com.example.driver"

    private fun n(pkg: String, text: String, l: Int, t: Int, r: Int, b: Int) = Node(pkg, null, text, text, Box(l, t, r, b), false)

    // 왼쪽 티맵(콜카드 설정·오픈콜), 오른쪽 카카오
    private val both = Snapshot(listOf(
        n(tmap, "오픈콜", 600, 270, 740, 320), n(tmap, "콜카드 설정", 150, 1800, 330, 1850), n(tmap, "새로고침", 650, 1800, 780, 1850),
        n(kakao, "콜 대기", 1030, 130, 1180, 190), n(kakao, "새로고침", 1530, 1800, 1680, 1850),
    ), setOf(tmap, kakao))

    private fun pick(s: Snapshot, mode: String) = CallApps.pick(s, listOf("새로고침"), mode).map { it.pkg }

    @Test fun kakaoOnly() = assertEquals(listOf(kakao), pick(both, "kakao"))
    @Test fun tmapOnly() = assertEquals(listOf(tmap), pick(both, "tmap"))
    @Test fun bothLeftFirst() = assertEquals(listOf(tmap, kakao), pick(both, "both"))
    @Test fun mainIsKakao() = assertEquals(kakao, CallApps.mainPackage(both, listOf("새로고침")))

    @Test fun otherAppRefreshNotPressed() {
        // 화면을 나눠 띄운 다른 앱(채팅 등)의 '새로고침'·'티맵' 글자는 누르지 않음
        val chat = "com.anthropic.claude"
        val s = Snapshot(listOf(n(chat, "티맵 새로고침", 0, 0, 10, 10), n(chat, "새로고침", 0, 100, 10, 110)), setOf(chat))
        assertEquals(emptyList<String>(), pick(s, "both"))
        val s2 = Snapshot(both.nodes + s.nodes, both.packages + chat)
        assertEquals(listOf(tmap, kakao), pick(s2, "both"))
    }

    @Test fun singleAppFallback() {
        val one = Snapshot(listOf(n(tmap, "오픈콜", 0, 0, 10, 10), n(tmap, "새로고침", 0, 100, 10, 110)), setOf(tmap))
        assertEquals(listOf(tmap), pick(one, "kakao"))
    }

    private fun call(extra: String) = Call(1.0, 20, 50000, "출발", "청주시흥덕구 복대동", "청주시흥덕구 복대동 $extra")

    @Test fun exclude() {
        val c = Config.defaults()
        assertEquals(null, Judge.excluded(call("제휴"), c))
        c.excludeAffiliate = true
        assertEquals("제휴콜", Judge.excluded(call("제휴 | 20분"), c))
        assertEquals(Verdict.SKIP, Judge.judge(null, call("제휴"), c, true).verdict)
        c.excludeTmap = true
        c.excludeOpen = true
        assertEquals("티맵콜", Judge.excluded(call("티맵 콜"), c))
        assertEquals("오픈콜", Judge.excluded(call("오픈콜"), c))
        assertEquals(null, Judge.excluded(call(""), c))
    }

    @Test fun tmapAccept_onlyOne() {
        fun b(t: String, top: Int) = Node(tmap, null, t, t, Box(0, top, 100, top + 50), true)
        assertEquals("콜수락", CallReader.tmapAccept(Snapshot(listOf(b("거절", 900), b("콜수락", 900)), setOf(tmap)))?.text)
        // 목록 줄마다 콜수락이 있으면 상세가 아님
        assertEquals(null, CallReader.tmapAccept(Snapshot(listOf(b("콜수락", 300), b("콜수락", 600)), setOf(tmap))))
    }
}
