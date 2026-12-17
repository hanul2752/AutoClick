package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** 건물 이름 찾기: 아파트 이름만 쓰고, 다른 시·군 건물은 칸으로 안 본다 (12-15 강내면, 12-17 세종 기록). */
class CellNameGuardTest {
    init {
        Korea.use(Korea.build(File("src/main/assets/korea.tsv").readLines()))
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
        val names = """
            진천군	리버뷰	381:337
            청주시흥덕구	오송역서한이다음노블리스	138:147
            청주시흥덕구	사무소	276:332
        """.trimIndent().byteInputStream().use { CellBook.parseNames(it) }
        CellBook.use(CellBook.Table(emptyMap(), names))
    }
    private val go = setOf("276:332", "381:337", "138:147")

    @Test fun nonApartmentWordIsTownOnly() {
        // 12-15: '라온건축사사무소'는 건물 이름 표에 없으니 읍·면까지만 나온 것으로 본다
        assertEquals(CellBook.TOWN, CellBook.judge(null, "충북 청주 흥덕구 강내면 라온건축사사무소", go))
    }

    @Test fun buildingOfOtherCityIsIgnored() {
        assertEquals(null, CellBook.judge(null, "세종 소담동 새샘마을9단지세종중흥S클래스리버뷰아파트", go))
    }

    @Test fun apartmentWithoutSuffixInDataStillFound() {
        // 자료엔 '아파트'가 없어도 도착지에서 이름 뒤에 '아파트'가 붙어 있으면 아파트
        assertEquals("", CellBook.judge(null, "충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트", go))
        // 아파트가 아니면(상호) 건물 이름으로 안 본다
        assertEquals(CellBook.TOWN, CellBook.judge(null, "충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스", go))
    }

    @Test fun realDataRecordCases() {
        // 실제 자료로 12-15 강내면·12-17 세종 기록의 도착지 (칸을 못 찾아야 함)
        val t = CellBook.Table(
            File("src/main/assets/cells.tsv").inputStream().use { CellBook.parseRoads(it) },
            File("src/main/assets/cellnames.tsv").inputStream().use { CellBook.parseNames(it) })
        assertEquals(null, CellBook.find(t, "충북 청주 흥덕구 강내면 라온건축사사무소"))
        assertEquals(null, CellBook.find(t, "세종 소담동 새샘마을9단지세종중흥S클래스리버뷰아파트"))
    }
}
