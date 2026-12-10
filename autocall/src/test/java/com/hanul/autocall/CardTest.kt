package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 콜카드 (콜 리스트 위쪽 카드): 사용자가 보낸 캡처의 글자·위치로 만든 검사. */
class CardTest {
    private val pkg = "kakao.driver"
    private fun t(text: String, l: Int, top: Int, r: Int, b: Int, clickable: Boolean = false) =
        Node(pkg, null, text, text, Box(l, top, r, b), clickable)

    private val cardNodes = listOf(
        t("콜 리스트", 80, 40, 260, 90), t("리스트 설정", 560, 40, 760, 90),
        Node(pkg, null, "", "출발 서초동 160m 도착 경기 분당구 판교역로 152 T 전화 | 약 25분 운행 요금 카드 | 확정 | 22,000 추천 무료보험 10점", Box(40, 140, 760, 560), true),
        t("출발", 70, 170, 130, 210), t("서초동", 160, 170, 260, 210), t("160m", 270, 172, 340, 208),
        Node(pkg, null, "", "", Box(660, 160, 740, 230), true),
        t("도착", 70, 230, 130, 270), t("경기 분당구 판교역로 152", 160, 230, 560, 270),
        t("T 전화 | 약 25분 운행", 160, 280, 520, 315),
        t("요금", 70, 340, 130, 380), t("카드 | 확정 | 22,000", 160, 340, 460, 380),
        t("추천", 160, 400, 230, 440), t("무료보험", 240, 400, 360, 440), t("10점", 370, 400, 440, 440),
        t("출발지", 60, 600, 160, 640), t("도착지", 260, 600, 360, 640), t("요금", 600, 600, 660, 640),
        Node(pkg, null, "", "0.1km 서초동 서울 송파구 신천동 추천 | 30분 25,000 카드 | 확정", Box(40, 660, 760, 800), true),
        t("0.1km", 60, 680, 160, 720), t("서초동", 60, 740, 160, 780),
        t("서울 송파구 신천동", 260, 680, 520, 720), t("추천 | 30분", 260, 740, 420, 780),
        t("25,000", 600, 680, 720, 720), t("카드 | 확정", 600, 740, 720, 780),
        t("새로고침", 300, 1500, 460, 1550, true),
    )

    @Test fun readsCard() {
        val card = CallReader.card(Snapshot(cardNodes, setOf(pkg)))
        assertNotNull(card)
        val c = card!!.call
        assertEquals("서초동", c.start)
        assertEquals("경기 분당구 판교역로 152", c.dest)
        assertEquals(0.16, c.startKm!!, 1e-9)
        assertEquals(25, c.minutes)
        assertEquals(22000, c.price)
        assertNotNull(card.close)
        assertEquals(660, card.close!!.bounds.left)
        assertEquals(140, c.row!!.bounds.top)
        // 운행 25분 → 20,000원 필요 → 잡음. 기본 금액 15,000원이면 23,000원 필요 → 안 잡음
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults(), false).verdict)
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { basePrice = 15000 }, false).verdict)
    }

    @Test fun listHeaderIsNotCard() {
        // 목록 머리글(출발지·도착지·요금)만 있으면 콜카드가 아니다.
        assertNull(CallReader.card(Snapshot(cardNodes.filter { it.bounds.top >= 600 }, setOf(pkg))))
    }

    @Test fun listStillReadsRows() {
        val calls = CallReader.list(Snapshot(cardNodes, setOf(pkg)), listOf("새로고침"))
        val card = CallReader.card(Snapshot(cardNodes, setOf(pkg)))!!
        val rows = calls.filter { c -> c.row?.bounds?.let { card.box.overlapsRows(it) } != true }
        assertEquals(1, rows.size)
        assertEquals("서울 송파구 신천동", rows[0].dest)
    }

    @Test fun okButtonCard() {
        val nodes = cardNodes + t("확인", 400, 470, 740, 540, clickable = true)
        val card = CallReader.card(Snapshot(nodes, setOf(pkg)))!!
        assertEquals("확인", card.call.row!!.all)
    }
}
