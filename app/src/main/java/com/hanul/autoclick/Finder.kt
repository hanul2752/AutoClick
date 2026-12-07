package com.hanul.autoclick

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject
import kotlin.random.Random

/**
 * 글자 찾기 설정: 화면 목록에서 조건에 맞는 항목을 찾아 누른다.
 * 숫자 조건은 0이면 쓰지 않고, 글자 조건은 비우면 쓰지 않는다. 글자는 쉼표로 여러 개.
 */
class Finder(
    var minPrice: Int = 0,
    /** 최대 거리(km). 0이면 쓰지 않음. */
    var maxKm: Double = 0.0,
    /** 모두 들어 있어야 하는 글자. */
    var include: String = "",
    /** 하나라도 있으면 건너뛰는 글자. */
    var exclude: String = "",
    /** 항목을 누른 뒤 이어서 누를 버튼 글자들. 나오는 순서대로 모두 누르고 멈춘다. 비우면 항목만 누르고 멈춤. */
    var confirm: String = "수락, 확인",
    /** 맞는 항목이 없을 때 누를 버튼 글자. 비우면 누르지 않음. */
    var refresh: String = "새로고침",
    var refreshMs: Long = 3000,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("minPrice", minPrice).put("maxKm", maxKm).put("include", include).put("exclude", exclude)
        .put("confirm", confirm).put("refresh", refresh).put("refreshMs", refreshMs)

    fun summary(): String {
        val parts = mutableListOf<String>()
        if (minPrice > 0) parts += "%,d원 이상".format(minPrice)
        if (maxKm > 0) parts += "${fmtKm(maxKm)}km 이내"
        if (words(include).isNotEmpty()) parts += "'${words(include).joinToString(", ")}' 포함"
        if (words(exclude).isNotEmpty()) parts += "'${words(exclude).joinToString(", ")}' 제외"
        if (parts.isEmpty()) parts += "조건 없음"
        return parts.joinToString(" · ")
    }

    companion object {
        fun fromJson(o: JSONObject) = Finder(
            o.optInt("minPrice", 0).coerceAtLeast(0),
            o.optDouble("maxKm", 0.0).takeIf { !it.isNaN() }?.coerceAtLeast(0.0) ?: 0.0,
            o.optString("include", ""), o.optString("exclude", ""),
            o.optString("confirm", "수락, 확인"), o.optString("refresh", "새로고침"),
            o.optLong("refreshMs", 3000).coerceAtLeast(300),
        )

        fun words(s: String) = s.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }

        fun fmtKm(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else v.toString()

        private val priceComma = Regex("""(?<![\d.])(\d{1,3}(?:,\d{3})+)(?![\d.,])""")
        private val pricePlain = Regex("""(?<![\d.,])(\d{4,7})(?![\d.,]|\s*(?:km|m\b))""")
        private val km = Regex("""(\d+(?:\.\d+)?)\s*km""", RegexOption.IGNORE_CASE)
        private val meter = Regex("""(?<![\d.])(\d+)\s*m(?![a-zA-Z])""")

        /** 항목 글자에서 금액(가장 큰 값). 쉼표 있는 숫자를 먼저 본다. */
        fun price(text: String): Int? {
            val comma = priceComma.findAll(text).mapNotNull { it.groupValues[1].replace(",", "").toIntOrNull() }.toList()
            if (comma.isNotEmpty()) return comma.max()
            return pricePlain.findAll(text).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull()
        }

        /** 항목 글자에서 처음 나오는 거리(km). */
        fun distanceKm(text: String): Double? {
            km.find(text)?.let { return it.groupValues[1].toDoubleOrNull() }
            meter.find(text)?.let { return it.groupValues[1].toDoubleOrNull()?.div(1000.0) }
            return null
        }
    }

    /** 항목 하나(누를 수 있는 줄)의 글자가 조건에 맞는지. */
    fun matches(text: String): Boolean {
        val flat = text.replace(" ", "")
        if (words(include).any { !flat.contains(it.replace(" ", ""), ignoreCase = true) }) return false
        if (words(exclude).any { flat.contains(it.replace(" ", ""), ignoreCase = true) }) return false
        if (minPrice > 0) {
            val p = price(text) ?: return false
            if (p < minPrice) return false
        }
        if (maxKm > 0) {
            val d = distanceKm(text) ?: return false
            if (d > maxKm) return false
        }
        return true
    }
}

/**
 * 글자 찾기 실행: 화면을 계속 읽어 조건에 맞는 항목을 누르고, 확인 버튼까지 누른 뒤 멈춘다.
 * 맞는 항목이 없으면 정한 간격마다 새로고침 버튼을 누른다.
 */
class FinderRunner(
    private val service: AccessibilityService,
    private val scenario: Scenario,
    private val finder: Finder,
    private val onEvent: (String) -> Unit,
    private val onFinish: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    var running = false
        private set
    var actions = 0
        private set

    private var confirmUntil = 0L
    /** 확인 단계에서 이미 누른 버튼 글자. */
    private val pressed = mutableSetOf<String>()
    private var nextRefreshAt = 0L
    private val tick = Runnable { loop() }

    fun start() {
        if (running) return
        running = true
        actions = 0
        confirmUntil = 0L
        pressed.clear()
        nextRefreshAt = SystemClock.uptimeMillis() + refreshDelay()
        loop()
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        onFinish()
    }

    private fun refreshDelay(): Long {
        var d = finder.refreshMs
        if (scenario.jitterMs > 0) d += Random.nextLong(-scenario.jitterMs.toLong(), scenario.jitterMs.toLong() + 1)
        return d.coerceAtLeast(300)
    }

    private fun loop() {
        if (!running) return
        val now = SystemClock.uptimeMillis()
        val wins = runCatching { readWindows() }.getOrDefault(emptyList())
        val nodes = wins.flatMap { it.items }
        val confirmWords = Finder.words(finder.confirm)

        if (confirmUntil > 0) {
            // 항목을 누른 뒤: 확인 버튼을 찾는다.
            if (pressConfirm(nodes, confirmWords, now)) return
            if (now > confirmUntil) {
                onEvent(if (pressed.isEmpty()) "확인 버튼을 못 찾아 멈췄어요" else "${pressed.joinToString(", ")} 누르고 멈췄어요")
                stop()
                return
            }
            handler.postDelayed(tick, 150)
            return
        }

        // 콜 팝업처럼 확인 버튼이 있는 창: 창 전체 글자가 조건에 맞으면 바로 확인을 누른다.
        if (confirmWords.isNotEmpty()) {
            for (w in wins) {
                confirmButton(w.items, confirmWords) ?: continue
                if (finder.matches(w.text)) {
                    actions++
                    confirmUntil = now + CONFIRM_WAIT_MS
                    pressConfirm(w.items, confirmWords, now)
                    return
                }
            }
        }

        val row = rows(nodes).filter { finder.matches(it.text) }.minByOrNull { it.bounds.width().toLong() * it.bounds.height() }
        if (row != null) {
            click(row)
            actions++
            if (Finder.words(finder.confirm).isEmpty()) {
                onEvent("조건에 맞는 항목을 눌렀어요")
                stop()
                return
            }
            confirmUntil = now + CONFIRM_WAIT_MS
            handler.postDelayed(tick, 150)
            return
        }

        val refreshWords = Finder.words(finder.refresh)
        if (refreshWords.isNotEmpty() && now >= nextRefreshAt) {
            val btn = nodes.filter { it.clickable }.firstOrNull { n -> refreshWords.any { w -> n.text.contains(w) } }
            if (btn != null) {
                click(btn)
                actions++
            }
            nextRefreshAt = now + refreshDelay()
        }
        handler.postDelayed(tick, SCAN_MS)
    }

    /** 화면의 누를 수 있는 노드와 그 아래 글자 전부. */
    private class Item(val node: AccessibilityNodeInfo, val text: String, val bounds: Rect, val clickable: Boolean)

    /** 창 하나: 그 창의 모든 글자와 노드들. */
    private class Win(val text: String, val items: List<Item>)

    private fun readWindows(): List<Win> = ScreenText.roots(service).map { root ->
        val items = mutableListOf<Item>()
        val text = walk(root, items)
        Win(text, items)
    }

    /** 노드 아래 글자를 모아 돌려주고, 누를 수 있는 노드는 목록에 넣는다. */
    private fun walk(node: AccessibilityNodeInfo, out: MutableList<Item>): String {
        if (!node.isVisibleToUser) return ""
        val own = node.text?.toString()?.trim().orEmpty().ifEmpty { node.contentDescription?.toString()?.trim().orEmpty() }
        val sb = StringBuilder(own)
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            val t = walk(child, out)
            if (t.isNotEmpty()) sb.append(' ').append(t)
        }
        val all = sb.toString().trim()
        if (node.isClickable && all.isNotEmpty()) {
            val r = Rect()
            node.getBoundsInScreen(r)
            if (!r.isEmpty) out += Item(node, all, r, true)
        } else if (own.isNotEmpty()) {
            val r = Rect()
            node.getBoundsInScreen(r)
            if (!r.isEmpty) out += Item(node, own, r, false)
        }
        return all
    }

    /**
     * 아직 안 누른 확인 버튼이 보이면 누른다. 모두 눌렀으면 멈춘다.
     * 누른 게 있으면(또는 멈췄으면) true를 돌려주고 다음 검사를 예약한다.
     */
    private fun pressConfirm(nodes: List<Item>, words: List<String>, now: Long): Boolean {
        val left = words.filter { it !in pressed }
        val btn = confirmButton(nodes, left) ?: return false
        click(btn)
        pressed += left.first { w -> btn.text.replace(" ", "").contains(w.replace(" ", "")) }
        if (pressed.containsAll(words)) {
            onEvent("${pressed.joinToString(", ")} 눌렀어요")
            stop()
            return true
        }
        // 다음 버튼은 화면이 바뀐 뒤에 나오므로 기다리는 시간을 다시 잡는다.
        confirmUntil = now + CONFIRM_WAIT_MS
        handler.postDelayed(tick, 300)
        return true
    }

    /** 확인 버튼: 글자가 정확히 같은 것을 먼저, 없으면 포함하는 것(짧은 글자만). */
    private fun confirmButton(nodes: List<Item>, words: List<String>): Item? {
        if (words.isEmpty()) return null
        val clickable = nodes.filter { it.clickable }
        return clickable.firstOrNull { n -> words.any { w -> n.text.replace(" ", "") == w.replace(" ", "") } }
            ?: clickable.firstOrNull { n -> n.text.length <= 12 && words.any { w -> n.text.replace(" ", "").contains(w.replace(" ", "")) } }
    }

    /** 목록 항목 후보: 누를 수 있고 새로고침·확인 버튼이 아닌 것. */
    private fun rows(nodes: List<Item>): List<Item> {
        val refreshWords = Finder.words(finder.refresh)
        val confirmWords = Finder.words(finder.confirm)
        return nodes.filter { n ->
            n.clickable && refreshWords.none { w -> n.text.contains(w) } &&
                confirmWords.none { w -> n.text.replace(" ", "") == w.replace(" ", "") }
        }
    }

    private fun click(item: Item) {
        val ok = runCatching { item.node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        if (ok) return
        // 클릭 동작이 안 먹으면 가운데를 직접 탭한다.
        val path = Path().apply { moveTo(item.bounds.exactCenterX(), item.bounds.exactCenterY()) }
        runCatching {
            service.dispatchGesture(
                GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 40)).build(), null, handler,
            )
        }
    }

    companion object {
        private const val SCAN_MS = 250L
        private const val CONFIRM_WAIT_MS = 4000L
    }
}
