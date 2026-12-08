package com.hanul.autocall

import org.json.JSONArray
import org.json.JSONObject

/**
 * 내 위치(대표지역) 하나와 도착지별 금액. 도착지는 '흥덕구 가경동', '청원구 오창읍 양청리', '진천군 덕산읍 두촌리' 꼴.
 * 금액을 정한 도착지로 가는 콜은 그 금액 이상이면 잡고, 못 미치면 안 잡는다.
 */
class Spot(var name: String, var home: String = "", val prices: LinkedHashMap<String, Int> = LinkedHashMap()) {
    /** 기준 주소와 그 좌표. 내 위치를 고를 때 지금 위치가 여기서 1km 넘게 떨어져 있으면 물어본다. */
    var addr: String = ""
    var lat: Double? = null
    var lon: Double? = null

    /** 도착지 글자에 들어 있는 금액 정한 곳. 긴 글자부터 맞춰 본다 (리가 동·읍보다 먼저). */
    fun find(dest: String, piece: String? = null): Pair<String, Int>? {
        // 1동·2동으로 나눠 칠한 동: 어느 쪽인지 알면 그 금액, 모르면 두 금액 중 높은 것.
        Splits.of(dest)?.let { (_, pieces) ->
            val have = pieces.filter { it in prices }
            if (have.isNotEmpty()) {
                val k = piece?.takeIf { it in prices }
                if (k != null) return k to prices.getValue(k)
                val best = have.maxByOrNull { prices.getValue(it) }!!
                val label = if (have.size > 1) "${have.joinToString("·") { it.substringAfterLast(' ') }} 중 높은 금액" else best
                return label to prices.getValue(best)
            }
        }
        return Text.containsAny(dest, prices.keys.sortedByDescending { Text.norm(it).length })?.let { it to prices.getValue(it) }
    }

    fun toJson(): JSONObject {
        val p = JSONObject()
        prices.forEach { (k, v) -> p.put(k, v) }
        val o = JSONObject().put("name", name).put("home", home).put("prices", p).put("addr", addr)
        lat?.let { o.put("lat", it) }
        lon?.let { o.put("lon", it) }
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Spot {
            val s = Spot(o.optString("name", "내 위치"), o.optString("home", ""))
            val p = o.optJSONObject("prices")
            p?.keys()?.forEach { k -> s.put(k, p.optInt(k, 0)) }
            s.addr = o.optString("addr", "")
            if (o.has("lat") && o.has("lon")) { s.lat = o.optDouble("lat"); s.lon = o.optDouble("lon") }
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
     * 금액 지도에서 저장한 글(대표지역·지도 이름별 금액·운행 시간 요금·금액 단계)을 설정에 넣는다.
     * 맞지 않는 글자면 예외.
     */
    fun load(c: Config, json: String) {
        val o = JSONObject(json.trim())
        val reps = o.getJSONArray("reps")
        val prices = o.optJSONObject("prices") ?: JSONObject()
        val out = mutableListOf<Spot>()
        for (i in 0 until reps.length()) {
            val r = reps.getJSONObject(i)
            val s = Spot(r.getString("name"), r.optString("home", ""))
            prices.optJSONObject(s.name)?.let { p -> p.keys().forEach { k -> s.put(k, p.optInt(k, 0)) } }
            if (r.has("lat") && r.has("lon")) {
                // 백업 파일: 기준 주소도 들어 있음
                s.addr = r.optString("addr", ""); s.lat = r.optDouble("lat"); s.lon = r.optDouble("lon")
            } else {
                // 금액 지도에는 기준 주소가 없으므로 앱에 있던 것을 그대로 둔다.
                c.spots.firstOrNull { it.name == s.name }?.let { old -> s.addr = old.addr; s.lat = old.lat; s.lon = old.lon }
            }
            out += s
        }
        c.spots.clear()
        c.spots += out
        if (c.spots.none { it.name == c.here }) c.here = ""
        o.optJSONObject("fare")?.let { f ->
            c.baseMinutes = f.optDouble("baseMin", c.baseMinutes).takeIf { !it.isNaN() && it >= 0 } ?: c.baseMinutes
            c.basePrice = f.optInt("basePrice", c.basePrice)
            c.stepMinutes = f.optDouble("stepMin", c.stepMinutes).takeIf { !it.isNaN() && it >= 0 } ?: c.stepMinutes
            c.stepPrice = f.optInt("stepPrice", c.stepPrice)
            if (f.has("baseKm")) c.baseMaxKm = f.optDouble("baseKm", c.baseMaxKm).takeIf { !it.isNaN() && it >= 0 } ?: c.baseMaxKm
            if (f.has("maxKm")) c.maxStartKm = f.optDouble("maxKm", c.maxStartKm).takeIf { !it.isNaN() && it > 0 } ?: c.maxStartKm
        }
        o.optJSONArray("tiers")?.let { t ->
            c.tiers.clear()
            for (i in 0 until t.length()) t.optInt(i, 0).takeIf { it > 0 }?.let { c.tiers += it }
        }
    }

    /** 금액 지도에 넘길 글. 금액은 도착지 글자('흥덕구 가경동')로 — 지도에서 지도 이름으로 바꾼다. */
    fun mapJson(c: Config): String {
        val prices = JSONObject()
        c.spots.forEach { s -> prices.put(s.name, JSONObject().apply { s.prices.forEach { (k, v) -> put(k, v) } }) }
        return JSONObject()
            .put("tiers", JSONArray().apply { c.tiers.forEach { put(it) } })
            .put("reps", JSONArray().apply {
                c.spots.forEach { s ->
                    put(JSONObject().put("name", s.name).put("home", s.home).apply {
                        if (s.lat != null && s.lon != null) put("addr", s.addr).put("lat", s.lat).put("lon", s.lon)
                    })
                }
            })
            .put("prices", prices)
            .put("fare", JSONObject().put("baseMin", c.baseMinutes).put("basePrice", c.basePrice)
                .put("stepMin", c.stepMinutes).put("stepPrice", c.stepPrice).put("maxKm", c.maxStartKm).put("baseKm", c.baseMaxKm))
            .put("app", "barocall").put("v", 1)
            .toString()
    }

    fun toJson(list: List<Spot>) = JSONArray().apply { list.forEach { put(it.toJson()) } }
}
