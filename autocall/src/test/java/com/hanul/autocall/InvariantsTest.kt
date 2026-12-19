package com.hanul.autocall

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 바뀌면 안 되는 값 고정 (선우 12-19 '수정하지 않은 곳이 자꾸 바뀐다').
 *
 * 소스 파일의 글자를 그대로 읽어 기준값과 비교한다 (앱 코드는 건드리지 않음). 이 시험이 실패하면
 * 요청하지 않은 곳이 바뀐 것이다. 의도한 변경이면 **이 파일의 기준값을 같이 고치고**, PR 설명에 '기준값 변경'으로 적는다.
 * 어느 값이 바뀌었는지는 실패 메시지의 '기대/실제' 줄 차이로 바로 보인다.
 */
class InvariantsTest {
    private fun src(name: String): String {
        val rel = "src/main/java/com/hanul/autocall/$name"
        val f = listOf(File(rel), File("autocall/$rel")).firstOrNull { it.exists() }
            ?: error("소스를 못 찾음: $rel (작업 폴더 ${File(".").absolutePath})")
        return f.readText()
    }

    /** [text]에서 [from]부터 [to] 앞까지. */
    private fun region(text: String, from: String, to: String? = null): String {
        val a = text.indexOf(from)
        assertTrue("구역 시작을 못 찾음: $from", a >= 0)
        val b = if (to == null) text.length else text.indexOf(to, a + from.length).also { assertTrue("구역 끝을 못 찾음: $to", it >= 0) }
        return text.substring(a, b)
    }

    private fun same(label: String, expected: List<String>, actual: List<String>) =
        assertEquals("$label — 의도한 변경이면 InvariantsTest의 기준값도 같이 고칠 것", expected.joinToString("\n"), actual.joinToString("\n"))

    /** [file]에 [snippets]가 글자 그대로 들어 있어야 한다 (공백만 하나로 맞춤). */
    private fun mustContain(file: String, label: String, snippets: List<String>) {
        val text = src(file).replace(Regex("\\s+"), " ")
        val missing = snippets.filter { !text.contains(it.replace(Regex("\\s+"), " ")) }
        assertTrue("$file $label 가 바뀜 (없어진 줄):\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    // ---------- 색 ----------
    @Test fun palette() {
        val ui = src("Ui.kt")
        val pal = region(ui, "object Palette", "object Look")
        val actual = Regex("""val (\w+) = 0x([0-9A-Fa-f]{8})\.toInt\(\)""").findAll(pal).map { "${it.groupValues[1]}=${it.groupValues[2].uppercase()}" }.toList()
        same("Palette 색", listOf(
            "BG=FFF5F2EC", "CARD=FFFFFFFF", "TEXT=FF24211D", "TEXT2=FF6B655C", "SOFT=FFEAE5DC", "LINE=FFE4DED3", "DARK=FF24211D",
            "ON_DARK=FFF5F2EC", "ACCENT=FFE00000", "ACCENT_SOFT=FFFBE0E0", "LONG=FF2F6B4F", "SWIPE=FF4B4FC9", "EDGE=FFF0EBE2",
            "ACCENT_TOP=FFFF3B30", "ACCENT_BOTTOM=FFE0001A", "ACCENT_EDGE=FFC80015", "RAISED_TOP=FFFFFFFF", "RAISED_BOTTOM=FFF1ECE2",
            "RAISED_EDGE=FFE1D9CB", "SOFT_TOP=FFF4EFE6", "SOFT_BOTTOM=FFE2DBCE", "SOFT_EDGE=FFD9D1C2", "ON_TOP=FFFFEAE7",
            "ON_BOTTOM=FFFFCFCA", "ON_EDGE=FFF4A7A0", "ON_TEXT=FFB3001A", "SHADOW_WARM=FF4A3A2A", "SHADOW_RED=FFE0001A", "DOT_OFF=FFCFC8BC",
        ), actual)
        assertTrue("RED는 ACCENT와 같아야 함", pal.contains("val RED = ACCENT"))
    }

    @Test fun lookAndPrefsLimits() {
        val ui = src("Ui.kt")
        val look = region(ui, "object Look", "/** 그림자 띄우기")
        same("Look 모서리·그림자", listOf("CARD_RADIUS=24", "TILE_RADIUS=18", "CARD_LIFT=3f", "BUTTON_LIFT=4f"),
            Regex("""const val (\w+) = ([\w.]+)""").findAll(look).map { "${it.groupValues[1]}=${it.groupValues[2]}" }.toList())
        val comp = region(ui, "companion object", "fun of(")
        same("Prefs 한계값", listOf("MARKER_MIN=28", "MARKER_MAX=80", "SCALE_MIN=60", "SCALE_MAX=140", "MIN_ALPHA=0.15f"),
            Regex("""const val (\w+) = ([\w.]+)""").findAll(comp).map { "${it.groupValues[1]}=${it.groupValues[2]}" }.toList())
    }

    // ---------- 저장 방식·기본값 (Prefs) ----------
    @Test fun prefsKeysAndDefaults() {
        val ui = src("Ui.kt")
        same("Prefs 저장 키·기본값", listOf(
            "Boolean ctrl_on=false", "Boolean ctrl_collapsed=false", "Int marker_dp=56", "Int marker_transp=10",
            "Int ctrl_scale=100", "Int ctrl_transp=0", "String call_app=null",
        ), Regex("""p\.get(\w+)\("(\w+)", ([^)]+)\)""").findAll(ui).map { "${it.groupValues[1]} ${it.groupValues[2]}=${it.groupValues[3]}" }.toList())
        // 위치: 화면 크기별 키 'ctrl_pos_<키>' 에 "x,y" 문자열로 저장
        mustContain("Ui.kt", "플로팅 위치 저장 방식", listOf(
            """p.getString("ctrl_pos_${'$'}screenKey", null)""",
            """p.edit().putString("ctrl_pos_${'$'}screenKey", "${'$'}x,${'$'}y").apply()""",
            """p.all.keys.filter { it.startsWith("ctrl_pos_") }""",
        ))
        mustContain("Controller.kt", "플로팅 위치 키(화면 크기+접힘)", listOf(
            """return "${'$'}{p.x}x${'$'}{p.y}" + if (collapsed) ":min" else """"",
            "private fun savePos() = prefs.setControllerPos(key(), params.x, params.y)",
        ))
    }

    // ---------- 플로팅 메뉴 크기·위치·모양 ----------
    @Test fun floatingMenuGeometry() {
        mustContain("Controller.kt", "플로팅 메뉴 치수·색", listOf(
            // 접힌 동그라미 50dp(2.62.1에서 54→50, 마크 반지름 16dp로 펼친 쪽과 같음), 펼친 알약 안 마크 42dp·테두리 50dp·반지름 24dp·안쪽 여백 4/6dp
            "private val BUBBLE get() = sdp(50)",
            "root.addView(bubble, FrameLayout.LayoutParams(BUBBLE, BUBBLE))",
            "pill.background = roundRect(dark, sdp(24).toFloat())",
            "pill.setPadding(sdp(4), sdp(6), sdp(4), sdp(6))",
            "pill.elevation = sdp(10).toFloat()",
            "bubble.elevation = sdp(10).toFloat()",
            "playIcon = StateIcon(ctx, sdp(5).toFloat())",
            "bubbleIcon = StateIcon(ctx, sdp(9).toFloat())",
            "playBox.addView(play, FrameLayout.LayoutParams(sdp(42), sdp(42), Gravity.CENTER))",
            "playSpin = Spinner(ctx, sdp(3).toFloat(), Palette.ON_DARK)",
            "playBox.addView(playSpin, FrameLayout.LayoutParams(sdp(50), sdp(50), Gravity.CENTER))",
            "pill.addView(playBox, lp(sdp(50), sdp(50)))",
            "pill.addView(count, lp(sdp(44), WRAP).apply { topMargin = sdp(2) })",
            "count = ctx.label(\"\", 10f * sc, Palette.ON_DARK, BOLD)",
            "bubbleText = ctx.label(\"\", 12f * sc, Palette.ON_DARK, HEAVY)",
            "layoutParams = lp(sdp(40), sdp(40)).apply { topMargin = sdp(1) }",
            "iconButton(R.drawable.ic_settings, \"바로콜 설정 화면\", pad = 5)",
            "iconButton(R.drawable.ic_close, \"닫기\", pad = 2)",
            "bubble.background = oval(Palette.RED)",
            "background = pressable(oval(Palette.ACCENT), onDark = true)",
            "private fun sdp(v: Int) = ctx.dp(v * sc)",
            "private val sc = prefs.controllerScale / 100f",
            // 처음 놓이는 자리와 화면 안으로 되돌리는 허용 오차
            "params.x = pos?.x ?: (screen.x - sdp(80))",
            "params.y = pos?.y ?: (screen.y / 3)",
            "val tol = 2",
            "val TRIP_GREEN = 0xFF7DDB8A.toInt()",
            "val MANUAL_GREEN = 0xFF1E9E5A.toInt()",
        ))
    }

    @Test fun markGeometry() {
        mustContain("StateIcon.kt", "마크 모양·크기", listOf(
            "enum class Shape { PLAY, PAUSE, STOP, MARK }",
            "var blinkMs: Long = 1000L",
            "var blinkMin: Float = 0.25f",
            "var markBg: Int = Palette.RED",
            "val k = minOf(width, height) / 82f",
            "fun x(v: Float) = cx + (v - 54f) * 0.9f * k",
            "fun y(v: Float) = cy + (v - 54f) * 0.9f * k",
            "line.strokeWidth = 7f * 0.9f * k",
            "canvas.drawCircle(cx, cy, 33f * 0.9f * k, line)",
            "canvas.drawLine(x(23f), y(54f), x(42f), y(54f), line)",
            "canvas.drawLine(x(66f), y(54f), x(85f), y(54f), line)",
            "canvas.drawLine(x(54f), y(66f), x(54f), y(87f), line)",
            "path.moveTo(x(66f), y(14f)); path.lineTo(x(32f), y(60f)); path.lineTo(x(52f), y(60f))",
            "path.lineTo(x(42f), y(94f)); path.lineTo(x(78f), y(46f)); path.lineTo(x(58f), y(46f)); path.close()",
            "line.strokeWidth = 6f * 0.9f * k",
        ))
    }

    // ---------- 판정 핵심: 시간 간격 ----------
    @Test fun engineTimings() {
        val e = src("Engine.kt")
        val comp = region(e, e.substring(e.lastIndexOf("companion object")).substringBefore("\n"), null)
        same("Engine 시간 값(ms)·횟수 (0.3초 간격=RETRY_GAP_MS/OPEN_GAP_MS)", listOf(
            "SCAN_MS=250L", "REFRESH_GUARD_MS=1500L", "CARD_ARRIVE_MS=1500L", "UNREAD_CARD_MS=30_000L", "WAIT_POLL_MS=50L",
            "CLOSING_MS=1000L", "POKE_GAP_MS=50L", "FULL_READ_MS=1000L", "FAST_MS=5000L", "WAIT_DETAIL_MS=3000L", "PROBE_MS=500L",
            "NAV_WORD=\"콜 리스트\"", "OPENED_MS=20_000L", "LIST_MEMORY_MS=10_000L", "POPUP_AGAIN_MS=10_000L", "CONFIRM_MS=100L",
            "RETRY_GAP_MS=300L", "OPEN_GAP_MS=RETRY_GAP_MS", "GESTURE_MS=120L", "RETRY_TIMES=3", "HOLD_GONE_MS=1500L", "NOTE_AGAIN_MS=30_000L",
        ), Regex("""private const val (\w+) = (.+?)\s*$""", RegexOption.MULTILINE).findAll(comp).map { "${it.groupValues[1]}=${it.groupValues[2]}" }.toList())
    }

    // ---------- 설정 기본값·저장 형식 ----------
    @Test fun configDefaults() {
        val c = Config.defaults()
        assertEquals(3.0, c.maxStartKm, 0.0)
        assertEquals("탁송", c.never)
        assertEquals("새로고침", c.refreshText)
        assertEquals(3000L, c.refreshMs)
        assertEquals("", c.preferred)
        assertEquals("price,near", c.order)
        assertEquals(true, c.practice)
        assertEquals(12_000, c.basePrice)
        assertEquals(5.0, c.baseMinutes, 0.0)
        assertEquals("kakao", c.refreshApps)
        assertEquals(false, c.manualOpen); assertEquals(false, c.manualAffiliate)
        assertEquals(true, c.tmapPractice)
        assertEquals(3, c.closeSec) // 3초 룰: 안 맞는 콜은 3초 보여 준 뒤 닫는다
        assertEquals(false, c.ruralFareOn); assertEquals(100, c.ruralFare)
        assertEquals(true, c.returnOn); assertEquals(true, c.restartAskOn)
        assertEquals(true, c.stepDownOn); assertEquals(0, c.discounts.size)
        assertEquals(0.0, c.preferKm, 0.0); assertEquals(0, c.preferDiscount)
        assertEquals(0, c.nearPrice); assertEquals(true, c.nearOn)
        assertEquals(true, c.openApply); assertEquals(true, c.affiliateApply)
        assertEquals("", c.city)
        assertEquals(listOf("탁송", "예약"), Config.ALWAYS_NEVER)
        assertEquals(800, Discount.STEP)
        assertEquals(100, Config.RURAL_FARE); assertEquals(3000L, Config.REFRESH_MS)
        assertEquals(20_000, Config.DEFAULT_DISLIKE_PRICE)
    }

    @Test fun configSavedKeys() {
        val r = src("Rules.kt")
        val t = region(r, "fun toJson(): JSONObject = JSONObject()\n        .put(\"v\", 15)", "companion object")
        same("설정 저장 키(JSON, 버전 v=15)", listOf(
            "v", "maxStartKm", "never", "refreshText", "practice", "preferred", "order", "city", "basePrice", "baseMinutes", "fixed", "cells",
            "dislikes", "refreshApps", "excludeOpen", "excludeAffiliate", "tmapPractice", "closeSec", "refreshSec", "ruralFareOn", "returnOn",
            "restartAskOn", "stepDownOn", "ruralFare", "preferKm", "preferDiscount", "nearPrice", "nearOn", "openApply", "affiliateApply",
            "discounts", "from", "to", "price", "on", "plus",
        ), Regex("""\.put\("(\w+)"""").findAll(t).map { it.groupValues[1] }.toList())
    }

    // ---------- 요금 기준표·판정 핵심 ----------
    @Test fun fareTableValues() {
        mustContain("FareTable.kt", "요금 기준표 상수", listOf(
            "private const val START = 12_000", "private const val STEP = 800",
            "private const val RATIO_FROM = 23", "private const val PER_MINUTE_FROM = 27",
            "16_000, 16_800, 17_200, 18_000, 18_800, 19_200, 20_000, 20_000, 21_600, 22_400,",
            "23_200, 24_000, 24_800, 25_600, 26_400, 32_000, 33_000, 34_000, 35_000, 36_000,",
            "37_000, 38_000, 39_000, 40_000, 42_000, 44_000, 46_000, 48_000, 50_000,",
        ))
        // 동작으로도 고정: 5분·22분·26분·27분·40분·60분
        val got = listOf(5, 6, 22, 23, 26, 27, 40, 60).map { FareTable.base(it) }
        assertEquals(listOf(12_000, 12_800, 19_200, 21_600, 23_200, 24_000, 34_400, 50_400), got)
        // 기본요금 아래로는 내려가지 않는다: 6분 기준 12,800에서 구간 할인 2,400을 해도 12,000
        val c = Config.defaults()
        c.discounts += Discount(6, 6, 2400)
        assertEquals(12_000, c.cityNeed(6))
    }
}
