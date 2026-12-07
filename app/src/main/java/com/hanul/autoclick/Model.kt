package com.hanul.autoclick

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class StepType(val label: String) {
    TAP("탭"),
    LONG("길게 누르기"),
    SWIPE("스와이프"),
}

enum class RepeatMode { INFINITE, COUNT, DURATION }

/** 타깃 하나. 좌표는 화면 픽셀 기준. */
class Step(
    var type: StepType,
    var x: Int,
    var y: Int,
    var x2: Int = x,
    var y2: Int = y,
    /** 이 동작 뒤에 기다리는 시간. */
    var delayMs: Long = 500,
    /** 누르고 있는 시간 (길게 누르기, 스와이프). */
    var holdMs: Long = defaultHold(type),
    /** 이 타깃을 연달아 누르는 횟수. */
    var repeat: Int = 1,
) {
    /** 다른 화면 크기(폴드폰 접힘/펼침 등)에서 쓰던 위치: "가로x세로" → [x, y, x2, y2]. */
    val alt: MutableMap<String, IntArray> = mutableMapOf()

    fun toJson() = JSONObject()
        .put("type", type.name).put("x", x).put("y", y).put("x2", x2).put("y2", y2)
        .put("delay", delayMs).put("hold", holdMs).put("repeat", repeat)
        .put("alt", JSONObject().also { o -> alt.forEach { (k, v) -> o.put(k, JSONArray(v.toList())) } })

    fun copy() = Step(type, x, y, x2, y2, delayMs, holdMs, repeat).also { c -> alt.forEach { (k, v) -> c.alt[k] = v.copyOf() } }

    companion object {
        fun defaultHold(type: StepType): Long = when (type) {
            StepType.TAP -> 40
            StepType.LONG -> 800
            StepType.SWIPE -> 300
        }

        fun fromJson(o: JSONObject): Step {
            val type = runCatching { StepType.valueOf(o.getString("type")) }.getOrDefault(StepType.TAP)
            val x = o.optInt("x")
            val y = o.optInt("y")
            val step = Step(
                type, x, y, o.optInt("x2", x), o.optInt("y2", y),
                o.optLong("delay", 500), o.optLong("hold", defaultHold(type)), o.optInt("repeat", 1).coerceAtLeast(1),
            )
            o.optJSONObject("alt")?.let { a ->
                a.keys().forEach { k ->
                    val arr = a.optJSONArray(k) ?: return@forEach
                    if (arr.length() == 4) step.alt[k] = IntArray(4) { arr.optInt(it) }
                }
            }
            return step
        }
    }
}

class Scenario(
    val id: String,
    var name: String,
    val steps: MutableList<Step> = mutableListOf(),
    var repeatMode: RepeatMode = RepeatMode.INFINITE,
    var repeatCount: Int = 10,
    var durationSec: Int = 600,
    /** 간격에 더하는 무작위 오차 (± ms). */
    var jitterMs: Int = 0,
    /** 누르는 위치에 더하는 무작위 오차 (± px). */
    var posJitterPx: Int = 0,
    /** 1개 포인트 모드: 한 점만 반복해서 탭한다. */
    var single: Boolean = false,
    /** 지금 x, y 좌표가 맞춰진 화면 크기 ("가로x세로"). */
    var screenKey: String? = null,
) {
    /** 글자 찾기 시나리오면 그 설정. 이때 타깃(steps)은 쓰지 않는다. */
    var finder: Finder? = null

    /**
     * 화면 크기가 바뀌면(폴드폰을 접거나 펼침, 회전) 그 화면용 위치로 바꾼다.
     * 지금 위치는 원래 화면 몫으로 기억해 두고, 새 화면에서 쓰던 위치가 있으면 그것을,
     * 없으면 화면 비율에 맞춰 옮긴 위치를 쓴다. 바뀌었으면 true.
     */
    fun adaptTo(w: Int, h: Int): Boolean {
        val key = "${w}x$h"
        val old = screenKey
        if (old == key) return false
        screenKey = key
        if (old == null) {
            // 예전 버전에서 만든 시나리오: 어느 화면 기준인지 몰라 화면 안으로만 맞춘다.
            steps.forEach { s ->
                s.x = s.x.coerceIn(0, (w - 1).coerceAtLeast(0)); s.y = s.y.coerceIn(0, (h - 1).coerceAtLeast(0))
                s.x2 = s.x2.coerceIn(0, (w - 1).coerceAtLeast(0)); s.y2 = s.y2.coerceIn(0, (h - 1).coerceAtLeast(0))
            }
            return true
        }
        val parts = old.split("x").map { it.toIntOrNull() ?: 0 }
        val ow = parts.getOrElse(0) { 0 }
        val oh = parts.getOrElse(1) { 0 }
        fun sx(v: Int) = if (ow > 0) (v.toLong() * w / ow).toInt() else v
        fun sy(v: Int) = if (oh > 0) (v.toLong() * h / oh).toInt() else v
        steps.forEach { s ->
            s.alt[old] = intArrayOf(s.x, s.y, s.x2, s.y2)
            val saved = s.alt[key]
            if (saved != null && saved.size == 4) {
                s.x = saved[0]; s.y = saved[1]; s.x2 = saved[2]; s.y2 = saved[3]
            } else {
                s.x = sx(s.x); s.y = sy(s.y); s.x2 = sx(s.x2); s.y2 = sy(s.y2)
            }
            s.x = s.x.coerceIn(0, (w - 1).coerceAtLeast(0)); s.y = s.y.coerceIn(0, (h - 1).coerceAtLeast(0))
            s.x2 = s.x2.coerceIn(0, (w - 1).coerceAtLeast(0)); s.y2 = s.y2.coerceIn(0, (h - 1).coerceAtLeast(0))
        }
        return true
    }

    fun adaptTo(context: Context): Boolean {
        val p = Screen.size(context)
        return adaptTo(p.x, p.y)
    }

    fun toJson(): JSONObject {
        val arr = JSONArray()
        steps.forEach { arr.put(it.toJson()) }
        return JSONObject()
            .put("id", id).put("name", name).put("steps", arr)
            .put("repeatMode", repeatMode.name).put("repeatCount", repeatCount)
            .put("durationSec", durationSec).put("jitter", jitterMs)
            .put("posJitter", posJitterPx).put("single", single)
            .put("screen", screenKey ?: JSONObject.NULL)
            .put("finder", finder?.toJson() ?: JSONObject.NULL)
    }

    fun intervalText(): String {
        val delays = steps.map { it.delayMs }.distinct()
        return when {
            steps.isEmpty() -> "타깃 없음"
            delays.size == 1 -> "${Format.ms(delays[0])} 간격"
            else -> "간격 여러 개"
        }
    }

    fun repeatText(): String = when (repeatMode) {
        RepeatMode.INFINITE -> "무한 반복"
        RepeatMode.COUNT -> "${repeatCount}회 반복"
        RepeatMode.DURATION -> "${Format.duration(durationSec)} 동안"
    }

    fun summary(): String {
        finder?.let { return "글자 찾기 · " + it.summary() }
        val parts = mutableListOf(intervalText(), repeatText())
        if (jitterMs > 0) parts += "탐지 방지"
        if (posJitterPx > 0) parts += "위치 ±${posJitterPx}px"
        return parts.joinToString(" · ")
    }

    fun shortSummary(): String {
        finder?.let { f -> return "글자 찾기 · " + (if (f.minPrice > 0) "%,d원↑".format(f.minPrice) else "조건 ${f.summary().count { it == '·' } + 1}개") }
        if (steps.isEmpty()) return "타깃 없음"
        if (single) return "1개 포인트 · " + Format.ms(steps[0].delayMs) + " · " + repeatShort()
        val types = steps.map { it.type }.distinct()
        val kind = if (types.size == 1 && types[0] != StepType.TAP) types[0].label else "타깃"
        return "$kind ${steps.size}개 · " + repeatShort()
    }

    private fun repeatShort() = when (repeatMode) {
        RepeatMode.INFINITE -> "무한"
        RepeatMode.COUNT -> "${repeatCount}회"
        RepeatMode.DURATION -> Format.duration(durationSec)
    }

    companion object {
        /** 탐지 방지를 켜면 간격에 더하는 무작위 범위 (± 0.2초). */
        const val ANTI_DETECT_MS = 200

        fun fromJson(o: JSONObject): Scenario {
            val s = Scenario(
                o.optString("id").ifEmpty { UUID.randomUUID().toString() },
                o.optString("name", "시나리오"),
                repeatMode = runCatching { RepeatMode.valueOf(o.getString("repeatMode")) }.getOrDefault(RepeatMode.INFINITE),
                repeatCount = o.optInt("repeatCount", 10).coerceAtLeast(1),
                durationSec = o.optInt("durationSec", 600).coerceAtLeast(1),
                jitterMs = o.optInt("jitter", 0).coerceAtLeast(0),
                posJitterPx = o.optInt("posJitter", 0).coerceAtLeast(0),
                single = o.optBoolean("single", false),
                screenKey = o.optString("screen").takeIf { it.contains('x') },
            )
            o.optJSONObject("finder")?.let { s.finder = Finder.fromJson(it) }
            val arr = o.optJSONArray("steps") ?: JSONArray()
            for (i in 0 until arr.length()) s.steps += Step.fromJson(arr.getJSONObject(i))
            return s
        }
    }
}

object Format {
    fun ms(ms: Long): String = when {
        ms >= 1000 && ms % 100 == 0L -> {
            val sec = ms / 1000.0
            (if (sec == Math.floor(sec)) sec.toLong().toString() else sec.toString()) + "초"
        }
        else -> "${ms}ms"
    }

    fun duration(sec: Int): String = when {
        sec >= 3600 && sec % 3600 == 0 -> "${sec / 3600}시간"
        sec >= 60 && sec % 60 == 0 -> "${sec / 60}분"
        sec > 60 -> "${sec / 60}분 ${sec % 60}초"
        else -> "${sec}초"
    }
}

/** 시나리오 저장소. 앱 내부 파일(scenarios.json)에 JSON으로 저장한다. */
object Store {
    private var cache: MutableList<Scenario>? = null
    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    private fun file(context: Context) = File(context.filesDir, "scenarios.json")

    private fun load(context: Context): MutableList<Scenario> {
        cache?.let { return it }
        val list = mutableListOf<Scenario>()
        runCatching {
            val f = file(context)
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) list += Scenario.fromJson(arr.getJSONObject(i))
            }
        }
        cache = list
        return list
    }

    fun all(context: Context): List<Scenario> = load(context)

    fun get(context: Context, id: String?): Scenario? = id?.let { i -> load(context).firstOrNull { it.id == i } }

    fun save(context: Context) {
        val list = load(context)
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        runCatching {
            val f = file(context)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(f)
        }
        listeners.toList().forEach { it() }
    }

    fun create(context: Context, single: Boolean = false, finder: Boolean = false): Scenario {
        val list = load(context)
        val base = when {
            finder -> "글자 찾기"
            single -> "한 점"
            else -> "시나리오"
        }
        var n = 1
        while (list.any { it.name == "$base $n" }) n++
        val prefs = Prefs.of(context)
        val s = Scenario(
            UUID.randomUUID().toString(), "$base $n",
            repeatMode = prefs.repeatMode, repeatCount = prefs.repeatCount, durationSec = prefs.durationSec,
            single = single,
        )
        val screen = Screen.size(context)
        s.screenKey = "${screen.x}x${screen.y}"
        if (finder) s.finder = Finder() else s.steps += prefs.newStep(StepType.TAP, screen.x / 2, screen.y / 2)
        list += s
        save(context)
        return s
    }

    fun duplicate(context: Context, source: Scenario): Scenario {
        val list = load(context)
        val s = Scenario.fromJson(source.toJson().put("id", UUID.randomUUID().toString()))
        s.name = source.name + " 사본"
        list.add(list.indexOf(source) + 1, s)
        save(context)
        return s
    }

    /** 내보내기용 JSON (모든 시나리오). */
    fun exportJson(context: Context): String {
        val arr = JSONArray()
        load(context).forEach { arr.put(it.toJson()) }
        return JSONObject().put("app", "autoclick").put("format", 1).put("scenarios", arr).toString(2)
    }

    /** 가져오기: 기존 시나리오는 그대로 두고 뒤에 더한다. 더한 개수를 돌려준다. */
    fun importJson(context: Context, text: String): Int {
        val trimmed = text.trim()
        val arr = if (trimmed.startsWith("[")) JSONArray(trimmed) else JSONObject(trimmed).getJSONArray("scenarios")
        val list = load(context)
        var added = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (list.any { it.id == o.optString("id") }) o.put("id", UUID.randomUUID().toString())
            list += Scenario.fromJson(o)
            added++
        }
        save(context)
        return added
    }

    fun delete(context: Context, s: Scenario) {
        load(context).removeAll { it.id == s.id }
        save(context)
    }
}
