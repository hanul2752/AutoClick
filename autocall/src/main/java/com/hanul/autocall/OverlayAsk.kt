package com.hanul.autocall

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.WindowManager

/** 다른 앱 위에 띄우는 작은 확인 창 (접근성 서비스에서). 버튼 둘 중 하나를 누르면 닫힌다. */
object OverlayAsk {
    private var current: android.view.View? = null

    fun show(service: CallService, title: String, message: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit = {}) {
        val ctx: Context = ContextThemeWrapper(service, R.style.Theme_AutoClick)
        val wm = service.getSystemService(WindowManager::class.java)
        current?.let { runCatching { wm.removeViewImmediate(it) } }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        lateinit var box: android.widget.LinearLayout
        fun close() { runCatching { wm.removeViewImmediate(box) }; if (current === box) current = null }
        box = ctx.vbox(8).apply {
            background = roundRect(Palette.DARK, ctx.dp(20).toFloat())
            elevation = ctx.dp(16).toFloat()
            setPadding(ctx.dp(20), ctx.dp(18), ctx.dp(20), ctx.dp(14))
            addView(ctx.label(title, 17f, Palette.ON_DARK, HEAVY))
            addView(ctx.label(message, 14f, Palette.ON_DARK).apply { setLineSpacing(0f, 1.3f) })
            addView(ctx.hbox(8).apply {
                gravity = Gravity.END
                setPadding(0, ctx.dp(6), 0, 0)
                addView(ctx.pillButton(no, 0x33FFFFFF, Palette.ON_DARK, heightDp = 44) { close(); onNo() }, lp(0, WRAP, 1f))
                addView(ctx.pillButton(yes, Palette.ACCENT, Palette.CARD, heightDp = 44) { close(); onYes() }, lp(0, WRAP, 1f))
            }, lp(MATCH, WRAP))
        }
        params.width = minOf(Screen.size(service).x - 2 * ctx.dp(18), ctx.dp(420))
        runCatching { wm.addView(box, params) }.onSuccess { current = box }
    }
}

/** 기준 주소가 있는 대표지역들과 지금 위치. */
object Near {
    /** [s]의 기준 주소에서 지금 위치까지 거리(m). 기준 주소가 없으면 null. */
    fun meters(s: Spot, lat: Double, lon: Double): Double? {
        val a = s.lat ?: return null
        val b = s.lon ?: return null
        return Gps.meters(lat, lon, a, b)
    }

    /** 기준 주소에서 1km 안인 대표지역 중 가장 가까운 곳. */
    fun closest(c: Config, lat: Double, lon: Double): Pair<Spot, Double>? =
        c.spots.mapNotNull { s -> meters(s, lat, lon)?.let { s to it } }.filter { it.second < 1000 }.minByOrNull { it.second }

    fun km(m: Double) = "%.1fkm".format(m / 1000)
}
