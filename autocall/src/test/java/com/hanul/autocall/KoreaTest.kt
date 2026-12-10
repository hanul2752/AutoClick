package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** 전국 지역 자료(korea.tsv)와 도착지 글자 → 지역 찾기. */
class KoreaTest {
    private val roots = Korea.build(File("src/main/assets/korea.tsv").readLines())

    private fun at(dest: String): List<String> {
        Korea.use(roots)
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
        return Korea.locate(null, dest).map { it.fullName }
    }

    @Test fun tree() {
        assertEquals(17, roots.size)
        val jn = roots.first { it.name == "전라남도" }
        assertEquals(true, jn.children.any { it.name == "목포시" })
        val sj = roots.first { it.name == "세종특별자치시" }
        assertEquals(listOf("조치원읍"), sj.children.map { it.name })
        assertEquals("충청북도 청주시 청원구 오창읍", roots.first { it.name == "충청북도" }.children.first { it.name == "청주시" }
            .children.first { it.name == "청원구" }.children.first { it.name == "오창읍" }.token)
    }

    @Test fun locate() {
        assertEquals(listOf("충청북도 청주시 청원구"), at("충북 청주 청원구 내덕동 우성아파트"))
        assertEquals(listOf("충청북도 청주시 청원구 오창읍"), at("청주시청원구 오창읍양청리 호반아파트"))
        assertEquals(listOf("세종특별자치시 조치원읍"), at("세종 조치원읍"))
        assertEquals(listOf("전라남도 목포시"), at("목포시 상동"))
        assertEquals(listOf("경기도 수원시 권선구"), at("경기 수원시 권선구 세류동"))
        assertEquals(listOf("서울특별시 강남구"), at("서울 강남구 역삼동"))
        assertEquals(listOf("광주광역시 북구"), at("광주 북구 용봉동"))
        assertEquals(listOf("경기도 광주시"), at("경기 광주시 오포읍"))
    }

    /** 지역 이름 바로 뒤에 아파트·건물 이름이 띄어쓰기 없이 붙은 도착지. */
    @Test fun nameGluedToBuilding() {
        assertEquals(listOf("충청북도 청주시 흥덕구 오송읍"), at("청주시흥덕구 오송읍오송역서한이다음노블리스아파트"))
        assertEquals(listOf("충청북도 청주시 흥덕구 오송읍"), at("오송읍오송역서한이다음노블리스아파트"))
        assertEquals(listOf("충청북도 청주시 흥덕구"), at("청주시흥덕구 가경동아파트"))
        assertEquals(listOf("충청북도 청주시 흥덕구"), at("흥덕구청"))
        // 뗀 이름('청주') 뒤에 붙은 글자는 지역으로 안 봄
        assertEquals(emptyList<String>(), at("청주대학교앞"))
    }

    /** '상당구 영동'의 영동은 동 이름 (영동군 아님). */
    @Test fun dongNamedLikeGun() {
        assertEquals(listOf("충청북도 청주시 상당구"), at("청주시상당구 영동"))
        assertEquals(listOf("충청북도 영동군 영동읍"), at("충북 영동군 영동읍 계산리"))
    }

    @Test fun match() {
        Korea.use(roots)
        assertEquals("전라남도", Korea.match(null, "전남 순천시 조례동", listOf("전라남도")))
        assertNull(Korea.match(null, "전북 전주시 완산구", listOf("전라남도")))
        // 시까지만 알면 구 단위로 고른 곳은 알 수 없어 안 맞음
        assertNull(Korea.match(null, "청주시", listOf("충청북도 청주시 상당구")))
        assertEquals("충청북도 청주시", Korea.match(null, "청주시상당구 용암동", listOf("충청북도 청주시")))
        assertNull(Korea.match(null, "어딘지 모르는 곳", listOf("충청북도")))
    }

    @Test fun short() {
        assertEquals("전라남도", Korea.short("전라남도"))
        assertEquals("청주시 청원구 오창읍", Korea.short("충청북도 청주시 청원구 오창읍"))
    }
}
