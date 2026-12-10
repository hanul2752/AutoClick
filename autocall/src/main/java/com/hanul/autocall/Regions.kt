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
            return build(lines).also { roots = it; index = null; fullIndex = null }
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

    /** 테스트용: 지역 자료를 직접 넣는다. */
    fun use(list: List<Region>) { roots = list; index = null; fullIndex = null }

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

/**
 * 지역 고르기 창: 시군 → 구 → 동·읍·면 → 리를 눌러 들어가며 동그라미로 고른다.
 * 고른 지역은 위에 칩으로 보이고, '완료'를 누르면 규칙 칸 글자로 돌려준다.
 * [current]는 규칙 칸에 이미 있던 글자(쉼표로 나눈 것). 지역이 아닌 글자(예: 혁신도시)는 그대로 둔다.
 * [locked]는 공통 '콜 선택 제외지역': 미리 체크된 채 풀 수 없고, 규칙 칸에는 넣지 않는다.
 */
class RegionPicker(
    private val context: Context,
    title: String,
    current: List<String>,
    private val onDone: (List<String>) -> Unit,
    lockedWords: List<String> = emptyList(),
    /** 기준 지역: 주면 그 안만 보이고 그 위로는 못 올라간다. */
    private val scope: Region? = null,
    /** 시·군·구·읍까지만 보이기 (면·동·리 없음). 윗단계는 직접 눌렀을 때만 고른다. */
    private val eupOnly: Boolean = false,
    /** 다른 지역 나무 (전국: [Korea]). 주면 그것으로 고른다. */
    private val tree: List<Region>? = null,
) {
    private val roots = tree ?: Regions.roots(context).let { if (eupOnly) Regions.eupTree(it) else it }
    private val byToken = run {
        val out = mutableListOf<Region>()
        fun walk(r: Region) { out += r; r.children.forEach { walk(it) } }
        roots.forEach { walk(it) }
        out.associateBy { Text.norm(it.token) }
    }
    private val selected = LinkedHashSet<Region>()
    private val locked = HashSet<Region>()
    private val others = mutableListOf<String>()
    private var at: Region? = scope

    private val dialog = Dialog(context, android.R.style.Theme_Material_Light_NoActionBar)
    private val crumb = context.label("", 13f, Palette.TEXT2, MEDIUM)
    private val chips = context.hbox(6)
    private val chipScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        addView(chips)
    }
    private val list = context.vbox()
    private val listScroll = ScrollView(context).apply { addView(list, FrameLayout.LayoutParams(MATCH, WRAP)) }
    private val done = context.pillButton("완료", Palette.ACCENT, Palette.CARD, heightDp = 48) { finish() }
    private val back: TextView

    init {
        fun lockAll(r: Region) { locked += r; selected += r; r.children.forEach { lockAll(it) } }
        for (w in lockedWords) byToken[Text.norm(w)]?.let { lockAll(it) }
        for (w in current) {
            val r = byToken[Text.norm(w)]
            if (r != null) setAll(r, true) else others += w
        }
        val c = context
        back = c.label("‹", 30f, Palette.TEXT, BOLD).apply {
            gravity = Gravity.CENTER
            isClickable = true
            background = pressable(oval(0))
            setOnClickListener { up() }
        }
        val head = c.hbox(8).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(back, lp(c.dp(44), c.dp(44)))
            addView(c.vbox().apply {
                addView(c.label(title, 18f, Palette.TEXT, HEAVY))
                addView(crumb)
            }, lp(0, WRAP, 1f))
        }
        val bottom = c.hbox(8).apply {
            addView(c.pillButton("취소", Palette.SOFT, Palette.TEXT, heightDp = 48) { dialog.dismiss() }, lp(0, c.dp(48), 1f))
            addView(done, lp(0, c.dp(48), 2f))
        }
        val root = c.vbox(10).apply {
            setBackgroundColor(Palette.BG)
            setPadding(c.dp(12), c.dp(12), c.dp(16), c.dp(16))
            addView(head, lp(MATCH, WRAP))
            addView(chipScroll, lp(MATCH, WRAP))
            addView(listScroll, lp(MATCH, 0, 1f))
            addView(c.label("동그라미를 누르면 고르고, 다시 누르면 빠집니다. 위 단계를 고르면 그 안이 모두 들어가고, 안에서 하나를 누르면 그것만 빠집니다. –는 일부만 고른 곳입니다. 이름을 누르면 안으로 들어갑니다.", 12f, Palette.TEXT2)
                .apply { setPadding(c.dp(4), 0, c.dp(4), 0) })
            addView(bottom, lp(MATCH, WRAP))
        }
        dialog.setContentView(root)
        dialog.setOnKeyListener { _, keyCode, e ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && e.action == android.view.KeyEvent.ACTION_UP && at != null && at != scope) {
                up(); true
            } else false
        }
        dialog.window?.let { w ->
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            w.decorView.setOnApplyWindowInsetsListener { v, insets ->
                @Suppress("DEPRECATION")
                root.setPadding(c.dp(12), c.dp(12) + insets.systemWindowInsetTop, c.dp(16), c.dp(16) + insets.systemWindowInsetBottom)
                v.onApplyWindowInsets(insets)
            }
        }
    }

    fun show() {
        if (roots.isEmpty()) {
            android.widget.Toast.makeText(context, "지역 자료를 읽지 못했습니다", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        render()
        dialog.show()
    }

    private fun up() {
        if (at == scope) return
        at = at?.parent
        render()
        listScroll.scrollTo(0, 0)
    }

    private fun finish() {
        // 윗단계를 골랐으면 그 안의 것은 빼서 짧게 둔다.
        onDone(others + picked().map { it.token })
        dialog.dismiss()
    }

    /** r와 그 안을 모두 고르거나 모두 뺀다. */
    private fun setAll(r: Region, on: Boolean) {
        if (on) selected += r else if (r !in locked) selected -= r
        r.children.forEach { setAll(it, on) }
    }

    /** 누를 때: 고른 상태면 그것(과 그 안)만 빼고, 아니면 그것(과 그 안)을 모두 고른다. 윗단계는 안이 다 골라졌을 때만 '고름'. */
    private fun toggle(r: Region) {
        if (r in locked) return
        setAll(r, r !in selected)
        var p = r.parent
        while (p != null) {
            if (p.children.all { it in selected } && !eupOnly) selected += p else if (p.children.any { it !in selected }) selected -= p
            p = p.parent
        }
    }

    /** 일부만 골랐는지 (안에 고른 것이 있지만 전체는 아님). */
    private fun partial(r: Region): Boolean = r !in selected && r.children.any { it in selected || partial(it) }

    private fun Region.anyLocked(): Boolean = children.any { it in locked || it.anyLocked() }

    private fun countInside(r: Region): Int = r.children.sumOf { (if (it in selected) 1 else 0) + countInside(it) }

    /** 규칙 칸에 넣을 지역: 다 골라진 가장 윗단계만, 일부만 골라졌으면 그 안에서 다시 찾는다. */
    private fun picked(): List<Region> {
        val out = mutableListOf<Region>()
        fun emit(r: Region) {
            if (r in locked) return
            if (r in selected && !r.anyLocked()) out += r else r.children.forEach { emit(it) }
        }
        roots.forEach { emit(it) }
        return out
    }

    private fun render() {
        val c = context
        val here = at
        back.visibility = if (here == null || here == scope) View.INVISIBLE else View.VISIBLE
        crumb.text = here?.fullName ?: if (tree != null) "전국" else "충북·세종·충남"
        // 칩
        chips.removeAllViews()
        val keep = picked()
        chipScroll.visibility = if (keep.isEmpty() && others.isEmpty()) View.GONE else View.VISIBLE
        (others.map { it to null as Region? } + keep.map { it.token to it }).forEach { (text, r) ->
            chips.addView(c.label("${if (tree != null) Korea.short(text) else text}  ✕", 13f, Palette.ACCENT, BOLD).apply {
                background = roundRect(Palette.ACCENT_SOFT, c.dp(16).toFloat())
                setPadding(c.dp(12), c.dp(7), c.dp(12), c.dp(7))
                isClickable = true
                setOnClickListener {
                    if (r != null) toggle(r) else others.remove(text)
                    render()
                }
            })
        }
        (done.getChildAt(done.childCount - 1) as TextView).text = "완료 (${keep.size + others.size})"
        // 목록
        list.removeAllViews()
        val items = here?.children ?: roots
        val card = c.vbox().apply { background = roundRect(Palette.CARD, c.dp(20).toFloat()) }
        if (here != null && here.children.isNotEmpty()) {
            card.addView(row(here, whole = true))
            card.addView(View(c).apply { setBackgroundColor(Palette.LINE) }, lp(MATCH, 1))
        }
        items.forEachIndexed { i, r ->
            if (i > 0) card.addView(View(c).apply { setBackgroundColor(Palette.LINE) }, lp(MATCH, 1).apply { leftMargin = c.dp(56) })
            card.addView(row(r, whole = false))
        }
        list.addView(card, lp(MATCH, WRAP))
    }

    /** 한 줄: 왼쪽 동그라미(고르기) + 이름(들어가기). whole=true는 '○○ 전체' 줄. */
    private fun row(r: Region, whole: Boolean): View {
        val c = context
        val on = r in selected
        val lock = r in locked
        val some = !on && partial(r)
        val dot = c.label(if (on) "✓" else if (some) "–" else "", 15f, if (on) Palette.CARD else Palette.ACCENT, HEAVY).apply {
            gravity = Gravity.CENTER
            background = when {
                lock -> oval(Palette.TEXT2)
                on -> oval(Palette.ACCENT)
                some -> oval(Palette.CARD, c.dp(2), Palette.ACCENT)
                else -> oval(0, c.dp(2), Palette.LINE)
            }
        }
        val dotBox = FrameLayout(c).apply {
            isClickable = true
            background = pressable(oval(0))
            addView(dot, FrameLayout.LayoutParams(c.dp(26), c.dp(26), Gravity.CENTER))
            setOnClickListener {
                toggle(r)
                render()
            }
        }
        val hasKids = !whole && r.children.isNotEmpty()
        val n = if (hasKids) countInside(r) else 0
        val texts = c.vbox().apply {
            addView(c.label(if (whole) "${r.name} 전체" else r.name, 16f, Palette.TEXT, if (whole) HEAVY else BOLD))
            val sub = when {
                lock -> "공통 콜 선택 제외지역"
                hasKids && on -> "${r.children.size}곳 · 전체 고름"
                hasKids && n > 0 -> "${r.children.size}곳 · 일부 고름"
                hasKids -> "${r.children.size}곳"
                else -> ""
            }
            if (sub.isNotEmpty()) addView(c.label(sub, 12f, if (n > 0) Palette.ACCENT else Palette.TEXT2))
        }
        return c.hbox(4).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = c.dp(56)
            setPadding(c.dp(6), c.dp(4), c.dp(12), c.dp(4))
            addView(dotBox, lp(c.dp(48), c.dp(48)))
            addView(texts, lp(0, WRAP, 1f))
            if (hasKids) addView(c.label("›", 24f, Palette.TEXT2, BOLD))
            isClickable = true
            background = pressable(roundRect(0, 0f))
            setOnClickListener {
                if (lock && !hasKids) {
                    android.widget.Toast.makeText(c, "공통 콜 선택 제외지역입니다 (기본설정에서 바꿀 수 있습니다)", android.widget.Toast.LENGTH_SHORT).show()
                } else if (hasKids) {
                    at = r
                    render()
                    listScroll.scrollTo(0, 0)
                } else {
                    toggle(r)
                    render()
                }
            }
        }
    }
}
