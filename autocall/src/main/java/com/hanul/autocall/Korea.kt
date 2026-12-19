package com.hanul.autocall

import android.content.Context

/**
 * 전국 지역 나무 (시도 → 시·군·구 → 일반구 → 읍). assets/korea.tsv.
 * 운행 제외 지역·비선호지역을 도·시·군·구·읍 단위로 고르고, 도착지가 그 안인지 본다.
 * 칸 글자(token)는 전체 이름: '전라남도', '충청북도 청주시 청원구 오창읍'.
 */
object Korea {
    @Volatile private var roots: List<Region>? = null
    @Volatile private var index: Map<String, List<Region>>? = null

    /** 시도 줄임말. */
    private val SIDO = mapOf(
        "서울특별시" to listOf("서울시", "서울"),
        "부산광역시" to listOf("부산시", "부산"),
        "대구광역시" to listOf("대구시", "대구"),
        "인천광역시" to listOf("인천시", "인천"),
        "광주광역시" to listOf("광주"),
        "대전광역시" to listOf("대전시", "대전"),
        "울산광역시" to listOf("울산시", "울산"),
        "세종특별자치시" to listOf("세종시", "세종"),
        "경기도" to listOf("경기"),
        "강원특별자치도" to listOf("강원도", "강원"),
        "충청북도" to listOf("충북"),
        "충청남도" to listOf("충남"),
        "전북특별자치도" to listOf("전라북도", "전북"),
        "전라남도" to listOf("전남"),
        "경상북도" to listOf("경북"),
        "경상남도" to listOf("경남"),
        "제주특별자치도" to listOf("제주도", "제주"),
    )

    /** 같은 이름이 여럿이면 가까운 곳(청주권 → 충북·세종·충남)으로 본다. */
    private val NEAR = listOf("청주시", "진천군", "음성군", "증평군")
    private val HOME = listOf("충청북도", "세종특별자치시", "충청남도")

    fun roots(context: Context?): List<Region> {
        roots?.let { return it }
        if (context == null) return emptyList()
        synchronized(this) {
            roots?.let { return it }
            val lines = runCatching { context.assets.open("korea.tsv").bufferedReader().readLines() }.getOrDefault(emptyList())
            return build(lines).also { use(it) }
        }
    }

    /** 테스트용: 자료를 직접 넣는다. */
    fun use(list: List<Region>) { roots = list; index = null; detail = null; shallowTokens = null }

    fun loaded(): List<Region>? = roots

    /** 한 줄: 시도 \t 시군구 \t 일반구 \t 읍 (뒤 칸은 비어 있을 수 있음). 시도와 시군구가 같으면(세종) 한 단계로. */
    fun build(lines: List<String>): List<Region> {
        val top = LinkedHashMap<String, Region>()
        fun child(p: Region, name: String): Region =
            p.children.firstOrNull { it.name == name } ?: Region(name, "${p.token} $name", p).also { p.children += it }
        for (line in lines) {
            if (line.isBlank() || line.startsWith("#")) continue
            val f = line.split('\t')
            val sd = f[0].trim()
            if (sd.isEmpty()) continue
            var r = top.getOrPut(sd) { Region(sd, sd, null) }
            val si = f.getOrNull(1).orEmpty().trim()
            if (si.isNotEmpty() && si != sd) r = child(r, si)
            val gu = f.getOrNull(2).orEmpty().trim()
            if (gu.isNotEmpty()) r = child(r, gu)
            val eup = f.getOrNull(3).orEmpty().trim()
            if (eup.isNotEmpty()) child(r, eup)
        }
        return top.values.toList()
    }

    private fun all(list: List<Region>): List<Region> {
        val out = mutableListOf<Region>()
        fun walk(r: Region) { out += r; r.children.forEach { walk(it) } }
        list.forEach { walk(it) }
        return out
    }

    /** 이름 → 지역. 시·군은 '청주'처럼 '시·군'을 뗀 이름도, 시도는 줄임말도 (뗀 이름은 [Key.bare]). */
    private class Key(val r: Region, val bare: Boolean)

    private val keyIndex = HashMap<List<Region>, Map<String, List<Key>>>()

    private fun keys(list: List<Region>): Map<String, List<Key>> = synchronized(keyIndex) {
        keyIndex.getOrPut(list) {
            val m = HashMap<String, MutableList<Key>>()
            fun add(k: String, r: Region, bare: Boolean) { if (k.length >= 2) m.getOrPut(k) { mutableListOf() } += Key(r, bare) }
            for (r in all(list)) {
                add(r.name, r, false)
                if (r.parent == null) SIDO[r.name]?.forEach { add(it, r, true) }
                else if (r.parent.parent == null && (r.name.endsWith("시") || r.name.endsWith("군")) && r.name.length >= 3) add(r.name.dropLast(1), r, true)
            }
            m
        }
    }

    private val SPLIT = Regex("""[\s,()\[\]/·]+""")
    /** 시·군·구 뒤에 붙어 있을 수 있는 동·읍·면·리 이름. */
    private val TAIL = Regex("""^[가-힣0-9.]+(동|리|가|면|읍)$""")

    /** 낱말 하나를 지역 이름들로 나눈다 ('청주시흥덕구' → 청주시, 흥덕구). 끝에 동·면·리가 붙어도 된다. 지역 이름이 아니면 null. */
    private fun segment(t: String, m: Map<String, List<Key>>): List<String>? {
        if (t.isEmpty()) return emptyList()
        for (len in minOf(t.length, 8) downTo 2) {
            val k = t.substring(0, len)
            if (k !in m) continue
            val rest = t.substring(len)
            val tail = segment(rest, m) ?: if (TAIL.matches(rest)) emptyList() else null
            if (tail != null) return listOf(k) + tail
        }
        return null
    }

    /**
     * [segment]가 못 나눈 낱말: 지역 이름 뒤에 아파트·건물 이름이 띄어쓰기 없이 붙은 경우
     * ('오송읍오송역서한이다음노블리스아파트' → 오송읍). 뒤에 붙은 글자는 '시·군·구·읍' 같은 온이름 뒤에서만 버린다
     * ('청주대학교'의 '청주'처럼 뗀 이름은 아님).
     */
    private fun loose(t: String, m: Map<String, List<Key>>): List<String>? {
        for (len in minOf(t.length, 8) downTo 2) {
            val k = t.substring(0, len)
            val ks = m[k] ?: continue
            val rest = t.substring(len)
            val tail = segment(rest, m) ?: if (TAIL.matches(rest)) emptyList() else loose(rest, m)
                ?: if (ks.any { !it.bare }) emptyList() else null
            if (tail != null) return listOf(k) + tail
        }
        return null
    }

    /** 낱말 안의 동·읍·면·리 이름 후보 (뒤에 다른 글자가 붙어 있어도). '가경동아파트' → 가경동. */
    private fun dongPrefixes(word: String): List<String> =
        (2..word.length).map { word.substring(0, it) }.filter { it.last() in "동읍면리가" }.reversed()

    private fun isUnder(r: Region, p: Region) = generateSequence(r) { it.parent }.any { it === p }

    /**
     * 도착지 글자가 가리키는 가장 아래 지역(시도·시군구·일반구·읍). 같은 이름이 여럿이라 못 정하면 후보 전부.
     * 윗단계 이름(시·군·구)이 있으면 그것으로 같은 이름 지역을 가린다. 지역 이름이 없으면 동·도로명·건물 이름으로
     * 충북·충남·세종 자료에서 찾는다. 아무것도 모르면 빈 목록.
     */
    fun locate(context: Context?, dest: String): List<Region> {
        val list = roots(context)
        if (list.isEmpty()) return emptyList()
        val m = keys(list)
        var cur: List<Region> = emptyList()
        var low = false
        for (word in dest.split(SPLIT)) {
            if (word.isEmpty()) continue
            val parts = segment(word, m) ?: loose(word, m)
            if (parts == null) {
                // 동·면·리 이름이 나오면 그 뒤의 '영동'·'청주' 같은 낱말은 시·군 이름이 아니다.
                if (TAIL.matches(word)) low = true
                continue
            }
            for (k in parts) {
                val ks = m.getValue(k).filter { !(it.bare && low) }
                if (ks.isEmpty()) continue
                val cands = ks.map { it.r }
                val narrowed = if (cur.isEmpty()) cands else cands.filter { c -> cur.any { isUnder(c, it) } }
                if (narrowed.isNotEmpty()) cur = narrowed.distinct()
                if (ks.any { !it.bare && it.r.parent != null && it.r.parent.parent != null }) low = true
            }
        }
        // 시만 알고 그 아래 구·읍이 있는 곳(청주시)이거나 아무것도 모르면 동·도로명·건물 이름으로 더 찾는다.
        if (cur.isEmpty() || cur.all { it.children.isNotEmpty() }) {
            val more = byDong(context, dest, list).filter { r -> cur.isEmpty() || cur.any { isUnder(r, it) } }
            if (more.isNotEmpty()) cur = more
        }
        return near(cur)
    }

    /** 같은 이름 후보가 여럿이면 가까운 곳 먼저 (청주권 → 충북·세종·충남). */
    private fun near(c: List<Region>): List<Region> {
        if (c.size <= 1) return c
        fun chain(r: Region) = generateSequence(r) { it.parent }.toList()
        c.filter { r -> chain(r).any { it.name in NEAR && it.parent?.name == "충청북도" } }.takeIf { it.isNotEmpty() }?.let { return it }
        c.filter { r -> chain(r).last().name in HOME }.takeIf { it.isNotEmpty() }?.let { return it }
        return c
    }

    private val DONG = Regex("""[가-힣0-9.]+(동|읍|면|리|가)(?![가-힣])""")
    private val ROAD = Regex("""([가-힣0-9]+(?:로|길))\s*(\d+)""")

    /** 충북·충남·세종 자료(동·도로명·건물 이름)로 찾은 지역. */
    private fun byDong(context: Context?, dest: String, list: List<Region>): List<Region> {
        // 동·읍·면·리 이름 → 충청 지역 자료
        if (context != null) Regions.roots(context)
        for (d in DONG.findAll(dest).map { it.value }) {
            val found = Regions.named(d).mapNotNull { fromChungcheong(list, it) }.distinct()
            if (found.isNotEmpty()) return found
        }
        // 동 이름 뒤에 건물 이름이 붙은 경우 ('가경동아파트')
        for (w in dest.split(SPLIT)) for (d in dongPrefixes(w)) {
            val found = Regions.named(d).mapNotNull { fromChungcheong(list, it) }.distinct()
            if (found.isNotEmpty()) return found
        }
        // 도로명+건물번호, 건물 이름 → (시군구, 동)
        val w = if (context == null) null else
            ROAD.find(dest)?.let { r -> AddressBook.where(context, dest, r.groupValues[1], r.groupValues[2].toInt()) }
                ?: AddressBook.whereByName(context, dest)
        return listOfNotNull(w?.let { fromSigungu(list, it.first, it.second) })
    }

    /** '청주시상당구'·'괴산군' + '칠성면 두천리' → 전국 나무의 지역. */
    private fun fromSigungu(list: List<Region>, sigungu: String, dong: String): Region? {
        val sg = sigungu.replace(" ", "")
        val unit = all(list.filter { it.name in HOME }).firstOrNull { r ->
            r.parent != null && generateSequence(r) { it.parent }.toList().reversed().drop(1).joinToString("") { it.name } == sg
        } ?: return null
        val eup = dong.split(' ').firstOrNull { it.endsWith("읍") }
        return eup?.let { e -> unit.children.firstOrNull { it.name == e } } ?: unit
    }

    /** 충청 지역 자료의 지역(시군 → 구 → 읍면동 → 리) → 전국 나무의 지역 (읍까지). */
    private fun fromChungcheong(list: List<Region>, r: Region): Region? {
        val chain = generateSequence(r) { it.parent }.toList().reversed().map { it.name }
        val si = if (chain[0] == "세종시") "세종특별자치시" else chain[0]
        var at = list.filter { it.name in HOME }.firstNotNullOfOrNull { sd ->
            if (sd.name == si) sd else sd.children.firstOrNull { it.name == si }
        } ?: return null
        for (n in chain.drop(1)) at = at.children.firstOrNull { it.name == n } ?: break
        return at
    }

    /** 이름(시도·줄임말·시군구·'청주'처럼 시·군을 뗀 이름)이 가리키는 지역들. 같은 이름이 여럿이면 여럿. */
    fun named(context: Context?, word: String): List<Region> {
        val list = roots(context)
        if (list.isEmpty()) return emptyList()
        return keys(list)[word.trim()]?.map { it.r }?.distinct().orEmpty()
    }

    /** 지역 [r]이 칸 글자 [token]의 지역 안인지. */
    fun inside(r: Region, token: String): Boolean {
        val t = token.trim()
        return generateSequence(r) { it.parent }.any { it.token == t }
    }

    /**
     * 도착지가 [tokens] 지역 중 하나 안이면 그 칸 글자. 후보가 여럿이면 모두 안일 때만.
     * 도착지를 모르거나 더 넓게만 알면(시만 알고 고른 곳은 구) null.
     */
    fun match(context: Context?, dest: String, tokens: List<String>): String? {
        if (tokens.isEmpty() || dest.isBlank()) return null
        val (wide, deep) = tokens.partition { shallow(it) }
        deepMatch(context, dest, deep)?.let { return it }
        if (wide.isEmpty()) return null
        return wideMatch(context, dest, wide)
    }

    private fun wideMatch(context: Context?, dest: String, tokens: List<String>): String? {
        val c = locate(context, dest)
        if (c.isEmpty()) return null
        val hits = c.map { r -> tokens.firstOrNull { inside(r, it) } }
        return if (hits.all { it != null }) hits.first() else null
    }

    // region 동·리까지 (충청)

    @Volatile private var detail: List<Region>? = null
    @Volatile private var shallowTokens: Set<String>? = null

    /**
     * 체크 목록용 나무: 전국(읍까지) + 충북·충남·세종은 동·면·리까지 (assets/regions.tsv).
     * 칸 글자는 그대로 전체 이름 ('충청북도 청주시 흥덕구 봉명동', '충청북도 청주시 흥덕구 오송읍 봉산리').
     */
    fun detailed(context: Context?): List<Region> {
        detail?.let { return it }
        val base = roots(context)
        val reg = (if (context != null) Regions.roots(context) else Regions.loaded()) ?: emptyList()
        if (base.isEmpty()) return base
        fun copy(r: Region, p: Region?): Region = Region(r.name, r.token, p).also { n -> r.children.forEach { n.children += copy(it, n) } }
        val out = base.map { copy(it, null) }
        val collator = java.text.Collator.getInstance(java.util.Locale.KOREAN)
        fun graft(from: Region, to: Region) {
            var added = false
            for (rc in from.children) {
                val kc = to.children.firstOrNull { it.name == rc.name }
                    ?: Region(rc.name, "${to.token} ${rc.name}", to).also { to.children += it; added = true }
                graft(rc, kc)
            }
            if (added) to.children.sortWith { a, b -> collator.compare(a.name, b.name) }
        }
        for (s in reg) {
            val k = if (s.name == "세종시") out.firstOrNull { it.name == "세종특별자치시" }
            else out.filter { it.name in HOME }.firstNotNullOfOrNull { sd -> sd.children.firstOrNull { it.name == s.name } }
            if (k != null) graft(s, k)
        }
        if (reg.isNotEmpty()) detail = out
        return out
    }

    /** 전국 나무(읍까지)에 있는 칸 글자인지. 아니면 동·면·리 칸 글자. */
    private fun shallow(token: String): Boolean {
        val set = shallowTokens ?: (roots?.let { all(it).map { r -> r.token }.toSet() } ?: return true).also { shallowTokens = it }
        return token.trim() in set
    }

    /** 칸 글자 → 충청 지역 자료(regions.tsv)의 지역. '충청북도 청주시 흥덕구 봉명동' → 청주시 흥덕구 봉명동. */
    fun toRegions(token: String): Region? {
        val p = token.trim().split(' ').filter { it.isNotEmpty() }
        if (p.size < 2) return null
        val rest = if (p[0] == "세종특별자치시") listOf("세종시") + p.drop(1) else p.drop(1)
        return Regions.byFullName(rest.joinToString(" "))
    }

    /** 동·면·리 칸 글자 중 도착지가 든 것 (충청 자료로). */
    private fun deepMatch(context: Context?, dest: String, deep: List<String>): String? {
        if (deep.isEmpty()) return null
        val r = Regions.place(context, dest) ?: return null
        val up = generateSequence(r) { it.parent }.toSet()
        return deep.firstOrNull { t -> toRegions(t)?.let { it in up } == true }
    }

    // endregion

    /** 칸 글자를 보기 좋게: '충청북도 청주시 상당구' → '청주시 상당구' (시도 단위면 그대로). */
    fun short(token: String): String {
        val p = token.trim().split(' ')
        return if (p.size <= 1) token.trim() else p.drop(1).joinToString(" ")
    }
}
