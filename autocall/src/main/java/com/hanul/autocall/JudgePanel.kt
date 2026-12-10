package com.hanul.autocall

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * 판정 보기 창: 지금 화면의 콜을 바로콜이 어떻게 읽고 어떻게 판정하는지 보여 준다 (누르지 않음).
 * 규칙을 바꾼 뒤 맞게 판정하는지 확인하는 용도.
 */
class JudgePanel(private val service: CallService) {

    private val ctx: Context = ContextThemeWrapper(service, R.style.Theme_AutoClick)
    private val wm = service.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private lateinit var list: LinearLayout
    private lateinit var title: android.widget.TextView

    val isShown: Boolean get() = root != null

    fun show() {
        if (root != null) return
        val view = build()
        val screen = Screen.size(service)
        val params = WindowManager.LayoutParams(
            ctx.dp(340).coerceAtMost(screen.x - ctx.dp(16)), (screen.y * 0.62f).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        runCatching { wm.addView(view, params) }.onSuccess { root = view }
        refresh()
    }

    fun dismiss() {
        root?.let { runCatching { wm.removeViewImmediate(it) } }
        root = null
    }

    /** 이 창을 잠깐 숨기고 아래 화면을 읽어서 판정을 다시 채운다. */
    fun refresh() {
        val v = root ?: return
        v.visibility = View.INVISIBLE
        v.postDelayed({
            val s = Snapshot.read(service)
            v.visibility = View.VISIBLE
            fill(s)
        }, 150)
    }

    private fun fill(s: Snapshot) {
        val c = ctx
        val cfg = ConfigStore.get(service)
        list.removeAllViews()
        val rows = mutableListOf<Pair<String, Call>>()
        when {
            s.button("수락") != null -> rows += "상세 화면 (최종 결정)" to CallReader.detail(s)
            s.button("확인") != null && s.button("넘기기") != null -> rows += "팝업" to CallReader.popup(s)
            else -> {
                val top = CallReader.reservedTop(s)
                CallReader.list(s, Text.words(cfg.refreshText)).forEachIndexed { i, call ->
                    rows += (if (CallReader.reserved(call, top)) "예약콜 ${i + 1}" else "목록 ${i + 1}") to call
                }
            }
        }
        title.text = "판정 보기 · ${rows.size}건"
        if (rows.isEmpty()) {
            list.addView(c.label("콜을 찾지 못했습니다. 콜 목록·팝업·상세 화면에서 눌러 보십시오.", 13f, Palette.TEXT2))
            return
        }
        rows.forEach { (where, call) ->
            val final = where.startsWith("상세")
            val j = if (where.startsWith("예약콜")) Judgement(Verdict.SKIP, "예약콜 제외 (검토 안 함)") else Judge.judge(service, call, cfg, final)
            val color = when (j.verdict) {
                Verdict.GRAB -> 0xFF1E9E5A.toInt()
                Verdict.OPEN, Verdict.MAYBE -> 0xFF2F6FED.toInt()
                Verdict.SKIP -> Palette.TEXT2
            }
            val box = c.vbox(4).apply { setPadding(0, c.dp(10), 0, c.dp(10)) }
            box.addView(c.hbox(8).apply {
                addView(c.label(where, 12f, Palette.TEXT2, MEDIUM), lp(0, WRAP, 1f))
                addView(c.label(j.verdict.label, 14f, color, HEAVY))
            }, lp(MATCH, WRAP))
            box.addView(c.label(call.describe(), 14f, Palette.TEXT, BOLD).apply { setLineSpacing(0f, 1.2f) })
            box.addView(c.label(j.reason, 12f, color))
            // 확인용: 조건마다 어떻게 봤는지.
            box.addView(c.label(Judge.details(service, call, cfg).joinToString("\n"), 12f, Palette.TEXT2).apply {
                setLineSpacing(0f, 1.25f)
                setPadding(0, c.dp(4), 0, 0)
            })
            list.addView(box, lp(MATCH, WRAP))
            list.addView(View(c).apply { setBackgroundColor(Palette.LINE) }, lp(MATCH, 1))
        }
    }

    private fun build(): View {
        val c = ctx
        val content = c.vbox(8).apply {
            background = roundRect(Palette.CARD, c.dp(24).toFloat())
            setPadding(c.dp(20), c.dp(14), c.dp(16), c.dp(16))
            elevation = c.dp(12).toFloat()
        }
        title = c.label("판정 보기", 17f, Palette.TEXT, HEAVY)
        content.addView(c.hbox().apply {
            addView(title, lp(0, WRAP, 1f))
            addView(c.circleButton(R.drawable.ic_close, "닫기", Palette.SOFT, Palette.TEXT) { dismiss() })
        }, lp(MATCH, WRAP))
        content.addView(c.label("누르지 않고 판정만 보여 줍니다. 초록 = 잡기, 파랑 = 열기만, 회색 = 안 잡음.", 12f, Palette.TEXT2))
        list = c.vbox()
        content.addView(ScrollView(c).apply { addView(list) }, lp(MATCH, 0, 1f))
        content.addView(c.pillButton("다시 읽기", Palette.ACCENT, Palette.CARD, heightDp = 46) { refresh() }, lp(MATCH, c.dp(46)))
        return FrameLayout(c).apply {
            setPadding(c.dp(8), c.dp(8), c.dp(8), c.dp(8))
            addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
        }
    }
}
