package com.hanul.autocall

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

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

/** 구간 할인 한 줄: 운행 [from]~[to]분이면 [price]원 할인. */
/** 구간 할인 한 줄. [on]: 줄마다 적용 체크 (선우, 12-11). */
data class Discount(val from: Int, val to: Int, val price: Int, val on: Boolean = true) {
    fun text() = (if (from == to) "${from}분" else "${from}~${to}분") + " %,d원".format(price)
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
    /** 테스트 모드: 잡을 콜이어도 '수락'은 누르지 않고 멈춘다 (기록만). */
    var practice: Boolean = true,
    /** 최소 수락 요금: 운행 [baseMinutes]분까지는 이 금액 이상이면 수락. */
    var basePrice: Int = 12_000,
    /** 분 단위 (화면에서는 분만 넣음). */
    var baseMinutes: Double = 5.0,
    /** 그 뒤 [stepMinutes]분마다(화면에서는 초로 넣음, 1.5 = 90초) [stepPrice]원씩 오름. */
    var stepMinutes: Double = 2.0,
    var stepPrice: Int = 800,
) {
    /** 운행 [minutes]분 콜의 최소 금액 (최소 수락 요금 + 시간에 따라 오른 금액). 시간을 모르면 null. */
    fun needPrice(minutes: Int?): Int? {
        if (minutes == null) return null
        if (lateOn && minutes > LATE_FROM && baseMinutes < LATE_FROM) return lateNeed(minutes)
        return stepNeed(minutes)
    }

    /** 기본 요금 + 단계 요금 (예전 계산 그대로). */
    private fun stepNeed(minutes: Int): Int {
        if (minutes <= baseMinutes || stepMinutes <= 0) return basePrice
        // 소수 오차로 한 단계 더 올라가지 않게 조금 깎고 올림.
        val steps = Math.ceil((minutes - baseMinutes) / stepMinutes - 1e-9).toInt()
        return basePrice + steps * stepPrice
    }

    /**
     * 15분 이후 요금 (선우 12-17, 기본 꺼짐): 15분까지는 예전 계산 그대로, 그 뒤는 1분마다 [lateFare]원씩 완만하게 올린다.
     * 20분 뒤부터는 그 단가에서 [lateRate]%를 깎고, 30분 뒤부터는 [late30Fare]원(0이면 깎은 단가 그대로). 100원 단위로 반올림.
     */
    private fun lateNeed(minutes: Int): Int {
        val at15 = stepNeed(LATE_FROM).toDouble()
        val cut = lateFare * (100 - lateRate.coerceIn(0, 100)) / 100.0
        val at20 = at15 + (LATE_RATE_FROM - LATE_FROM) * lateFare.toDouble()
        val at30 = at20 + (LATE_30 - LATE_RATE_FROM) * cut
        val v = when {
            minutes <= LATE_RATE_FROM -> at15 + (minutes - LATE_FROM) * lateFare
            minutes <= LATE_30 -> at20 + (minutes - LATE_RATE_FROM) * cut
            else -> at30 + (minutes - LATE_30) * (if (late30Fare > 0) late30Fare.toDouble() else cut)
        }
        return (Math.round(v / 100.0) * 100).toInt()
    }

    /** 15분 이후 요금 켜짐 (기본 꺼짐). 아래 값은 켰을 때 쓰는 값. */
    var lateOn: Boolean = false
    var lateFare: Int = LATE_FARE
    var lateRate: Int = LATE_RATE
    var late30Fare: Int = LATE_30_FARE

    /**
     * 구간 할인 (선우, 12-11): 운행 시간이 구간 안이면 계산 금액보다 할인 금액만큼 싸도 수락.
     * 구간은 여러 개, 겹치면 더한다 (선우): 6~20분 800원 + 15~20분 800원 → 6~14분 800원, 15~20분 1,600원.
     */
    var stepDownOn: Boolean = true
    val discounts: MutableList<Discount> = mutableListOf(Discount(6, 23, 800))

    /** 운행 [minutes]분 콜의 할인 금액(원). 구간에 없으면 0. */
    fun stepDown(minutes: Int?): Int {
        if (!stepDownOn || minutes == null) return 0
        return discountAt(discounts, minutes)
    }

    /**
     * 요금 설정이 어떻게 계산되는지 보여 주는 예 (선우 12-17): 운행 시간별로 '기본 + 추가 + 업단가 − 구간 할인 = 금액'.
     * 시외 할증을 켜면 시외 콜(구간 할인 없음) 줄도 함께. 판정(Judge)과 같은 식이다.
     */
    fun fareExamples(): List<String> {
        fun w(v: Int) = "%,d원".format(v)
        val out = mutableListOf<String>()
        for (m in (listOf(baseMinutes.toInt().coerceAtLeast(1), 10, 15, 20) + (if (lateOn) listOf(25, 30, 40) else emptyList())).distinct()) {
            val need = needPrice(m) ?: continue
            val extra = need - basePrice
            val up = upFor(m)
            val down = stepDown(m)
            val head = "기본 ${w(basePrice)}" + (if (extra > 0) " + 추가 ${w(extra)}" else "") +
                (if (up > 0) " + 업단가 ${upFare}×${m}분 ${w(up)}" else "")
            out += "${m}분: $head" + (if (down > 0) " − 구간 할인 ${w(down)}" else "") + " = ${w(need + up - down)} 이상"
            if (ruralFareOn) {
                val far = ruralFare * m
                out += "${m}분 시외: $head + 시외 할증 ${ruralFare}×${m}분 ${w(far)} = ${w(need + up + far)} 이상 (할인 없음)"
            }
        }
        return out
    }

    /** 새로고침을 누를 앱: kakao(카카오만), tmap(티맵만), both(둘 다, 0.2초 차이로). */
    var refreshApps: String = "kakao"
    /**
     * 오픈콜(티맵)·제휴콜(카카오) 수동 수락 (선우 12-12): 켜면 그 콜도 상세 창은 열어 조건을 보지만 수락은 누르지 않고,
     * 자동 닫기 시간 뒤 닫는다. 저장 이름은 예전 '제외'(excludeOpen·excludeAffiliate) 그대로라 넣어 둔 체크가 이어진다.
     */
    var manualOpen: Boolean = false
    var manualAffiliate: Boolean = false
    /** 티맵테스트모드: 티맵 콜은 잡을 콜이어도 콜수락을 누르지 않는다 (티맵 화면 읽기를 맞출 때까지). */
    var tmapPractice: Boolean = true
    /** 안 맞는 콜 자동 닫기: 상세를 이만큼(초) 보여 준 뒤 닫는다 (1~30초). */
    var closeSec: Int = 3
    /** 시외 할증: 도착지가 군·읍·면(리 포함)이면 운행 1분당 [RURAL_FARE]원을 필요한 금액에 더한다 (테스트용 스위치, 기본 꺼짐). */
    var ruralFareOn: Boolean = false

    /** 업단가 (비·눈 올 때 카카오가 올려 주는 단가, 선우): 켜면 운행 1분당 [UP_FARE]원을 필요한 금액에 더한다. 운행 시간을 모르면 0. */
    var upOn: Boolean = false

    /** 탈출모드 (선우): 켜면 도착지가 '동'인 콜만, 금액은 기본 금액 + 기본 시간 뒤 1분당 [ESCAPE_FARE]원. 칠한 칸(시내) 콜을 수락하면 저절로 꺼짐. */
    var escapeOn: Boolean = false

    /** 탈출모드를 켤 때의 설정 (끌 때 되돌림, 선우). 비어 있으면 없음. */
    var escapeSaved: String = ""

    /** 탈출모드 금액: 기본 시간까지 기본 금액, 그 뒤 1분(남는 분 올림)마다 [ESCAPE_FARE]원. */
    fun escapePrice(minutes: Int?): Int? {
        if (minutes == null) return null
        val over = Math.ceil(minutes - baseMinutes - 1e-9).toInt().coerceAtLeast(0)
        return basePrice + over * ESCAPE_FARE
    }

    /**
     * 선호도착지 추가 거리 (선우, 12-11): 선호도착지 콜은 최대 출발지 거리보다 [preferKm]km 더 멀어도 잡는다.
     * 금액은 보통 콜과 같음(구간 할인 그대로). 0이면 안 씀.
     */
    var preferKm: Double = 0.0

    /**
     * 인접동 규칙 (선우 12-17, 22번): 도착지가 칠한 곳이고 내 위치 근처(내가 있는 동·맞닿은 동, 또는 어림 거리 안)이면
     * 계산 금액보다 낮아도 [nearPrice]원 이상이면 자동 수락. 비선호지역·안 칠한 곳은 쓰지 않음(기존 최저 요금).
     * [nearPrice] 0이면 규칙 꺼짐.
     */
    var nearPrice: Int = 0
    /** 어림 거리 반경(km). 0이면 거리 방식 안 씀 (동 방식만). */
    var nearKm: Double = 0.0
    /** 도로 비율: 어림 도로 거리 = 직선거리 × 이 값. 0(비움)이면 거리 방식 안 씀. 기본값은 정하지 않음 (근거 자료 없음). */
    var nearRatio: Double = 0.0
    /** 어림 거리는 운행 시간이 이 분 이내인 콜에만 쓴다 (3~4km 안만 보려고). 동 방식은 시간과 상관없음. */
    var nearMin: Int = 10

    /** 이 콜에 쓰는 최대 출발지 거리: 선호도착지면 둘 중 먼 쪽. */
    fun maxKmFor(preferred: Boolean): Double = if (preferred && preferKm > 0) maxStartKm + preferKm else maxStartKm

    /**
     * 상세 설정 전체 스위치 (선우, 12-11). 끄면 귀환모드·콜 종류 제외·
     * 콜 제외 단어·선호도착지·비선호지역을 쓰지 않는다. 기본 설정(1·2번)·5. 앱 동작은 그대로. 각 값은 기억해 둔다.
     */
    var detailOn: Boolean = true
    /** 콜 제외 단어 (상세 설정이 켜졌을 때). '탁송'은 설정과 상관없이 늘 제외 (선우: 어떤 콜이든 탁송이면 무조건 제외). */
    val activeNever: String get() = ALWAYS_NEVER.fold(if (detailOn) never else "") { l, w -> addWord(l, w) }

    /** 선호도착지 열기 (선우, 늘 켜짐): 선호도착지로 가는 콜은 금액이 모자라도 상세를 열어 두고(자동 닫기 시간) 수락은 직접. */
    val preferOpen: Boolean get() = true

    /** 업단가: 운행 시간 × [UP_FARE]원 (고정 금액 지역은 빼고). */
    fun upFor(minutes: Int?): Int = if (upOn && minutes != null) minutes * upFare else 0

    /** 시외 할증·업단가 1분당 금액 (선우 12-12: 설정에서 바꿈, 기본 150원). */
    var ruralFare: Int = RURAL_FARE
    var upFare: Int = UP_FARE

    /** 고정 금액 지역 목록. */
    val fixedAreas: MutableList<FixedArea> = mutableListOf()

    /** 지도 칸(250m, [Grid])에서 칠한 칸 = 가는 곳. 칠한 칸이 있는 시·군은 칠한 칸으로 가는 콜만. */
    val cells: MutableSet<String> = linkedSetOf()
    /** 칸을 저장한 적이 있는지. 없으면 기본 칠하기(assets/default_cells.txt)를 넣는다. */
    var cellsSaved: Boolean = false
    /** 비선호지역: 이 지역으로 가는 콜은 설정 금액 이상만 잡는다. */
    val dislikes: MutableList<FixedArea> = mutableListOf()
    /**
     * 시내로 보기 (선우 12-12): 면·리지만 시내 바로 옆이라 바로 돌아올 수 있는 곳 (예: 남이면 가마리 아파트).
     * 이 지역명이 든 도착지(출발지)가 칠한 칸에 정확히 맞으면 시내 동처럼 판단 — 비선호·군·읍·면 대기·시외 할증 안 붙고 구간 할인 들어감.
     */
    var city: String = ""

    fun toJson(): JSONObject = JSONObject()
        .put("v", 14)
        .put("maxStartKm", maxStartKm).put("never", never)
        .put("refreshText", refreshText)
        .put("practice", practice).put("preferred", preferred).put("order", order).put("city", city)
        .put("basePrice", basePrice).put("baseMinutes", baseMinutes).put("stepMinutes", stepMinutes).put("stepPrice", stepPrice)
        .put("fixed", JSONArray().apply { fixedAreas.forEach { put(it.toJson()) } })
        .put("cells", JSONArray().apply { cells.forEach { put(it) } })
        .put("dislikes", JSONArray().apply { dislikes.forEach { put(it.toJson()) } })
        .put("refreshApps", refreshApps).put("excludeOpen", manualOpen).put("excludeAffiliate", manualAffiliate)
        .put("tmapPractice", tmapPractice).put("closeSec", closeSec).put("ruralFareOn", ruralFareOn)
        .put("upOn", upOn).put("escapeOn", escapeOn).put("escapeSaved", escapeSaved)
        .put("stepDownOn", stepDownOn).put("ruralFare", ruralFare).put("upFare", upFare)
        .put("preferKm", preferKm).put("detailOn", detailOn)
        .put("lateOn", lateOn).put("lateFare", lateFare).put("lateRate", lateRate).put("late30Fare", late30Fare)
        .put("nearPrice", nearPrice).put("nearKm", nearKm).put("nearRatio", nearRatio).put("nearMin", nearMin)
        .put("discounts", JSONArray().apply { discounts.forEach { put(JSONObject().put("from", it.from).put("to", it.to).put("price", it.price).put("on", it.on)) } })

    companion object {
        /** 구간 할인: 운행 [minutes]분이 든 줄의 금액을 모두 더한 할인 금액. */
        fun discountAt(list: List<Discount>, minutes: Int): Int =
            list.filter { it.on && minutes >= it.from && minutes <= it.to }.sumOf { it.price.coerceAtLeast(0) }

        /** 구간 할인을 실제 적용으로 펼친다: 6~20분 800 + 15~20분 800 → [6~14분 800, 15~20분 1,600]. 할인 0인 분은 뺀다. */
        fun discountPlan(list: List<Discount>): List<Discount> {
            val max = list.maxOfOrNull { it.to }?.coerceAtMost(1_000) ?: return emptyList()
            val out = mutableListOf<Discount>()
            for (m in 0..max) {
                val v = discountAt(list, m)
                val last = out.lastOrNull()
                if (v <= 0) continue
                if (last != null && last.price == v && last.to == m - 1) out[out.size - 1] = last.copy(to = m)
                else out += Discount(m, m, v)
            }
            return out
        }

        /** 탈출모드: 기본 시간 뒤 1분당 금액. */
        const val ESCAPE_FARE = 300
        /** 업단가: 운행 1분당 더하는 금액 (기본값). */
        const val UP_FARE = 150
        const val LATE_FROM = 15
        const val LATE_RATE_FROM = 20
        const val LATE_30 = 30
        const val LATE_FARE = 700
        const val LATE_RATE = 10
        const val LATE_30_FARE = 1_300
        /** 시외 할증: 운행 1분당 더하는 금액 (기본값). */
        const val RURAL_FARE = 150
        /** 새로고침 간격 (고정). */
        const val REFRESH_MS = 3000L
        /** 콜 제외 단어 기본값. 예전 설정에도 한 번 넣어 준다 (지우면 다시 안 넣음). */
        const val DEFAULT_NEVER = "탁송"
        /** 늘 제외하는 단어 (설정에서 지워도, 상세 설정을 꺼도, 귀환·탈출모드여도). 선우 12-12: 탁송·예약은 아예 안 잡음. */
        val ALWAYS_NEVER = listOf("탁송", "예약")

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
                practice = o.optBoolean("practice", true),
                basePrice = o.optInt("basePrice", 12_000).coerceAtLeast(0),
                baseMinutes = Math.round(o.dbl("baseMinutes", 5.0).coerceAtLeast(0.0)).toDouble(),
                stepMinutes = o.dbl("stepMinutes", 2.0).coerceAtLeast(0.0),
                stepPrice = o.optInt("stepPrice", 800).coerceAtLeast(0),
            )
            o.optJSONArray("fixed")?.let { f -> for (i in 0 until f.length()) c.fixedAreas += FixedArea.fromJson(f.getJSONObject(i)) }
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
            c.lateOn = o.optBoolean("lateOn", false)
            c.lateFare = o.optInt("lateFare", LATE_FARE).coerceIn(0, 100_000)
            c.lateRate = o.optInt("lateRate", LATE_RATE).coerceIn(0, 100)
            c.late30Fare = o.optInt("late30Fare", LATE_30_FARE).coerceIn(0, 100_000)
            c.preferKm = o.dbl("preferKm", 0.0).coerceIn(0.0, 1000.0)
            c.detailOn = o.optBoolean("detailOn", true)
            c.nearPrice = o.optInt("nearPrice", 0).coerceIn(0, 100_000_000)
            c.nearKm = o.dbl("nearKm", 0.0).coerceIn(0.0, 1000.0)
            c.nearRatio = o.dbl("nearRatio", 0.0).coerceIn(0.0, 100.0)
            c.nearMin = o.optInt("nearMin", 10).coerceIn(0, 10_000)
            // v14: 업데이트 때 한 번만 선우가 정한 청주 비선호지역 칸을 더한다 (이미 넣은 칸은 그대로).
            if (o.optInt("v", 0) < 14) addDefaultDislike(c)
            c.refreshApps = o.optString("refreshApps", "kakao").takeIf { it in listOf("kakao", "tmap", "both") } ?: "kakao"
            c.manualOpen = o.optBoolean("excludeOpen", false)
            c.manualAffiliate = o.optBoolean("excludeAffiliate", false)
            c.tmapPractice = o.optBoolean("tmapPractice", true)
            c.closeSec = o.optInt("closeSec", 3).coerceIn(1, 30)
            c.ruralFareOn = o.optBoolean("ruralFareOn", false)
            c.city = o.optString("city", "")
            c.upOn = o.optBoolean("upOn", false)
            c.escapeOn = o.optBoolean("escapeOn", false)
            c.escapeSaved = o.optString("escapeSaved", "")
            c.stepDownOn = o.optBoolean("stepDownOn", true)
            c.ruralFare = o.optInt("ruralFare", RURAL_FARE).coerceIn(0, 100_000)
            c.upFare = o.optInt("upFare", UP_FARE).coerceIn(0, 100_000)
            // 구간 할인과 업단가는 함께 안 켜짐 (12-12). 둘 다 켜져 있던 설정은 업단가를 살림.
            if (c.upOn) c.stepDownOn = false
            o.optJSONArray("discounts")?.let { a ->
                c.discounts.clear()
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { d ->
                    c.discounts += Discount(d.optInt("from", 0).coerceAtLeast(0), d.optInt("to", 0).coerceAtLeast(0), d.optInt("price", 0).coerceAtLeast(0), d.optBoolean("on", true))
                }
            }
            return c
        }

        fun defaults() = Config()

        /** 기본 비선호지역 (선우, 12-11): 가면 콜이 없어 갇히는 청주 동네. 설정 금액 2만원. */
        const val DEFAULT_DISLIKE_PLACES = "탑동, 대성동, 용담동, 용정동, 금천동, 용암동, 영운동, 지북동, 효촌리, 장암동, 장성동, 휴암동, " +
            "정봉동, 정상동, 정하동, 신성동, 서촌동, 지동동, 석교동, 신전동, 석곡동"
        const val DEFAULT_DISLIKE_PRICE = 20_000

        /** 기본 비선호지역 칸을 더한다 (같은 칸이 이미 있으면 안 더함). */
        fun addDefaultDislike(c: Config) {
            if (c.dislikes.any { Text.words(it.places) == Text.words(DEFAULT_DISLIKE_PLACES) }) return
            c.dislikes += FixedArea(name = DEFAULT_DISLIKE_PLACES, places = DEFAULT_DISLIKE_PLACES, price = DEFAULT_DISLIKE_PRICE)
        }
    }
}

/** 구간 할인과 업단가는 함께 켜지지 않는다 (선우 12-12). 둘 다 끄는 것은 됨. */
/** 구간 할인 켜고 끄기: 켜면 업단가는 꺼진다 (서로 함께 안 켜짐). */
fun Config.setStepDown(on: Boolean) { stepDownOn = on; if (on) upOn = false }

/** 업단가 켜고 끄기: 켜면 구간 할인은 꺼지고, 끄면 구간 할인이 다시 켜진다 (선우 12-12). */
fun Config.setUp(on: Boolean) { upOn = on; stepDownOn = !on }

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
        }.getOrNull() ?: Config.defaults().also { Config.addDefaultDislike(it) }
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

    /** 탈출모드 켜기: 지금 설정을 기억해 둔다. */
    fun escapeStart(context: Context) {
        val c = get(context)
        if (c.escapeOn) return
        c.escapeSaved = c.toJson().put("escapeOn", false).put("escapeSaved", "").toString()
        c.escapeOn = true
        // 탈출모드는 탈출 계산만 (선우 12-12): 구간 할인·시외 할증·업단가는 꺼 둔다. 끌 때 켜기 전 값으로 돌아온다.
        c.stepDownOn = false
        c.ruralFareOn = false
        c.upOn = false
        save(context)
    }

    /**
     * 탈출모드 끄기: 켤 때 기억한 설정으로 되돌린다 (선우: 켠 뒤 바꾼 출발지 거리 등도 원래대로).
     * 테스트 모드 두 스위치는 지금 값을 그대로 둔다. 구간 할인·시외 할증·업단가는 탈출 중 꺼 두었으니 켜기 전 값으로 (선우 12-12).
     */
    fun escapeEnd(context: Context) {
        val c = get(context)
        val back = c.escapeSaved.takeIf { it.isNotBlank() }?.let { runCatching { Config.fromJson(JSONObject(it)) }.getOrNull() }
        if (back == null) {
            c.escapeOn = false
            c.escapeSaved = ""
            save(context)
            return
        }
        back.practice = c.practice
        back.tmapPractice = c.tmapPractice
        back.escapeOn = false
        back.escapeSaved = ""
        replace(context, back)
    }
}

/** 글자 다루기 도우미. */
object Text {
    fun words(s: String) = s.split(',', '，', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    fun km(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

    /**
     * 화면 글자의 특수 빈칸(붙는 빈칸 U+00A0 등)을 보통 빈칸으로. 카카오 목록·팝업은 '제휴 | 30분', '현금 | 확정',
     * 주소 사이에 붙는 빈칸을 쓴다 (12-12 기록에서 확인). 정규식의 빈칸(\s)은 이것을 빈칸으로 안 봐서
     * '제휴 | 30분'에서 운행 시간을 못 읽었다. 화면을 읽을 때 한 번 바꿔 두면 모든 읽기가 같아진다.
     */
    fun space(s: String): String = if (s.none { it in ODD_SPACES }) s else buildString(s.length) { for (c in s) append(if (c in ODD_SPACES) ' ' else c) }

    private const val ODD_SPACES = "\u00A0\u2007\u202F\u3000\u2009\u200A"

    /**
     * 비교용으로 고친다: 공백·점 제거, '충북/충청북도' 제거, '청주시흥덕구'와 '청주 흥덕구'를 같게(시·군 글자 제거).
     * 규칙 글자와 화면 글자 모두 이렇게 바꿔서 비교한다.
     */
    fun norm(s: String): String {
        var t = s.replace(SPACE_DOT, "")
        t = t.replace("충청북도", "").replace("충북", "").replace("충청남도", "").replace("충남", "")
        t = t.replace("세종특별자치시", "세종시")
        t = t.replace(SI_GUN_IN, "$1")
        return t
    }

    // 정규식은 한 번만 만든다 (norm은 콜마다 수십 번 불린다).
    private val SPACE_DOT = Regex("""[\s\u00A0\u2007\u202F\u3000\u2009\u200A·.]""")
    private val SI_GUN_IN = Regex("""([가-힣]{2})(시|군)(?=[가-힣]{1,4}(구|읍|면|동))""")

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
