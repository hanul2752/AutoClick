package com.hanul.autocall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TrialCoreTest {
    // 시험용 열쇠 쌍으로 만든 코드 (실제 서비스 열쇠 아님)
    private val pub = "0485DF0E898D241A06CCCB30CB389D2B42DC3CE12E18069AA6D32627B2551E7BF6A9CEA4B8F8D173C49F69CEDA966903B01F7C40979807557A1F67358C01A887CC"
    private val dev = "aaaabbbbccccdddd"
    private val code30 = "IIBKV-KV3XP-GMZXO-5BH6X-54YPN-CGRUG-2BHMK-GDXRK-7D62V-4TTSW-WGXPH-IGIEI-Z5JLI-KLO6X-7SHXO-OCNIM-4XV3O-Q3Q6H-UA2EA-NCECS-JA6AX-I3IXB-QOWUT-EUP3Q-HWXS6"
    private val codeTrial = "IIA2V-KV3XP-GMZXO-5A7IP-QVEWP-7TGJH-AF7TI-4HSCC-MZJYP-TP2DM-CKK7T-H3AR5-NYMDM-X5NMH-57SO3-XQ4OY-M77TW-GYUIZ-2PV2U-DO26U-4YXDE-74A6T-7WJTC-3IAU5-FCIOQ"

    @Test fun validCodeParses() {
        val c = TrialCore.parse(code30, dev, pub)!!
        assertEquals(TrialCore.KIND_30, c.kind)
        assertEquals(2557, c.lastDay)
        assertEquals("2027.01.01", TrialCore.format(c.lastDay))
        assertEquals(TrialCore.KIND_TRIAL, TrialCore.parse(codeTrial, dev, pub)!!.kind)
    }

    @Test fun lowerCaseAndSpacesOk() {
        assertNotNull(TrialCore.parse(code30.lowercase().replace("-", " "), dev, pub))
    }

    @Test fun otherDeviceRejected() {
        assertNull(TrialCore.parse(code30, "0000000000000000", pub))
    }

    @Test fun tamperedRejected() {
        val bad = code30.replaceFirst("GMZXO", "GMZXP")
        assertNull(TrialCore.parse(bad, dev, pub))
        assertNull(TrialCore.parse(code30.dropLast(3), dev, pub))
        assertNull(TrialCore.parse("", dev, pub))
    }

    @Test fun wrongKeyRejected() {
        assertNull(TrialCore.parse(code30, dev)) // 실제 공개 열쇠로는 시험 코드가 통과하면 안 됨
    }

    @Test fun kstDays() {
        // 2026-12-19 17:21 KST = 08:21Z
        val ms = java.time.Instant.parse("2026-12-19T08:21:00Z").toEpochMilli()
        assertEquals("2026.12.19", TrialCore.format(TrialCore.dayOf(ms)))
        // 하루는 한국 시간 오전 8시에 바뀐다: 07:59:59 KST와 08:00:00 KST 경계
        val a = java.time.Instant.parse("2026-12-19T22:59:59Z").toEpochMilli()
        val b = java.time.Instant.parse("2026-12-19T23:00:00Z").toEpochMilli()
        assertEquals(1, TrialCore.dayOf(b) - TrialCore.dayOf(a))
        // 자정(00:30 KST)은 아직 전날
        val mid = java.time.Instant.parse("2026-12-19T15:30:00Z").toEpochMilli() // 12-20 00:30 KST
        assertEquals("2026.12.19", TrialCore.format(TrialCore.dayOf(mid)))
    }

    @Test fun remainingDays() {
        assertEquals(7, TrialCore.remaining(10, 4)) // 체험: 오늘 포함 7일
        assertEquals(1, TrialCore.remaining(10, 10))
        assertEquals(0, TrialCore.remaining(10, 11))
    }

    @Test fun deviceHexShape() {
        val h = TrialCore.deviceHex("abc")
        assertEquals(16, h.length)
        assertEquals(4 * 4 + 3, TrialCore.groupDevice(h).length)
    }
}
