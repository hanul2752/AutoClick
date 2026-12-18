package com.hanul.autocall

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout

/**
 * 운행이 끝났을 때 뜨는 확인 창 (선우 12-18): "바로콜을 재시작 하시겠습니까?" 한 줄과 '재시작'·'취소' 두 버튼만.
 * 재시작은 ▶를 누른 것과 같고, 취소는 닫기만 한다. 콜 앱 위에 접근성 창으로 띄운다.
 */
class TripPopup(private val service: CallService, private val onRestart: () -> Unit) {
    private val ctx: Context = ContextThemeWrapper(service, R.style.Theme_AutoClick)
    private val wm = service.getSystemService(WindowManager::class.java)
    private val root = FrameLayout(ctx)
    var shown = false
        private set

    fun show() {
        if (shown) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0 }
        root.setBackgroundColor(0x66000000)
        root.isClickable = true // 창 밖을 눌러도 뒤 화면이 눌리지 않게
        val card = ctx.card(padDp = 14).apply {
            addView(ctx.label("바로콜을 재시작 하시겠습니까?", 15f, Palette.TEXT, BOLD).apply { gravity = Gravity.CENTER })
            addView(android.view.View(ctx), lp(MATCH, ctx.dp(12)))
            addView(ctx.hbox(8).apply {
                val no = ctx.pillButton("취소", Palette.SOFT, Palette.TEXT, heightDp = 40) { dismiss() }
                val yes = ctx.pillButton("재시작", Palette.ACCENT, 0xFFFFFFFF.toInt(), heightDp = 40) { dismiss(); onRestart() }
                addView(no, lp(0, ctx.dp(40), 1f))
                addView(yes, lp(0, ctx.dp(40), 1f))
            })
        }
        root.addView(card, FrameLayout.LayoutParams(ctx.dp(250), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        runCatching { wm.addView(root, params); shown = true }
    }

    fun dismiss() {
        if (!shown) return
        shown = false
        runCatching { wm.removeView(root) }
    }
}
