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
    /** 접힌 동그라미 지름(dp 배율 적용). 펼친 메뉴의 시작 버튼 칸(50dp)과 같다. */
    private val BUBBLE get() = sdp(50)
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

    /**
     * 화면 끝 재기: 오른쪽 아래 구석에 1px 투명 창을 띄워 둔다. 시스템이 실제로 그 창을 놓은 자리가
     * 곧 지금 화면의 오른쪽 아래 끝이다. 폰 설정·화면 크기 값(폴드 접은 화면에서 틀리게 나옴)에 기대지 않는다.
     * 터치는 통과하고(NOT_TOUCHABLE) 완전히 투명(alpha 0)이라 다른 앱 누르기에 영향 없음.
     */
    private val probe = View(ctx)
    private val probeParams = WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.END
        alpha = 0f
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }
    private var probeShown = false

    /** 지금 실제 화면 크기 (메뉴 좌표 기준). 재기 전이면 디스플레이 값으로. */
    private fun screen(): android.graphics.Point {
        if (probeShown && probe.isAttachedToWindow) {
            val l = IntArray(2)
            probe.getLocationOnScreen(l)
            if (l[0] > 0 && l[1] > 0) return android.graphics.Point(l[0] + 1, l[1] + 1)
        }
        return Screen.now(service)
    }

    /** 마지막으로 맞춘 화면 크기. 달라지면 그 화면에 맞게 다시 놓는다. */
    private var lastScreen: android.graphics.Point? = null

    /** 2초마다 화면 크기를 보고, 바뀌었으면(폴드·회전·어떤 이유든) 메뉴를 화면 안으로 다시 넣는다. */
    private val watch = object : Runnable {
        override fun run() {
            if (!shown) return
            val now = screen()
            // 화면 크기가 1~2px만 달라진 것(잴 때의 반올림)은 바뀐 것으로 보지 않는다: 접힌 채 조금씩 흔들리지 않게.
            val last = lastScreen
            val changed = last == null || kotlin.math.abs(now.x - last.x) > 3 || kotlin.math.abs(now.y - last.y) > 3
            if (changed) onScreenChanged() else if (offScreen()) clamp()
            root.postDelayed(this, 2000)
        }
    }

    /** 메뉴가 화면 밖으로 조금이라도 나갔는지 (실제 놓인 자리로 확인). */
    private fun offScreen(): Boolean {
        if (root.width == 0 || !root.isAttachedToWindow) return false
        val s = screen()
        val l = IntArray(2)
        root.getLocationOnScreen(l)
        // 1~2px 오차(반올림·시스템 밀기)로 구석에서 2초마다 다시 놓여 튀지 않게, 확실히 나갔을 때만.
        val tol = 2
        return l[0] < -tol || l[1] < -tol || l[0] + root.width > s.x + tol || l[1] + root.height > s.y + tol
    }

    private fun key(): String {
        val p = screen()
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
        runCatching { wm.addView(probe, probeParams) }.onSuccess { probeShown = true }
        runCatching { wm.addView(root, params) }.onSuccess { shown = true }
        // 화면 끝 창이 실제 자리에 놓이면(처음·폴드·회전) 메뉴를 그 화면 안으로.
        probe.viewTreeObserver.addOnGlobalLayoutListener {
            root.removeCallbacks(reclamp)
            root.postDelayed(reclamp, 100)
        }
        root.removeCallbacks(watch)
        root.postDelayed(watch, 2000)
        apply()
        // 처음부터 상태 모양을 맞춰 둔다 (기본 모양이 그대로 보이지 않게).
        showState()
    }

    /** 폴드폰 접기·펼치기, 회전: 그 화면에서 쓰던 위치로 옮긴다. */
    fun onScreenChanged() {
        if (!shown) return
        prefs.controllerPos(key())?.let { params.x = it.x; params.y = it.y }
        update()
        afterLayout { measureOffset(); clamp() }
        // 화면 크기가 늦게 바뀌는 폰도 있어 조금 뒤 한 번 더 화면 안으로 (아래로 숨지 않게).
        root.removeCallbacks(reclamp)
        root.postDelayed(reclamp, 800)
    }

    private val reclamp = Runnable { if (shown) { measureOffset(); clamp(); lastScreen = screen() } }

    /** 창에 실제로 붙어 있는지 (띄우기 실패·시스템이 뗀 경우 false). */
    val isVisible: Boolean get() = shown && root.parent != null

    fun dismiss() {
        root.removeCallbacks(reclamp)
        root.removeCallbacks(watch)
        if (probeShown) runCatching { wm.removeViewImmediate(probe) }
        probeShown = false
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
     * 새로고침을 못 찾아도 찾는 중과 똑같이 번개 반짝임 (도는 테두리·'못찾음' 글자 없음, 선우 12-18).
     */
    private fun showState() {
        if (!shown) return
        // 운행 중이면 일시정지(⏸) 대신 '운행 중' 글자 (선우 12-17). 접었다 펴도 운행 중인 동안 계속 보인다.
        val tripNow = !running && trip
        bubbleText.visibility = if (tripNow) View.VISIBLE else View.GONE
        if (tripNow) {
            bubbleText.text = "운행중"
            bubbleText.textSize = 12f * sc
            bubbleText.maxLines = 1
            bubbleText.setTextColor(Palette.ON_DARK)
        }
        // 운행 중에도 바로콜 마크는 그대로 두고, 그 가운데에 글자만 얹는다 (선우 12-17). 마크 위에서 읽히게 글자에만 어두운 그림자.
        bubbleText.setShadowLayer(if (tripNow) sdp(3).toFloat() else 0f, 0f, 0f, 0xFF000000.toInt())
        bubbleIcon.visibility = View.VISIBLE
        bubbleIcon.shape = StateIcon.Shape.MARK
        bubbleIcon.blink = running
        bubbleIcon.color = Palette.ON_DARK
        // 바로콜 마크는 아이콘만 (테두리 없이, 선우).
        bubbleSpin.visibility = View.GONE
        // 수동 수락 모드는 메인 화면과 같은 녹색 (선우 12-17).
        val manual = ConfigStore.get(ctx).let { it.practice || it.tmapPractice }
        bubble.background = oval(if (manual) MANUAL_GREEN else Palette.RED)
        play.background = pressable(oval(if (manual) MANUAL_GREEN else Palette.ACCENT), onDark = true)
        playIcon.markBg = if (manual) MANUAL_GREEN else Palette.RED
        bubbleIcon.markBg = if (manual) MANUAL_GREEN else Palette.RED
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
        pill.background = roundRect(dark, sdp(24).toFloat())
        pill.setPadding(sdp(4), sdp(6), sdp(4), sdp(6))
        pill.elevation = sdp(10).toFloat()
        pill.gravity = Gravity.CENTER_HORIZONTAL
        // 마크는 접힌 동그라미와 같은 크기 (선우): 안쪽 반지름이 둘 다 16dp (펼친 42/2-5, 접힌 50/2-9).
        playIcon = StateIcon(ctx, sdp(5).toFloat()).apply {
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
        playBox.addView(play, FrameLayout.LayoutParams(sdp(42), sdp(42), Gravity.CENTER))
        playSpin = Spinner(ctx, sdp(3).toFloat(), Palette.ON_DARK)
        playBox.addView(playSpin, FrameLayout.LayoutParams(sdp(50), sdp(50), Gravity.CENTER))
        pill.addView(playBox, lp(sdp(50), sdp(50)))
        count = ctx.label("", 10f * sc, Palette.ON_DARK, BOLD).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        pill.addView(count, lp(sdp(44), WRAP).apply { topMargin = sdp(2) })
        pill.addView(iconButton(R.drawable.ic_settings, "바로콜 설정 화면", pad = 5) { openApp() })
        pill.addView(iconButton(R.drawable.ic_close, "닫기", pad = 2) { service.closeController(quit = true) })

        // 접힌 동그라미는 빨간 바탕으로 잘 보이게 (선우). 모양·테두리는 흰색.
        bubble.background = oval(Palette.RED)
        bubble.elevation = sdp(10).toFloat()
        // 멈춰 있을 때도 테두리가 보이게 (작동 중이면 도는 테두리).
        bubbleSpin = Spinner(ctx, sdp(3).toFloat(), Palette.ON_DARK, idleColor = Palette.ON_DARK)
        bubble.addView(bubbleSpin, FrameLayout.LayoutParams(MATCH, MATCH))
        // 상태 모양: 테두리(3) 안쪽에 조금만 띄우고 꽉 차게.
        // 마크 크기는 펼친 메뉴의 시작 버튼 마크와 같게: 버튼 42dp·여백 5dp → 반지름 16dp. 접힌 50dp 안에서는 여백 9dp.
        bubbleIcon = StateIcon(ctx, sdp(9).toFloat())
        bubble.addView(bubbleIcon, FrameLayout.LayoutParams(MATCH, MATCH))
        bubbleText = ctx.label("", 12f * sc, Palette.ON_DARK, HEAVY).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        bubble.addView(bubbleText, FrameLayout.LayoutParams(MATCH, MATCH))
        bubble.contentDescription = "메뉴 펼치기"
        // 동그라미를 누르면 펼치면서 완전히 멈춤 (일시 정지 아님, 선우 12-12).
        bubble.setOnClickListener {
            // 운행 중에는 펼쳐도 '운행 중' 표시를 지우지 않는다 (선우 12-17).
            if (!trip) service.stopAll()
            setCollapsed(false)
        }

        root.addView(pill, FrameLayout.LayoutParams(WRAP, WRAP))
        root.addView(bubble, FrameLayout.LayoutParams(BUBBLE, BUBBLE))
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

    /** [pad]: 40dp 칸 안 여백. 작을수록 그림이 크다 (세 그림 모두 ✕ 크기에 맞춤, 선우 12-12). */
    private fun iconButton(res: Int, desc: String, pad: Int = 12, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = android.content.res.ColorStateList.valueOf(Palette.ON_DARK)
        val p = sdp(pad)
        setPadding(p, p, p, p)
        background = pressable(oval(0), onDark = true)
        contentDescription = desc
        setOnClickListener { onClick() }
        layoutParams = lp(sdp(40), sdp(40)).apply { topMargin = sdp(1) }
    }

    private fun setCollapsed(value: Boolean) {
        if (collapsed == value) return
        if (!value) {
            // 펼치기 (오토클릭과 같게): 원 자리를 기억하고, 원이 붙어 있던 쪽에서 반대 방향으로 그 자리에서 펼친다.
            val bw = bubble.width.takeIf { it > 0 } ?: BUBBLE
            val bh = bubble.height.takeIf { it > 0 } ?: BUBBLE
            val ax = params.x
            val ay = params.y
            anchor = android.graphics.Point(ax, ay)
            collapsed = false
            prefs.controllerCollapsed = false
            show(collapsed)
            afterLayout {
                val scr = screen()
                params.x = if (ax + bw / 2 > scr.x / 2) ax + bw - root.width else ax
                params.y = if (ay + bh / 2 > scr.y / 2) ay + bh - root.height else ay
                // 새 자리를 바로 적용하고 화면 안으로. 창이 아직 옮겨지기 전에 위치 차이를 재면 값이 틀어져
                // 가장자리에서 안쪽으로 들어왔다 돌아온다. 그래서 펼칠 때는 재지 않고 2.62.0처럼 이미 잰 값으로 맞춘다.
                update()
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
                afterLayout { measureOffset(); clamp() }
            } else {
                afterLayout {
                    val scr = screen()
                    params.x = if (mx + mw / 2 > scr.x / 2) mx + mw - root.width else mx
                    params.y = if (my + mh / 2 > scr.y / 2) my + mh - root.height else my
                    update()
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
        afterLayout { measureOffset(); clamp() }
    }

    private fun update() {
        if (shown) runCatching { wm.updateViewLayout(root, params) }
    }

    /**
     * 화면 안으로: 위는 상태바만 피하고, 아래는 화면 맨 끝까지 (메뉴가 잘리지 않는 데까지, 선우).
     * 메뉴 창 좌표는 상태바 높이만큼 아래에서 시작하는 폰이 있어, 그 차이(offY)를 빼지 않으면
     * 펼친 메뉴 맨 아래 ✕가 그만큼 화면 밖으로 나갔다 (접으면 동그라미도 밖으로).
     */
    private fun clamp() {
        val scr = screen()
        val w = root.width.takeIf { it > 0 } ?: BUBBLE
        val h = root.height.takeIf { it > 0 } ?: BUBBLE
        val top = ctx.dp(24)
        // 화면 끝은 실제 화면 좌표, 메뉴 자리(params)는 창 좌표라 둘의 차이(상태바·노치)를 뺀다.
        val maxX = scr.x - offX - w
        val maxY = scr.y - offY - h
        val nx = params.x.coerceIn(0, maxX.coerceAtLeast(0))
        val ny = params.y.coerceIn(top, maxY.coerceAtLeast(top))
        if (nx == params.x && ny == params.y) return
        params.x = nx
        params.y = ny
        update()
    }

    /** 메뉴 창 좌표(params)와 실제 화면 좌표의 차이. 메뉴가 멈춰 있을 때만 잰다. */
    private var offX = 0
    private var offY = 0
    private fun measureOffset() {
        if (!root.isAttachedToWindow || root.width == 0) return
        val l = IntArray(2)
        root.getLocationOnScreen(l)
        val dx = l[0] - params.x
        val dy = l[1] - params.y
        // 끝에 붙어 시스템이 밀어낸 경우 등 이상한 값은 버린다.
        // 1~2px 차이는 무시: 구석에서 오프셋이 오락가락하며 위치가 흔들리는 것을 막는다.
        if (kotlin.math.abs(dx) <= ctx.dp(80) && kotlin.math.abs(dx - offX) > 2) offX = dx
        if (kotlin.math.abs(dy) <= ctx.dp(80) && kotlin.math.abs(dy - offY) > 2) offY = dy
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
        /** 수동 수락 모드 색 (메인 화면 마크와 같음). */
        val MANUAL_GREEN = 0xFF1E9E5A.toInt()
    }
}
