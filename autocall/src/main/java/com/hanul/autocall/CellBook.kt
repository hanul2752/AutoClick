package com.hanul.autocall

import android.content.Context

/**
 * 주소 → 지도 칸([Grid]) 표. 도로명주소 위치정보요약DB(주소마다 좌표)로 미리 만든 assets 자료 (인터넷 필요 없음).
 * assets/cells.tsv  한 줄: 시군구(비교용, 예: 청주시흥덕구) \t 도로명 \t 건물 본번 시작 \t 끝 \t 칸 (같은 칸인 이웃 번호를 묶음)
 * 만드는 법: tools/build_cells.py (위치정보요약DB entrc_*.txt, UTM-K 좌표 → 위도·경도 → 칸).
 * assets/cellnames.tsv 한 줄: 시군구 \t 건물 이름(띄어쓰기 없음) \t 칸
 */
object CellBook {
    class Hit(val sigungu: String, val cell: String)
    class Range(val from: Int, val to: Int, val hit: Hit)
    class Table(val roads: Map<String, List<Range>>, val names: List<Pair<String, Hit>>) {
        val empty get() = roads.isEmpty() && names.isEmpty()
        /** 칸 → 그 칸에 주소가 있는 시군구들. */
        val sigunguOf: Map<String, Set<String>> by lazy {
            val m = HashMap<String, MutableSet<String>>()
            roads.values.forEach { l -> l.forEach { r -> m.getOrPut(r.hit.cell) { mutableSetOf() } += r.hit.sigungu } }
            names.forEach { (_, h) -> m.getOrPut(h.cell) { mutableSetOf() } += h.sigungu }
            m
        }
    }

    @Volatile private var table: Table? = null

    fun use(t: Table) { table = t }

    fun table(context: Context?): Table {
        table?.let { return it }
        if (context == null) return Table(emptyMap(), emptyList())
        synchronized(this) {
            table?.let { return it }
            val roads = runCatching { context.assets.open("cells.tsv").use { parseRoads(it) } }.getOrDefault(emptyMap())
            val names = runCatching { context.assets.open("cellnames.tsv").use { parseNames(it) } }.getOrDefault(emptyList())
            return Table(roads, names).also { table = it }
        }
    }

    fun parseRoads(raw: java.io.InputStream): Map<String, List<Range>> {
        val m = HashMap<String, MutableList<Range>>()
        raw.bufferedReader().forEachLine { line ->
            val f = line.split('\t')
            if (f.size < 5) return@forEachLine
            val a = f[2].toIntOrNull() ?: return@forEachLine
            val b = f[3].toIntOrNull() ?: return@forEachLine
            m.getOrPut(f[1]) { mutableListOf() } += Range(a, b, Hit(f[0], f[4]))
        }
        return m
    }

    fun parseNames(raw: java.io.InputStream): List<Pair<String, Hit>> {
        val out = ArrayList<Pair<String, Hit>>()
        raw.bufferedReader().forEachLine { line ->
            val f = line.split('\t')
            if (f.size >= 3 && f[1].length >= 2) out += f[1] to Hit(f[0], f[2])
        }
        return out
    }

    private val ROAD_NO = Regex("""([가-힣0-9]+(?:로|길))\s*(\d+)""")

    private fun inArea(d: String, sigungu: String): Boolean =
        d.contains(sigungu) || d.contains(Text.key(sigungu)) || (sigungu.endsWith("구") && d.contains(sigungu.takeLast(3)))

    /** 도착지가 있는 칸 (도로명+건물번호, 없으면 건물 이름). 못 찾거나 애매하면 null. */
    fun find(t: Table, dest: String): Hit? {
        val d = Text.norm(dest)
        ROAD_NO.find(dest)?.let { m ->
            val n = m.groupValues[2].toInt()
            val hits = t.roads[m.groupValues[1]].orEmpty().filter { n in it.from..it.to }.map { it.hit }
            val pick = hits.filter { inArea(d, it.sigungu) }.ifEmpty { hits }.distinctBy { it.cell }
            if (pick.size == 1) return pick[0]
        }
        val hits = t.names.filter { d.contains(it.first) }
        if (hits.isEmpty()) return null
        val inA = hits.filter { inArea(d, it.second.sigungu) }.ifEmpty { hits }
        val longest = inA.maxOf { it.first.length }
        return inA.filter { it.first.length == longest }.map { it.second }.distinctBy { it.cell }.singleOrNull()
    }

    /** 칠한 칸이 있는 시·군 (시군구 글자의 시·군 부분: 청주시흥덕구 → 청주시). */
    fun limited(t: Table, cells: Set<String>): Set<String> =
        cells.flatMap { t.sigunguOf[it].orEmpty() }.map { siGun(it) }.toSet()

    fun siGun(sigungu: String): String {
        val i = sigungu.indexOfFirst { it == '시' || it == '군' }
        return if (i >= 0) sigungu.substring(0, i + 1) else sigungu
    }

    /**
     * 칸 판단. null = 칸과 상관없음(칠한 칸이 없거나, 칠한 칸이 없는 시·군), "" = 칠한 칸 안,
     * "?" = 칠한 칸이 있는 시·군인데 칸을 모름, 그 밖 = 칠하지 않은 칸 (칸 이름).
     */
    fun judge(context: Context?, dest: String, cells: Set<String>): String? {
        if (cells.isEmpty() || dest.isBlank()) return null
        val t = table(context)
        if (t.empty) return null
        val lim = limited(t, cells)
        if (lim.isEmpty()) return null
        val hit = find(t, dest)
        if (hit != null) {
            if (siGun(hit.sigungu) !in lim) return null
            return if (hit.cell in cells) "" else hit.cell
        }
        // 칸을 모르면, 도착지가 칠한 칸이 있는 시·군인지 글자로 본다.
        val d = Text.norm(dest)
        val si = lim.firstOrNull { s -> d.contains(Text.norm(s)) || d.contains(Text.norm(s.dropLast(1))) } ?: run {
            Korea.locate(context, dest).map { r -> generateSequence(r) { it.parent }.toList().reversed() }
                .mapNotNull { ch -> ch.getOrNull(1)?.name }.firstOrNull { it in lim }
        }
        return if (si != null) "?" else null
    }
}
