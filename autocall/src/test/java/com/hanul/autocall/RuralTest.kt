package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File

/** 군·읍·면 이름 읽기와 시외 할증. */
class RuralTest {
    @Before fun load() {
        Korea.use(Korea.build(File("src/main/assets/korea.tsv").readLines()))
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
    }

    private fun j(dest: String, price: Int, c: Config = Config.defaults().apply { tmapPractice = false; stepDownOn = false }) =
        Judge.judge(null, Call(1.0, 10, price, "출발", dest, dest), c, true)

    @Test fun names() {
        assertEquals("오창읍", Judge.rural(null, "청주시 청원구 오창읍 양청리 123"))
        assertEquals("낭성면", Judge.rural(null, "청주시 상당구 낭성면 관정리"))
        assertEquals("내수읍", Judge.rural(null, "내수읍"))
        assertNotNull(Judge.rural(null, "충북 증평군 증평읍 1"))
        assertNull(Judge.rural(null, "청주시 상당구 용암동 123"))
        assertNull(Judge.rural(null, "청주시 흥덕구 가경동 평양냉면"))
    }

    /** 17번: 군·읍·면 2만원 미만 대기 삭제. 군·읍·면은 비선호지역에 넣어야 따로 판단. */
    @Test fun noRuralWaitAnymore() {
        // 운행 10분 최소 수락 요금 14,400원: 조건이 맞으면 2만원 미만이어도 수락
        assertEquals(Verdict.GRAB, j("청주시 청원구 오창읍 양청리 1", 15000).verdict)
        // 조건이 안 맞으면 그대로 안 잡음
        assertEquals(Verdict.SKIP, j("청주시 청원구 오창읍 양청리 1", 14000).verdict)
        // 비선호지역에 넣으면 설정 금액(2만원) 미만은 열어 둠
        val c = Config.defaults().apply { tmapPractice = false; stepDownOn = false; dislikes += FixedArea(name = "오창읍", places = "오창읍", price = 20_000) }
        assertEquals(Verdict.OPEN, j("청주시 청원구 오창읍 양청리 1", 15000, c).verdict)
        assertEquals(Verdict.GRAB, j("청주시 청원구 오창읍 양청리 1", 20000, c).verdict)
    }

    @Test fun fare() {
        // 시외 할증 켜면: 운행 10분 14,400원 + 10분 × 150원 = 15,900원 이상
        val c = Config.defaults().apply { tmapPractice = false; ruralFareOn = true; stepDownOn = false }
        assertEquals(Verdict.SKIP, j("청주시 청원구 오창읍 양청리 1", 15800, c).verdict)
        assertEquals(Verdict.GRAB, j("청주시 청원구 오창읍 양청리 1", 15900, c).verdict)
        assertEquals(Verdict.GRAB, j("청주시 청원구 오창읍 양청리 1", 20000, c).verdict)
        // 동 지역은 할증 없음
        assertEquals(Verdict.GRAB, j("청주시 상당구 용암동 1", 14400, c).verdict)
        // 끄면 예전처럼
        assertEquals(Verdict.GRAB, j("청주시 청원구 오창읍 양청리 1", 14400).verdict)
    }
    @Test fun fareFromStart() {
        // 출발지가 읍이고 도착지가 동이어도 할증 (양방향)
        val c = Config.defaults().apply { tmapPractice = false; ruralFareOn = true; stepDownOn = false }
        fun v(start: String, price: Int) = Judge.judge(null, Call(1.0, 10, price, start, "청주시 상당구 용암동 1", "청주시 상당구 용암동 1"), c, true).verdict
        assertEquals(Verdict.SKIP, v("증평군 증평읍 초중리", 15800))
        assertEquals(Verdict.GRAB, v("증평군 증평읍 초중리", 15900))
        assertEquals(Verdict.GRAB, v("청주시 상당구 금천동", 14400))
    }
}
