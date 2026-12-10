package com.hanul.autocall

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText

/**
 * 지역 체크 목록 (화면 안에 바로 펼침): 도 → 시·군·구 → 구 → 읍·면·동 → 리 (동·리는 충청만).
 * 체크하면 그 안 전부가 체크되고, 안에서 하나를 풀면 그것만 빠진다. ▸를 누르면 펼친다.
 * 위 검색칸에 이름을 넣으면 맞는 지역만 보인다. [tokens]로 고른 지역(가장 윗단계만)을 읽는다.
 */
class CheckTree(
    private val c: Context,
    private val roots: List<Region>,
    current: List<String>,
    /** 체크가 바뀔 때마다 (저장 버튼 글자 바꾸기 등). */
    private val onChange: () -> Unit,
) {
    private val selected = HashSet<Region>()
    private val expanded = HashSet<Region>()
    private var query = ""
    private val all: List<Region> = mutableListOf<Region>().also { out ->
        fun walk(r: Region) { out += r; r.children.forEach { walk(it) } }
        roots.forEach { walk(it) }
    }
    private val list = c.vbox()
    private val search: EditText = EditText(c).apply {
        hint = "지역 이름 찾기 (예: 오송읍, 봉명동, 목포)"
        setSingleLine()
        textSize = 15f
        setTextColor(Palette.TEXT)
        setHintTextColor(Palette.TEXT2)
        background = roundRect(Palette.BG, c.dp(14).toFloat())
        setPadding(c.dp(14), c.dp(10), c.dp(14), c.dp(10))
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun afterTextChanged(s: Editable?) { query = s?.toString()?.trim().orEmpty(); draw() }
        })
    }
    val view: View = c.vbox(8).apply {
        addView(search, lp(MATCH, WRAP))
        addView(list, lp(MATCH, WRAP))
    }

    init {
        val byToken = all.associateBy { it.token }
        for (t in current) byToken[t.trim()]?.let { setAll(it, true) }
        draw()
    }

    /** 고른 지역 칸 글자: 통째로 고른 가장 윗단계만. */
    fun tokens(): List<String> {
        val out = mutableListOf<String>()
        fun emit(r: Region) { if (r in selected) out += r.token else r.children.forEach { emit(it) } }
        roots.forEach { emit(it) }
        return out
    }

    private fun setAll(r: Region, on: Boolean) {
        if (on) selected += r else selected -= r
        r.children.forEach { setAll(it, on) }
    }

    private fun toggle(r: Region) {
        setAll(r, r !in selected)
        // 안에서 하나라도 빠지면 윗단계는 '통째로'가 아니다. (읍만으로는 구 전체가 아니라서 위로 올려 채우지는 않는다.)
        var p = r.parent
        while (p != null) { if (p.children.any { it !in selected }) selected -= p; p = p.parent }
        draw()
        onChange()
    }

    private fun partial(r: Region): Boolean = r !in selected && r.children.any { it in selected || partial(it) }

    private fun draw() {
        list.removeAllViews()
        if (query.isNotEmpty()) {
            val q = Text.norm(query)
            val hits = all.filter { Text.norm(it.fullName).contains(q) || Text.norm(it.name).contains(q) }.take(60)
            if (hits.isEmpty()) list.addView(c.label("찾는 지역이 없습니다.", 13f, Palette.TEXT2))
            hits.forEach { list.addView(row(it, 0, full = true)) }
            return
        }
        fun add(r: Region, depth: Int) {
            list.addView(row(r, depth, full = false))
            if (r in expanded) r.children.forEach { add(it, depth + 1) }
        }
        roots.forEach { add(it, 0) }
    }

    private fun row(r: Region, depth: Int, full: Boolean): View {
        val on = r in selected
        val some = !on && partial(r)
        val box = c.label(if (on) "✓" else if (some) "–" else "", 14f, if (on) Palette.CARD else Palette.ACCENT, HEAVY).apply {
            gravity = Gravity.CENTER
            background = when {
                on -> roundRect(Palette.ACCENT, c.dp(6).toFloat())
                some -> roundRect(Palette.CARD, c.dp(6).toFloat(), c.dp(2), Palette.ACCENT)
                else -> roundRect(Palette.CARD, c.dp(6).toFloat(), c.dp(2), Palette.TEXT2)
            }
        }
        val name = if (full) r.fullName else r.name
        return c.hbox(10).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = c.dp(48)
            setPadding(c.dp(4 + depth * 22), 0, 0, 0)
            isClickable = true
            background = pressable(roundRect(0, c.dp(10).toFloat()))
            setOnClickListener { toggle(r) }
            contentDescription = "$name ${if (on) "체크됨" else "체크 안 됨"}"
            addView(box, lp(c.dp(24), c.dp(24)))
            addView(c.label(name, 15f, Palette.TEXT, if (depth == 0 || full) BOLD else MEDIUM), lp(0, WRAP, 1f))
            if (!full && r.children.isNotEmpty()) addView(c.label(if (r in expanded) "▾" else "▸", 18f, Palette.TEXT2, BOLD).apply {
                gravity = Gravity.CENTER
                isClickable = true
                background = pressable(oval(0))
                contentDescription = if (r in expanded) "접기" else "펼치기"
                setOnClickListener { if (!expanded.remove(r)) expanded += r; draw() }
            }, lp(c.dp(48), c.dp(48)))
        }
    }
}
