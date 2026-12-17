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
        // 운행 25분 → 기준표 22,400원이라 22,000원은 안 잡음. 구간 할인 800원을 넣으면 21,600원 → 잡음
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults(), false).verdict)
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults().apply { discounts += Discount(6, 30, 800) }, false).verdict)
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

    /** 12/12 03:13 기록 (가로 화면 2504x2256): '확인' 없는 프로 단독배정 콜카드. 몸통을 누를 곳으로 잡는다. */
    private val proNodes = listOf(
        t("귀가지원콜 자동수락 중", 1260, 683, 1296, 748), t("프로 단독배정 4분 10초", 2468, 683, 2504, 748),
        t("출발지", 1284, 808, 1571, 880), t("도착지", 1571, 816, 2193, 877), t("실제수익", 2193, 805, 2504, 877),
        t("대기중인 리스트콜이 없습니다.", 1563, 979, 2201, 1051),
        t("새로고침", 2132, 2001, 2316, 2073), Node(pkg, null, "", "새로고침", Box(1883, 1962, 2504, 2112), true),
        t("출발", 1332, 306, 1424, 378), t("오창읍 560m", 1454, 306, 1742, 378),
        t("도착", 1332, 402, 1424, 474), t("충북 진천군 진천읍", 1454, 402, 1848, 474),
        t("약 23분 운행", 1454, 474, 1724, 546),
        t("실제 수익", 1332, 546, 1424, 690), t("카드 | 확정 | 21,600", 1454, 546, 1932, 618),
        t("프로 단독배정", 1738, 729, 2027, 801),
        Node(pkg, null, "", "출발 오창읍 560m 도착 충북 진천군 진천읍 약 23분 운행 실제 수익 카드 | 확정 | 21,600 프로 단독배정", Box(1296, 258, 2468, 816), true),
    )

    @Test fun proCardWithoutOkTapsBody() {
        val card = CallReader.card(Snapshot(proNodes, setOf(pkg)))!!
        assertEquals(true, card.waitConfirm)
        assertEquals(21600, card.call.price)
        assertEquals("충북 진천군 진천읍", card.call.dest)
        assertEquals(258, card.call.row!!.bounds.top)
        assertEquals(1296, card.call.row!!.bounds.left)
    }

    @Test fun proCardOkWithTimer() {
        // '확인 (15)'처럼 남은 시간이 붙거나 누를 수 없는 글자 칸이어도 '확인'을 누른다.
        val card = CallReader.card(Snapshot(proNodes + t("확인 (15)", 1500, 830, 1900, 900), setOf(pkg)))!!
        assertEquals(false, card.waitConfirm)
        assertEquals("확인 (15)", card.call.row!!.text)
    }

    @Test fun cardWithoutPriceStillCard() {
        // 금액을 못 읽어도 콜카드로 본다 (무조건 누름).
        val nodes = cardNodes.map { if (it.text == "카드 | 확정 | 22,000") t("카드 | 확정", 160, 340, 460, 380) else it }
        val card = CallReader.card(Snapshot(nodes, setOf(pkg)))
        assertNotNull(card)
        assertNull(card!!.call.price)
    }
}
