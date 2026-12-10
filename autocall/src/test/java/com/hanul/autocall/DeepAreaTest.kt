package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** 동·리까지: 도착지 → 충청 동·리 찾기, 체크 목록 나무, 운행하지 않는 지역을 동·리로. */
class DeepAreaTest {
    init {
        Regions.use(Regions.build(File("src/main/assets/regions.tsv").readLines()))
        Korea.use(Korea.build(File("src/main/assets/korea.tsv").readLines()))
    }

    @Test fun place() {
        assertEquals("청주시 흥덕구 오송읍 봉산리", Regions.place(null, "충북 청주시 흥덕구 오송읍 봉산리 123")?.fullName)
        assertEquals("청주시 흥덕구 봉명동", Regions.place(null, "청주시흥덕구 봉명동 아파트")?.fullName)
        assertEquals("청주시 흥덕구 봉명동", Regions.place(null, "흥덕구 덕암로103번길 28 봉명동")?.fullName)
        assertEquals("청주시 흥덕구 오송읍", Regions.place(null, "충북 청주시 흥덕구 오송읍 오송역서한이다음노블리스아파트")?.fullName)
        assertEquals("천안시 동남구 봉명동", Regions.place(null, "천안시 동남구 봉명동")?.fullName)
        assertEquals("청주시 흥덕구 봉명동", Regions.place(null, "봉명동")?.fullName)
    }

    /** 체크 목록: 충청은 동·리까지. */
    @Test fun detailedTree() {
        val cb = Korea.detailed(null).first { it.name == "충청북도" }
        val hd = cb.children.first { it.name == "청주시" }.children.first { it.name == "흥덕구" }
        val os = hd.children.first { it.name == "오송읍" }
        assertEquals("충청북도 청주시 흥덕구 오송읍 봉산리", os.children.first { it.name == "봉산리" }.token)
        assertEquals("충청북도 청주시 흥덕구 봉명동", hd.children.first { it.name == "봉명동" }.token)
        val sj = Korea.detailed(null).first { it.name == "세종특별자치시" }
        assertEquals(true, sj.children.any { it.name == "반곡동" } && sj.children.any { it.name == "조치원읍" })
        // 원래 나무는 그대로 (읍까지)
        assertEquals(false, Korea.roots(null).first { it.name == "충청북도" }.children.first { it.name == "청주시" }
            .children.first { it.name == "흥덕구" }.children.any { it.name == "봉명동" })
    }

    /** 운행하지 않는 지역을 동·리로 골라도 맞음. */
    @Test fun noGoDeep() {
        val c = Config.defaults().apply { noGo += "충청북도 청주시 흥덕구 오송읍 상봉리"; noGo += "충청북도 청주시 흥덕구 복대동" }
        fun v(d: String) = Judge.judge(null, Call(0.5, 20, 30_000, "", d, ""), c, true).verdict
        assertEquals(Verdict.SKIP, v("청주시 흥덕구 오송읍 상봉리 12"))
        assertEquals(Verdict.SKIP, v("청주시흥덕구 복대동 지웰시티"))
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 오송읍 봉산리"))
        assertEquals(Verdict.GRAB, v("청주시 흥덕구 가경동"))
    }
}
