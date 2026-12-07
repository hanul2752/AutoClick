package com.hanul.autocall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** (예전 저장 자료 읽기용) 이제 규칙은 모두 '안 잡음'이다. */
enum class Action(val label: String) {
    GRAB("잡기"),
    SKIP("안 잡음"),
}

/**
 * 조건 하나 (콜 선택 제외 지역). 도착지가 [places]에 있으면 해당. [except]는 예전 자료용(읽을 때 places로 풀어 없앰).
 * 조건 칸(금액·운행·거리)을 모두 비우면 그 지역은 늘 안 잡고, 채우면 그 조건에 걸릴 때만 안 잡는다.
 */
class Rule(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "새 조건",
    var enabled: Boolean = true,
    /** 도착지에 이 글자 중 하나라도 있으면 해당 (쉼표로 여러 개). 비우면 모든 도착지. */
    var places: String = "",
    /** 도착지에 이 글자가 있으면 이 규칙에서 뺀다. */
    var except: String = "",
    /** 출발지까지 이 거리(km)를 넘으면 안 잡음. 0이면 보지 않음. */
    var maxStartKm: Double = 0.0,
    /** 운행 예상 시간이 이 분을 넘으면 안 잡음. 0이면 보지 않음. */
    var maxMinutes: Int = 0,
    /** 금액이 이보다 적으면 안 잡음. 0이면 보지 않음. */
    var minPrice: Int = 0,
    var action: Action = Action.SKIP,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("enabled", enabled).put("places", places).put("except", except)
        .put("maxStartKm", maxStartKm).put("maxMinutes", maxMinutes).put("minPrice", minPrice).put("action", action.name)

    fun copy() = fromJson(toJson().put("id", UUID.randomUUID().toString()))

    val hasCondition get() = maxStartKm > 0 || maxMinutes > 0 || minPrice > 0

    fun summary(): String {
        val parts = mutableListOf<String>()
        parts += if (Text.words(places).isEmpty()) "모든 도착지" else Text.words(places).joinToString(", ")
        val cond = mutableListOf<String>()
        if (minPrice > 0) cond += "%,d원 미만".format(minPrice)
        if (maxMinutes > 0) cond += "운행 ${maxMinutes}분 초과"
        if (maxStartKm > 0) cond += "출발 ${Text.km(maxStartKm)}km 초과"
        parts += if (cond.isEmpty()) "늘 안 잡음" else cond.joinToString(" 또는 ") + "이면 안 잡음"
        return parts.joinToString(" · ")
    }

    companion object {
        fun fromJson(o: JSONObject) = Rule(
            o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            o.optString("name", "조건"),
            o.optBoolean("enabled", true),
            o.optString("places", ""),
            o.optString("except", ""),
            o.optDouble("maxStartKm", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            o.optInt("maxMinutes", 0),
            o.optInt("minPrice", 0),
            runCatching { Action.valueOf(o.getString("action")) }.getOrDefault(Action.SKIP),
        )
    }
}

/** 공통 설정 + 콜 선택 제외 지역(규칙) 목록. */
class Config(
    /** 출발지까지 최대 거리(km). 넘으면 무조건 안 잡음. 0이면 보지 않음. */
    var maxStartKm: Double = 3.0,
    /** 이 글자가 있는 콜은 조건이 맞아도 수락하지 않고 상세 화면에서 멈춤. */
    var openOnly: String = "제휴, 경유",
    /** 이 글자가 있는 콜은 무조건 안 잡음. */
    var never: String = "",
    /** 맞는 콜이 없을 때 누를 버튼 글자와 간격. */
    var refreshText: String = "새로고침",
    var refreshMs: Long = 3000,
    /** 새로고침 간격을 ±0.2초 흔든다. */
    var jitter: Boolean = true,
    /** (안 씀) 예전 팝업 설정. 이제 팝업은 늘 확인을 눌러 상세에서 판정한다. */
    var popupSkip: Boolean = false,
    /** 선호 도착지: 맞는 콜이 여럿이면 이 지역으로 가는 콜부터 연다 (쉼표로 여러 개). */
    var preferred: String = "",
    /** 연습 모드: 잡을 콜이어도 '수락'은 누르지 않고 멈춘다 (기록만). */
    var practice: Boolean = true,
    /** 잡을 지역: 도착지가 이 밖이면 안 잡음. 비우면 모든 지역. */
    var areas: String = DEFAULT_AREAS,
    /** 최소 금액: 이보다 적으면 안 잡음. 0이면 보지 않음. */
    var minPrice: Int = 16_000,
    /** 단거리 예외: 출발 [shortKm] 이내이면서 운행 [shortMinutes]분 이내면 최소 금액을 [shortPrice]로. */
    var shortKm: Double = 1.5,
    var shortMinutes: Int = 5,
    var shortPrice: Int = 12_000,
    /** 콜 선택 제외지역(공통): 도착지가 여기면 규칙과 상관없이 늘 안 잡음. */
    var exclude: String = "",
    val rules: MutableList<Rule> = mutableListOf(),
) {
    val shortOn get() = shortKm > 0 && shortMinutes > 0 && shortPrice > 0

    fun toJson(): JSONObject {
        val arr = JSONArray()
        rules.forEach { arr.put(it.toJson()) }
        return JSONObject()
            .put("v", 2)
            .put("maxStartKm", maxStartKm).put("openOnly", openOnly).put("never", never)
            .put("refreshText", refreshText).put("refreshMs", refreshMs).put("jitter", jitter)
            .put("popupSkip", popupSkip).put("practice", practice).put("preferred", preferred)
            .put("areas", areas).put("minPrice", minPrice)
            .put("shortKm", shortKm).put("shortMinutes", shortMinutes).put("shortPrice", shortPrice)
            .put("exclude", exclude)
            .put("rules", arr)
    }

    companion object {
        const val DEFAULT_AREAS = "청주시, 진천군, 음성군, 증평군"

        fun fromJson(o: JSONObject): Config {
            val c = Config(
                o.optDouble("maxStartKm", 3.0).takeIf { !it.isNaN() } ?: 3.0,
                o.optString("openOnly", "제휴, 경유").let { if (it == "제휴, 경유, 주소확인필요") "제휴, 경유" else it },
                o.optString("never", ""),
                o.optString("refreshText", "새로고침"),
                o.optLong("refreshMs", 3000).coerceAtLeast(500),
                o.optBoolean("jitter", true),
                o.optBoolean("popupSkip", false),
                preferred = o.optString("preferred", ""),
                practice = o.optBoolean("practice", true),
                areas = o.optString("areas", DEFAULT_AREAS),
                minPrice = o.optInt("minPrice", 16_000),
                shortKm = o.optDouble("shortKm", 1.5).takeIf { !it.isNaN() } ?: 1.5,
                shortMinutes = o.optInt("shortMinutes", 5),
                shortPrice = o.optInt("shortPrice", 12_000),
                exclude = o.optString("exclude", ""),
            )
            val arr = o.optJSONArray("rules") ?: JSONArray()
            val old = (0 until arr.length()).map { Rule.fromJson(arr.getJSONObject(it)) }
            if (o.optInt("v", 1) >= 2) c.rules += old else c.rules += migrate(old)
            return c
        }

        /**
         * 예전(잡기·안 잡음 규칙) 자료를 안 잡음 규칙으로 옮긴다.
         * 안 잡음 규칙보다 위에 있던 잡기 규칙의 지역은 그 안 잡음 규칙의 '빼고 잡을 곳'으로 넣고, 잡기 규칙은 없앤다.
         * 금액·단거리 조건은 공통 조건(기본값)으로 간다. 음성·진천·증평 규칙이 없으면 새로 넣는다.
         */
        fun migrate(old: List<Rule>): List<Rule> {
            val out = mutableListOf<Rule>()
            old.forEachIndexed { i, r ->
                if (r.action != Action.SKIP) return@forEachIndexed
                val above = old.take(i).filter { it.action == Action.GRAB && it.enabled && it.places.isNotBlank() }
                    .flatMap { Text.words(it.places) }
                val except = (Text.words(r.except) + above).distinct()
                out += Rule(r.id, r.name, r.enabled, r.places, except.joinToString(", "), action = Action.SKIP)
            }
            for (d in defaults().rules) {
                if ((d.name.startsWith("진천") || d.name.startsWith("음성")) && out.none { it.name == d.name }) out += d
            }
            return out
        }

        /** 처음 설치했을 때: 말씀하신 조건을 미리 넣어 둔다. 빈 칸(이름 목록)은 직접 채운다. */
        fun defaults() = Config().apply {
            rules += Rule(name = "청주 시내 제외 동 (동 이름을 넣으세요)", enabled = false)
            rules += Rule(name = "오창·오송·내수", places = "오창읍, 오송읍, 내수읍")
            rules += Rule(
                name = "청주 면 지역",
                places = "강내면, 남일면, 남이면, 미원면, 가덕면, 낭성면, 문의면, 현도면, 옥산면, 북이면",
            )
            rules += Rule(name = "진천·증평 (덕산읍 빼고)", places = "진천군, 증평군", except = "혁신도시, 덕산읍")
            rules += Rule(name = "음성 (맹동면 빼고)", places = "음성군", except = "혁신도시, 맹동면")
        }

        private val OLD_NAMES = mapOf(
            "오창·오송·내수 (읍내는 빼고 잡을 곳에)" to "오창·오송·내수",
            "청주 면 지역 (잡을 곳은 빼고 잡을 곳에)" to "청주 면 지역",
            "진천·증평 (읍내·혁신도시는 빼고 잡을 곳에)" to "진천·증평 (덕산읍 빼고)",
            "음성 (혁신도시는 빼고 잡을 곳에)" to "음성 (맹동면 빼고)",
        )

        /** '빼고 잡을 곳'을 지역 목록으로 풀어 없앤다. 바뀐 게 있으면 true. */
        fun dropExcept(c: Config, roots: List<Region>): Boolean {
            if (roots.isEmpty()) return false
            var changed = false
            for (r in c.rules) {
                OLD_NAMES[r.name]?.let { r.name = it; changed = true }
                if (r.except.isBlank()) continue
                val rest = Regions.subtract(roots, Text.words(r.places), Text.words(r.except))
                // 지역이 모두 빠지면 예전에도 걸리는 콜이 없던 조건: 끈다 (빈 칸은 '모든 도착지'라서).
                if (rest == null) r.enabled = false else r.places = rest.joinToString(", ")
                r.except = ""
                changed = true
            }
            return changed
        }
    }
}

/** 설정 저장소 (앱 내부 파일). */
object ConfigStore {
    private var cache: Config? = null
    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }

    private fun file(context: Context) = File(context.filesDir, "config.json")

    fun get(context: Context): Config {
        cache?.let { return it }
        val c = runCatching {
            val f = file(context)
            if (f.exists()) Config.fromJson(JSONObject(f.readText())) else null
        }.getOrNull() ?: Config.defaults()
        cache = c
        if (Config.dropExcept(c, Regions.roots(context))) save(context)
        return c
    }

    fun save(context: Context) {
        val c = get(context)
        runCatching {
            val f = file(context)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(c.toJson().toString())
            tmp.renameTo(f)
        }
        listeners.toList().forEach { it() }
    }

    fun replace(context: Context, c: Config) {
        cache = c
        save(context)
    }
}

/** 글자 다루기 도우미. */
object Text {
    fun words(s: String) = s.split(',', '，', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    fun km(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    /**
     * 비교용으로 고친다: 공백·점 제거, '충북/충청북도' 제거, '청주시흥덕구'와 '청주 흥덕구'를 같게(시·군 글자 제거).
     * 규칙 글자와 화면 글자 모두 이렇게 바꿔서 비교한다.
     */
    fun norm(s: String): String {
        var t = s.replace(Regex("""[\s·.]"""), "")
        t = t.replace("충청북도", "").replace("충북", "")
        t = t.replace(Regex("""([가-힣]{2})(시|군)(?=[가-힣]{1,4}(구|읍|면|동))"""), "$1")
        return t
    }

    /** '진천군', '청주시'처럼 시·군 이름만 있으면 비교할 때 '시·군' 글자를 뗀다 (화면 글자도 norm에서 떼므로). */
    private val SI_GUN = Regex("""^([가-힣]{2})(시|군)$""")

    fun containsAny(text: String, words: List<String>): String? {
        val n = norm(text)
        return words.firstOrNull { w ->
            norm(w).replace(SI_GUN, "$1").let { it.isNotEmpty() && n.contains(it) }
        }
    }
}
