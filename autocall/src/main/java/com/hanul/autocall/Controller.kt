package com.hanul.autocall

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * 플로팅 메뉴: ▶/■, 판정 보기, 화면 글자, 접기, 닫기.
 * 아무 곳이나 누른 채 끌면 옮겨지고, 위치는 화면 크기(폴드 접힘/펼침)별로 기억한다.
 */
class Controller(private val service: CallService) {
    private val ctx: Context = ContextThemeWrapper(service, R.style.Theme_AutoClick)
    private val wm = service.getSystemService(WindowManager::class.java)
    private val prefs = Prefs.of(service)
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    /** 메뉴 크기 배율 (설정의 떠 있는 메뉴 크기). */
    private val sc = prefs.controllerScale / 100f
    private fun sdp(v: Int) = ctx.dp(v * sc)
    private var collapsed = prefs.controllerCollapsed
    private var running = false

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private val root = DragFrame(ctx)
    private val pill = ctx.vbox(2)
    private val bubble = FrameLayout(ctx)
    private lateinit var play: ImageView
    private lateinit var playSpin: Spinner
    private lateinit var bubbleSpin: Spinner
    private var shown = false
    private lateinit var where: android.widget.TextView
    private lateinit var refreshOnly: android.widget.TextView
    private lateinit var bubbleText: android.widget.TextView
    /** 펼친 메뉴의 ▶ 아래: 새로고침 횟수. */
    private lateinit var count: android.widget.TextView
    private val onConfig: () -> Unit = { where.post { showWhere() } }

    private fun key(): String {
        val p = Screen.size(service)
        return "${p.x}x${p.y}" + if (collapsed) ":min" else ""
    }

    fun show() {
        if (shown) return
        build()
        val screen = Screen.size(service)
        val pos = prefs.controllerPos(key())
        params.x = pos?.x ?: (screen.x - sdp(80))
        params.y = pos?.y ?: (screen.y / 3)
        root.alpha = Prefs.alphaFor(prefs.controllerTransparency)
        runCatching { wm.addView(root, params) }.onSuccess { shown = true }
        ConfigStore.addListener(onConfig)
        apply()
    }

    /** 폴드폰 접기·펼치기, 회전: 그 화면에서 쓰던 위치로 옮긴다. */
    fun onScreenChanged() {
        if (!shown) return
        prefs.controllerPos(key())?.let { params.x = it.x; params.y = it.y }
        update()
        afterLayout { clamp() }
    }

    fun dismiss() {
        if (shown) runCatching { wm.removeViewImmediate(root) }
        ConfigStore.removeListener(onConfig)
        shown = false
    }

    fun setRunning(value: Boolean) {
        running = value
        if (!shown) return
        play.setImageResource(if (value) R.drawable.ic_stop else R.drawable.ic_play)
        play.contentDescription = if (value) "정지" else "시작"
        playSpin.spin(value)
        bubbleSpin.spin(value)
        val only = value && service.refreshOnly
        refreshOnly.background = pressable(roundRect(if (only) Palette.ACCENT else 0x22FFFFFF, sdp(16).toFloat()), onDark = true)
        refreshOnly.setTextColor(if (only) Palette.CARD else Palette.ON_DARK)
        if (value && !collapsed) setCollapsed(true)
        if (!value) {
            bubbleText.text = "콜"
            bubbleText.textSize = 18f * sc
            count.visibility = View.GONE
        }
    }

    private fun build() {
        val dark = Palette.DARK
        pill.background = roundRect(dark, sdp(28).toFloat())
        pill.setPadding(sdp(6), sdp(8), sdp(6), sdp(8))
        pill.elevation = sdp(10).toFloat()
        pill.gravity = Gravity.CENTER_HORIZONTAL
        play = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_play)
            imageTintList = android.content.res.ColorStateList.valueOf(Palette.CARD)
            background = pressable(oval(Palette.ACCENT), onDark = true)
            val pad = sdp(14)
            setPadding(pad, pad, pad, pad)
            contentDescription = "시작"
            setOnClickListener { service.toggleRun() }
        }
        // 작동 중이면 버튼 둘레에 도는 테두리.
        val playBox = FrameLayout(ctx)
        playBox.addView(play, FrameLayout.LayoutParams(sdp(52), sdp(52), Gravity.CENTER))
        playSpin = Spinner(ctx, sdp(3).toFloat(), Palette.ACCENT)
        playBox.addView(playSpin, FrameLayout.LayoutParams(sdp(62), sdp(62), Gravity.CENTER))
        pill.addView(playBox, lp(sdp(62), sdp(62)))
        count = ctx.label("", 11f * sc, Palette.ON_DARK, BOLD).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        pill.addView(count, lp(sdp(52), WRAP).apply { topMargin = sdp(4) })
        // 내 위치: 누를 때마다 다음 대표지역으로 (마지막 다음은 대표지역 외).
        where = textButton("") { nextSpot() }.apply { textSize = 12f * sc }
        showWhere()
        pill.addView(where)
        // 새로고침만: 콜 판단 없이 새로고침 버튼만 2초마다 누른다.
        refreshOnly = textButton("새로고침만") { service.toggleRefreshOnly() }.apply { textSize = 10f * sc }
        pill.addView(refreshOnly)
        pill.addView(textButton("판정") { service.toggleJudgePanel() })
        pill.addView(textButton("글자") { service.toggleTextPanel() })
        pill.addView(iconButton(R.drawable.ic_settings, "바로콜 설정 화면") { openApp() })
        pill.addView(iconButton(R.drawable.ic_minimize, "접기") { setCollapsed(true) })
        pill.addView(iconButton(R.drawable.ic_close, "닫기") { service.closeController() })

        bubble.background = oval(dark)
        bubble.elevation = sdp(10).toFloat()
        // 멈춰 있을 때도 테두리가 보이게 (작동 중이면 도는 테두리).
        bubbleSpin = Spinner(ctx, sdp(3).toFloat(), Palette.ACCENT, idleColor = Palette.ACCENT)
        bubble.addView(bubbleSpin, FrameLayout.LayoutParams(MATCH, MATCH))
        bubbleText = ctx.label("콜", 18f * sc, Palette.ON_DARK, HEAVY).apply { gravity = Gravity.CENTER }
        bubble.addView(bubbleText, FrameLayout.LayoutParams(MATCH, MATCH))
        bubble.contentDescription = "메뉴 펼치기"
        bubble.setOnClickListener { setCollapsed(false) }

        root.addView(pill, FrameLayout.LayoutParams(WRAP, WRAP))
        root.addView(bubble, FrameLayout.LayoutParams(sdp(54), sdp(54)))
    }

    /** 새로고침을 누를 때마다 횟수를 보인다. 버튼을 못 찾으면 그렇게 표시. */
    /** 화면 좌표 (x, y)를 이 메뉴가 덮고 있는지 (덮으면 터치가 메뉴에 먹힌다). */
    fun covers(x: Float, y: Float): Boolean {
        if (!shown || !root.isShown) return false
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        return x >= loc[0] && x <= loc[0] + root.width && y >= loc[1] && y <= loc[1] + root.height
    }

    fun onRefresh(n: Int, found: Boolean) {
        if (!shown) return
        // 횟수는 안 보이고, 새로고침을 못 찾았을 때만 '못찾음'.
        bubbleText.text = if (found) "콜" else "못찾음"
        bubbleText.textSize = (if (found) 18f else 12f) * sc
        bubbleText.maxLines = 1
        bubbleText.setTextColor(if (found) Palette.ON_DARK else 0xFFFF6B6B.toInt())
        count.text = if (found) "" else "못찾음"
        count.setTextColor(0xFFFF6B6B.toInt())
        count.visibility = if (found) View.GONE else View.VISIBLE
    }

    /** 바로콜 메인 화면 열기. */
    private fun openApp() {
        val i = android.content.Intent(service, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { service.startActivity(i) }
    }

    private fun showWhere() {
        val c = ConfigStore.get(service)
        where.text = c.spot()?.name ?: "미설정"
        where.contentDescription = "내 위치 ${c.hereLabel()}, 누르면 바꿈"
    }

    /** 버튼을 연달아 누르기 전 위치. 다 고른 뒤(1.5초 뒤) 한 번만 지금 위치를 확인하고, 멀면 되돌릴지 묻는다. */
    private var beforeCycle: String? = null
    private val checkCycle = Runnable {
        val c = ConfigStore.get(service)
        val before = beforeCycle ?: return@Runnable
        beforeCycle = null
        val s = c.spot() ?: return@Runnable
        if (s.name == before || s.lat == null || !Gps.allowed(service)) return@Runnable
        Gps.once(service) { l ->
            if (l == null || c.here != s.name) return@once
            val m = Near.meters(s, l.latitude, l.longitude) ?: return@once
            if (m < 1000) return@once
            OverlayAsk.show(service, "대표 위치와 현재 위치가 달라요",
                "지금 위치가 ${s.name} 기준 주소(${s.addr})에서 ${Near.km(m)} 떨어져 있어요.\n그래도 ${s.name}(으)로 설정할까요?",
                "설정", "되돌리기", onYes = {}, onNo = {
                    c.here = before
                    ConfigStore.save(service)
                    android.widget.Toast.makeText(service, "내 위치: ${c.hereLabel()}", android.widget.Toast.LENGTH_SHORT).show()
                })
        }
    }

    private fun nextSpot() {
        val c = ConfigStore.get(service)
        if (beforeCycle == null) beforeCycle = c.here
        where.removeCallbacks(checkCycle)
        where.postDelayed(checkCycle, 1500)
        val i = c.spots.indexOfFirst { it.name == c.here }
        c.here = when {
            c.spots.isEmpty() -> ""
            i < 0 -> c.spots[0].name
            i == c.spots.size - 1 -> ""
            else -> c.spots[i + 1].name
        }
        ConfigStore.save(service)
        android.widget.Toast.makeText(service, "내 위치: ${c.hereLabel()}", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun textButton(text: String, onClick: () -> Unit) = ctx.label(text, 13f * sc, Palette.ON_DARK, BOLD).apply {
        gravity = Gravity.CENTER
        background = pressable(roundRect(0x22FFFFFF, sdp(16).toFloat()), onDark = true)
        setOnClickListener { onClick() }
        layoutParams = lp(sdp(52), sdp(40)).apply { topMargin = sdp(6) }
    }

    private fun iconButton(res: Int, desc: String, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = android.content.res.ColorStateList.valueOf(Palette.ON_DARK)
        val pad = sdp(12)
        setPadding(pad, pad, pad, pad)
        background = pressable(oval(0), onDark = true)
        contentDescription = desc
        setOnClickListener { onClick() }
        layoutParams = lp(sdp(48), sdp(48)).apply { topMargin = sdp(2) }
    }

    private fun setCollapsed(value: Boolean) {
        if (collapsed == value) return
        if (!value) {
            // 펼치기 (오토클릭과 같게): 원 자리를 기억하고, 원이 붙어 있던 쪽에서 반대 방향으로 그 자리에서 펼친다.
            val bw = bubble.width.takeIf { it > 0 } ?: sdp(54)
            val bh = bubble.height.takeIf { it > 0 } ?: sdp(54)
            val ax = params.x
            val ay = params.y
            anchor = android.graphics.Point(ax, ay)
            collapsed = false
            prefs.controllerCollapsed = false
            show(collapsed)
            afterLayout {
                val screen = Screen.size(service)
                params.x = if (ax + bw / 2 > screen.x / 2) ax + bw - root.width else ax
                params.y = if (ay + bh / 2 > screen.y / 2) ay + bh - root.height else ay
                clamp()
            }
        } else {
            // 접기: 펼친 뒤 옮기지 않았으면 원래 원 자리로, 옮겼으면 메뉴의 가까운 모서리로.
            val mw = root.width
            val mh = root.height
            val mx = params.x
            val my = params.y
            val back = anchor
            anchor = null
            collapsed = true
            prefs.controllerCollapsed = true
            show(collapsed)
            if (back != null) {
                params.x = back.x
                params.y = back.y
                update()
                afterLayout { clamp() }
            } else {
                afterLayout {
                    val screen = Screen.size(service)
                    params.x = if (mx + mw / 2 > screen.x / 2) mx + mw - root.width else mx
                    params.y = if (my + mh / 2 > screen.y / 2) my + mh - root.height else my
                    clamp()
                    savePos()
                }
            }
        }
    }

    /** 접은 원에서 펼쳤을 때 그 원의 자리. 다시 접으면 여기로 돌아간다. 펼친 메뉴를 옮기면 지운다. */
    private var anchor: android.graphics.Point? = null

    private fun show(collapsed: Boolean) {
        pill.visibility = if (collapsed) View.GONE else View.VISIBLE
        bubble.visibility = if (collapsed) View.VISIBLE else View.GONE
        update()
    }

    /** 실제 크기를 잰 뒤에 [block]을 한 번 실행한다. */
    private fun afterLayout(block: () -> Unit) {
        root.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, oldL: Int, oldT: Int, oldR: Int, oldB: Int) {
                if (v.width == 0) return
                v.removeOnLayoutChangeListener(this)
                block()
            }
        })
        root.requestLayout()
    }

    private fun apply() {
        pill.visibility = if (collapsed) View.GONE else View.VISIBLE
        bubble.visibility = if (collapsed) View.VISIBLE else View.GONE
        update()
        // 실제 크기를 잰 뒤에 화면 안으로 (재기 전에 맞추면 크기 0으로 보고 화면 밖에 남음).
        afterLayout { clamp() }
    }

    private fun update() {
        if (shown) runCatching { wm.updateViewLayout(root, params) }
    }

    /** 화면 안으로: 위는 상태바, 아래는 내비게이션 바에 가리지 않게 여유를 둔다. */
    private fun clamp() {
        val screen = Screen.size(service)
        val w = root.width.takeIf { it > 0 } ?: sdp(54)
        val h = root.height.takeIf { it > 0 } ?: sdp(54)
        val top = ctx.dp(24)
        val bottom = ctx.dp(56)
        params.x = params.x.coerceIn(0, (screen.x - w).coerceAtLeast(0))
        params.y = params.y.coerceIn(top, (screen.y - h - bottom).coerceAtLeast(top))
        update()
    }

    private fun savePos() = prefs.setControllerPos(key(), params.x, params.y)

    /** 누른 채 조금 움직이면 끌기로 바꾼다 (버튼 위에서도). */
    @SuppressLint("ViewConstructor")
    private inner class DragFrame(c: Context) : FrameLayout(c) {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; dragging = false
                }
                MotionEvent.ACTION_MOVE -> if (!dragging &&
                    (Math.abs(e.rawX - downX) > slop * 2 || Math.abs(e.rawY - downY) > slop * 2)
                ) {
                    dragging = true
                }
            }
            return dragging
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - downX).toInt()
                    params.y = startY + (e.rawY - downY).toInt()
                    update()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    clamp()
                    savePos()
                    if (!collapsed) anchor = null
                }
            }
            return true
        }
    }
}
