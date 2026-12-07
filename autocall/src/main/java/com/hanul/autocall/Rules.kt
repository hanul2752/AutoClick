package com.hanul.autocall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 규칙이 맞았을 때 할 일. 열기만(수락은 직접)은 규칙이 아니라 공통 조건의 글자(제휴·경유)로 정한다. */
enum class Action(val label: String) {
    GRAB("잡기"),
    SKIP("안 잡음"),
}

/**
 * 도착지 규칙 하나. 위에서부터 차례로 보고, '안 잡음' 규칙이 맞으면 거기서 끝,
 * '잡기/열기만' 규칙은 모든 조건(금액 포함)이 맞을 때만 적용한다. 칸을 비우면 그 조건은 보지 않는다.
 */
class Rule(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "새 규칙",
    var enabled: Boolean = true,
    /** 도착지에 이 글자 중 하나라도 있으면 해당 (쉼표로 여러 개). 비우면 모든 도착지. */
    var places: String = "",
    /** 도착지에 이 글자가 있으면 이 규칙에서 뺀다. */
    var except: String = "",
    /** 출발지까지 최대 거리(km). 0이면 보지 않음. */
    var maxStartKm: Double = 0.0,
    /** 운행 예상 최대 시간(분). 0이면 보지 않음. */
    var maxMinutes: Int = 0,
    /** 최소 금액. 0이면 보지 않음. */
    var minPrice: Int = 0,
    var action: Action = Action.GRAB,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("enabled", enabled).put("places", places).put("except", except)
        .put("maxStartKm", maxStartKm).put("maxMinutes", maxMinutes).put("minPrice", minPrice).put("action", action.name)

    fun copy() = fromJson(toJson().put("id", UUID.randomUUID().toString()))

    fun summary(): String {
        val parts = mutableListOf<String>()
        parts += if (Text.words(places).isEmpty()) "모든 도착지" else Text.words(places).joinToString(", ")
        if (Text.words(except).isNotEmpty()) parts += "제외 " + Text.words(except).joinToString(", ")
        if (maxStartKm > 0) parts += "출발 ${Text.km(maxStartKm)}km 이내"
        if (maxMinutes > 0) parts += "운행 ${maxMinutes}분 이내"
        if (minPrice > 0) parts += "%,d원 이상".format(minPrice)
        return parts.joinToString(" · ")
    }

    companion object {
        fun fromJson(o: JSONObject) = Rule(
            o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            o.optString("name", "규칙"),
            o.optBoolean("enabled", true),
            o.optString("places", ""),
            o.optString("except", ""),
            o.optDouble("maxStartKm", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            o.optInt("maxMinutes", 0),
            o.optInt("minPrice", 0),
            runCatching { Action.valueOf(o.getString("action")) }.getOrDefault(Action.GRAB),
        )
    }
}

/** 공통 설정 + 규칙 목록. */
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
    val rules: MutableList<Rule> = mutableListOf(),
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        rules.forEach { arr.put(it.toJson()) }
        return JSONObject()
            .put("maxStartKm", maxStartKm).put("openOnly", openOnly).put("never", never)
            .put("refreshText", refreshText).put("refreshMs", refreshMs).put("jitter", jitter)
            .put("popupSkip", popupSkip).put("practice", practice).put("preferred", preferred).put("rules", arr)
    }

    companion object {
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
            )
            val arr = o.optJSONArray("rules") ?: JSONArray()
            for (i in 0 until arr.length()) c.rules += Rule.fromJson(arr.getJSONObject(i))
            return c
        }

        /** 처음 설치했을 때의 규칙: 말씀하신 조건을 미리 넣어 둔다. 빈 칸(이름 목록)은 직접 채운다. */
        fun defaults() = Config().apply {
            rules += Rule(name = "단거리", maxStartKm = 1.5, maxMinutes = 5, minPrice = 12_000, action = Action.GRAB)
            rules += Rule(name = "청주 시내 제외 동 (동 이름을 넣으세요)", enabled = false, action = Action.SKIP)
            rules += Rule(name = "오창·오송·내수 읍내 (리 이름을 넣으세요)", enabled = false, minPrice = 16_000, action = Action.GRAB)
            rules += Rule(name = "오창·오송·내수 나머지", places = "오창읍, 오송읍, 내수읍", action = Action.SKIP)
            rules += Rule(name = "청주 면 지역 일부 (리 이름을 넣으세요)", enabled = false, minPrice = 16_000, action = Action.GRAB)
            rules += Rule(
                name = "청주 면 지역 나머지",
                places = "강내면, 남일면, 남이면, 미원면, 가덕면, 낭성면, 문의면, 현도면, 옥산면, 북이면",
                action = Action.SKIP,
            )
            rules += Rule(name = "청주 시내", places = "청주", minPrice = 16_000, action = Action.GRAB)
            rules += Rule(name = "음성·진천 혁신도시", places = "혁신도시, 맹동면, 덕산읍", action = Action.GRAB)
            rules += Rule(name = "진천·증평 읍내 (리 이름을 넣으세요)", enabled = false, action = Action.GRAB)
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
