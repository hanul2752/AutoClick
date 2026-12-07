package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 들어 있는 도로명 주소표(충북 도로명주소 한글 자료에서 청주·진천·음성·증평만)로 동 찾기. */
class AddressBookTest {
    private val table = File("src/main/assets/roads.tsv.gz").inputStream().use { AddressBook.parse(it) }

    @Test fun loaded() = assertTrue(table.size > 4000)

    @Test fun jikjiRoad() =
        assertEquals("사직동", AddressBook.lookup(table, "청주시 서원구 직지대로 720", "직지대로", 720))

    @Test fun unknownRoad() =
        assertEquals(null, AddressBook.lookup(table, "청주시 서원구 없는로 1", "없는로", 1))
}

class BuildingNameTest {
    private val list = File("src/main/assets/names.tsv.gz").inputStream().use { AddressBook.parseNames(it) }

    @Test fun apartment() =
        assertEquals("사직동", AddressBook.findByName(list, "청주시 서원구 푸르지오캐슬아파트"))

    @Test fun none() = assertEquals(null, AddressBook.findByName(list, "청주시 서원구 아무것도없음"))
}
