package com.hanul.autocall

import android.content.Context

/**
 * 금액 지도에서 1동·2동(행정동)으로 나눈 동. 카카오 도착지는 '복대동'처럼 법정동으로 나오므로
 * 글자에 1동·2동이 없으면 도로명+건물번호·건물 이름으로 찾는다 (assets/split.tsv).
 * 한 줄: R \t 시군구 \t 도로명 \t 번호부터 \t 까지 \t 조각  또는  N \t 시군구 \t 건물 이름 \t 조각
 */
object Splits {
    /** 통째 이름 → 조각 이름 (금액표 글자 꼴). */
    val WHOLE: Map<String, List<String>> = linkedMapOf(
        "상당구 용암동" to listOf("상당구 용암1동", "상당구 용암2동"),
        "서원구 사직동" to listOf("서원구 사직1동", "서원구 사직2동"),
        "서원구 수곡동" to listOf("서원구 수곡1동", "서원구 수곡2동"),
        "흥덕구 복대동" to listOf("흥덕구 복대1동", "흥덕구 복대2동"),
        "흥덕구 봉명동" to listOf("흥덕구 봉명1동", "흥덕구 봉명2동"),
        "청원구 내덕동" to listOf("청원구 내덕1동", "청원구 내덕2동"),
    )

    /** 도착지가 나눈 동이면 (통째 이름, 조각들). */
    fun of(dest: String): Pair<String, List<String>>? = WHOLE.entries.firstOrNull { (w, ps) ->
        Text.containsAny(dest, ps + w) != null
    }?.toPair()

    class Range(val sigungu: String, val from: Int, val to: Int, val piece: String)
    class Named(val sigungu: String, val name: String, val piece: String)
    class Table(val roads: Map<String, List<Range>>, val names: List<Named>)

    @Volatile private var table: Table? = null

    fun parse(lines: Sequence<String>): Table {
        val roads = HashMap<String, MutableList<Range>>()
        val names = ArrayList<Named>()
        for (line in lines) {
            val f = line.split('\t')
            when {
                f[0] == "R" && f.size >= 6 -> {
                    val a = f[3].toIntOrNull() ?: continue
                    val b = f[4].toIntOrNull() ?: continue
                    roads.getOrPut(f[2]) { mutableListOf() } += Range(f[1], a, b, f[5])
                }
                f[0] == "N" && f.size >= 4 -> names += Named(f[1], f[2], f[3])
            }
        }
        return Table(roads, names)
    }

    private fun load(context: Context): Table {
        table?.let { return it }
        synchronized(this) {
            table?.let { return it }
            val t = runCatching { context.assets.open("split.tsv").bufferedReader().use { parse(it.lineSequence()) } }
                .getOrDefault(Table(emptyMap(), emptyList()))
            table = t
            return t
        }
    }

    /** 도착지의 조각(예: '흥덕구 복대1동'). 글자에 있으면 그것, 아니면 주소표로. 모르면 null. */
    fun piece(context: Context?, dest: String, road: String?, number: Int?): String? =
        piece(context?.let { load(it) }, dest, road, number)

    fun piece(t: Table?, dest: String, road: String?, number: Int?): String? {
        val (_, ps) = of(dest) ?: return null
        ps.firstOrNull { Text.containsAny(dest, listOf(it)) != null }?.let { return it }
        t ?: return null
        val d = Text.norm(dest)
        fun inSgg(s: String) = d.contains(Text.key(s)) || d.contains(s.takeLast(3))
        // 조각 글자는 '흥덕구 복대1동' 꼴, 표의 조각은 '복대1동'.
        fun full(p: String) = ps.firstOrNull { it.endsWith(" $p") }
        if (road != null && number != null) {
            val hits = t.roads[road].orEmpty().filter { number in it.from..it.to && inSgg(it.sigungu) }.mapNotNull { full(it.piece) }.distinct()
            if (hits.size == 1) return hits[0]
        }
        val named = t.names.filter { d.contains(it.name) && inSgg(it.sigungu) }
        if (named.isNotEmpty()) {
            val longest = named.maxOf { it.name.length }
            val pick = named.filter { it.name.length == longest }.mapNotNull { full(it.piece) }.distinct()
            if (pick.size == 1) return pick[0]
        }
        return null
    }
}
