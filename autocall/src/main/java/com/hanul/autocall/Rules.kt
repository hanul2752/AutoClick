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
 * 콜 선택 지역 하나: 도착지가 [places]에 있으면 잡는다 (공통 조건도 맞아야). 어느 곳에도 없으면 안 잡는다.
 * [except]·[maxStartKm]·[maxMinutes]·[minPrice]·[action]은 예전(안 잡음 규칙) 자료를 읽을 때만 쓴다.
 */
class Rule(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "새 지역",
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
    /** 기준 지역 (구·군 칸 글자, 예: 상당구·진천군). 비우면 여러 지역. */
    var area: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("enabled", enabled).put("places", places).put("except", except)
        .put("maxStartKm", maxStartKm).put("maxMinutes", maxMinutes).put("minPrice", minPrice).put("action", action.name).put("area", area)

    fun copy() = fromJson(toJson().put("id", UUID.randomUUID().toString()))

    val hasCondition get() = maxStartKm > 0 || maxMinutes > 0 || minPrice > 0

    fun summary(): String =
        Text.words(places).let { if (it.isEmpty()) "지역 없음" else "${it.size}곳 · " + it.joinToString(", ") }

    companion object {
        fun fromJson(o: JSONObject) = Rule(
            o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            o.optString("name", "지역"),
            o.optBoolean("enabled", true),
            o.optString("places", ""),
            o.optString("except", ""),
            o.optDouble("maxStartKm", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            o.optInt("maxMinutes", 0),
            o.optInt("minPrice", 0),
            runCatching { Action.valueOf(o.getString("action")) }.getOrDefault(Action.SKIP),
            o.optString("area", ""),
        )
    }
}

/** 업단가 한 단계: 운행 [maxMinutes]분까지(마지막 단계는 나머지 전부) [price]원을 더한다. */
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

/** 고정 금액 지역: 이 지역으로 가는 콜은 동·읍·면·리와 상관없이 [price]원 이상이면 수락 (대표지역 외에서는 [Config.fixedOutside]를 켰을 때만). */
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

/** 공통 설정 + 콜 선택 지역 목록. */
class Config(
    /** 출발지까지 최대 거리(km). 넘으면 무조건 안 잡음 (늘 적용, 0 이하는 기본값 3km). */
    var maxStartKm: Double = 3.0,
    /** 이 글자가 있는 콜은 조건이 맞아도 수락하지 않고 상세 화면을 열어 둠. (제휴·경유는 따로 판단) */
    var openOnly: String = "",
    /** 이 글자가 있는 콜은 무조건 안 잡음. */
    var never: String = "",
    /** 맞는 콜이 없을 때 누를 버튼 글자와 간격. */
    var refreshText: String = "새로고침",
    var refreshMs: Long = 2000,
    /** 탐지 방지: 새로고침 간격을 간격~간격+1초 사이 무작위로, 누르는 위치도 흔든다. */
    var jitter: Boolean = true,
    /** (안 씀) 예전 팝업 설정. 이제 팝업은 늘 확인을 눌러 상세에서 판정한다. */
    var popupSkip: Boolean = false,
    /** 선호 도착지: 맞는 콜이 여럿이면 이 지역으로 가는 콜부터 연다 (쉼표로 여러 개). */
    var preferred: String = "",
    /** 잡는 순서: price(금액)·near(가까운 순)을 쉼표로. (예전 preferred 항목은 무시) */
    var order: String = "price,near",
    /** 우선 선택 선호도착지 범위: 1등 콜보다 이만큼 싸도(원) 선호도착지를 먼저 잡는다. */
    var prefPriceMargin: Int = 1000,
    /** 우선 선택 선호도착지 범위: 1등 콜보다 출발지가 이만큼 멀어도(km) 선호도착지를 먼저 잡는다. */
    var prefKmMargin: Double = 1.0,
    /** 연습 모드: 잡을 콜이어도 '수락'은 누르지 않고 멈춘다 (기록만). */
    var practice: Boolean = true,
    /** (예전 자료용) 잡을 지역. 이제는 콜 선택 지역 목록으로 옮긴다. */
    var areas: String = DEFAULT_AREAS,
    /** 최소 금액: 이보다 적으면 안 잡음. 0이면 보지 않음. */
    var minPrice: Int = 16_000,
    /** 단거리 예외: 출발 [shortKm] 이내이면서 운행 [shortMinutes]분 이내면 최소 금액을 [shortPrice]로. */
    var shortKm: Double = 1.5,
    var shortMinutes: Int = 5,
    var shortPrice: Int = 12_000,
    /** (예전 자료용) 콜 선택 제외지역(공통). 콜 선택 지역 목록으로 옮긴다. */
    var exclude: String = "",
    /** 운행 시간별 최소 금액: [baseMinutes]분 이내 [basePrice], 그 뒤 [stepMinutes]분마다 [stepPrice]씩 오름. */
    var basePrice: Int = 12_000,
    var baseMinutes: Double = 5.0,
    /** 분 단위, 소수 가능 (1.5 = 1분 30초). */
    var stepMinutes: Double = 1.5,
    var stepPrice: Int = 800,
    /** 단거리(운행 [baseMinutes]분 이내) 콜은 출발지가 이 km 안일 때만 잡음. 0이면 최대 출발지 거리만. */
    var baseMaxKm: Double = 0.0,
    /** 바로콜 끄기: ▶를 누르면 콜 판단 없이 새로고침만 누른다. */
    var refreshOnly: Boolean = false,
    val rules: MutableList<Rule> = mutableListOf(),
    /** 내 위치(대표지역)별 도착지 금액. */
    val spots: MutableList<Spot> = mutableListOf(),
    /** 지금 내 위치 이름. 비우면 대표지역 외(운행 시간 요금). */
    var here: String = "",
    /** 금액 지도의 금액 단계(색). 비우면 지도 기본값. */
    val tiers: MutableList<Int> = mutableListOf(),
) {
    /** 지금 내 위치의 금액표. 대표지역 외면 null. */
    fun spot(): Spot? = spots.firstOrNull { it.name == here }

    fun hereLabel() = spot()?.name ?: Spots.OUTSIDE

    /** 운행 [minutes]분 콜의 최소 금액. 시간을 모르면 null. */
    fun needPrice(minutes: Int?): Int? {
        if (minutes == null) return null
        if (minutes <= baseMinutes || stepMinutes <= 0) return basePrice
        // 소수 오차로 한 단계 더 올라가지 않게 조금 깎고 올림.
        val steps = Math.ceil((minutes - baseMinutes) / stepMinutes - 1e-9).toInt()
        return basePrice + steps * stepPrice
    }


    val shortOn get() = shortKm > 0 && shortMinutes > 0 && shortPrice > 0

    /** 제휴콜 추가 금액 켜기: 켜면 금액지도 금액 + [affiliateExtra] 이상일 때 자동 수락, 끄면 금액지도 금액 그대로. */
    var affiliateOn: Boolean = true
    /** 제휴콜 추가 금액(원). */
    var affiliateExtra: Int = 2000

    /** 새로고침을 누를 앱: kakao(카카오만), tmap(티맵만), both(둘 다, 0.2초 차이로). */
    var refreshApps: String = "kakao"
    /** 티맵콜·오픈콜(티맵), 제휴콜(카카오) 제외: 켜면 그 글자가 있는 콜은 무조건 안 잡음. */
    var excludeTmap: Boolean = false
    var excludeOpen: Boolean = false
    var excludeAffiliate: Boolean = false
    /** 티맵 연습 모드: 티맵 콜은 잡을 콜이어도 콜수락을 누르지 않는다 (티맵 화면 읽기를 맞출 때까지). */
    var tmapPractice: Boolean = true
    /** 자동 복귀: 실행 중 콜 대기 화면이면 '콜 리스트'를 눌러 들어가고, 운행이 끝나면 다시 시작할지 묻는다. */
    var autoReturn: Boolean = true
    /** 귀가지원콜 수락: 켜면 일반 콜처럼 판단해 '자동 수락'을 누르고, 끄면 아무것도 누르지 않고 기다린다. */
    var homeCall: Boolean = false

    /** 업단가 전체 켜기 (끄면 단계와 상관없이 안 더함). */
    var upOn: Boolean = false
    /** 업단가 단계 (운행 시간별, 기본 3단계, 최대 [UP_MAX]단계). 마지막 단계 전까지는 '몇 분까지', 마지막 단계는 나머지. */
    val upTiers: MutableList<UpTier> = mutableListOf(UpTier(true, 20, 0), UpTier(true, 40, 0), UpTier(true, 0, 0))

    /**
     * 업단가: 금액 지도·운행 시간 금액에 더하는 금액 (고정 금액 지역은 빼고).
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
    /** 고정 금액 지역에서 제휴+경유 콜도 수락 (끄면 지금처럼 열기만). */
    var fixedAffVia: Boolean = false
    /** 고정 금액 지역에서 경유 콜도 수락 (끄면 일반 계산으로 판단). */
    var fixedVia: Boolean = false
    /** 대표지역 외에서도 고정 금액 지역 적용 (끄면 대표지역 외에서는 거리·운행 시간·콜 선택 지역으로만 판단). */
    var fixedOutside: Boolean = true

    /** 예전(안 잡음 규칙) 자료: 지역 자료로 [invert]해서 콜 선택 지역으로 바꿔야 함. */
    var legacy: Boolean = false

    fun toJson(): JSONObject {
        val arr = JSONArray()
        rules.forEach { arr.put(it.toJson()) }
        return JSONObject()
            .put("v", 8)
            .put("maxStartKm", maxStartKm).put("openOnly", openOnly).put("never", never)
            .put("affiliateOn", affiliateOn).put("affiliateExtra", affiliateExtra)
            .put("refreshText", refreshText).put("refreshMs", refreshMs).put("jitter", jitter)
            .put("popupSkip", popupSkip).put("practice", practice).put("preferred", preferred).put("order", order)
            .put("prefPriceMargin", prefPriceMargin).put("prefKmMargin", prefKmMargin)
            .put("areas", areas).put("minPrice", minPrice)
            .put("shortKm", shortKm).put("shortMinutes", shortMinutes).put("shortPrice", shortPrice)
            .put("basePrice", basePrice).put("baseMinutes", baseMinutes).put("stepMinutes", stepMinutes)
            .put("stepPrice", stepPrice)
            .put("baseMaxKm", baseMaxKm).put("refreshOnly", refreshOnly)
            .put("exclude", exclude)
            .put("rules", arr)
            .put("fixed", JSONArray().apply { fixedAreas.forEach { put(it.toJson()) } })
            .put("fixedAffVia", fixedAffVia).put("fixedVia", fixedVia).put("fixedOutside", fixedOutside)
            .put("refreshApps", refreshApps).put("excludeTmap", excludeTmap).put("excludeOpen", excludeOpen).put("excludeAffiliate", excludeAffiliate).put("tmapPractice", tmapPractice).put("autoReturn", autoReturn).put("homeCall", homeCall).put("upOn", upOn).put("upTiers", JSONArray().apply { upTiers.forEach { put(it.toJson()) } })
            .put("spots", Spots.toJson(spots)).put("here", here)
            .put("tiers", org.json.JSONArray().apply { tiers.forEach { put(it) } })
    }

    companion object {
        const val DEFAULT_AREAS = "청주시, 진천군, 음성군, 증평군"
        /** 업단가 단계는 최대 이만큼까지 추가할 수 있다. */
        const val UP_MAX = 10

        fun fromJson(o: JSONObject): Config {
            val c = Config(
                o.optDouble("maxStartKm", 3.0).takeIf { !it.isNaN() && it > 0 } ?: 3.0,
                o.optString("openOnly", ""),
                o.optString("never", ""),
                o.optString("refreshText", "새로고침").ifBlank { "새로고침" },
                o.optLong("refreshMs", 2000).coerceAtLeast(500),
                o.optBoolean("jitter", true),
                o.optBoolean("popupSkip", false),
                preferred = o.optString("preferred", ""),
                order = o.optString("order", "price,near"),
                practice = o.optBoolean("practice", true),
                areas = o.optString("areas", DEFAULT_AREAS),
                minPrice = o.optInt("minPrice", 16_000),
                shortKm = o.optDouble("shortKm", 1.5).takeIf { !it.isNaN() } ?: 1.5,
                shortMinutes = o.optInt("shortMinutes", 5),
                shortPrice = o.optInt("shortPrice", 12_000),
                basePrice = o.optInt("basePrice", 12_000),
                baseMinutes = o.optDouble("baseMinutes", 5.0).takeIf { !it.isNaN() } ?: 5.0,
                stepMinutes = o.optDouble("stepMinutes", 1.5).takeIf { !it.isNaN() } ?: 1.5,
                stepPrice = o.optInt("stepPrice", 800),
                exclude = o.optString("exclude", ""),
            )
            val arr = o.optJSONArray("rules") ?: JSONArray()
            val old = (0 until arr.length()).map { Rule.fromJson(arr.getJSONObject(it)) }
            val v = o.optInt("v", 1)
            if (v >= 2) c.rules += old else c.rules += migrate(old)
            c.legacy = v < 3
            // 4: 엑셀로 정리한 콜 선택 지역으로 한 번 바꾼다.
            if (v < 4) {
                c.rules.clear()
                c.rules += defaults().rules
                c.legacy = false
            }
            // 5: 내 위치별 금액표. 처음엔 금액 지도에서 받은 기본값.
            val sp = o.optJSONArray("spots")
            if (v < 5 || sp == null) c.spots += Spots.defaults()
            // 금액 지도에서 정한 운행 시간 요금: 1.5분마다 오름.
            if (v < 5) c.stepMinutes = 1.5
            // 6: 새로고침 간격 2초
            if (v < 6) c.refreshMs = 2000
            // 7: 대표지역이 비어 있으면 저장해 둔 금액표(기본값)를 다시 넣는다.
            if (v < 7 && c.spots.isEmpty()) c.spots += Spots.defaults()
            else for (i in 0 until sp.length()) c.spots += Spot.fromJson(sp.getJSONObject(i))
            c.here = o.optString("here", "")
            c.baseMaxKm = o.optDouble("baseMaxKm", 0.0).takeIf { !it.isNaN() && it >= 0 } ?: 0.0
            c.refreshOnly = o.optBoolean("refreshOnly", false)
            c.prefPriceMargin = o.optInt("prefPriceMargin", 1000).coerceAtLeast(0)
            c.affiliateOn = o.optBoolean("affiliateOn", true)
            c.affiliateExtra = o.optInt("affiliateExtra", 2000).coerceAtLeast(0)
            // 8: 제휴·경유는 따로 판단하므로 '열기만 할 글자'에서 뺀다.
            if (v < 8) c.openOnly = Text.words(c.openOnly).filter { Text.norm(it) != "제휴" && Text.norm(it) != "경유" && Text.norm(it) != "주소확인필요" }.joinToString(", ")
            o.optJSONArray("fixed")?.let { f -> for (i in 0 until f.length()) c.fixedAreas += FixedArea.fromJson(f.getJSONObject(i)) }
            c.fixedAffVia = o.optBoolean("fixedAffVia", false)
            c.fixedVia = o.optBoolean("fixedVia", false)
            c.fixedOutside = o.optBoolean("fixedOutside", true)
            c.refreshApps = o.optString("refreshApps", "kakao").takeIf { it in listOf("kakao", "tmap", "both") } ?: "kakao"
            c.excludeTmap = o.optBoolean("excludeTmap", false)
            c.excludeOpen = o.optBoolean("excludeOpen", false)
            c.excludeAffiliate = o.optBoolean("excludeAffiliate", false)
            c.tmapPractice = o.optBoolean("tmapPractice", true)
            c.autoReturn = o.optBoolean("autoReturn", true)
            c.homeCall = o.optBoolean("homeCall", false)
            val tiers = o.optJSONArray("upTiers")
            if (tiers != null && tiers.length() >= 3) {
                c.upOn = o.optBoolean("upOn", false)
                c.upTiers.clear()
                for (i in 0 until minOf(tiers.length(), Config.UP_MAX)) c.upTiers += UpTier.fromJson(tiers.getJSONObject(i))
            } else {
                // 예전 업단가(한 금액)는 세 단계 모두 같은 금액으로.
                val old = o.optInt("upPrice", 0).coerceAtLeast(0)
                if (old > 0) { c.upOn = true; c.upTiers.forEach { it.price = old } }
            }
            c.prefKmMargin = o.optDouble("prefKmMargin", 1.0).takeIf { !it.isNaN() && it >= 0 } ?: 1.0
            o.optJSONArray("tiers")?.let { t -> for (i in 0 until t.length()) t.optInt(i, 0).takeIf { it > 0 }?.let { c.tiers += it } }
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
            for (d in legacyDefaults().rules) {
                if ((d.name.startsWith("진천") || d.name.startsWith("음성")) && out.none { it.name == d.name }) out += d
            }
            return out
        }

        /** 콜 선택 지역 기본값 (2026-12 엑셀로 정리한 목록). */
        fun defaults() = Config().apply {
            areas = ""
            spots += Spots.defaults()
            rules += Rule(name = "청주시 상당구", places = "상당구 금천동, 상당구 남문로1가, 상당구 남문로2가, 상당구 남주동, 상당구 대성동, 상당구 명암동, 상당구 문화동, 상당구 방서동, 상당구 북문로1가, 상당구 북문로2가, 상당구 북문로3가, 상당구 서문동, 상당구 서운동, 상당구 석교동, 상당구 수동, 상당구 영동, 상당구 영운동, 상당구 용담동, 상당구 용암동, 상당구 용정동, 상당구 운동동, 상당구 탑동")
            rules += Rule(name = "청주시 서원구", places = "서원구 개신동, 서원구 모충동, 서원구 미평동, 서원구 분평동, 서원구 사직동, 서원구 사창동, 서원구 산남동, 서원구 성화동, 서원구 수곡동, 서원구 죽림동")
            rules += Rule(name = "청주시 청원구", places = "청원구 내덕동, 청원구 내수읍 내수리, 청원구 내수읍 마산리, 청원구 내수읍 학평리, 청원구 사천동, 청원구 오창읍 상평리, 청원구 오창읍 농소리, 청원구 오창읍 양청리, 청원구 오창읍 창리, 청원구 오창읍 중신리, 청원구 오창읍 구룡리, 청원구 오창읍 장대리, 청원구 오창읍 기암리, 청원구 오창읍 각리, 청원구 오창읍 주성리, 청원구 오창읍 송대리, 청원구 우암동, 청원구 율량동, 청원구 주성동, 청원구 주중동")
            rules += Rule(name = "청주시 흥덕구", places = "흥덕구 가경동, 흥덕구 강서동, 흥덕구 문암동, 흥덕구 복대동, 흥덕구 봉명동, 흥덕구 비하동, 흥덕구 송절동, 흥덕구 송정동, 흥덕구 신봉동, 흥덕구 오송읍 연제리, 흥덕구 오송읍 만수리, 흥덕구 오송읍 봉산리, 흥덕구 옥산면 오산리, 흥덕구 옥산면 가락리, 흥덕구 운천동, 흥덕구 향정동")
            rules += Rule(name = "진천군", places = "진천군 덕산읍 두촌리, 진천군 진천읍 읍내리, 진천군 진천읍 성석리, 진천군 진천읍 교성리")
            rules += Rule(name = "음성군", places = "음성군 맹동면 동성리, 음성군 맹동면 본성리, 음성군 맹동면 두성리")
            rules += Rule(name = "증평군", places = "증평군 증평읍 증천리, 증평군 증평읍 초중리, 증평군 증평읍 중동리, 증평군 증평읍 교동리, 증평군 증평읍 증평리, 증평군 증평읍 신동리, 증평군 증평읍 송산리, 증평군 증평읍 장동리, 증평군 증평읍 창동리, 증평군 증평읍 대동리")
        }

        /** 예전 기본값 (안 잡음 규칙). 예전 자료 옮기기와 검사용. */
        fun legacyDefaults() = Config().apply {
            legacy = true
            rules += Rule(name = "청주 시내 제외 동 (동 이름을 넣으세요)", enabled = false)
            rules += Rule(name = "오창·오송·내수", places = "오창읍, 오송읍, 내수읍")
            rules += Rule(name = "청주 면 지역", places = "강내면, 남일면, 남이면, 미원면, 가덕면, 낭성면, 문의면, 현도면, 옥산면, 북이면")
            rules += Rule(name = "진천·증평 (덕산읍 빼고)", places = "진천군, 증평군", except = "혁신도시, 덕산읍")
            rules += Rule(name = "음성 (맹동면 빼고)", places = "음성군", except = "혁신도시, 맹동면")
        }

        /**
         * 예전 자료(잡을 지역 + 콜 선택 제외지역 + 안 잡음 규칙)를 콜 선택 지역(잡을 곳 목록)으로 뒤집는다.
         * 잡을 지역에서, 조건 없이 늘 안 잡던 규칙 지역('빼고 잡을 곳'은 다시 넣음)과 제외지역을 뺀 나머지.
         * 금액·시간·거리 조건이 붙었던 규칙 지역은 잡는 쪽에 남긴다. 시군(청주는 구)별로 하나씩 만든다.
         */
        fun invert(c: Config, roots: List<Region>) {
            if (roots.isEmpty()) return
            val sel = Regions.select(roots, Text.words(c.areas).ifEmpty { Text.words(DEFAULT_AREAS) })
            for (r in c.rules) {
                if (!r.enabled || r.hasCondition || Text.words(r.places).isEmpty()) continue
                val out = Regions.select(roots, Text.words(r.places))
                out -= Regions.select(roots, Text.words(r.except))
                sel -= out
            }
            sel -= Regions.select(roots, Text.words(c.exclude))
            val groups = LinkedHashMap<Region, MutableList<Region>>()
            for (t in Regions.top(roots, sel)) {
                val chain = generateSequence(t) { it.parent }.toList().reversed()
                // 구가 있는 시(청주·천안)는 구 단위로, 나머지는 시·군 단위로 묶는다.
                val g = if (chain.size >= 2 && chain[1].name.endsWith("구")) chain[1] else chain[0]
                groups.getOrPut(g) { mutableListOf() } += t
            }
            c.rules.clear()
            for ((g, list) in groups) {
                val name = if (list.size == 1) list[0].fullName else g.fullName
                c.rules += Rule(name = name, places = list.joinToString(", ") { it.token })
            }
            c.areas = ""
            c.exclude = ""
            c.legacy = false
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
        if (c.legacy) {
            val roots = Regions.roots(context)
            if (roots.isNotEmpty()) { Config.invert(c, roots); save(context) }
        }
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
