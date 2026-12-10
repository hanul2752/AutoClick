package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** 티맵 상세 (2.8.1 선우 화면 녹화): '닫기' · '콜 수락하기' 버튼. */
class TmapDetailTest {
    private val tmap = "com.skt.tmap.driver"
    private fun n(t: String, l: Int, top: Int, r: Int, b: Int, click: Boolean = false) = Node(tmap, null, t, t, Box(l, top, r, b), click)

    private val screen = Snapshot(listOf(
        n("티맵콜", 30, 650, 90, 680),
        n("카드", 30, 710, 80, 740), n("13,600", 100, 700, 260, 760),
        n("이동", 30, 830, 80, 860), n("도보 12분", 100, 820, 220, 860), n("약 1.1km", 225, 825, 320, 860),
        n("출발", 30, 890, 80, 920), n("수곡동 수곡2동행정복지센터", 100, 880, 420, 925),
        n("약 19분 운행", 100, 940, 240, 975),
        n("도착", 30, 1000, 80, 1030), n("청주시 상당구 용담동 주성고등학교", 100, 990, 500, 1035),
        n("닫기", 30, 1090, 180, 1160, click = true), n("콜 수락하기", 200, 1090, 500, 1160, click = true),
    ), setOf(tmap))

    @Test fun readsDetail() {
        assertNotNull(CallReader.tmapAccept(screen))
        val c = CallReader.detail(screen)
        assertEquals(19, c.minutes)
        assertEquals(13600, c.price)
        assertEquals(1.1, c.startKm!!, 0.001)
        assertEquals("청주시 상당구 용담동 주성고등학교", c.dest)
    }

    @Test fun closeButton() {
        val s = screen.only(tmap)
        assertEquals("닫기", (s.button("거절") ?: s.button("닫기"))?.text)
    }
}
