package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 대화상자 모양 상세 화면 (출발·도착 이름표 없음, 뒤에 목록이 깔림). 2.8km 제휴, 세종 조치원읍. */
class DialogDetailTest {
    private fun t(text: String, l: Int, top: Int, r: Int, b: Int, w: Int, click: Boolean = false) =
        Node("app", null, text, text, Box(l, top, r, b), click, w)

    private val background = listOf(
        t("2.8km", 20, 745, 135, 790, 0), t("강서제1동", 20, 798, 190, 842, 0),
        t("충북 청주 청원구 내덕동", 230, 745, 625, 790, 0), t("제휴 | 17분", 230, 798, 420, 842, 0),
        t("24,000", 650, 745, 775, 790, 0), t("새로고침", 595, 1800, 740, 1850, 0, true),
    )
    private val dialog = listOf(
        t("제휴", 355, 415, 500, 490, 1),
        t("도보 2.8km / 약 56분", 135, 580, 705, 645, 1),
        t("청주시흥덕구 강서동 강서동 204-3", 150, 685, 705, 800, 1),
        t("세종 조치원읍 침산리281-2", 150, 925, 705, 985, 1),
        t("약 25분 운행", 300, 1095, 560, 1150, 1),
        t("콜받도착", 595, 1195, 742, 1248, 1),
        t("카드 | 확정", 115, 1305, 332, 1382, 1), t("실제수익", 352, 1320, 485, 1365, 1), t("22,400", 505, 1305, 740, 1380, 1),
        t("닫기", 57, 1528, 280, 1687, 1, true), t("수락", 280, 1528, 800, 1687, 1, true),
    )

    @Test fun readsDialogOnly() {
        val c = CallReader.detail(Snapshot(background + dialog, setOf("app")))
        assertEquals(2.8, c.startKm!!, 0.001)
        assertEquals(25, c.minutes)
        assertEquals(22400, c.price)
        assertEquals("세종 조치원읍 침산리281-2", c.dest)
        assertTrue(c.full.contains("제휴"))
        // 운행 25분 → 기준표 22,400원 이상 → 잡음. 조치원읍(시외)이라 시외 할증을 켜면 22,400 + 25분 × 100원 = 24,900원 필요 → 안 잡음
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults(), true).verdict)
        assertEquals(Verdict.SKIP, Judge.judge(null, c, Config.defaults().apply { ruralFareOn = true }, true).verdict)
    }

    @Test fun dumpKeepsWindow() {
        val back = DumpTest.parse(Snapshot(background + dialog, setOf("app")).dump())
        assertEquals(22400, CallReader.detail(back).price)
    }
}
