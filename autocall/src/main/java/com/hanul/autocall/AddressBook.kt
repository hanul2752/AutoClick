package com.hanul.autocall

import android.content.Context

/**
 * 도로명 주소 → 동(읍·면·리) 주소표. 앱 안의 assets/roads.tsv를 쓴다 (인터넷 필요 없음).
 * 한 줄: 시군구(비교용) \t 도로명 \t 건물번호 시작 \t 건물번호 끝 \t 동 이름
 * 건물 이름(아파트명 등)은 assets/names.tsv: 시군구 \t 건물 이름(띄어쓰기 없음) \t 동 이름
 */
object AddressBook {
    class Entry(val sigungu: String, val from: Int, val to: Int, val dong: String)

    @Volatile private var table: Map<String, List<Entry>>? = null

    /** 주소표에 든 도로 수. 주소표가 없으면 0. */
    fun size(context: Context): Int = load(context).size

    fun dong(context: Context, dest: String, road: String, number: Int): String? = lookup(load(context), dest, road, number)

    /** 도로명+건물번호로 (시군구, 동). 못 찾거나 애매하면 null. */
    fun where(context: Context, dest: String, road: String, number: Int): Pair<String, String>? = lookupWhere(load(context), dest, road, number)

    fun lookupWhere(table: Map<String, List<Entry>>, dest: String, road: String, number: Int): Pair<String, String>? {
        val list = table[road] ?: return null
        val d = Text.norm(dest)
        val hits = list.filter { number in it.from..it.to }
        val pick = hits.filter { inArea(d, it.sigungu) }.ifEmpty { hits }.distinctBy { it.sigungu to it.dong }
        return pick.singleOrNull()?.let { it.sigungu to it.dong }
    }

    /** 건물 이름으로 (시군구, 동). 못 찾거나 애매하면 null. */
    fun whereByName(context: Context, dest: String): Pair<String, String>? {
        val d = Text.norm(dest)
        val list = loadNames(context)
        // 건물 이름은 아파트만 본다 (선우 12-17).
        val hits = (nameIndex?.within(d) ?: list.filter { d.contains(it.name) }).filter { CellBook.isApartment(d, it.name) }
        if (hits.isEmpty()) return null
        val inArea = hits.filter { inArea(d, it.sigungu) }.ifEmpty { hits }
        val longest = inArea.maxOf { it.name.length }
        return inArea.filter { it.name.length == longest }.distinctBy { it.sigungu to it.dong }.singleOrNull()?.let { it.sigungu to it.dong }
    }

    fun lookup(table: Map<String, List<Entry>>, dest: String, road: String, number: Int): String? {
        val list = table[road] ?: return null
        val d = Text.norm(dest)
        val hits = list.filter { number in it.from..it.to }
        if (hits.isEmpty()) return null
        // 같은 도로 이름이 여러 시군구에 있으면 도착지 글자의 시군구로 고른다.
        val inArea = hits.filter { inArea(d, it.sigungu) }
        val pick = (inArea.ifEmpty { hits }).map { it.dong }.distinct()
        return if (pick.size == 1) pick[0] else null
    }

    /** 주소표 파일(글자, 시군구\t도로명\t건물번호부터\t까지\t동) 읽기. */
    fun parse(raw: java.io.InputStream): Map<String, List<Entry>> {
        val map = HashMap<String, MutableList<Entry>>()
        raw.bufferedReader().forEachLine { line ->
            val f = line.split('\t')
            if (f.size < 5) return@forEachLine
            val from = f[2].toIntOrNull() ?: return@forEachLine
            val to = f[3].toIntOrNull() ?: return@forEachLine
            map.getOrPut(f[1]) { mutableListOf() } += Entry(f[0], from, to, f[4])
        }
        return map
    }

    /** 도착지 글자(norm)에 그 시군구가 보이는지: '청주시상당구' → 청주상당구·상당구, '영동군' → 영동. */
    private fun inArea(d: String, sigungu: String): Boolean =
        d.contains(sigungu) || d.contains(Text.key(sigungu)) || (sigungu.endsWith("구") && d.contains(sigungu.takeLast(3)))

    class Named(val sigungu: String, val name: String, val dong: String)

    @Volatile private var names: List<Named>? = null
    @Volatile private var nameIndex: Substrings<Named>? = null

    /** 앱이 켜질 때 뒤에서 미리 읽어 둔다 (첫 콜에서 자료 읽느라 늦지 않게). */
    fun warm(context: Context) { load(context); loadNames(context) }

    /** 도착지 글자에 든 건물 이름(가장 긴 것)으로 동을 찾는다. 못 찾거나 애매하면 null. */
    fun dongByName(context: Context, dest: String): String? = findByName(loadNames(context), dest)

    fun findByName(list: List<Named>, dest: String): String? {
        val d = Text.norm(dest)
        val hits = (if (list === names) nameIndex else null)?.within(d) ?: list.filter { d.contains(it.name) }
        if (hits.isEmpty()) return null
        val inArea = hits.filter { inArea(d, it.sigungu) }.ifEmpty { hits }
        val longest = inArea.maxOf { it.name.length }
        val pick = inArea.filter { it.name.length == longest }.map { it.dong }.distinct()
        return if (pick.size == 1) pick[0] else null
    }

    fun parseNames(raw: java.io.InputStream): List<Named> {
        val out = ArrayList<Named>()
        raw.bufferedReader().forEachLine { line ->
            val f = line.split('\t')
            if (f.size >= 3) out += Named(f[0], f[1], f[2])
        }
        return out
    }

    private fun loadNames(context: Context): List<Named> {
        names?.let { return it }
        synchronized(this) {
            names?.let { return it }
            val list = runCatching { context.assets.open("names.tsv").use { parseNames(it) } }.getOrDefault(emptyList())
            nameIndex = Substrings(list) { it.name }
            names = list
            return list
        }
    }

    private fun load(context: Context): Map<String, List<Entry>> {
        table?.let { return it }
        synchronized(this) {
            table?.let { return it }
            val map = runCatching { context.assets.open("roads.tsv").use { parse(it) } }.getOrDefault(emptyMap())
            table = map
            return map
        }
    }
}
