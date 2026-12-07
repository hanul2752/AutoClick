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
            return build(lines).also { roots = it }
        }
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
        val order = listOf("청주시", "진천군", "음성군", "증평군")
        return top.values.sortedBy { order.indexOf(it.name).let { i -> if (i < 0) 99 else i } }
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
 */
class RegionPicker(
    private val context: Context,
    title: String,
    current: List<String>,
    private val onDone: (List<String>) -> Unit,
) {
    private val roots = Regions.roots(context)
    private val byToken = Regions.all(context).associateBy { Text.norm(it.token) }
    private val selected = LinkedHashSet<Region>()
    private val others = mutableListOf<String>()
    private var at: Region? = null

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
        for (w in current) {
            val r = byToken[Text.norm(w)]
            if (r != null) selected += r else others += w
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
            addView(c.label("동그라미를 누르면 고르고, 이름을 누르면 그 안으로 들어가요. 위 단계를 고르면 그 안이 모두 포함돼요.", 12f, Palette.TEXT2)
                .apply { setPadding(c.dp(4), 0, c.dp(4), 0) })
            addView(bottom, lp(MATCH, WRAP))
        }
        dialog.setContentView(root)
        dialog.setOnKeyListener { _, keyCode, e ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && e.action == android.view.KeyEvent.ACTION_UP && at != null) {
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
            android.widget.Toast.makeText(context, "지역 자료를 읽지 못했어요", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        render()
        dialog.show()
    }

    private fun up() {
        at = at?.parent
        render()
        listScroll.scrollTo(0, 0)
    }

    private fun finish() {
        // 윗단계를 골랐으면 그 안의 것은 빼서 짧게 둔다.
        val keep = selected.filter { r -> generateSequence(r.parent) { it.parent }.none { it in selected } }
        onDone(others + keep.map { it.token })
        dialog.dismiss()
    }

    private fun covered(r: Region) = generateSequence(r.parent) { it.parent }.any { it in selected }

    private fun countInside(r: Region): Int = r.children.sumOf { (if (it in selected) 1 else 0) + countInside(it) }

    private fun render() {
        val c = context
        val here = at
        back.visibility = if (here == null) View.INVISIBLE else View.VISIBLE
        crumb.text = here?.fullName ?: "충북 청주시·진천군·음성군·증평군"
        // 칩
        chips.removeAllViews()
        val keep = selected.filter { !covered(it) }
        chipScroll.visibility = if (keep.isEmpty() && others.isEmpty()) View.GONE else View.VISIBLE
        (others.map { it to null as Region? } + keep.map { it.token to it }).forEach { (text, r) ->
            chips.addView(c.label("$text  ✕", 13f, Palette.ACCENT, BOLD).apply {
                background = roundRect(Palette.ACCENT_SOFT, c.dp(16).toFloat())
                setPadding(c.dp(12), c.dp(7), c.dp(12), c.dp(7))
                isClickable = true
                setOnClickListener {
                    if (r != null) selected.remove(r) else others.remove(text)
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
        val inherited = covered(r)
        val dot = c.label(if (on || inherited) "✓" else "", 15f, Palette.CARD, HEAVY).apply {
            gravity = Gravity.CENTER
            background = when {
                on -> oval(Palette.ACCENT)
                inherited -> oval(0x99C8461F.toInt())
                else -> oval(0, c.dp(2), Palette.LINE)
            }
        }
        val dotBox = FrameLayout(c).apply {
            isClickable = !inherited
            background = pressable(oval(0))
            addView(dot, FrameLayout.LayoutParams(c.dp(26), c.dp(26), Gravity.CENTER))
            setOnClickListener {
                if (on) selected.remove(r) else selected += r
                render()
            }
        }
        val hasKids = !whole && r.children.isNotEmpty()
        val n = if (hasKids) countInside(r) else 0
        val texts = c.vbox().apply {
            addView(c.label(if (whole) "${r.name} 전체" else r.name, 16f, Palette.TEXT, if (whole) HEAVY else BOLD))
            val sub = when {
                hasKids && n > 0 -> "${r.children.size}곳 · ${n}개 고름"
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
                if (hasKids) {
                    at = r
                    render()
                    listScroll.scrollTo(0, 0)
                } else if (!inherited) {
                    if (on) selected.remove(r) else selected += r
                    render()
                }
            }
        }
    }
}
