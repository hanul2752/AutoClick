package com.hanul.autocall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** 운행 시간별 업단가 한 단계: 운행 [maxMinutes]분까지(마지막 단계는 나머지 전부) [price]원을 더한다. */
class UpTier(
    var enabled: Boolean = true,
    var maxMinutes: Int = 0,
    var price: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject().put("on", enabled).put("max", maxMinutes).put("price", price)

    companion object {
        fun fromJson(o: JSONObject) = UpTier(o.optBoolean("on", true), o.optInt("max", 0).coerceAtLeast(0), o.optInt("price", 0).coerceAtLeast(0))
    }
}

/**
 * 금액을 정한 지역 묶음.
 * 고정 금액 지역: 이 지역으로 가는 콜은 [price]원 이상이면 수락.
 * 비선호지역: 이 지역(써서 넣은 지역명)으로 가는 콜은 [price]원(설정 금액) 이상만 잡는다 (최소 수락 요금이 더 크면 그 금액).
 */
class FixedArea(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "새 지역",
    var enabled: Boolean = true,
    /** 지역 글자 (쉼표로 여러 개). */
    var places: String = "",
    var price: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("enabled", enabled).put("places", places).put("price", price)

    companion object {
        fun fromJson(o: JSONObject) = FixedArea(
            o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            o.optString("name", "지역"),
            o.optBoolean("enabled", true),
            o.optString("places", ""),
            o.optInt("price", 0).coerceAtLeast(0),
        )
    }
}

/** 설정. */
class Config(
    /** 출발지까지 최대 거리(km). 넘으면 무조건 안 잡음 (0 이하는 기본값 3km). */
    var maxStartKm: Double = 3.0,
    /** 콜 제외 단어: 이 글자가 있는 콜은 무조건 안 잡음 (쉼표로 여러 개). */
    var never: String = DEFAULT_NEVER,
    /** 맞는 콜이 없을 때 누를 버튼 글자와 간격. */
    var refreshText: String = "새로고침",
    /** 새로고침 간격은 3초로 고정 (설정에서 바꾸지 않음). */
    var refreshMs: Long = REFRESH_MS,
    /** 선호 도착지: 맞는 콜이 여럿이면 이 지역으로 가는 콜부터 연다 (쉼표로 여러 개). */
    var preferred: String = "",
    /** 잡는 순서: price(금액)·near(가까운 순)을 쉼표로. */
    var order: String = "price,near",
    /** 우선 선택 선호도착지 범위: 1등 콜보다 이만큼 싸도(원) 선호도착지를 먼저 잡는다. */
    var prefPriceMargin: Int = 1000,
    /** 우선 선택 선호도착지 범위: 1등 콜보다 출발지가 이만큼 멀어도(km) 선호도착지를 먼저 잡는다. */
    var prefKmMargin: Double = 1.0,
    /** 테스트 모드: 잡을 콜이어도 '수락'은 누르지 않고 멈춘다 (기록만). */
    var practice: Boolean = true,
    /** 최소 수락 요금: 운행 [baseMinutes]분까지는 이 금액 이상이면 수락. */
    var basePrice: Int = 12_000,
    /** 분 단위 (화면에서는 분만 넣음). */
    var baseMinutes: Double = 5.0,
    /** 그 뒤 [stepMinutes]분마다(화면에서는 초로 넣음, 1.5 = 90초) [stepPrice]원씩 오름. */
    var stepMinutes: Double = 2.0,
    var stepPrice: Int = 800,
    /** 바로콜 끄기: ▶를 누르면 콜 판단 없이 새로고침만 누른다. */
    var refreshOnly: Boolean = false,
) {
    /** 운행 [minutes]분 콜의 최소 금액 (최소 수락 요금 + 시간에 따라 오른 금액). 시간을 모르면 null. */
    fun needPrice(minutes: Int?): Int? {
        if (minutes == null) return null
        if (minutes <= baseMinutes || stepMinutes <= 0) return basePrice
        // 소수 오차로 한 단계 더 올라가지 않게 조금 깎고 올림.
        val steps = Math.ceil((minutes - baseMinutes) / stepMinutes - 1e-9).toInt()
        return basePrice + steps * stepPrice
    }

    /** 새로고침을 누를 앱: kakao(카카오만), tmap(티맵만), both(둘 다, 0.2초 차이로). */
    var refreshApps: String = "kakao"
    /** 티맵콜·오픈콜(티맵), 제휴콜(카카오) 제외: 켜면 그 글자가 있는 콜은 무조건 안 잡음. */
    var excludeTmap: Boolean = false
    var excludeOpen: Boolean = false
    var excludeAffiliate: Boolean = false
    /** 티맵테스트모드: 티맵 콜은 잡을 콜이어도 콜수락을 누르지 않는다 (티맵 화면 읽기를 맞출 때까지). */
    var tmapPractice: Boolean = true
    /** 자동 복귀: 실행 중 콜 대기 화면이면 '콜 리스트'를 눌러 들어가고, 운행이 끝나면 다시 시작할지 묻는다. */
    var autoReturn: Boolean = true
    /** 안 맞는 콜 자동 닫기: 상세를 이만큼(초) 보여 준 뒤 닫는다 (1~30초). */
    var closeSec: Int = 3
    /** 시외 할증: 도착지가 군·읍·면(리 포함)이면 운행 1분당 [RURAL_FARE]원을 필요한 금액에 더한다 (테스트용 스위치, 기본 꺼짐). */
    var ruralFareOn: Boolean = false
    /** 군·읍·면 대기 (항상, 고정 값 — 선우 선택): 도착지가 군·읍·면(리 포함)이고 [ruralPrice]원 미만이면 조건이 맞아도 수락하지 않고 [ruralSec]초 열어 둔다. */
    val ruralOn: Boolean get() = true
    val ruralPrice: Int get() = 20_000
    val ruralSec: Int get() = 5
    /** 귀가지원콜 수락: 켜면 일반 콜처럼 판단해 '자동 수락'을 누르고, 끄면 아무것도 누르지 않고 기다린다. */
    var homeCall: Boolean = false

    /** 업단가 전체 켜기 (끄면 단계와 상관없이 안 더함). */
    var upOn: Boolean = false
    /** 업단가 단계 (운행 시간별, 기본 3단계, 최대 [UP_MAX]단계). 마지막 단계 전까지는 '몇 분까지', 마지막 단계는 나머지. */
    val upTiers: MutableList<UpTier> = mutableListOf(UpTier(true, 20, 0), UpTier(true, 40, 0), UpTier(true, 0, 0))

    /**
     * 업단가: 운행 시간 금액에 더하는 금액 (고정 금액 지역은 빼고).
     * 운행 시간이 든 단계 하나의 금액 (그 단계를 끄면 0). 운행 시간을 모르면 켠 단계 중 가장 큰 금액.
     */
    fun upFor(minutes: Int?): Int {
        if (!upOn || upTiers.isEmpty()) return 0
        if (minutes == null) return upTiers.filter { it.enabled }.maxOfOrNull { it.price } ?: 0
        val t = upTiers[upStep(minutes) - 1]
        return if (t.enabled) t.price.coerceAtLeast(0) else 0
    }

    /** 운행 [minutes]분이 몇 단계인지 (1~단계 수). */
    fun upStep(minutes: Int): Int {
        for (i in 0 until upTiers.size - 1) if (minutes <= upTiers[i].maxMinutes) return i + 1
        return upTiers.size.coerceAtLeast(1)
    }

    /** 고정 금액 지역 목록. */
    val fixedAreas: MutableList<FixedArea> = mutableListOf()

    /** 운행하지 않는 지역 (전국 칸 글자: '전라남도', '충청북도 청주시 청원구 오창읍'). 이 안으로 가는 콜은 안 잡음. */
    val noGo: MutableList<String> = mutableListOf()
    /** 지도 칸(250m, [Grid])에서 칠한 칸 = 가는 곳. 칠한 칸이 있는 시·군은 칠한 칸으로 가는 콜만. */
    val cells: MutableSet<String> = linkedSetOf()
    /** 칸을 저장한 적이 있는지. 없으면 기본 칠하기(assets/default_cells.txt)를 넣는다. */
    var cellsSaved: Boolean = false
    /** 비선호지역: 이 지역으로 가는 콜은 설정 금액 이상만 잡는다. */
    val dislikes: MutableList<FixedArea> = mutableListOf()

    fun toJson(): JSONObject = JSONObject()
        .put("v", 13)
        .put("maxStartKm", maxStartKm).put("never", never)
        .put("refreshText", refreshText)
        .put("practice", practice).put("preferred", preferred).put("order", order)
        .put("prefPriceMargin", prefPriceMargin).put("prefKmMargin", prefKmMargin)
        .put("basePrice", basePrice).put("baseMinutes", baseMinutes).put("stepMinutes", stepMinutes).put("stepPrice", stepPrice)
        .put("refreshOnly", refreshOnly)
        .put("fixed", JSONArray().apply { fixedAreas.forEach { put(it.toJson()) } })
        .put("noGo", JSONArray().apply { noGo.forEach { put(it) } })
        .put("cells", JSONArray().apply { cells.forEach { put(it) } })
        .put("dislikes", JSONArray().apply { dislikes.forEach { put(it.toJson()) } })
        .put("refreshApps", refreshApps).put("excludeTmap", excludeTmap).put("excludeOpen", excludeOpen).put("excludeAffiliate", excludeAffiliate)
        .put("tmapPractice", tmapPractice).put("autoReturn", autoReturn).put("homeCall", homeCall).put("closeSec", closeSec).put("ruralFareOn", ruralFareOn)
        .put("upOn", upOn).put("upTiers", JSONArray().apply { upTiers.forEach { put(it.toJson()) } })

    companion object {
        /** 업단가 단계는 최대 이만큼까지 추가할 수 있다. */
        const val UP_MAX = 10
        /** 시외 할증: 운행 1분당 더하는 금액. */
        const val RURAL_FARE = 150
        /** 새로고침 간격 (고정). */
        const val REFRESH_MS = 3000L
        /** 콜 제외 단어 기본값. 예전 설정에도 한 번 넣어 준다 (지우면 다시 안 넣음). */
        const val DEFAULT_NEVER = "탁송"

        fun addWord(list: String, w: String): String =
            if (Text.words(list).any { Text.norm(it) == Text.norm(w) }) list
            else listOf(list.trim().trimEnd(','), w).filter { it.isNotBlank() }.joinToString(", ")

        /**
         * 비선호지역 글자 → 목록. 한 줄에 '지역명 금액' (예: '용암동 20000', '용암동, 금천동 20,000원').
         * 금액이 없거나 지역명이 없는 줄은 버린다.
         */
        fun parseDislikes(text: String): List<FixedArea> = text.lines().mapNotNull { line ->
            val m = Regex("""(\d[\d,]*)\s*원?\s*$""").find(line.trim()) ?: return@mapNotNull null
            val price = m.groupValues[1].replace(",", "").toLongOrNull()?.coerceAtMost(10_000_000)?.toInt() ?: return@mapNotNull null
            val places = Text.words(line.trim().substring(0, m.range.first).replace(Regex("\\s{2,}"), " "))
            if (places.isEmpty() || price <= 0) null
            else FixedArea(name = places.joinToString(", "), places = places.joinToString(", "), price = price)
        }

        /** 목록 → 글자 (한 줄에 '지역명 금액'). 복사·붙여넣기용. */
        fun dislikesText(list: List<FixedArea>): String =
            list.filter { it.enabled }.joinToString("\n") { "${Text.words(it.places).joinToString(", ")} ${it.price}" }

        private fun JSONObject.dbl(key: String, def: Double) = optDouble(key, def).takeIf { !it.isNaN() } ?: def

        fun fromJson(o: JSONObject): Config {
            val c = Config(
                o.dbl("maxStartKm", 3.0).takeIf { it > 0 } ?: 3.0,
                o.optString("never", "").let { if (o.optInt("v", 0) < 10) addWord(it, DEFAULT_NEVER) else it },
                o.optString("refreshText", "새로고침").ifBlank { "새로고침" },
                REFRESH_MS,
                preferred = o.optString("preferred", ""),
                order = o.optString("order", "price,near"),
                prefPriceMargin = o.optInt("prefPriceMargin", 1000).coerceAtLeast(0),
                prefKmMargin = o.dbl("prefKmMargin", 1.0).coerceAtLeast(0.0),
                practice = o.optBoolean("practice", true),
                basePrice = o.optInt("basePrice", 12_000).coerceAtLeast(0),
                baseMinutes = Math.round(o.dbl("baseMinutes", 5.0).coerceAtLeast(0.0)).toDouble(),
                stepMinutes = o.dbl("stepMinutes", 2.0).coerceAtLeast(0.0),
                stepPrice = o.optInt("stepPrice", 800).coerceAtLeast(0),
                refreshOnly = o.optBoolean("refreshOnly", false),
            )
            o.optJSONArray("fixed")?.let { f -> for (i in 0 until f.length()) c.fixedAreas += FixedArea.fromJson(f.getJSONObject(i)) }
            o.optJSONArray("noGo")?.let { a -> for (i in 0 until a.length()) a.optString(i).trim().takeIf { it.isNotEmpty() }?.let { c.noGo += it } }
            c.cellsSaved = o.has("cells")
            // v12부터 칸이 250m. 예전(500m) 칸은 4칸으로 나눠 그대로 칠한다.
            val half = o.optInt("v", 0) < 12
            o.optJSONArray("cells")?.let { a ->
                for (i in 0 until a.length()) a.optString(i).trim().takeIf { it.contains(':') }?.let { id ->
                    if (half) runCatching { c.cells += Grid.split(id) } else c.cells += id
                }
            }
            // v11부터 비선호지역 금액은 '더하는 금액'이 아니라 '설정 금액'. 예전 것은 뜻이 달라 버린다.
            // v13: 업데이트 때 한 번만 칸을 기본 칠하기(선우가 PC로 칠한 칸)로 바꾼다. 그 뒤 저장한 칸은 그대로.
            if (o.optInt("v", 0) < 13) { c.cells.clear(); c.cellsSaved = false }
            if (o.optInt("v", 0) >= 11) o.optJSONArray("dislikes")?.let { a -> for (i in 0 until a.length()) c.dislikes += FixedArea.fromJson(a.getJSONObject(i)) }
            c.refreshApps = o.optString("refreshApps", "kakao").takeIf { it in listOf("kakao", "tmap", "both") } ?: "kakao"
            c.excludeTmap = o.optBoolean("excludeTmap", false)
            c.excludeOpen = o.optBoolean("excludeOpen", false)
            c.excludeAffiliate = o.optBoolean("excludeAffiliate", false)
            c.tmapPractice = o.optBoolean("tmapPractice", true)
            c.autoReturn = o.optBoolean("autoReturn", true)
            c.homeCall = o.optBoolean("homeCall", false)
            c.closeSec = o.optInt("closeSec", 3).coerceIn(1, 30)
            c.ruralFareOn = o.optBoolean("ruralFareOn", false)
            val tiers = o.optJSONArray("upTiers")
            if (tiers != null && tiers.length() >= 3) {
                c.upOn = o.optBoolean("upOn", false)
                c.upTiers.clear()
                for (i in 0 until minOf(tiers.length(), UP_MAX)) c.upTiers += UpTier.fromJson(tiers.getJSONObject(i))
            }
            return c
        }

        fun defaults() = Config()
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
        // 칸을 한 번도 저장하지 않았으면 기본 칠하기 (청주·증평·혁신도시 아파트·주택·상가 밀집 칸)
        if (!c.cellsSaved) {
            runCatching { context.assets.open("default_cells.txt").bufferedReader().readLines() }.getOrDefault(emptyList())
                .map { it.trim() }.filter { it.contains(':') }.forEach { c.cells += it }
            c.cellsSaved = true
        }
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
        t = t.replace("충청북도", "").replace("충북", "").replace("충청남도", "").replace("충남", "")
        t = t.replace("세종특별자치시", "세종시")
        t = t.replace(Regex("""([가-힣]{2})(시|군)(?=[가-힣]{1,4}(구|읍|면|동))"""), "$1")
        return t
    }

    /** '진천군', '청주시'처럼 시·군 이름만 있으면 비교할 때 '시·군' 글자를 뗀다 (화면 글자도 norm에서 떼므로). */
    private val SI_GUN = Regex("""^([가-힣]{2})(시|군)$""")

    fun containsAny(text: String, words: List<String>): String? {
        val n = norm(text)
        return words.firstOrNull { w ->
            val k = norm(w)
            val bare = k.replace(SI_GUN, "$1")
            when {
                bare.isEmpty() -> false
                bare == k -> n.contains(k)
                else -> hasSiGun(n, bare)
            }
        }
    }

    /**
     * 시·군 이름만('계룡', '영동') 찾을 때: '공주 계룡면', '아산 금산리', '상당구 영동'처럼
     * 다른 지역의 읍·면·동·리 이름 안에 든 것은 빼고, 시·군 이름으로 쓰인 것만 찾는다.
     */
    private fun hasSiGun(n: String, bare: String): Boolean {
        var i = n.indexOf(bare)
        while (i >= 0) {
            val before = n.getOrNull(i - 1)
            val after = n.getOrNull(i + bare.length)
            if (before != '구' && after != '면' && after != '리' && after != '동') return true
            i = n.indexOf(bare, i + 1)
        }
        return false
    }

    /** 시·군·구 이름 비교용 (공백·'시·군' 글자 없이). */
    fun key(w: String) = norm(w).replace(SI_GUN, "$1")
}
