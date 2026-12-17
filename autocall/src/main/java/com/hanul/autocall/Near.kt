package com.hanul.autocall

import android.content.Context

/**
 * 인접동 규칙 (선우 12-17, 22번): 출발지 동과 같거나 맞닿은 동으로 가는 콜.
 * 출발지·도착지 글자에서 동·리를 찾아 비교만 한다 (내 위치·거리·운행 시간은 보지 않음).
 */
object Near {
    private fun same(a: CellBook.Dong, b: CellBook.Dong) = a === b || (a.sigungu == b.sigungu && a.name == b.name)

    /** 도착지가 출발지 동과 같거나 맞닿은 동이면 그 설명(기록용), 아니면 null. 규칙이 꺼져 있거나 출발지·도착지 동을 모르면 null. */
    fun reason(context: Context?, start: String, dest: String, cfg: Config): String? {
        if (cfg.nearPrice <= 0) return null
        val mine = CellBook.spot(context, start)?.dong ?: return null
        val theirs = CellBook.spot(context, dest)?.dong ?: return null
        if (same(theirs, mine)) return "출발지와 같은 '${mine.name}'"
        if (CellBook.table(context).adjacentOf(mine).any { same(it, theirs) }) return "출발지 '${mine.name}'과 맞닿은 '${theirs.name}'"
        return null
    }
}
