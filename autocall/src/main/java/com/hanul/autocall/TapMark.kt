package com.hanul.autocall

import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.View
import android.view.WindowManager

/** 바로콜이 누른 자리에 오토클릭처럼 동그라미를 잠깐 띄운다 (누르는 게 눈에 보이게). 터치는 통과한다. */
class TapMark(private val service: CallService) {
    private val ctx = ContextThemeWrapper(service, R.style.Theme_AutoClick)
    private val wm = service.getSystemService(WindowManager::class.java)
    private val prefs = Prefs.of(service)
    /** 창 좌표와 실제 화면 좌표 차이 (상태바·노치). 처음 한 번 재서 쓴다. */
    private var offX = 0
    private var offY = 0
    private var measured = false

    fun show(x: Float, y: Float) {
        val size = ctx.dp(prefs.markerDp)
        val dot = (size * 0.22f).toInt().coerceAtLeast(ctx.dp(6))
        val inset = (size - dot) / 2
        val view = View(ctx).apply {
            background = android.graphics.drawable.LayerDrawable(arrayOf(oval(Palette.ACCENT, ctx.dp(3), Palette.CARD), oval(Palette.CARD))).apply {
                setLayerInset(1, inset, inset, inset, inset)
            }
            alpha = Prefs.alphaFor(prefs.markerTransparency)
        }
        val p = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            this.x = x.toInt() - size / 2 - offX
            this.y = y.toInt() - size / 2 - offY
        }
        if (runCatching { wm.addView(view, p) }.isFailure) return
        view.post {
            if (!measured) {
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                offX = loc[0] - p.x
                offY = loc[1] - p.y
                measured = true
                if (offX != 0 || offY != 0) {
                    p.x -= offX; p.y -= offY
                    runCatching { wm.updateViewLayout(view, p) }
                }
            }
            view.scaleX = 0.7f
            view.scaleY = 0.7f
            view.animate().scaleX(1f).scaleY(1f).setDuration(160).withEndAction {
                view.animate().alpha(0f).setStartDelay(500).setDuration(500).withEndAction {
                    runCatching { wm.removeViewImmediate(view) }
                }.start()
            }.start()
        }
    }
}
