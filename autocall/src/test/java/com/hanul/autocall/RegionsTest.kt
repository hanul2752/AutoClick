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
        assertEquals(listOf("청주시", "진천군", "음성군", "증평군"), roots.take(4).map { it.name })
        assertEquals(27, roots.size)
        assertEquals(listOf("동남구", "서북구"), find("천안시").children.map { it.name })
        assertEquals("세종시 조치원읍", find("세종시", "조치원읍").token)
        assertEquals("공주시 계룡면 유평리", find("공주시", "계룡면", "유평리").token)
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

    /** 충남·세종: 화면 글자 모양이 달라도 맞고, 다른 지역 읍·면·동·리 이름 속 시·군 이름은 안 맞음. */
    @Test fun chungnam_sejong() {
        assertNotNull(hit("세종특별자치시 조치원읍 신안리", "세종시"))
        assertNotNull(hit("세종 조치원읍", "세종시 조치원읍"))
        assertNotNull(hit("충남 천안시동남구 신부동", "동남구 신부동"))
        assertNotNull(hit("충청남도 계룡시 엄사면", "계룡시"))
        assertNull(hit("충남 공주시 계룡면 유평리", "계룡시"))
        assertNull(hit("충남 아산시 도고면 금산리", "금산군"))
        assertNull(hit("청주시상당구 영동", "영동군"))
        assertNotNull(hit("충북 영동군 영동읍 계산리", "영동군"))
        assertNull(hit("천안시동남구 문화동", "상당구 문화동"))
    }

    /** 이름이 같은 지역은 시·군·구까지 확인. */
    @Test fun sameName_checksSigungu() {
        Regions.use(roots)
        fun p(dest: String, w: String, area: String = "") = Judge.place(dest, listOf(w), area)
        // 이름만 쓴 문화동 → 청주(상당구) 것
        assertNotNull(p("청주시상당구 문화동", "문화동"))
        assertNotNull(p("청주 문화동", "문화동"))
        assertNull(p("천안시동남구 문화동", "문화동"))
        assertNull(p("충주시 문화동", "문화동"))
        // 기준 지역이 천안 동남구면 천안 것
        assertNotNull(p("천안시동남구 문화동", "문화동", "동남구"))
        assertNull(p("청주시상당구 문화동", "문화동", "동남구"))
        // 남일면: 청주 상당구·금산군
        assertNotNull(p("청주시상당구 남일면 효촌리", "남일면"))
        assertNull(p("충남 금산군 남일면 신동리", "남일면"))
        // 윗단계 이름이 붙은 글자, 하나뿐인 이름은 그대로
        assertNull(p("천안시동남구 문화동", "상당구 문화동"))
        assertNotNull(p("청주시청원구 오창읍양청리", "오창읍"))
        // 시·군·구가 안 보이면 확인할 수 없어 그대로
        assertNotNull(p("문화동 123", "문화동"))
    }

    @Test fun eupTree_onlyEup() {
        val t = Regions.eupTree(roots)
        val cj = t.first { it.name == "청주시" }
        assertEquals(listOf("오송읍"), cj.children.first { it.name == "흥덕구" }.children.map { it.name })
        assertEquals(listOf("내수읍", "오창읍"), cj.children.first { it.name == "청원구" }.children.map { it.name })
        assertEquals("세종시 조치원읍", t.first { it.name == "세종시" }.children.single().token)
        assertTrue(t.first { it.name == "진천군" }.children.all { it.name.endsWith("읍") && it.children.isEmpty() })
    }
}
