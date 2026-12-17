package com.hanul.autocall

import android.content.Context

/**
 * 인접동 규칙 (선우 12-17, 22번): 출발지 동과 같거나 맞닿은 동으로 가는 콜.
 * 출발지·도착지 글자에서 동·리를 찾아 비교만 한다 (내 위치·거리·운행 시간은 보지 않음).
 */
object Near {
    private fun same(a: CellBook.Dong, b: CellBook.Dong) = a === b || (a.sigungu == b.sigungu && a.name == b.name)

    /**
     * 도착지가 출발지 동과 같거나 맞닿은 동이면 그 설명(기록용), 아니면 null. 규칙이 꺼져 있거나 출발지·도착지 동을 모르면 null.
     * 출발지에 동이 둘 묶여 보이면('봉명2.송정동') 어느 하나라도 맞으면 인접으로 본다 (선우 12-17).
     */
    fun reason(context: Context?, start: String, dest: String, cfg: Config): String? {
        if (!cfg.nearOn || cfg.nearPrice <= 0) return null
        val theirs = CellBook.spot(context, dest)?.dong ?: return null
        val t = CellBook.table(context)
        for (part in start.split('.').map { it.trim() }.filter { it.isNotEmpty() }) {
            // 목록의 출발지는 동 이름만 나오는 때가 많다('송정동'): 시·군이 도착지와 같은 그 이름의 동·리를 찾는다.
            val mines = listOfNotNull(CellBook.spot(context, part)?.dong).ifEmpty {
                t.dongs.filter { it.name == part && CellBook.siGun(it.sigungu) == CellBook.siGun(theirs.sigungu) }
            }
            for (mine in mines) {
                if (same(theirs, mine)) return "출발지와 같은 '${mine.name}'"
                if (t.adjacentOf(mine).any { same(it, theirs) }) return "출발지 '${mine.name}'과 맞닿은 '${theirs.name}'"
            }
        }
        return null
    }
}
