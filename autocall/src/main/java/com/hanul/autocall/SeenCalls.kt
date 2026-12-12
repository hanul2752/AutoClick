package com.hanul.autocall

import android.content.Context

/**
 * 보고 닫은(안 잡은) 콜: [KEEP_MS](5분, 선우 12-12) 동안 다시 열지 않는다.
 * 같은 콜 = 출발지·도착지·운행 시간(분)이 같은 콜. 금액이 그때보다 '오르면'만 새로 보고 다시 열고,
 * 같거나 떨어지면 열지 않는다 (선우 12-12).
 * 바로콜을 멈췄다 다시 시작하거나, 다른 앱(카톡 등)에 갔다 온 사이 바로콜이 다시 켜져도 잊지 않게 저장해 둔다.
 * 시간은 벽시계(System.currentTimeMillis)로 잰다.
 */
class SeenCalls(context: Context?, name: String = "seen_calls") {
    private val prefs = context?.applicationContext?.getSharedPreferences(name, Context.MODE_PRIVATE)
    /** 표식 → (본 때, 그때 금액 · 없으면 -1). 콜은 'C:'+[Call.baseKey], 팝업 등 글자 표식은 그대로. */
    private val map = HashMap<String, Pair<Long, Long>>()

    init {
        prefs?.getString(KEY, null)?.let { map.putAll(decode(it)) }
        prune()
    }

    /** 이미 본 콜인지: 출발지·도착지·운행 시간이 같고, 금액이 그때보다 오르지 않았으면 true. */
    fun seen(c: Call): Boolean {
        // 정확히 맞는 표식과 글자 모양만 다른 표식을 모두 보고, 그중 가장 높은 금액과 비교한다.
        val all = (listOfNotNull(map[CALL + c.baseKey]) + like(c)).filter { fresh(it.first) }
        if (all.isEmpty()) return false
        val now = c.price?.toLong() ?: return true
        return all.any { it.second < 0 } || now <= all.maxOf { it.second }
    }

    /**
     * 글자 모양만 다른 같은 콜. 카카오는 한 콜을 화면마다 다르게 쓴다 (12-13 01:01 기록: 팝업 '봉명동 일품대패 → 고락로 33',
     * 상세 '출발 없음 → 지동동 … 고락로 33', 목록 '봉명동 → 지동동'). 그래서 팝업으로 보고 닫은 콜을 20초 뒤 목록에서 다시 열었다.
     * 운행 시간이 같고, 도착지 한쪽이 다른 쪽을 품고, 출발지도 (둘 다 있으면) 한쪽이 다른 쪽을 품으면 같은 콜.
     */
    private fun like(c: Call): List<Pair<Long, Long>> {
        val min = c.minutes ?: return emptyList()
        val dest = Text.norm(c.dest).removeSuffix("…")
        if (dest.length < 4) return emptyList()
        val start = Text.norm(c.start).removeSuffix("…").takeIf { it.length >= 2 && it != "?" }
        return map.entries.filter { (k, v) ->
            if (!k.startsWith(CALL) || !fresh(v.first)) return@filter false
            val f = k.removePrefix(CALL).split('|')
            if (f.size != 3 || f[2] != min.toString()) return@filter false
            val d = f[1].removeSuffix("…")
            if (d.length < 4 || !(d.contains(dest) || dest.contains(d))) return@filter false
            val s = f[0].removeSuffix("…").takeIf { it.length >= 2 && it != "?" }
            start == null || s == null || s.contains(start) || start.contains(s)
        }.map { it.value }
    }

    fun add(c: Call) {
        val k = CALL + c.baseKey
        val old = map[k]?.second ?: -1L
        val p = c.price?.toLong() ?: -1L
        map[k] = System.currentTimeMillis() to maxOf(old, p)
        save()
    }

    /** 글자 표식(팝업 등)을 봤는지. */
    operator fun contains(key: String): Boolean = map[key]?.let { fresh(it.first) } == true

    fun add(key: String) {
        if (key.isEmpty()) return
        map[key] = System.currentTimeMillis() to -1L
        save()
    }

    /** 지난 것 지우기. */
    fun prune() {
        if (map.entries.removeAll { !fresh(it.value.first) }) save()
    }

    private fun fresh(t: Long): Boolean = (System.currentTimeMillis() - t) in 0 until KEEP_MS

    private fun save() {
        prefs?.edit()?.putString(KEY, encode(map))?.apply()
    }

    companion object {
        const val KEEP_MS = 5 * 60_000L
        private const val KEY = "v3" // v3: 출발지·도착지·운행 시간 + 금액 따로
        private const val CALL = "C:"

        fun encode(m: Map<String, Pair<Long, Long>>): String =
            m.entries.joinToString("\n") { "${it.value.first}\t${it.value.second}\t${it.key.replace('\n', ' ').replace('\t', ' ')}" }

        fun decode(s: String): Map<String, Pair<Long, Long>> = s.lineSequence().mapNotNull { line ->
            val parts = line.split('\t', limit = 3)
            if (parts.size < 3) return@mapNotNull null
            val t = parts[0].toLongOrNull() ?: return@mapNotNull null
            val p = parts[1].toLongOrNull() ?: return@mapNotNull null
            parts[2] to (t to p)
        }.toMap()
    }
}
