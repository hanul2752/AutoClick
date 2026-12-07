package com.hanul.autocall

import org.json.JSONArray
import org.json.JSONObject

/**
 * 내 위치(대표지역) 하나와 도착지별 금액. 도착지는 '흥덕구 가경동', '청원구 오창읍 양청리', '진천군 덕산읍 두촌리' 꼴.
 * 금액을 정한 도착지로 가는 콜은 그 금액 이상이면 잡고, 못 미치면 안 잡는다.
 */
class Spot(var name: String, var home: String = "", val prices: LinkedHashMap<String, Int> = LinkedHashMap()) {
    /** 도착지 글자에 들어 있는 금액 정한 곳. 긴 글자부터 맞춰 본다 (리가 동·읍보다 먼저). */
    fun find(dest: String): Pair<String, Int>? =
        Text.containsAny(dest, prices.keys.sortedByDescending { Text.norm(it).length })?.let { it to prices.getValue(it) }

    fun toJson(): JSONObject {
        val p = JSONObject()
        prices.forEach { (k, v) -> p.put(k, v) }
        return JSONObject().put("name", name).put("home", home).put("prices", p)
    }

    companion object {
        fun fromJson(o: JSONObject): Spot {
            val s = Spot(o.optString("name", "내 위치"), o.optString("home", ""))
            val p = o.optJSONObject("prices")
            p?.keys()?.forEach { k -> s.put(k, p.optInt(k, 0)) }
            return s
        }
    }

    /** 지도 이름을 도착지 글자로 바꿔 넣는다. 같은 곳이 두 번이면 낮은 금액. */
    fun put(mapId: String, price: Int) {
        if (price <= 0) return
        val k = Spots.token(mapId)
        if (k.isEmpty()) return
        prices[k] = prices[k]?.let { minOf(it, price) } ?: price
    }
}

object Spots {
    /** 대표지역 밖에 있을 때 (운행 시간 요금). */
    const val OUTSIDE = "대표지역 외"

    /**
     * 금액 지도의 이름을 도착지 글자로: '청주시 흥덕구 가경동' → '흥덕구 가경동',
     * '청주시 청원구 오창읍 화산리(花山)' → '청원구 오창읍 화산리', '청주시 흥덕구 송절동 송절동' → '흥덕구 송절동'.
     */
    fun token(mapId: String): String {
        val w = mapId.replace(Regex("""\([^)]*\)"""), "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        if (w.size >= 2 && w.last() == w[w.size - 2]) w.removeAt(w.size - 1)
        if (w.firstOrNull() == "청주시" && w.size > 1) w.removeAt(0)
        return w.joinToString(" ")
    }

    /** [SpotDefaults.TEXT] 꼴(이름|내 위치|도착지=금액;…)을 읽는다. */
    fun parse(text: String): List<Spot> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
        val parts = line.split('|')
        val s = Spot(parts[0].trim(), parts.getOrElse(1) { "" }.trim())
        parts.getOrElse(2) { "" }.split(';').forEach { kv ->
            val i = kv.lastIndexOf('=')
            if (i > 0) kv.substring(i + 1).trim().toIntOrNull()?.let { s.put(kv.substring(0, i), it) }
        }
        s
    }

    fun defaults(): MutableList<Spot> = parse(SpotDefaults.TEXT).toMutableList()

    /**
     * 금액 지도의 '앱에 넣기' 글자를 설정에 넣는다: 대표지역·금액은 모두 바꾸고, 운행 시간 요금도 넣는다.
     * 맞지 않는 글자면 예외. 돌려주는 글은 넣은 내용 요약.
     */
    fun load(c: Config, json: String): String {
        val o = JSONObject(json.trim())
        val reps = o.getJSONArray("reps")
        val prices = o.optJSONObject("prices") ?: JSONObject()
        val out = mutableListOf<Spot>()
        for (i in 0 until reps.length()) {
            val r = reps.getJSONObject(i)
            val s = Spot(r.getString("name"), r.optString("home", ""))
            prices.optJSONObject(s.name)?.let { p -> p.keys().forEach { k -> s.put(k, p.optInt(k, 0)) } }
            out += s
        }
        if (out.isEmpty()) throw IllegalArgumentException("대표지역이 없음")
        c.spots.clear()
        c.spots += out
        if (c.spots.none { it.name == c.here }) c.here = ""
        o.optJSONObject("fare")?.let { f ->
            c.baseMinutes = f.optDouble("baseMin", c.baseMinutes).takeIf { !it.isNaN() && it >= 0 } ?: c.baseMinutes
            c.basePrice = f.optInt("basePrice", c.basePrice)
            c.stepMinutes = f.optDouble("stepMin", c.stepMinutes).takeIf { !it.isNaN() && it >= 0 } ?: c.stepMinutes
            c.stepPrice = f.optInt("stepPrice", c.stepPrice)
            c.cityDongPrice = f.optInt("cityCap", c.cityDongPrice)
        }
        return out.joinToString(", ") { "${it.name} ${it.prices.size}곳" }
    }

    fun toJson(list: List<Spot>) = JSONArray().apply { list.forEach { put(it.toJson()) } }
}
