package com.hanul.autoclick

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ScrollView

/**
 * 플로팅 메뉴의 설정(톱니) 버튼으로 여는 작은 창.
 * 타깃 원·메뉴의 크기와 투명도, 메뉴 방향을 바꾸면 바로 적용된다.
 */
class DisplayPanel(private val service: ClickService) {

    private val ctx: Context = ContextThemeWrapper(service, R.style.Theme_AutoClick)
    private val wm = service.getSystemService(WindowManager::class.java)
    private val prefs = Prefs.of(service)
    private val main = Handler(Looper.getMainLooper())
    private var root: View? = null

    /** 크기·방향은 다시 그려야 해서, 슬라이더를 움직이는 동안 잠깐씩 모아서 적용한다. */
    private val reload = Runnable {
        service.reloadOverlay()
        bringToFront()
    }

    val isShown: Boolean get() = root != null

    fun show() {
        if (root != null) return
        val view = build()
        val params = WindowManager.LayoutParams(
            ctx.dp(320), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        runCatching { wm.addView(view, params) }.onSuccess { root = view }
    }

    fun dismiss() {
        main.removeCallbacks(reload)
        root?.let { runCatching { wm.removeViewImmediate(it) } }
        root = null
    }

    /** 컨트롤러를 다시 만들면 그 창이 위로 오므로, 설정 창을 다시 맨 위로 올린다. */
    fun bringToFront() {
        val v = root ?: return
        val params = v.layoutParams as? WindowManager.LayoutParams ?: return
        runCatching {
            wm.removeViewImmediate(v)
            wm.addView(v, params)
        }
    }

    private fun scheduleReload() {
        main.removeCallbacks(reload)
        main.postDelayed(reload, 150)
    }

    private fun build(): View {
        val c = ctx
        val content = c.vbox(4).apply {
            background = roundRect(Palette.CARD, c.dp(24).toFloat())
            setPadding(c.dp(20), c.dp(14), c.dp(16), c.dp(18))
            elevation = c.dp(12).toFloat()
        }
        content.addView(c.hbox().apply {
            addView(c.label("화면 설정", 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
            addView(c.circleButton(R.drawable.ic_close, "닫기", Palette.SOFT, Palette.TEXT) { dismiss() })
        }, lp(MATCH, WRAP))

        fun caption(text: String) = c.label(text, 13f, Palette.TEXT2, MEDIUM).apply { setPadding(0, c.dp(8), 0, 0) }

        content.addView(caption("타깃 원 크기"))
        content.addView(c.slider(Prefs.MARKER_MIN, Prefs.MARKER_MAX, prefs.markerDp, { "${it}dp" }) {
            prefs.markerDp = it
            scheduleReload()
        }, lp(MATCH, WRAP))
        content.addView(caption("타깃 원 투명도"))
        content.addView(c.slider(0, 100, prefs.markerTransparency, { "$it%" }) {
            prefs.markerTransparency = it
            service.applyAlpha()
        }, lp(MATCH, WRAP))
        content.addView(caption("메뉴 크기"))
        content.addView(c.slider(Prefs.SCALE_MIN, Prefs.SCALE_MAX, prefs.controllerScale, { "$it%" }) {
            prefs.controllerScale = it
            scheduleReload()
        }, lp(MATCH, WRAP))
        content.addView(caption("메뉴 투명도"))
        content.addView(c.slider(0, 100, prefs.controllerTransparency, { "$it%" }) {
            prefs.controllerTransparency = it
            service.applyAlpha()
        }, lp(MATCH, WRAP))
        content.addView(caption("타깃 원 색"))
        content.addView(View(c), lp(1, c.dp(6)))
        content.addView(Segment(c, Palette.COLOR_NAMES, prefs.markerColor) { i ->
            prefs.markerColor = i
            scheduleReload()
        }.view)
        content.addView(caption("메뉴 색"))
        content.addView(View(c), lp(1, c.dp(6)))
        content.addView(Segment(c, Palette.COLOR_NAMES, prefs.menuColor) { i ->
            prefs.menuColor = i
            scheduleReload()
        }.view)
        content.addView(caption("메뉴 방향"))
        content.addView(View(c), lp(1, c.dp(6)))
        content.addView(Segment(c, listOf("가로", "세로"), if (prefs.controllerVertical) 1 else 0) { i ->
            prefs.controllerVertical = i == 1
            scheduleReload()
        }.view)
        content.addView(c.label("투명도를 100%로 해도 흐릿하게 보이도록 남겨 둬요.", 12f, Palette.TEXT2).apply {
            setPadding(0, c.dp(10), 0, c.dp(12))
        })
        content.addView(c.pillButton("화면 글자 보기", Palette.SOFT, Palette.TEXT, heightDp = 46) {
            dismiss()
            service.showTextPanel()
        })
        content.addView(View(c), lp(1, c.dp(8)))
        content.addView(c.pillButton("시나리오 편집 열기", Palette.SOFT, Palette.TEXT, heightDp = 46) {
            dismiss()
            service.openEditor()
        })
        return FrameLayout(c).apply {
            setPadding(c.dp(8), c.dp(8), c.dp(8), c.dp(8))
            addView(ScrollView(c).apply { addView(content) }, FrameLayout.LayoutParams(MATCH, WRAP))
        }
    }
}
