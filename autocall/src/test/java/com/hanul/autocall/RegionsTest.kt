package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 지역 자료(regions.tsv)와, 고른 지역 글자가 화면 도착지와 맞는지 검사. */
class RegionsTest {
    private val roots = Regions.build(File("src/main/assets/regions.tsv").readLines())

    private fun find(vararg path: String): Region {
        var list = roots
        var r: Region? = null
        for (p in path) {
            r = list.first { it.name == p }
            list = r.children
        }
        return r!!
    }

    @Test fun tree() {
        assertEquals(listOf("청주시", "진천군", "음성군", "증평군"), roots.map { it.name })
        assertEquals(listOf("상당구", "서원구", "청원구", "흥덕구"), find("청주시").children.map { it.name })
        assertEquals("청원구 내수읍 내수리", find("청주시", "청원구", "내수읍", "내수리").token)
        assertEquals("흥덕구 신성동", find("청주시", "흥덕구", "신성동").token)
        assertEquals("진천군 덕산읍", find("진천군", "덕산읍").token)
        assertEquals("음성군 맹동면 쌍정리", find("음성군", "맹동면", "쌍정리").token)
        assertNotNull(find("증평군", "도안면"))
    }

    private fun hit(dest: String, token: String) = Text.containsAny(dest, listOf(token))

    @Test fun tokensMatchScreenText() {
        assertNotNull(hit("청주시청원구 내수읍내수리 삼일아파트", "청원구 내수읍 내수리"))
        assertNotNull(hit("청주시청원구 내수읍내수리 삼일아파트", "청원구 내수읍"))
        assertNotNull(hit("청주시청원구 내수읍내수리 삼일아파트", "청원구"))
        assertNotNull(hit("청주시청원구 내수읍내수리 삼일아파트", "청주시"))
        assertNotNull(hit("청주시흥덕구 신성동 신성교회", "흥덕구 신성동"))
        assertNotNull(hit("충북 청주 흥덕구 신성동 신성교회", "흥덕구 신성동"))
        assertNotNull(hit("충북 진천군 진천읍 읍내리 주공아파트", "진천군 진천읍 읍내리"))
        assertNotNull(hit("충북 진천군 진천읍 읍내리 주공아파트", "진천군"))
        assertNotNull(hit("충청북도 증평군 증평읍 교동리", "증평군 증평읍"))
        assertNull(hit("청주시청원구 내수읍마산리", "청원구 내수읍 내수리"))
        assertNull(hit("대전시 유성구 봉명동", "흥덕구 봉명동"))
    }

    @Test fun subtract_jincheon() {
        val out = Regions.subtract(roots, listOf("진천군", "증평군"), listOf("혁신도시", "덕산읍"))!!
        assertEquals(true, "증평군" in out)
        assertEquals(false, out.any { it.contains("덕산") })
        assertEquals(true, out.contains("진천군 진천읍"))
    }

    @Test fun subtract_ri() {
        val out = Regions.subtract(roots, listOf("오창읍"), listOf("오창읍양청리"))!!
        assertEquals(false, out.any { it.contains("양청리") })
        assertEquals(true, out.any { it.contains("오창읍") })
    }

    @Test fun subtract_all_null() = assertNull(Regions.subtract(roots, listOf("오창읍"), listOf("청주")))

    @Test fun defaults_allRegions() {
        val all = Config.defaults().rules.flatMap { Text.words(it.places) }
        assertEquals(85, all.size)
        assertEquals(true, all.all { Regions.find(roots, it) != null })
    }

    @Test fun invert_judge() {
        val c = Config.legacyDefaults()
        Config.invert(c, roots)
        fun v(dest: String) = Judge.judge(null, Call(1.0, 10, 30000, "청주", dest, dest, null), c, true).verdict
        assertEquals(Verdict.GRAB, v("충북 진천군 덕산읍 혁신도시아파트"))
        assertEquals(Verdict.SKIP, v("충북 진천군 진천읍 읍내리"))
        assertEquals(Verdict.GRAB, v("충북 음성군 맹동면 두성리"))
        assertEquals(Verdict.SKIP, v("충북 증평군 증평읍 중동리"))
        assertEquals(Verdict.GRAB, v("청주시흥덕구 복대동"))
        assertEquals(Verdict.SKIP, v("청주시청원구 오창읍양청리"))
    }

    @Test fun invert_keepsGrabbedRi() {
        val c = Config.legacyDefaults()
        c.rules[1].except = "오창읍양청리"
        Config.invert(c, roots)
        val all = c.rules.flatMap { Text.words(it.places) }
        assertEquals(true, all.any { it.contains("양청리") })
    }

    @Test
    fun areas_and_commonArea() {
        val names = Regions.areas(roots).map { it.fullName }
        assertTrue(names.containsAll(listOf("청주시 상당구", "청주시 서원구", "청주시 흥덕구", "청주시 청원구", "진천군", "음성군", "증평군")))
        assertEquals("청주시 상당구", Regions.commonArea(roots, listOf("상당구 금천동", "상당구 용암동"))?.fullName)
        assertEquals("진천군", Regions.commonArea(roots, listOf("진천군 진천읍 읍내리", "진천군 덕산읍"))?.fullName)
        assertNull(Regions.commonArea(roots, listOf("상당구 금천동", "흥덕구 복대동")))
        assertNull(Regions.commonArea(roots, emptyList()))
    }
}
