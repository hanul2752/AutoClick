package com.hanul.autocall

import android.content.Context

/**
 * 보고 닫은(안 잡은) 콜: [KEEP_MS](5분, 선우 12-12) 동안 다시 열지 않는다.
 * 바로콜을 멈췄다 다시 시작하거나, 다른 앱(카톡 등)에 갔다 온 사이 바로콜이 다시 켜져도(앱이 새로 뜸) 잊지 않게
 * 메모리와 함께 저장해 둔다. 시간은 벽시계(System.currentTimeMillis)로 잰다.
 */
class SeenCalls(context: Context?, name: String = "seen_calls") {
    private val prefs = context?.applicationContext?.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val map = HashMap<String, Long>()

    init {
        prefs?.getString(KEY, null)?.let { map.putAll(decode(it)) }
        prune()
    }

    operator fun contains(key: String): Boolean {
        val t = map[key] ?: return false
        if (fresh(t)) return true
        map.remove(key)
        return false
    }

    operator fun set(key: String, @Suppress("UNUSED_PARAMETER") now: Long) = add(key)

    fun add(key: String) {
        if (key.isEmpty()) return
        map[key] = System.currentTimeMillis()
        save()
    }

    fun remove(keys: Collection<String>) {
        if (keys.any { map.remove(it) != null }) save()
    }

    /** 지난 것 지우기. [keep]에 든 키는 남긴다 (실행 중 상세를 못 알아본 콜). */
    fun prune(keep: Set<String> = emptySet()) {
        if (map.entries.removeAll { it.key !in keep && !fresh(it.value) }) save()
    }

    private fun fresh(t: Long): Boolean {
        val age = System.currentTimeMillis() - t
        return age in 0 until KEEP_MS
    }

    private fun save() {
        prefs?.edit()?.putString(KEY, encode(map))?.apply()
    }

    companion object {
        const val KEEP_MS = 5 * 60_000L
        private const val KEY = "v2" // v2: 운행 시간 포함 표식

        fun encode(m: Map<String, Long>): String = m.entries.joinToString("\n") { "${it.value}\t${it.key.replace('\n', ' ').replace('\t', ' ')}" }

        fun decode(s: String): Map<String, Long> = s.lineSequence().mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) null else line.substring(0, i).toLongOrNull()?.let { line.substring(i + 1) to it }
        }.toMap()
    }
}
