package com.hanul.autoclick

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
 * '화면 글자 보기' 창: 자동클릭이 지금 화면에서 읽을 수 있는 글자를 보여 준다.
 * 이 앱에서 글자 인식(글자 찾아 누르기)을 쓸 수 있는지 확인하는 용도.
 */
class TextPanel(private val service: ClickService) {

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

    /** 이 창을 잠깐 숨기고 아래 화면을 읽어서 목록을 다시 채운다. */
    fun refresh() {
        val v = root ?: return
        v.visibility = View.INVISIBLE
        v.postDelayed({
            val items = ScreenText.read(service)
            v.visibility = View.VISIBLE
            fill(items)
        }, 150)
    }

    private fun fill(items: List<ScreenTextItem>) {
        val c = ctx
        title.text = "화면 글자 · ${items.size}개"
        list.removeAllViews()
        if (items.isEmpty()) {
            list.addView(c.label(
                "읽은 글자가 없어요.\n이 앱은 글자를 그림으로 그려서 '화면 글자 읽기'로는 찾을 수 없을 수 있어요. " +
                    "접근성에서 자동클릭을 껐다가 다시 켠 뒤 한 번 더 확인해 보세요.",
                13f, Palette.TEXT2,
            ).apply { setLineSpacing(0f, 1.3f) })
            return
        }
        items.forEach { item ->
            val row = c.hbox(10).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, c.dp(8), 0, c.dp(8))
            }
            row.addView(c.label(item.text, 14f, Palette.TEXT, if (item.clickable) BOLD else MEDIUM).apply {
                maxLines = 3
            }, lp(0, WRAP, 1f))
            row.addView(c.label("(${item.bounds.centerX()}, ${item.bounds.centerY()})", 11f, Palette.TEXT2).apply {
                fontFeatureSettings = "tnum"
            })
            list.addView(row, lp(MATCH, WRAP))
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
        title = c.label("화면 글자", 17f, Palette.TEXT, HEAVY)
        content.addView(c.hbox().apply {
            addView(title, lp(0, WRAP, 1f))
            addView(c.circleButton(R.drawable.ic_close, "닫기", Palette.SOFT, Palette.TEXT) { dismiss() })
        }, lp(MATCH, WRAP))
        content.addView(c.label("굵은 글자는 누를 수 있는 항목이에요. 숫자는 화면 위치예요.", 12f, Palette.TEXT2))
        list = c.vbox()
        content.addView(ScrollView(c).apply { addView(list) }, lp(MATCH, 0, 1f))
        content.addView(c.pillButton("다시 읽기", Palette.ACCENT, Palette.CARD, heightDp = 46) { refresh() }, lp(MATCH, c.dp(46)))
        return FrameLayout(c).apply {
            setPadding(c.dp(8), c.dp(8), c.dp(8), c.dp(8))
            addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
        }
    }
}
