package com.hanul.autocall

import android.content.Context

/**
 * 주소 → 지도 칸([Grid]) 표. 도로명주소 위치정보요약DB(주소마다 좌표)로 미리 만든 assets 자료 (인터넷 필요 없음).
 * assets/cells.tsv  한 줄: 시군구(비교용, 예: 청주시흥덕구) \t 도로명 \t 건물 본번 시작 \t 끝 \t 칸 (같은 칸인 이웃 번호를 묶음)
 * 만드는 법: tools/build_cells.py (위치정보요약DB entrc_*.txt, UTM-K 좌표 → 위도·경도 → 칸).
 * assets/cellnames.tsv 한 줄: 시군구 \t 건물 이름(띄어쓰기 없음) \t 칸
 * assets/jibun.tsv  cells.tsv와 같은 모양, 도로명 대신 동·리 이름, 번호는 지번 본번 (tools/build_jibun.py)
 * assets/dongs.tsv 한 줄: 시군구 \t 동 이름(법정동·행정동) \t 칸=건물 수,칸=건물 수... (tools/build_dongs.py)
 *   카카오 목록처럼 도착지가 '청주 서원구 수곡동'까지만 나오면, 그 동 건물이 칠한 칸에 얼마나 있는지로 본다.
 */
object CellBook {
    class Hit(val sigungu: String, val cell: String)
    class Range(val from: Int, val to: Int, val hit: Hit)
    class Dong(val sigungu: String, val name: String, val cells: Map<String, Int>)
    class Table(val roads: Map<String, List<Range>>, val names: List<Pair<String, Hit>>, val dongs: List<Dong> = emptyList(),
                val lots: Map<String, List<Range>> = emptyMap()) {
        val empty get() = roads.isEmpty() && names.isEmpty() && dongs.isEmpty() && lots.isEmpty()
        /** 칸 → 그 칸에 주소가 있는 시군구들. */
        val sigunguOf: Map<String, Set<String>> by lazy {
            val m = HashMap<String, MutableSet<String>>()
            roads.values.forEach { l -> l.forEach { r -> m.getOrPut(r.hit.cell) { mutableSetOf() } += r.hit.sigungu } }
            names.forEach { (_, h) -> m.getOrPut(h.cell) { mutableSetOf() } += h.sigungu }
            lots.values.forEach { l -> l.forEach { r -> m.getOrPut(r.hit.cell) { mutableSetOf() } += r.hit.sigungu } }
            dongs.forEach { d -> d.cells.keys.forEach { m.getOrPut(it) { mutableSetOf() } += d.sigungu } }
            m
        }
        /** 칸 → 그 칸에 건물이 가장 많은 동·리 (인접동 규칙: 내 위치 칸의 동). */
        val owner: Map<String, Dong> by lazy {
            val best = HashMap<String, Int>(); val m = HashMap<String, Dong>()
            dongs.forEach { d -> d.cells.forEach { (c, n) -> if (n > (best[c] ?: 0)) { best[c] = n; m[c] = d } } }
            m
        }
        /** 동·리 → 칸이 맞닿은(여덟 방향) 동·리들. 한 번 셈. */
        private val adjacent = HashMap<Dong, Set<Dong>>()
        fun adjacentOf(d: Dong): Set<Dong> = synchronized(adjacent) {
            adjacent.getOrPut(d) {
                val out = HashSet<Dong>()
                for (c in d.cells.keys) {
                    val (r, k) = c.split(':').map { it.toInt() }
                    for (dr in -1..1) for (dk in -1..1) owner["${r + dr}:${k + dk}"]?.let { if (it !== d) out += it }
                }
                out
            }
        }
        /** 건물 이름 찾기용 (이름 글자 앞 두 글자로 묶음). 12,000개를 콜마다 다 훑지 않게. */
        val nameIndex: Substrings<Pair<String, Hit>> by lazy { Substrings(names) { it.first } }
        /** 칠한 칸 → 칠한 칸이 있는 시·군 (칠한 칸이 바뀔 때만 다시 셈). */
        @Volatile var limitedFor: Pair<Set<String>, Set<String>>? = null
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
            val dongs = runCatching { context.assets.open("dongs.tsv").use { parseDongs(it) } }.getOrDefault(emptyList())
            val lots = runCatching { context.assets.open("jibun.tsv").use { parseRoads(it) } }.getOrDefault(emptyMap())
            return Table(roads, names, dongs, lots).also { table = it }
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

    fun parseDongs(raw: java.io.InputStream): List<Dong> {
        val out = ArrayList<Dong>()
        raw.bufferedReader().forEachLine { line ->
            val f = line.split('\t')
            if (f.size < 3) return@forEachLine
            val cells = f[2].split(',').mapNotNull { kv ->
                val i = kv.indexOf('=')
                if (i <= 0) null else kv.substring(i + 1).toIntOrNull()?.let { kv.substring(0, i) to it }
            }.toMap()
            if (cells.isNotEmpty()) out += Dong(f[0], f[1], cells)
        }
        return out
    }

    /** 동·리 이름만 나올 때(번지 없음): 그 동·리에 칠한 칸이 한 칸이라도 있으면 가는 곳 (선우 12-11). */

    class DongShare(val dong: Dong, val painted: Double)

    private val WORD_SPLIT = Regex("""[\s,()·]+""")

    /** 도착지 글자에 동 이름(띄어 쓴 한 낱말, 예: '수곡동')이 있으면 그 동이 칠한 칸에 든 비율. 못 찾으면 null. */
    fun dongShare(t: Table, dest: String, cells: Set<String>): DongShare? {
        if (t.dongs.isEmpty()) return null
        // 띄어 쓴 낱말, 그리고 붙여 쓴 낱말('내수읍내수리', '서원구수곡동')은 시·군·구·읍·면 글자 바로 뒤부터도 본다.
        val words = dest.split(WORD_SPLIT).filter { it.isNotEmpty() }.flatMap { w ->
            listOf(w) + w.indices.filter { w[it] in "시군구읍면" && it < w.length - 2 }.map { w.substring(it + 1) }
        }.toSet()
        val hits = t.dongs.filter { it.name in words }
        if (hits.isEmpty()) return null
        val d = Text.norm(dest)
        // 시·구 이름도 함께 있어야 한다 ('영동군 영동읍'의 '영동'을 청주 상당구 영동으로 보지 않게).
        val inA = hits.filter { inArea(d, it.sigungu) }.ifEmpty { hits.filter { d.contains(siGun(it.sigungu).dropLast(1)) } }
        if (inA.isEmpty()) return null
        // 같은 이름이 여러 시군구에 있으면(예: 분평동) 건물 수를 합친다.
        val all = HashMap<String, Int>()
        inA.forEach { h -> h.cells.forEach { (c, n) -> all[c] = (all[c] ?: 0) + n } }
        val total = all.values.sum()
        if (total == 0) return null
        val painted = all.filterKeys { it in cells }.values.sum()
        val top = inA.maxByOrNull { it.cells.values.sum() }!!
        return DongShare(Dong(top.sigungu, top.name, all), painted.toDouble() / total)
    }

    /** 도착지(또는 내 위치)가 있는 칸과 동·리. */
    class Spot(val cell: String, val dong: Dong?)

    /** 도착지가 있는 칸과 동·리: 번지·건물 이름으로 칸을 찾으면 그 칸, 동·리 이름만 나오면 그 동·리에서 건물이 가장 많은 칸. 모르면 null. */
    fun spot(context: Context?, dest: String): Spot? {
        if (dest.isBlank()) return null
        val t = table(context)
        if (t.empty) return null
        find(t, dest)?.let { h -> return Spot(h.cell, t.owner[h.cell]) }
        dongShare(t, dest, emptySet())?.let { s -> return Spot(s.dong.cells.maxByOrNull { it.value }!!.key, s.dong) }
        return null
    }

    /** 칸 이름의 가운데 (위도, 경도). */
    fun center(cell: String): Pair<Double, Double> {
        val (r, c) = cell.split(':').map { it.toInt() }
        return (Grid.LAT0 + (r + 0.5) * Grid.DLAT) to (Grid.LON0 + (c + 0.5) * Grid.DLON)
    }

    /** 기록용: 동·리 이름으로 칸을 판단했으면 그 동·리에 칠한 칸이 있는지. */
    fun dongNote(context: Context?, dest: String, cells: Set<String>): String? {
        val t = table(context)
        if (cells.isEmpty() || find(t, dest) != null) return null
        val s = dongShare(t, dest, cells) ?: return null
        return "번지 없이 '${s.dong.name}'만 나옴: 칠한 칸 ${if (s.painted > 0) "있음" else "없음"}"
    }

    private val JIBUN = Regex("""([가-힣0-9]+(?:동|가|리))\s*(\d+)(?!\d)(?:\s*-\s*\d+)?(?!\s*(?:호|층|동))""")
    private val ROAD_NO = Regex("""([가-힣0-9]+(?:로|길))\s*(\d+)""")

    private fun inArea(d: String, sigungu: String): Boolean =
        d.contains(sigungu) || d.contains(Text.key(sigungu)) || (sigungu.endsWith("구") && d.contains(sigungu.takeLast(3)))

    /** 건물 이름이 아파트인지: 이름에 '아파트'가 들어 있거나, 도착지에서 이름 바로 뒤에 '아파트'가 붙어 있을 때 ([d]는 띄어쓰기 뺀 도착지). */
    fun isApartment(d: String, name: String) = name.contains("아파트") || d.contains(name + "아파트")

    /** 도착지가 있는 칸 (도로명+건물번호, 없으면 건물 이름). 못 찾거나 애매하면 null. */
    fun find(t: Table, dest: String): Hit? {
        val d = Text.norm(dest)
        ROAD_NO.find(dest)?.let { m ->
            val n = m.groupValues[2].toInt()
            val hits = t.roads[m.groupValues[1]].orEmpty().filter { n in it.from..it.to }.map { it.hit }
            val pick = hits.filter { inArea(d, it.sigungu) }.ifEmpty { hits }.distinctBy { it.cell }
            if (pick.size == 1) return pick[0]
        }
        // 지번 주소 (예: 수곡동 123-4, 오창읍 양청리 45). '서원구수곡동'처럼 붙어 있어도 뒤쪽 이름으로 찾는다.
        JIBUN.findAll(dest).forEach { m ->
            val w = m.groupValues[1]
            val n = m.groupValues[2].toInt()
            val place = (0..w.length - 2).map { w.substring(it) }.firstOrNull { it in t.lots } ?: return@forEach
            val hits = t.lots[place].orEmpty().filter { n in it.from..it.to }.map { it.hit }
            val pick = hits.filter { inArea(d, it.sigungu) }.ifEmpty { hits }.distinctBy { it.cell }
            if (pick.size == 1) return pick[0]
        }
        // 건물 이름은 아파트만 본다 (선우 12-17). 12-15 기록: '○○건축사사무소'의 '사무소'가 흥덕구 칠한 칸으로 판정됨.
        val hits = t.nameIndex.within(d).filter { isApartment(d, it.first) }
        if (hits.isEmpty()) return null
        val inA = hits.filter { inArea(d, it.second.sigungu) }.ifEmpty {
            // 도착지의 시·군을 알아볼 수 있는데 건물이 다른 시·군 것이면 그 건물이 아니다 (12-17 기록: 세종 콜이 '리버뷰'로 진천군 칠한 칸으로 판정됨).
            val at = Korea.locate(null, dest).flatMap { r -> generateSequence(r) { it.parent }.map { it.name }.toList() }.toSet()
            if (at.isEmpty()) hits else hits.filter { siGun(it.second.sigungu) in at }
        }
        if (inA.isEmpty()) return null
        val longest = inA.maxOf { it.first.length }
        return inA.filter { it.first.length == longest }.map { it.second }.distinctBy { it.cell }.singleOrNull()
    }

    /** 칠한 칸이 있는 시·군 (시군구 글자의 시·군 부분: 청주시흥덕구 → 청주시). */
    fun limited(t: Table, cells: Set<String>): Set<String> {
        // 칠한 칸(2,000여 칸)을 콜마다 다시 훑지 않는다: 칸 묶음이 같으면 지난 결과 (선우 12-11 수락 속도 점검).
        // 칸 묶음이 정말 같은지 끝까지 비교한다 (해시만 같은 다른 묶음 막기).
        t.limitedFor?.let { (k, v) -> if (k.size == cells.size && k.hashCode() == cells.hashCode() && k == cells) return v }
        val v = cells.flatMap { t.sigunguOf[it].orEmpty() }.map { siGun(it) }.toSet()
        t.limitedFor = HashSet(cells) to v
        return v
    }

    /** 앱이 켜질 때 뒤에서 미리 읽어 둔다 (첫 콜에서 자료 읽느라 늦지 않게). */
    fun warm(t: Table) {
        t.sigunguOf
        t.nameIndex
    }

    fun siGun(sigungu: String): String {
        val i = sigungu.indexOfFirst { it == '시' || it == '군' }
        return if (i >= 0) sigungu.substring(0, i + 1) else sigungu
    }

    /**
     * 칸 판단. null = 칸과 상관없음(칠한 칸이 없거나, 칠한 칸이 없는 시·군), "" = 칠한 칸 안,
     * "?" = 칠한 칸이 있는 시·군인데 칸을 모름, [TOWN] = 읍·면까지만 나옴, 그 밖 = 칠하지 않은 칸 (칸 이름).
     */
    /** 도착지가 번지·건물 이름으로 칠한 칸에 정확히 맞는지 (동·리 이름만으로 맞은 것은 아님). 시내로 보기용. */
    fun exact(context: Context?, dest: String, cells: Set<String>): Boolean {
        if (cells.isEmpty() || dest.isBlank()) return false
        val t = table(context)
        if (t.empty) return false
        return find(t, dest)?.cell?.let { it in cells } == true
    }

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
        // 번지 없이 동·리까지만 나오면(카카오 목록: '청주 서원구 수곡동') 그 동·리에 칠한 칸이 한 칸이라도 있으면 가는 곳. 번지가 있으면 위에서 칸으로 판단.
        dongShare(t, dest, cells)?.let { s ->
            if (siGun(s.dong.sigungu) !in lim) return null
            return if (s.painted > 0) "" else s.dong.cells.maxByOrNull { it.value }!!.key
        }
        // 칸을 모르면, 도착지가 칠한 칸이 있는 시·군인지 글자로 본다.
        val d = Text.norm(dest)
        val si = lim.firstOrNull { s -> d.contains(Text.norm(s)) || d.contains(Text.norm(s.dropLast(1))) } ?: run {
            Korea.locate(context, dest).map { r -> generateSequence(r) { it.parent }.toList().reversed() }
                .mapNotNull { ch -> ch.getOrNull(1)?.name }.firstOrNull { it in lim }
        }
        if (si == null) return null
        // 번지·리 없이 읍·면까지만 나오면(예: '증평군 증평읍') 조건이 맞을 때 열어 두고 수락은 직접 (선우 12-11).
        return if (TOWN_WORD.containsMatchIn(dest)) TOWN else "?"
    }

    /** 읍·면까지만 나온 도착지 (리·번지 없음). */
    const val TOWN = "읍면"
    private val TOWN_WORD = Regex("""[가-힣]{1,4}(읍|면)(?![가-힣])""")
}

/**
 * 글자 안에 든 이름 찾기 (`items.filter { text.contains(key(it)) }`와 같은 결과, 순서도 같음).
 * 이름 앞 두 글자로 묶어 두고, 글자 자리마다 그 두 글자로 시작하는 이름만 본다.
 */
class Substrings<T>(private val items: List<T>, private val key: (T) -> String) {
    private val byHead = HashMap<String, MutableList<Int>>()
    private val short = ArrayList<Int>()

    init {
        items.forEachIndexed { i, it ->
            val k = key(it)
            if (k.length >= 2) byHead.getOrPut(k.substring(0, 2)) { ArrayList() } += i else short += i
        }
    }

    fun within(text: String): List<T> {
        val found = java.util.TreeSet<Int>()
        short.forEach { i -> if (text.contains(key(items[i]))) found += i }
        for (p in 0 until text.length - 1) {
            val list = byHead[text.substring(p, p + 2)] ?: continue
            for (i in list) if (text.startsWith(key(items[i]), p)) found += i
        }
        return found.map { items[it] }
    }
}
