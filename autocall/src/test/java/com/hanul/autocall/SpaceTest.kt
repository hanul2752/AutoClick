package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test

/** 12-12 점검에서 찾은 읽기 구멍: 카카오 화면의 붙는 빈칸(U+00A0), 금액 없는 상세. */
class SpaceTest {
    private val nb = ' '

    @Test fun oddSpacesBecomeSpaces() {
        assertEquals("제휴 | 30분", Text.space("제휴$nb|${nb}30분"))
        assertEquals("현금 | 확정", Text.space("현금$nb|${nb}확정"))
        // 비교용 글자도 같게
        assertEquals(Text.norm("충북 청주 상당구 문화동"), Text.norm("충북${nb}청주${nb}상당구${nb}문화동"))
    }

    @Test fun minutesWithOddSpace() {
        // 예전엔 붙는 빈칸 때문에 null (운행 시간을 못 읽음 → 목록에서 판단 못 하고 열어 봄)
        assertEquals(30, CallReader.minutes(listOf(Text.space("제휴$nb|${nb}30분"))))
        assertEquals(127, CallReader.minutes(listOf("현금 | 확정", Text.space("경유$nb|${nb}제휴$nb|${nb}127분"))))
    }

    @Test fun detailFilledFromOpener() {
        // '도착지를 확인해주세요!' 상세: 도착지·운행 시간만 있음 → 팝업에서 읽은 금액·거리로 채움
        val detail = Call(null, 34, null, "", "대덕구 석봉동 엑슬루트아파트", "")
        val popup = Call(0.843, null, 36_000, "청주시서원구 산남동", "대덕구 석봉동 엑슬루트아파트", "")
        val c = CallReader.fill(detail, popup)
        assertEquals(36_000, c.price)
        assertEquals(34, c.minutes)
        assertEquals(0.843, c.startKm!!, 1e-9)
        assertEquals("청주시서원구 산남동", c.start)
        // 상세에 있는 값은 그대로
        assertEquals(20_000, CallReader.fill(Call(null, 10, 20_000, "가", "나", ""), popup).price)
    }
}

/** 12-12 23:02 기록: 카카오가 스스로 띄운 단독배정 창에 금액·거리가 없을 때 뒤 목록의 같은 콜로 채운다. */
class PushedDetailTest {
    private fun screen(name: String) = DumpTest.parse(
        java.io.File("src/test/resources/screens/$name").readText().substringAfter("---\n"), "com.kakao.wheel.driver")

    @Test fun fillFromListBehind() {
        val detail = CallReader.detail(screen("14_pro_dest_confirm_dialog.txt"))
        assertEquals("충북 청주 청원구 오창읍 오창모아미래도와이드시티아파트", detail.dest)
        assertEquals(null, detail.price)
        val list = CallReader.list(screen("15_list_behind_dialog.txt"), listOf("새로고침"))
        val same = CallReader.match(detail, list)!!
        val c = CallReader.fill(detail, same)
        assertEquals(24_800, c.price)
        assertEquals(26, c.minutes)
        assertEquals(1.3, c.startKm!!, 1e-9)
        // 기본 설정이면 26분 → 잡기
        assertEquals(Verdict.GRAB, Judge.judge(null, c, Config.defaults(), true).verdict)
    }

    @Test fun noMatchWhenMinutesDiffer() {
        val detail = Call(null, 30, null, "", "충북 청주 청원구 오창읍 오창모아미래도와이드시티아파트", "")
        val list = CallReader.list(screen("15_list_behind_dialog.txt"), listOf("새로고침"))
        assertEquals(null, CallReader.match(detail, list))
    }
}
