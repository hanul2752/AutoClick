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
    /** 귀환모드 옵션: true면 이 지역 안에서도 콜수락지도에 칠한 곳으로 가는 콜만, false면 이 지역에 속한 모든 곳 (기본). */
    var paintedOnly: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("enabled", enabled).put("places", places).put("price", price).put("paintedOnly", paintedOnly)

    companion object {
        fun fromJson(o: JSONObject) = FixedArea(
            o.optString("id").ifEmpty { UUID.randomUUID().toString() },
            o.optString("name", "지역"),
            o.optBoolean("enabled", true),
            o.optString("places", ""),
            o.optInt("price", 0).coerceAtLeast(0),
            o.optBoolean("paintedOnly", false),
        )
    }
}

/**
 * 구간 할인·할증 한 줄 (선우 12-18): 운행 [from]~[to]분이면 기준 금액에서 [price]원을 빼거나([plus] false, 할인) 더한다([plus] true, 할증).
 * [on]: 줄마다 적용 체크 (선우, 12-11).
 */
data class Discount(val from: Int, val to: Int, val price: Int, val on: Boolean = true, val plus: Boolean = false) {
    /** 부호가 든 금액: 할증은 +, 할인은 -. */
    val signed: Int get() = if (plus) price else -price
    fun text() = (if (from == to) "${from}분" else "${from}~${to}분") + " " + (if (plus) "+" else "-") + "%,d원".format(price)

    companion object {
        /** 구간 금액은 1·2·3단계 = 800·1,600·2,400원 (선우 12-18). */
        const val STEP = 800
        /** 금액에 가장 가까운 단계 (1~3). */
        fun stepOf(price: Int): Int = Math.round(price / STEP.toDouble()).toInt().coerceIn(1, 3)
        /** 예전에 800원 단위가 아니게 저장된 금액을 가까운 단계 금액으로 맞춘다. */
        fun snap(price: Int): Int = stepOf(price) * STEP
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
    /** 새로고침 간격(ms). 앱 설정에서 1~10초(기본 3초)로 고르고, 실제로는 여기에 0~1초가 더해진다. */
    var refreshMs: Long = REFRESH_MS,
    /** 선호 도착지: 맞는 콜이 여럿이면 이 지역으로 가는 콜부터 연다 (쉼표로 여러 개). */
    var preferred: String = "",
    /** 잡는 순서: price(금액)·near(가까운 순)을 쉼표로. */
    var order: String = "price,near",
    /** 테스트 모드: 잡을 콜이어도 '수락'은 누르지 않고 멈춘다 (기록만). */
    var practice: Boolean = true,
    /** 기본요금: 이 금액 이하 콜은 수락은 직접, 구간 조정을 해도 이 금액 밑으로는 안 내려감, 기준표 5분 값과 같다. */
    var basePrice: Int = 12_000,
    /** 분 단위 (화면에서는 분만 넣음). */
    var baseMinutes: Double = 5.0,
) {
    /** 운행 [minutes]분 콜의 기준 금액 (기준표, 선우 12-18). 시간을 모르면 null. */
    fun needPrice(minutes: Int?): Int? = if (minutes == null) null else FareTable.base(minutes)

    /**
     * 구간 할인·할증 (선우, 12-11·12-18): 운행 시간이 구간 안이면 기준 금액에서 할인 금액을 빼고 할증 금액을 더한다.
     * 구간은 여러 개, 겹치면 모두 합산한다 (선우): 6~20분 할인 800 + 15~20분 할인 800 → 6~14분 −800, 15~20분 −1,600.
     * 기본은 줄 없음.
     */
    var stepDownOn: Boolean = true
    val discounts: MutableList<Discount> = mutableListOf()

    /** 운행 [minutes]분 콜의 구간 조정 금액(원): 할증은 +, 할인은 −. 구간에 없거나 꺼져 있으면 0. */
    fun bandAdjust(minutes: Int?): Int {
        if (!stepDownOn || minutes == null) return 0
        return discountAt(discounts, minutes)
    }

    /** 운행 [minutes]분 일반(시내) 콜의 수락 최소 금액: 기준표 + 구간 조정, 기본요금 밑으로는 안 내려감. */
    fun cityNeed(minutes: Int?): Int? = needPrice(minutes)?.let { maxOf(it + bandAdjust(minutes), basePrice) }

    /** 시외 콜(출발·도착 중 군·읍·면·리)의 수락 최소 금액: 기준표 + 1분당 [ruralFare]원. 구간 조정은 안 씀. 시외 할증이 꺼져 있으면 시내와 같음. */
    fun farNeed(minutes: Int?): Int? = needPrice(minutes)?.let { it + (if (ruralFareOn && minutes != null) ruralFare * minutes else 0) }

    /**
     * 요금 설정이 어떻게 계산되는지 보여 주는 예 (선우 12-17): 운행 시간별로 '기준표 ± 구간 조정 = 금액'.
     * 시외 할증을 켜면 시외 콜(구간 조정 없음) 줄도 함께. 판정(Judge)과 같은 식이다.
     */
    fun fareExamples(): List<String> {
        fun w(v: Int) = "%,d원".format(v)
        val out = mutableListOf<String>()
        for (m in listOf(baseMinutes.toInt().coerceAtLeast(1), 10, 15, 20).distinct()) {
            val base = needPrice(m) ?: continue
            val adj = bandAdjust(m)
            val head = "기준 ${w(base)}"
            out += "${m}분: $head" + (if (adj != 0) (if (adj > 0) " 구간 할증 +${w(adj)}" else " 구간 할인 -${w(-adj)}") else "") + " = ${w(cityNeed(m) ?: base)} 이상"
            if (ruralFareOn) {
                val far = ruralFare * m
                out += "${m}분 시외: $head 시외 할증 ${ruralFare}×${m}분 +${w(far)} = ${w(base + far)} 이상 (구간 조정 없음)"
            }
        }
        return out
    }

    /** 요금표 한 줄: 운행 [minutes]분, 기준표 금액, 구간 조정 금액(할증 +, 할인 −), 수락 최소 요금(원), 시외 콜 요금(시외 할증을 켰을 때만). */
    data class FareRow(val minutes: Int, val base: Int, val adjust: Int, val fare: Int, val ruralFare: Int?)

    /**
     * 현재 요금표 (선우 12-17): [from]~[to]분 콜의 수락 최소 요금. 판정(Judge)과 같은 함수를 쓴다:
     * 시내 콜 = cityNeed(기준표 + 구간 조정), 시외 콜 = farNeed(기준표 + 시외 할증, 구간 조정 없음).
     */
    fun fareTable(from: Int = 5, to: Int = 60): List<FareRow> = (from..to).mapNotNull { m ->
        val base = needPrice(m) ?: return@mapNotNull null
        FareRow(m, base, bandAdjust(m), cityNeed(m) ?: base, if (ruralFareOn) farNeed(m) else null)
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

    /** 귀환모드 스위치 (메인 화면). 끄면 귀환모드 지역은 쓰지 않고 일반 판정만 한다. */
    var returnOn: Boolean = true

    /** 운행이 끝난 뒤 '바로콜을 재시작 하시겠습니까?' 창 켜기/끄기 (앱 동작, 선우 12-18). 기본 켜짐. */
    var restartAskOn: Boolean = true

    /**
     * 선호도착지 추가 거리 (선우, 12-11): 선호도착지 콜은 최대 출발지 거리보다 [preferKm]km 더 멀어도 잡는다.
     * 금액은 보통 콜과 같음(구간 할인 그대로). 0이면 안 씀.
     */
    var preferKm: Double = 0.0

    /**
     * 선호도착지 할인 요금 (선우, 12-18): 선호도착지 콜은 기준 금액(구간 할인 반영)보다 [preferDiscount]원 싸도 자동 수락한다.
     * 선호도착지 전체에 값 하나. 800원 단위(0·800·1,600·2,400), 0이면 안 씀. 비선호지역 설정 금액은 그대로.
     */
    var preferDiscount: Int = 0

    /**
     * 인접동 규칙 (선우 12-17, 22번): 도착지가 칠한 곳이고 출발지 동과 같거나 맞닿은 동이면
     * 계산 금액보다 낮아도 [nearPrice]원 이상이면 자동 수락. 비선호지역·안 칠한 곳은 쓰지 않음(기존 최저 요금).
     * [nearPrice] 0이면 규칙 꺼짐.
     */
    var nearPrice: Int = 0
    /** 인접동 금액 '적용' 체크 (선우 12-17). 끄면 금액을 넣어 둬도 규칙을 쓰지 않는다. 기본 켜짐. */
    var nearOn: Boolean = true

    /** 이 콜에 쓰는 최대 출발지 거리: 선호도착지면 둘 중 먼 쪽. */
    fun maxKmFor(preferred: Boolean): Double = if (preferred && preferKm > 0) maxStartKm + preferKm else maxStartKm

    /**
     * 상세 설정 전체 스위치 (선우, 12-11). 끄면 귀환모드·콜 종류 제외·
     * 콜 제외 단어·선호도착지·비선호지역을 쓰지 않는다. 요금설정·앱 동작은 그대로. 각 값은 기억해 둔다.
     */
    var detailOn: Boolean = true
    /** 콜 제외 단어 (상세 설정이 켜졌을 때). '탁송'은 설정과 상관없이 늘 제외 (선우: 어떤 콜이든 탁송이면 무조건 제외). */
    val activeNever: String get() = ALWAYS_NEVER.fold(if (detailOn) never else "") { l, w -> addWord(l, w) }

    /** 선호도착지 열기 (선우, 늘 켜짐): 선호도착지로 가는 콜은 금액이 모자라도 상세를 열어 두고(자동 닫기 시간) 수락은 직접. */
    val preferOpen: Boolean get() = true

    /** 시외 할증 1분당 금액 (선우 12-12: 설정에서 바꿈, 12-18부터 기본 100원). */
    var ruralFare: Int = RURAL_FARE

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
        .put("v", 15)
        .put("maxStartKm", maxStartKm).put("never", never)
        .put("refreshText", refreshText)
        .put("practice", practice).put("preferred", preferred).put("order", order).put("city", city)
        .put("basePrice", basePrice).put("baseMinutes", baseMinutes)
        .put("fixed", JSONArray().apply { fixedAreas.forEach { put(it.toJson()) } })
        .put("cells", JSONArray().apply { cells.forEach { put(it) } })
        .put("dislikes", JSONArray().apply { dislikes.forEach { put(it.toJson()) } })
        .put("refreshApps", refreshApps).put("excludeOpen", manualOpen).put("excludeAffiliate", manualAffiliate)
        .put("tmapPractice", tmapPractice).put("closeSec", closeSec).put("refreshSec", (refreshMs / 1000).toInt()).put("ruralFareOn", ruralFareOn)
        .put("returnOn", returnOn).put("restartAskOn", restartAskOn)
        .put("stepDownOn", stepDownOn).put("ruralFare", ruralFare)
        .put("preferKm", preferKm).put("preferDiscount", preferDiscount).put("detailOn", detailOn)
        .put("nearPrice", nearPrice)
        .put("nearOn", nearOn)
        .put("discounts", JSONArray().apply { discounts.forEach { put(JSONObject().put("from", it.from).put("to", it.to).put("price", it.price).put("on", it.on).put("plus", it.plus)) } })

    companion object {
        /** 구간 조정: 운행 [minutes]분이 든 줄의 금액을 모두 합산한 값 (할증 +, 할인 −). */
        fun discountAt(list: List<Discount>, minutes: Int): Int =
            list.filter { it.on && minutes >= it.from && minutes <= it.to }.sumOf { it.signed }

        /** 구간 조정을 실제 적용으로 펼친다: 6~20분 할인 800 + 15~20분 할인 800 → [6~14분 −800, 15~20분 −1,600]. 합이 0인 분은 뺀다. */
        fun discountPlan(list: List<Discount>): List<Discount> {
            val max = list.maxOfOrNull { it.to }?.coerceAtMost(1_000) ?: return emptyList()
            val out = mutableListOf<Discount>()
            for (m in 0..max) {
                val v = discountAt(list, m)
                val last = out.lastOrNull()
                if (v == 0) continue
                if (last != null && last.signed == v && last.to == m - 1) out[out.size - 1] = last.copy(to = m)
                else out += Discount(m, m, Math.abs(v), plus = v > 0)
            }
            return out
        }

        /** 시외 할증: 운행 1분당 더하는 금액 (기본값). */
        const val RURAL_FARE = 100
        /** 새로고침 간격 (고정). */
        const val REFRESH_MS = 3000L
        /** 콜 제외 단어 기본값. 예전 설정에도 한 번 넣어 준다 (지우면 다시 안 넣음). */
        const val DEFAULT_NEVER = "탁송"
        /** 늘 제외하는 단어 (설정에서 지워도, 상세 설정을 꺼도, 귀환모드여도). 선우 12-12: 탁송·예약은 아예 안 잡음. */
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
            c.preferKm = o.dbl("preferKm", 0.0).coerceIn(0.0, 1000.0)
            c.preferDiscount = (Math.round(o.optInt("preferDiscount", 0) / 800.0).toInt() * 800).coerceIn(0, 2400)
            c.detailOn = o.optBoolean("detailOn", true)
            c.nearPrice = o.optInt("nearPrice", 0).coerceIn(0, 100_000_000)
            c.nearOn = o.optBoolean("nearOn", true)
            // v14: 업데이트 때 한 번만 선우가 정한 청주 비선호지역 칸을 더한다 (이미 넣은 칸은 그대로).
            if (o.optInt("v", 0) < 14) addDefaultDislike(c)
            c.refreshApps = o.optString("refreshApps", "kakao").takeIf { it in listOf("kakao", "tmap", "both") } ?: "kakao"
            c.manualOpen = o.optBoolean("excludeOpen", false)
            c.manualAffiliate = o.optBoolean("excludeAffiliate", false)
            c.tmapPractice = o.optBoolean("tmapPractice", true)
            c.closeSec = o.optInt("closeSec", 3).coerceIn(1, 30)
            c.refreshMs = o.optInt("refreshSec", (REFRESH_MS / 1000).toInt()).coerceIn(1, 10) * 1000L
            c.ruralFareOn = o.optBoolean("ruralFareOn", false)
            c.city = o.optString("city", "")
            c.returnOn = o.optBoolean("returnOn", true)
            c.restartAskOn = o.optBoolean("restartAskOn", true)
            c.stepDownOn = o.optBoolean("stepDownOn", true)
            // 탈출모드를 없앴다: 탈출모드가 켜진 채 저장된 설정은 켜기 전 값(구간 할인·할증, 시외 할증)으로 되돌려 읽는다.
            if (o.optBoolean("escapeOn", false)) runCatching { JSONObject(o.optString("escapeSaved", "")) }.getOrNull()?.let { back ->
                c.stepDownOn = back.optBoolean("stepDownOn", c.stepDownOn)
                c.ruralFareOn = back.optBoolean("ruralFareOn", c.ruralFareOn)
            }
            c.ruralFare = o.optInt("ruralFare", RURAL_FARE).coerceIn(0, 100_000)
            // v15 (선우 12-18, 기준표 개편): 예전 구간 할인 줄은 옛 계산 기준이라 뜻이 달라 비우고, 시외 할증 단가는 새 기본(100원)으로 한 번 맞춘다.
            // 업단가·추가 요금(2분마다 800원) 값은 없어져 읽지 않고 버린다.
            if (o.optInt("v", 0) < 15) c.ruralFare = RURAL_FARE
            else o.optJSONArray("discounts")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { d ->
                    c.discounts += Discount(d.optInt("from", 0).coerceAtLeast(0), d.optInt("to", 0).coerceAtLeast(0), Discount.snap(d.optInt("price", 0).coerceAtLeast(0)), d.optBoolean("on", true), d.optBoolean("plus", false))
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
