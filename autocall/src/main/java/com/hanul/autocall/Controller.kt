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
 * 플로팅 메뉴: 시작·정지(바로콜 마크), 설정, 접기, 닫기 (판정·글자 버튼은 기록으로 대신해 삭제, 선우).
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
    private lateinit var play: FrameLayout
    private lateinit var playIcon: StateIcon
    private lateinit var playSpin: Spinner
    private lateinit var bubbleSpin: Spinner
    private var shown = false
    private lateinit var bubbleText: android.widget.TextView
    private lateinit var bubbleIcon: StateIcon
    /** 펼친 메뉴의 ▶ 아래: 새로고침 횟수. */
    private lateinit var count: android.widget.TextView

    private fun key(): String {
        val p = Screen.now(service)
        return "${p.x}x${p.y}" + if (collapsed) ":min" else ""
    }

    fun show() {
        if (shown) return
        build()
        val screen = Screen.now(service)
        val pos = prefs.controllerPos(key())
        params.x = pos?.x ?: (screen.x - sdp(80))
        params.y = pos?.y ?: (screen.y / 3)
        root.alpha = Prefs.alphaFor(prefs.controllerTransparency)
        runCatching { wm.addView(root, params) }.onSuccess { shown = true }
        apply()
        // 처음부터 상태 모양을 맞춰 둔다 (기본 모양이 그대로 보이지 않게).
        showState()
    }

    /** 폴드폰 접기·펼치기, 회전: 그 화면에서 쓰던 위치로 옮긴다. */
    fun onScreenChanged() {
        if (!shown) return
        prefs.controllerPos(key())?.let { params.x = it.x; params.y = it.y }
        update()
        afterLayout { clamp() }
        // 화면 크기가 늦게 바뀌는 폰도 있어 조금 뒤 한 번 더 화면 안으로 (아래로 숨지 않게).
        root.removeCallbacks(reclamp)
        root.postDelayed(reclamp, 800)
    }

    private val reclamp = Runnable { if (shown) clamp() }

    /** 창에 실제로 붙어 있는지 (띄우기 실패·시스템이 뗀 경우 false). */
    val isVisible: Boolean get() = shown && root.parent != null

    fun dismiss() {
        root.removeCallbacks(reclamp)
        if (shown) runCatching { wm.removeViewImmediate(root) }
        shown = false
    }

    fun setRunning(value: Boolean) {
        running = value
        if (!shown) return
        // 시작 버튼은 늘 바로콜 마크. 찾는 중이면 번개 반짝임 (네모 ■ 대신, 선우). 누르면 멈춤.
        playIcon.shape = StateIcon.Shape.MARK
        playIcon.blink = value
        play.contentDescription = if (value) "정지" else "시작"
        playSpin.spin(value)
        bubbleSpin.spin(value)
        if (value && !collapsed) setCollapsed(true)
        if (!value) notFound = false
        showState()
    }

    /** 운행 중(콜 앱에서 '운행 시작'을 누름)이면 메뉴에 '운행 중'을 보인다. 아니면 보통 '콜'. */
    private var trip = false

    fun setTrip(on: Boolean) {
        trip = on
        showState()
    }

    /** 새로고침 버튼을 못 찾는 중인지 (찾는 중일 때만). */
    private var notFound = false

    /**
     * 접힌 동그라미의 상태 모양 (선우 요청): 찾는 중 바로콜 마크(번개 반짝임), 운행 중 ⏸,
     * 시작 전·정지는 바로콜 마크(번개 반짝이지 않음). 빨간 바탕에 흰색.
     * 새로고침을 못 찾으면 예전처럼 '못찾음' 글자.
     */
    private fun showState() {
        if (!shown) return
        if (running && notFound) {
            bubbleSpin.visibility = View.VISIBLE
            bubbleIcon.visibility = View.GONE
            bubbleText.visibility = View.VISIBLE
            bubbleText.text = "못찾음"
            bubbleText.textSize = 12f * sc
            bubbleText.maxLines = 1
            bubbleText.setTextColor(Palette.ON_DARK)
        } else {
            bubbleText.visibility = View.GONE
            bubbleIcon.visibility = View.VISIBLE
            val shape = when {
                running -> StateIcon.Shape.MARK
                trip -> StateIcon.Shape.PAUSE
                else -> StateIcon.Shape.MARK
            }
            bubbleIcon.shape = shape
            bubbleIcon.blink = running
            bubbleIcon.color = Palette.ON_DARK
            // 바로콜 마크는 아이콘만 (테두리 없이, 선우). ⏸일 때만 테두리.
            bubbleSpin.visibility = if (shape == StateIcon.Shape.MARK) View.GONE else View.VISIBLE
        }
        bubble.contentDescription = when {
            running && notFound -> "새로고침 못 찾음, 메뉴 펼치기"
            running -> "콜 찾는 중, 메뉴 펼치기"
            trip -> "운행 중, 메뉴 펼치기"
            else -> "정지, 메뉴 펼치기"
        }
        // 펼친 메뉴의 작은 글자: 못 찾음(빨강) 또는 운행 중(녹색).
        when {
            running && notFound -> { count.text = "못찾음"; count.setTextColor(0xFFFF6B6B.toInt()); count.visibility = View.VISIBLE }
            !running && trip -> { count.text = "운행 중"; count.setTextColor(TRIP_GREEN); count.visibility = View.VISIBLE }
            else -> { count.text = ""; count.visibility = View.GONE }
        }
    }

    private fun build() {
        val dark = Palette.DARK
        pill.background = roundRect(dark, sdp(28).toFloat())
        pill.setPadding(sdp(6), sdp(8), sdp(6), sdp(8))
        pill.elevation = sdp(10).toFloat()
        pill.gravity = Gravity.CENTER_HORIZONTAL
        // 마크는 접힌 동그라미와 같은 크기 (선우): 안쪽 반지름이 둘 다 (54/2 - 7)dp = 20dp.
        playIcon = StateIcon(ctx, (sdp(52) - sdp(54)) / 2f + sdp(3).toFloat() + sdp(4).toFloat()).apply {
            shape = StateIcon.Shape.MARK
            color = Palette.CARD
        }
        play = FrameLayout(ctx).apply {
            background = pressable(oval(Palette.ACCENT), onDark = true)
            isClickable = true
            contentDescription = "시작"
            setOnClickListener { service.toggleRun() }
            addView(playIcon, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        // 작동 중이면 버튼 둘레에 도는 테두리.
        val playBox = FrameLayout(ctx)
        playBox.addView(play, FrameLayout.LayoutParams(sdp(52), sdp(52), Gravity.CENTER))
        playSpin = Spinner(ctx, sdp(3).toFloat(), Palette.ON_DARK)
        playBox.addView(playSpin, FrameLayout.LayoutParams(sdp(62), sdp(62), Gravity.CENTER))
        pill.addView(playBox, lp(sdp(62), sdp(62)))
        count = ctx.label("", 11f * sc, Palette.ON_DARK, BOLD).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        pill.addView(count, lp(sdp(52), WRAP).apply { topMargin = sdp(4) })
        pill.addView(iconButton(R.drawable.ic_settings, "바로콜 설정 화면", pad = 6) { openApp() })
        pill.addView(iconButton(R.drawable.ic_minimize, "접기", pad = 3) { setCollapsed(true) })
        pill.addView(iconButton(R.drawable.ic_close, "닫기", pad = 3) { service.closeController() })

        // 접힌 동그라미는 빨간 바탕으로 잘 보이게 (선우). 모양·테두리는 흰색.
        bubble.background = oval(Palette.RED)
        bubble.elevation = sdp(10).toFloat()
        // 멈춰 있을 때도 테두리가 보이게 (작동 중이면 도는 테두리).
        bubbleSpin = Spinner(ctx, sdp(3).toFloat(), Palette.ON_DARK, idleColor = Palette.ON_DARK)
        bubble.addView(bubbleSpin, FrameLayout.LayoutParams(MATCH, MATCH))
        // 상태 모양: 테두리(3) 안쪽에 조금만 띄우고 꽉 차게.
        bubbleIcon = StateIcon(ctx, sdp(3).toFloat() + sdp(4).toFloat())
        bubble.addView(bubbleIcon, FrameLayout.LayoutParams(MATCH, MATCH))
        bubbleText = ctx.label("", 12f * sc, Palette.ON_DARK, HEAVY).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        bubble.addView(bubbleText, FrameLayout.LayoutParams(MATCH, MATCH))
        bubble.contentDescription = "메뉴 펼치기"
        // 동그라미를 누르면 펼치면서 완전히 멈춤 (일시 정지 아님, 선우 12-12).
        bubble.setOnClickListener { service.stopAll(); setCollapsed(false) }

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
        notFound = !found
        showState()
    }

    /** 바로콜 메인 화면 열기. */
    private fun openApp() {
        val i = android.content.Intent(service, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        runCatching { service.startActivity(i) }
    }

    /** [pad]: 48dp 칸 안 여백. 작을수록 그림이 크다 (세 그림 모두 ✕ 크기에 맞춤, 선우 12-12). */
    private fun iconButton(res: Int, desc: String, pad: Int = 12, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = android.content.res.ColorStateList.valueOf(Palette.ON_DARK)
        val p = sdp(pad)
        setPadding(p, p, p, p)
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
                val screen = Screen.now(service)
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
                    val screen = Screen.now(service)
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

    /**
     * 화면 안으로: 위는 상태바만 피하고, 아래는 화면 맨 끝까지 (메뉴가 잘리지 않는 데까지, 선우).
     * 접근성 오버레이는 내비게이션 바보다 위에 그려져서 바에 가리지 않는다.
     */
    private fun clamp() {
        val screen = Screen.now(service)
        val w = root.width.takeIf { it > 0 } ?: sdp(54)
        val h = root.height.takeIf { it > 0 } ?: sdp(54)
        val top = ctx.dp(24)
        params.x = params.x.coerceIn(0, (screen.x - w).coerceAtLeast(0))
        params.y = params.y.coerceIn(top, (screen.y - h).coerceAtLeast(top))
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

    private companion object {
        /** 운행 중 색 (녹색). */
        val TRIP_GREEN = 0xFF7DDB8A.toInt()
    }
}
