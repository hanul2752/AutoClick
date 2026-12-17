package com.hanul.autocall

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 행정구역 한 칸 (시군 → 구 → 동·읍·면 → 리).
 * token은 규칙 칸에 넣는 글자: 다른 지역 같은 이름과 헷갈리지 않게 윗단계 이름을 붙인다.
 */
class Region(val name: String, val token: String, val parent: Region?) {
    val children = mutableListOf<Region>()

    /** 화면에 보일 전체 이름 (청주시 청원구 내수읍 내수리). */
    val fullName: String get() = generateSequence(this) { it.parent }.toList().reversed().joinToString(" ") { it.name }
}

/** assets/regions.tsv(법정동 기준)를 읽어 나무 모양으로 만든다. */
object Regions {
    @Volatile private var roots: List<Region>? = null

    fun roots(context: Context): List<Region> {
        roots?.let { return it }
        synchronized(this) {
            roots?.let { return it }
            val lines = runCatching {
                context.assets.open("regions.tsv").bufferedReader().readLines()
            }.getOrDefault(emptyList())
            return build(lines).also { roots = it; index = null; fullIndex = null; found.clear() }
        }
    }

    /** 시·군 → 구 → 읍까지만 남긴 나무 (면·동·리는 뺀다). 칸 글자는 그대로. */
    fun eupTree(full: List<Region>): List<Region> = full.map { s ->
        val s2 = Region(s.name, s.token, null)
        for (c in s.children) {
            when {
                c.name.endsWith("구") -> {
                    val g = Region(c.name, c.token, s2)
                    c.children.filter { it.name.endsWith("읍") }.forEach { g.children += Region(it.name, it.token, g) }
                    s2.children += g
                }
                c.name.endsWith("읍") -> s2.children += Region(c.name, c.token, s2)
            }
        }
        s2
    }

    /** [find] 결과 기억 (귀환모드 판정이 콜마다 같은 글자를 나무 전체에서 다시 찾지 않게). 값이 null이면 못 찾음. */
    private val found = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<Region>>()

    fun findCached(roots: List<Region>, word: String): Region? =
        found.getOrPut(word) { java.util.Optional.ofNullable(find(roots, word)) }.orElse(null)

    /** 테스트용: 지역 자료를 직접 넣는다. */
    fun use(list: List<Region>) { roots = list; index = null; fullIndex = null; found.clear() }

    /** 이미 읽어 둔 지역 자료 (없으면 null). */
    fun loaded(): List<Region>? = roots

    private val CHEONGJU = listOf("청주시", "진천군", "음성군", "증평군")
    @Volatile private var index: Map<String, List<Region>>? = null

    private fun index(all: List<Region>): Map<String, List<Region>> {
        index?.let { return it }
        val m = HashMap<String, MutableList<Region>>()
        fun walk(r: Region) { m.getOrPut(Text.norm(r.name)) { mutableListOf() } += r; r.children.forEach { walk(it) } }
        all.forEach { s -> s.children.forEach { walk(it) } }
        return m.also { index = it }
    }

    /** 이름이 [name]인 지역들 (시·군 아래 단계: 구·동·읍·면·리). 지역 자료를 아직 안 읽었으면 빈 목록. */
    fun named(name: String): List<Region> {
        val all = roots ?: return emptyList()
        return index(all)[Text.norm(name)].orEmpty()
    }

    @Volatile private var fullIndex: Map<String, Region>? = null

    /** 전체 이름(청주시 흥덕구 봉명동) → 지역. */
    fun byFullName(full: String): Region? {
        val all = roots ?: return null
        val m = fullIndex ?: HashMap<String, Region>().also { m ->
            fun walk(r: Region) { m.putIfAbsent(Text.norm(r.fullName), r); r.children.forEach { walk(it) } }
            all.forEach { walk(it) }
            fullIndex = m
        }
        return m[Text.norm(full)]
    }

    private val ROAD_NO = Regex("""([가-힣0-9]+(?:로|길))\s*(\d+)""")
    private val SPLIT = Regex("""[\s,()\[\]/·]+""")

    /**
     * 도착지가 가리키는 가장 아래 지역 (리 > 읍·면·동 > 구 > 시·군). 못 찾으면 null.
     * 도착지 글자 + 주소표(도로명+번호, 건물 이름)로 찾은 동을 함께 보고, 윗단계 이름이 많이 보이는 후보를 고른다.
     * 같은 이름이 여럿이고 윗단계로도 못 가리면 청주권 것.
     */
    fun place(context: Context?, dest: String): Region? {
        val all = (if (context != null) roots(context) else roots) ?: return null
        if (dest.isBlank()) return null
        var full = dest
        if (context != null) {
            val w = ROAD_NO.find(dest)?.let { m -> AddressBook.where(context, dest, m.groupValues[1], m.groupValues[2].toInt()) }
                ?: AddressBook.whereByName(context, dest)
            if (w != null) full = "$dest ${w.first} ${w.second}"
        }
        val n = Text.norm(full)
        val words = full.split(SPLIT).map { Text.norm(it) }.filter { it.isNotEmpty() }.toSet()
        val idx = index(all)
        val cands = mutableListOf<Region>()
        for ((k, rs) in idx) {
            if (k.length < 2) continue
            if (if (k.length == 2) k in words else n.contains(k)) cands += rs
        }
        for (s in all) {
            val bare = s.name.dropLast(1)
            if (n.contains(Text.norm(s.name)) || (bare.length >= 2 && words.any { it.startsWith(bare) })) cands += s
        }
        if (cands.isEmpty()) return null
        fun chain(r: Region) = generateSequence(r.parent) { it.parent }.toList()
        fun score(r: Region) = chain(r).count { a -> n.contains(Text.norm(a.name)) || (a.parent == null && n.contains(Text.norm(a.name.dropLast(1)))) }
        fun depth(r: Region) = chain(r).size
        val best = cands.distinct().groupBy { score(it) }.maxBy { it.key }.value
        val deep = best.groupBy { depth(it) }.maxBy { it.key }.value
        if (deep.size == 1) return deep[0]
        val home = deep.filter { (chain(it).lastOrNull() ?: it).name in CHEONGJU }
        return home.singleOrNull()
    }

    /** 시·군·구 단위: 구가 있는 시는 구, 아니면 시·군. */
    private fun unit(r: Region): Region {
        val chain = generateSequence(r) { it.parent }.toList().reversed()
        return if (chain.size >= 2 && chain[1].name.endsWith("구")) chain[1] else chain[0]
    }

    /** 도착지 글자에 그 시·군·구가 보이는지. 구는 '청주 문화동'처럼 시만 보이고 다른 구가 없어도 본다. */
    private fun shown(dest: String, u: Region): Boolean {
        if (Text.containsAny(dest, listOf(u.name)) != null) return true
        val si = u.parent ?: return false
        return Text.containsAny(dest, listOf(si.name)) != null && si.children.none { Text.containsAny(dest, listOf(it.name)) != null }
    }

    /**
     * 이름이 같은 지역(문화동: 청주 상당구·천안 동남구·충주)이 여러 시·군·구에 있으면 시·군·구까지 맞아야 그 지역.
     * 윗단계 이름이 붙은 글자(상당구 문화동)는 이미 구분되므로 그대로 둔다.
     * 이름만 쓴 글자는 [area](규칙의 기준 지역), 없으면 청주권(청주·진천·음성·증평) 것을 뜻한 것으로 본다.
     * 도착지에 시·군·구가 안 보이면 확인할 수 없어서 그대로 둔다.
     */
    fun sameArea(dest: String, word: String, area: String = ""): Boolean {
        val all = roots ?: return true
        val w = word.trim()
        if (w.isEmpty() || w.any { it.isWhitespace() }) return true
        val cands = index(all)[Text.norm(w)] ?: return true
        val units = cands.map { unit(it) }.distinct()
        if (units.size <= 1) return true
        val a = Text.key(area)
        var mine = if (a.isEmpty()) emptyList() else units.filter { u ->
            generateSequence(u) { it.parent }.any { Text.key(it.token) == a || Text.key(it.name) == a }
        }
        if (mine.isEmpty()) mine = units.filter { generateSequence(it) { p -> p.parent }.last().name in CHEONGJU }
        if (mine.isEmpty()) mine = units
        if (mine.any { shown(dest, it) }) return true
        val every = all.flatMap { s -> listOf(s) + s.children.filter { it.name.endsWith("구") } }
        return every.none { Text.containsAny(dest, listOf(it.name)) != null }
    }

    /** 한 줄: 시군 \t 구 \t 읍면동 \t 리 (구·리는 비어 있을 수 있음). '#'로 시작하면 설명. */
    fun build(lines: List<String>): List<Region> {
        val top = LinkedHashMap<String, Region>()
        fun child(p: Region, name: String, token: String): Region =
            p.children.firstOrNull { it.name == name } ?: Region(name, token, p).also { p.children += it }
        for (line in lines) {
            if (line.isBlank() || line.startsWith("#")) continue
            val f = line.split('\t')
            if (f.size < 3) continue
            val si = f[0]
            val gu = f[1]
            val emd = f[2]
            val ri = f.getOrNull(3).orEmpty()
            val s = top.getOrPut(si) { Region(si, si, null) }
            // 청주시는 구 밑에 동·읍·면, 군은 바로 읍·면.
            val g = if (gu.isNotEmpty()) child(s, gu, gu) else s
            val prefix = if (gu.isNotEmpty()) gu else si
            val e = child(g, emd, "$prefix $emd")
            if (ri.isNotEmpty()) child(e, ri, "$prefix $emd $ri")
        }
        val collator = java.text.Collator.getInstance(java.util.Locale.KOREAN)
        fun sort(r: Region) {
            r.children.sortWith { a, b -> collator.compare(a.name, b.name) }
            r.children.forEach { sort(it) }
        }
        top.values.forEach { sort(it) }
        // 청주권 먼저, 그다음 충북·세종·충남.
        val order = listOf("청주시", "진천군", "음성군", "증평군",
            "충주시", "제천시", "보은군", "옥천군", "영동군", "괴산군", "단양군", "세종시",
            "천안시", "공주시", "보령시", "아산시", "서산시", "논산시", "계룡시", "당진시",
            "금산군", "부여군", "서천군", "청양군", "홍성군", "예산군", "태안군")
        return top.values.sortedBy { order.indexOf(it.name).let { i -> if (i < 0) 99 else i } }
    }

    /** 글자 하나를 지역으로: 칸 글자(token)가 같거나, 이름이 같은 지역이 하나뿐이면 그것. */
    fun find(roots: List<Region>, word: String): Region? {
        val all = mutableListOf<Region>()
        fun walk(r: Region) { all += r; r.children.forEach { walk(it) } }
        roots.forEach { walk(it) }
        val siGun = Regex("^([가-힣]{2})(시|군)$")
        fun bare(s: String) = siGun.replace(s, "$1")
        val w = bare(Text.norm(word))
        if (w.isEmpty()) return null
        all.firstOrNull { bare(Text.norm(it.token)) == w }?.let { return it }
        // '오창읍양청리'처럼 아랫부분만 쓴 글자: 전체 이름 끝이 같은 지역이 하나뿐이면 그것
        return all.filter { bare(Text.norm(it.fullName)).endsWith(w) || bare(Text.norm(it.name)) == w }
            .let { list -> list.filter { r -> list.none { it !== r && generateSequence(it.parent) { p -> p.parent }.any { p -> p === r } } } }
            .singleOrNull()
    }

    /**
     * '빼고 잡을 곳'을 없애고 지역 목록만 남긴다: [places]에서 [except] 지역을 뺀 나머지를 가장 윗단계 이름으로.
     * 지역이 아닌 글자(혁신도시 등)는 except에서 버리고, places에서는 그대로 둔다. 다 빠지면 null.
     */
    fun subtract(roots: List<Region>, places: List<String>, except: List<String>): List<String>? {
        val outs = except.mapNotNull { find(roots, it) }
        if (outs.isEmpty()) return places
        val sel = HashSet<Region>()
        fun add(r: Region) { sel += r; r.children.forEach { add(it) } }
        fun remove(r: Region) { sel -= r; r.children.forEach { remove(it) } }
        val keep = mutableListOf<String>()
        for (w in places) find(roots, w)?.let { add(it) } ?: keep.add(w)
        outs.forEach { remove(it) }
        // 윗단계는 안이 다 남아 있을 때만
        fun fix(r: Region) {
            r.children.forEach { fix(it) }
            if (r.children.isNotEmpty() && r in sel && !r.children.all { it in sel }) sel -= r
        }
        roots.forEach { fix(it) }
        val out = mutableListOf<String>()
        fun emit(r: Region) { if (r in sel) out += r.token else r.children.forEach { emit(it) } }
        roots.forEach { emit(it) }
        return (keep + out).ifEmpty { null }
    }

    /** 글자들이 가리키는 지역과 그 안 전부. 지역이 아닌 글자는 버린다. */
    fun select(roots: List<Region>, words: List<String>): MutableSet<Region> {
        val sel = HashSet<Region>()
        fun add(r: Region) { sel += r; r.children.forEach { add(it) } }
        words.forEach { w -> find(roots, w)?.let { add(it) } }
        return sel
    }

    /** 고른 지역을 칸 글자로: 안이 다 골라진 가장 윗단계만. */
    fun top(roots: List<Region>, sel: Set<Region>): List<Region> {
        val s = HashSet(sel)
        fun fix(r: Region) {
            r.children.forEach { fix(it) }
            if (r.children.isNotEmpty()) { if (r.children.all { it in s }) s += r else s -= r }
        }
        roots.forEach { fix(it) }
        val out = mutableListOf<Region>()
        fun emit(r: Region) { if (r in s) out += r else r.children.forEach { emit(it) } }
        roots.forEach { emit(it) }
        return out
    }

    /** 기준 지역으로 고를 수 있는 곳: 청주시의 구들과 군들. */
    fun areas(roots: List<Region>): List<Region> = roots.flatMap { r -> if (r.children.any { it.name.endsWith("구") }) r.children else listOf(r) }

    /** 지역 하나가 속한 기준 지역. */
    fun areaOf(areas: List<Region>, r: Region): Region? = generateSequence(r) { it.parent }.firstOrNull { it in areas }

    /** 글자들이 모두 한 기준 지역 안이면 그 지역. 없거나 여러 곳에 걸치면 null. */
    fun commonArea(roots: List<Region>, words: List<String>): Region? {
        val areas = areas(roots)
        val found = words.mapNotNull { find(roots, it) }.map { areaOf(areas, it) }.distinct()
        return found.singleOrNull()
    }

    fun all(context: Context): List<Region> {
        val out = mutableListOf<Region>()
        fun walk(r: Region) { out += r; r.children.forEach { walk(it) } }
        roots(context).forEach { walk(it) }
        return out
    }
}
