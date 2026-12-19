package com.hanul.autocall

import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.AlgorithmParameters
import java.security.spec.ECGenParameterSpec

/**
 * 사용 기간 코드 규칙 (순수 계산, 안드로이드 의존 없음).
 * 코드 = base32(payload 14바이트 + 서명 64바이트), 5글자씩 '-'.
 * payload = 0x42 | 종류(1=체험, 2=30일) | 기기해시 8바이트 | 마지막 사용일(2020-01-01부터 일 수, uint16 BE) | 난수 2바이트
 * 서명 = ECDSA P-256 SHA-256, 대상 "BARO1"+payload, r||s 64바이트.
 */
object TrialCore {
    const val PUBLIC_KEY_HEX =
        "0482F0F1C5546CBF3EFCED0BAFD059CE04CF06F9C3856119476BFDFBC27D6596E41AD198EFD98ACCED43B9C4A7EAE55AA0276515611D51513E50E6386ABEF95DEC"

    const val KIND_TRIAL = 1
    const val KIND_30 = 2

    private const val EPOCH_DAY_2020 = 18262L // 1970-01-01부터 2020-01-01까지 일 수
    private const val KST_MS = 9 * 3600_000L
    /** 하루가 바뀌는 시각: 한국 시간 오전 8시 (선우 12-20). 마지막 사용일은 다음 날 오전 8시까지 쓸 수 있다. */
    private const val DAY_START_MS = 8 * 3600_000L
    private const val DAY_MS = 86_400_000L

    class Code(val kind: Int, val lastDay: Int)

    /** 한국 시간 오전 8시 기준 날짜 번호 (2020-01-01 = 0). 오전 0~8시는 전날로 센다. */
    fun dayOf(epochMs: Long): Int = (Math.floorDiv(epochMs + KST_MS - DAY_START_MS, DAY_MS) - EPOCH_DAY_2020).toInt()

    /** 날짜 번호 → "2027.01.18" */
    fun format(day: Int): String {
        var z = day + EPOCH_DAY_2020 + 719468
        val era = Math.floorDiv(z, 146097L)
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = yoe + era * 400 + (if (m <= 2) 1 else 0)
        return "%04d.%02d.%02d".format(y, m, d)
    }

    /** 남은 일수(오늘 포함). 마지막 사용일이 오늘이면 1, 지났으면 0 이하. */
    fun remaining(lastDay: Int, today: Int): Int = lastDay - today + 1

    /** 기기 번호(16자리 16진수) = SHA-256("barocall|"+안드로이드ID)의 앞 8바이트. */
    fun deviceHex(androidId: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest("barocall|$androidId".toByteArray())
        return h.take(8).joinToString("") { "%02x".format(it) }
    }

    fun groupDevice(hex: String) = hex.uppercase().chunked(4).joinToString("-")

    fun base32Decode(s: String): ByteArray? {
        val abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = s.uppercase().filter { it != '-' && !it.isWhitespace() }
        if (clean.isEmpty()) return null
        var buf = 0
        var bits = 0
        val out = java.io.ByteArrayOutputStream()
        for (c in clean) {
            val v = abc.indexOf(c)
            if (v < 0) return null
            buf = (buf shl 5) or v
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buf shr bits) and 0xFF)
                buf = buf and ((1 shl bits) - 1)
            }
        }
        return out.toByteArray()
    }

    private fun hexBytes(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun der(r: ByteArray, s: ByteArray): ByteArray {
        fun enc(x: ByteArray): ByteArray {
            var i = 0
            while (i < x.size - 1 && x[i].toInt() == 0) i++
            var b = x.copyOfRange(i, x.size)
            if (b[0] < 0) b = byteArrayOf(0) + b
            return byteArrayOf(0x02, b.size.toByte()) + b
        }
        val body = enc(r) + enc(s)
        return byteArrayOf(0x30, body.size.toByte()) + body
    }

    /** 서명·기기가 맞으면 코드 내용을 돌려주고, 아니면 null. */
    fun parse(text: String, deviceHex: String, publicKeyHex: String = PUBLIC_KEY_HEX): Code? {
        val raw = base32Decode(text) ?: return null
        if (raw.size != 78) return null
        val payload = raw.copyOfRange(0, 14)
        if (payload[0].toInt() != 0x42) return null
        val kind = payload[1].toInt()
        if (kind != KIND_TRIAL && kind != KIND_30) return null
        if (!payload.copyOfRange(2, 10).contentEquals(hexBytes(deviceHex.lowercase()))) return null
        val ok = runCatching {
            val pk = hexBytes(publicKeyHex)
            val params = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
                .getParameterSpec(ECParameterSpec::class.java)
            val pt = ECPoint(BigInteger(1, pk.copyOfRange(1, 33)), BigInteger(1, pk.copyOfRange(33, 65)))
            val key = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(pt, params))
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update("BARO1".toByteArray())
                update(payload)
                verify(der(raw.copyOfRange(14, 46), raw.copyOfRange(46, 78)))
            }
        }.getOrDefault(false)
        if (!ok) return null
        val last = ((payload[10].toInt() and 0xFF) shl 8) or (payload[11].toInt() and 0xFF)
        return Code(kind, last)
    }
}
