package com.hanul.autocall

import android.content.Context
import java.util.zip.GZIPInputStream

/**
 * 도로명 주소 → 동(읍·면·리) 주소표. 앱 안의 assets/roads.tsv.gz를 쓴다 (인터넷 필요 없음).
 * 한 줄: 시군구(비교용) \t 도로명 \t 건물번호 시작 \t 건물번호 끝 \t 동 이름
 */
object AddressBook {
    class Entry(val sigungu: String, val from: Int, val to: Int, val dong: String)

    @Volatile private var table: Map<String, List<Entry>>? = null

    /** 주소표에 든 도로 수. 주소표가 없으면 0. */
    fun size(context: Context): Int = load(context).size

    fun dong(context: Context, dest: String, road: String, number: Int): String? = lookup(load(context), dest, road, number)

    fun lookup(table: Map<String, List<Entry>>, dest: String, road: String, number: Int): String? {
        val list = table[road] ?: return null
        val d = Text.norm(dest)
        val hits = list.filter { number in it.from..it.to }
        if (hits.isEmpty()) return null
        // 같은 도로 이름이 여러 시군구에 있으면 도착지 글자의 시군구로 고른다.
        val inArea = hits.filter { d.contains(it.sigungu) || d.contains(it.sigungu.takeLast(3)) }
        val pick = (inArea.ifEmpty { hits }).map { it.dong }.distinct()
        return if (pick.size == 1) pick[0] else null
    }

    /** 주소표 파일(gzip, 시군구\t도로명\t건물번호부터\t까지\t동) 읽기. */
    fun parse(raw: java.io.InputStream): Map<String, List<Entry>> {
        val map = HashMap<String, MutableList<Entry>>()
        GZIPInputStream(raw).bufferedReader().forEachLine { line ->
            val f = line.split('\t')
            if (f.size < 5) return@forEachLine
            val from = f[2].toIntOrNull() ?: return@forEachLine
            val to = f[3].toIntOrNull() ?: return@forEachLine
            map.getOrPut(f[1]) { mutableListOf() } += Entry(f[0], from, to, f[4])
        }
        return map
    }

    private fun load(context: Context): Map<String, List<Entry>> {
        table?.let { return it }
        synchronized(this) {
            table?.let { return it }
            val map = runCatching { context.assets.open("roads.tsv.gz").use { parse(it) } }.getOrDefault(emptyMap())
            table = map
            return map
        }
    }
}
