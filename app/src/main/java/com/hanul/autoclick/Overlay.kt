package com.hanul.autoclick

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 다른 앱 위에 뜨는 화면들: 알약 모양 컨트롤러, 번호가 붙은 타깃 표시, 스와이프 화살표.
 * 접근성 오버레이 창을 써서 '다른 앱 위에 표시' 권한이 필요 없다.
 */
@SuppressLint("ClickableViewAccessibility")
class Overlay(private val service: ClickService, val scenario: Scenario) {

    private val ctx: Context = ContextThemeWrapper(service, R.style.Theme_AutoClick)
    private val wm = service.getSystemService(WindowManager::class.java)
    private val prefs = Prefs.of(service)
    private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val markerSize = ctx.dp(prefs.markerDp)
    private val vertical = prefs.controllerVertical
    private val scale = prefs.controllerScale / 100f

    /** 컨트롤러 크기 비율을 적용한 dp. */
    private fun sdp(v: Int) = ctx.dp(v * scale)

    private val controller = if (vertical) ctx.hbox(8).apply { gravity = Gravity.TOP } else ctx.vbox(8)
    private val pill = if (vertical) ctx.vbox(2).apply { gravity = Gravity.CENTER_HORIZONTAL } else ctx.hbox(2)
    private val addMenu = if (vertical) ctx.vbox(4) else ctx.hbox(4)
    private lateinit var playButton: ImageView
    private lateinit var addButton: ImageView
    private lateinit var removeButton: ImageView
    private lateinit var countText: TextView
    private val controllerParams = params(WRAP, WRAP, touchable = true)

    private val statusTicker = object : Runnable {
        override fun run() {
            if (!shown || !running) return
            countText.text = service.statusText().ifEmpty { "0회" }
            countText.postDelayed(this, 500)
        }
    }

    private val lines = LinesView(ctx)
    private val linesParams = params(MATCH, MATCH, touchable = false)

    private val markers = mutableListOf<Marker>()
    private var shown = false
    private var running = false

    private inner class Marker(val stepIndex: Int, val isEnd: Boolean, val view: TextView) {
        val params = params(markerSize, markerSize, touchable = true)
        /** 창 좌표(params)와 실제 화면 좌표의 차이. 처음 배치한 뒤 잰다. */
        var offX = 0
        var offY = 0
    }

    private fun params(w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    init {
        buildController()
    }

    // region controller

    private fun pillIcon(res: Int, description: String, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = android.content.res.ColorStateList.valueOf(Palette.ON_DARK)
        background = pressable(oval(0x00000000), onDark = true)
        val pad = sdp(13)
        setPadding(pad, pad, pad, pad)
        contentDescription = description
        setOnClickListener { onClick() }
        layoutParams = lp(sdp(48), sdp(48))
    }

    private fun buildController() {
        pill.background = roundRect(Palette.DARK, sdp(30).toFloat())
        if (vertical) pill.setPadding(sdp(6), sdp(4), sdp(6), sdp(6)) else pill.setPadding(sdp(4), sdp(6), sdp(6), sdp(6))
        pill.elevation = ctx.dp(10).toFloat()

        val handle = ctx.icon(R.drawable.ic_drag, 0x99F5F2EC.toInt(), 20).apply {
            contentDescription = "컨트롤러 옮기기"
            layoutParams = if (vertical) lp(sdp(48), sdp(26)) else lp(sdp(26), sdp(48))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            if (vertical) rotation = 90f
            setOnTouchListener(ControllerDrag())
        }
        pill.addView(handle)

        playButton = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_play)
            imageTintList = android.content.res.ColorStateList.valueOf(Palette.CARD)
            background = pressable(oval(Palette.ACCENT), onDark = true)
            val pad = sdp(15)
            setPadding(pad, pad, pad, pad)
            contentDescription = "시작"
            setOnClickListener { service.toggleRun() }
            layoutParams = lp(sdp(48), sdp(48))
        }
        pill.addView(playButton)

        // 실행 상태: 횟수 · 경과 시간 (· 남은 바퀴/시간)
        countText = ctx.label("0회", 13f * scale, Palette.ON_DARK, BOLD).apply {
            fontFeatureSettings = "tnum"
            gravity = Gravity.CENTER
            if (vertical) {
                maxWidth = sdp(48)
                setPadding(0, sdp(6), 0, sdp(6))
            } else {
                setPadding(sdp(10), 0, sdp(8), 0)
            }
            visibility = View.GONE
        }
        pill.addView(countText)

        addButton = pillIcon(R.drawable.ic_add_circle, "타깃 추가") {
            addMenu.visibility = if (addMenu.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        removeButton = pillIcon(R.drawable.ic_remove_circle, "마지막 타깃 빼기") { removeLast() }
        // 1개 포인트 모드에는 타깃 추가·빼기가 없다.
        if (!scenario.single) {
            pill.addView(addButton)
            pill.addView(removeButton)
        }
        pill.addView(pillIcon(R.drawable.ic_save, "저장") {
            Store.save(service)
            Toast.makeText(service, "저장했어요", Toast.LENGTH_SHORT).show()
        })
        pill.addView(pillIcon(R.drawable.ic_settings, "시나리오 설정") { service.openEditor() })
        pill.addView(pillIcon(R.drawable.ic_close, "닫기") { service.closeController() })

        // + 를 누르면 나오는 종류 선택
        addMenu.background = roundRect(Palette.DARK, sdp(24).toFloat())
        addMenu.setPadding(sdp(6), sdp(6), sdp(6), sdp(6))
        addMenu.elevation = ctx.dp(10).toFloat()
        addMenu.visibility = View.GONE
        StepType.values().forEach { type ->
            addMenu.addView(ctx.label(type.label, 14f * scale, Palette.ON_DARK, BOLD).apply {
                gravity = Gravity.CENTER
                setPadding(sdp(14), 0, sdp(14), 0)
                background = pressable(roundRect(0x22FFFFFF, sdp(18).toFloat()), onDark = true)
                setOnClickListener {
                    addMenu.visibility = View.GONE
                    addStep(type)
                }
                layoutParams = lp(if (vertical) MATCH else WRAP, sdp(40))
            })
        }

        controller.addView(pill, lp(WRAP, WRAP))
        controller.addView(addMenu, lp(WRAP, WRAP))
    }

    private inner class ControllerDrag : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = controllerParams.x; startY = controllerParams.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && hypot(dx, dy) > touchSlop) moved = true
                    if (moved) {
                        controllerParams.x = startX + dx.toInt()
                        controllerParams.y = startY + dy.toInt()
                        update(controller, controllerParams)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (moved) clampController()
            }
            return true
        }
    }

    private fun clampController() {
        val screen = Screen.size(ctx)
        val w = controller.width.takeIf { it > 0 } ?: ctx.dp(300)
        val h = controller.height.takeIf { it > 0 } ?: ctx.dp(60)
        controllerParams.x = controllerParams.x.coerceIn(0, (screen.x - w).coerceAtLeast(0))
        controllerParams.y = controllerParams.y.coerceIn(ctx.dp(24), (screen.y - h - ctx.dp(24)).coerceAtLeast(ctx.dp(24)))
        update(controller, controllerParams)
        prefs.controllerX = controllerParams.x
        prefs.controllerY = controllerParams.y
    }

    // endregion

    fun show() {
        if (shown) return
        shown = true
        runCatching { wm.addView(lines, linesParams) }
        rebuildMarkers()
        val screen = Screen.size(ctx)
        controllerParams.x = prefs.controllerX.takeIf { it != Int.MIN_VALUE } ?: ctx.dp(16)
        controllerParams.y = prefs.controllerY.takeIf { it != Int.MIN_VALUE } ?: (screen.y * 0.7f).toInt()
        runCatching { wm.addView(controller, controllerParams) }
        controller.post { clampController() }
        setRunning(false)
    }

    fun dismiss() {
        if (!shown) return
        shown = false
        countText.removeCallbacks(statusTicker)
        markers.forEach { m -> runCatching { wm.removeViewImmediate(m.view) } }
        markers.clear()
        runCatching { wm.removeViewImmediate(lines) }
        runCatching { wm.removeViewImmediate(controller) }
    }

    fun setRunning(value: Boolean) {
        running = value
        if (!shown) return
        playButton.setImageResource(if (value) R.drawable.ic_stop else R.drawable.ic_play)
        playButton.contentDescription = if (value) "정지" else "시작"
        countText.visibility = if (value) View.VISIBLE else View.GONE
        countText.text = "0회"
        countText.removeCallbacks(statusTicker)
        if (value) countText.post(statusTicker)
        addMenu.visibility = View.GONE
        for (b in listOf(addButton, removeButton)) {
            b.isEnabled = !value
            b.alpha = if (value) 0.35f else 1f
        }
        // 실행 중에는 타깃 표시가 터치를 막지 않도록 통과시키고 흐리게 한다.
        markers.forEach { m ->
            m.params.flags = if (value) m.params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            else m.params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            m.view.alpha = if (value) 0.45f else 1f
            update(m.view, m.params)
        }
        lines.alpha = if (value) 0.45f else 1f
    }

    /** 동작을 보낼 때마다: 횟수 표시를 바꾸고 해당 타깃을 살짝 튕긴다. */
    @Suppress("UNUSED_PARAMETER")
    fun onStep(index: Int, actions: Int) {
        if (!shown) return
        markers.filter { it.stepIndex == index && !it.isEnd }.forEach { m ->
            m.view.animate().cancel()
            m.view.scaleX = 0.7f
            m.view.scaleY = 0.7f
            m.view.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        }
    }

    // region markers

    fun rebuildMarkers() {
        if (!shown) return
        markers.forEach { m -> runCatching { wm.removeViewImmediate(m.view) } }
        markers.clear()
        scenario.steps.forEachIndexed { i, step ->
            addMarker(i, false, step.x, step.y)
            if (step.type == StepType.SWIPE) addMarker(i, true, step.x2, step.y2)
        }
        // 컨트롤러를 맨 위로 유지한다.
        if (controller.isAttachedToWindow) {
            runCatching { wm.removeViewImmediate(controller) }
            runCatching { wm.addView(controller, controllerParams) }
        }
        lines.invalidate()
        if (running) setRunning(true)
    }

    private fun addMarker(index: Int, isEnd: Boolean, cx: Int, cy: Int) {
        val type = scenario.steps[index].type
        val color = Palette.forType(type)
        val view = ctx.label(if (isEnd) "" else (index + 1).toString(), 15f * prefs.markerDp / 44f, Palette.CARD, HEAVY).apply {
            gravity = Gravity.CENTER
            background = if (isEnd) oval(0x33FFFFFF, ctx.dp(3), color) else oval(color, ctx.dp(3), Palette.CARD)
            elevation = ctx.dp(4).toFloat()
            contentDescription = if (isEnd) "${index + 1}번 스와이프 끝" else "${index + 1}번 ${type.label}"
        }
        val m = Marker(index, isEnd, view)
        m.params.x = cx - markerSize / 2
        m.params.y = cy - markerSize / 2
        view.setOnTouchListener(MarkerDrag(m))
        runCatching { wm.addView(view, m.params) }
        markers += m
        // 실제 화면 위치를 재서, 창 좌표와 어긋나면 맞춘다 (상태바·노치 처리 차이).
        view.post {
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            m.offX = loc[0] - m.params.x
            m.offY = loc[1] - m.params.y
            if (m.offX != 0 || m.offY != 0) {
                m.params.x = cx - markerSize / 2 - m.offX
                m.params.y = cy - markerSize / 2 - m.offY
                update(view, m.params)
            }
        }
    }

    private inner class MarkerDrag(private val m: Marker) : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            if (running) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = m.params.x; startY = m.params.y
                    moved = false
                    v.animate().scaleX(1.15f).scaleY(1.15f).setDuration(100).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && hypot(dx, dy) > touchSlop) moved = true
                    if (moved) {
                        m.params.x = startX + dx.toInt()
                        m.params.y = startY + dy.toInt()
                        update(v, m.params)
                        writeBack(m)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                    if (moved) writeBack(m)
                }
            }
            return true
        }
    }

    /** 표시 위치를 타깃 좌표(화면 픽셀, 원의 중심)로 옮겨 적는다. */
    private fun writeBack(m: Marker) {
        val step = scenario.steps.getOrNull(m.stepIndex) ?: return
        val cx = m.params.x + m.offX + markerSize / 2
        val cy = m.params.y + m.offY + markerSize / 2
        if (m.isEnd) { step.x2 = cx; step.y2 = cy } else { step.x = cx; step.y = cy }
        lines.invalidate()
    }

    private fun addStep(type: StepType) {
        val screen = Screen.size(ctx)
        val n = scenario.steps.size
        val cx = screen.x / 2 + ((n % 5) - 2) * ctx.dp(28)
        val cy = screen.y / 2 + ((n / 5) % 4) * ctx.dp(28)
        val step = prefs.newStep(type, cx, cy)
        if (type == StepType.SWIPE) {
            step.y = (screen.y * 0.65f).toInt()
            step.y2 = (screen.y * 0.35f).toInt()
            step.x2 = cx
        }
        scenario.steps += step
        rebuildMarkers()
    }

    private fun removeLast() {
        if (scenario.steps.isEmpty()) return
        scenario.steps.removeAt(scenario.steps.size - 1)
        rebuildMarkers()
    }

    // endregion

    private fun update(view: View, params: WindowManager.LayoutParams) {
        if (shown && view.isAttachedToWindow) runCatching { wm.updateViewLayout(view, params) }
    }

    /** 스와이프 타깃의 시작→끝 화살표를 그리는 전체 화면 창 (터치는 통과). */
    private inner class LinesView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = context.dp(4).toFloat()
            strokeCap = Paint.Cap.ROUND
            color = Palette.SWIPE
        }
        private val loc = IntArray(2)

        override fun onDraw(canvas: Canvas) {
            getLocationOnScreen(loc)
            val head = context.dp(14).toFloat()
            scenario.steps.forEach { s ->
                if (s.type != StepType.SWIPE) return@forEach
                val sx = (s.x - loc[0]).toFloat()
                val sy = (s.y - loc[1]).toFloat()
                val ex = (s.x2 - loc[0]).toFloat()
                val ey = (s.y2 - loc[1]).toFloat()
                val a = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                // 원 바깥에서 시작하고 끝나도록 양 끝을 원 반지름만큼 줄인다.
                val r = markerSize / 2f + context.dp(4)
                if (hypot(ex - sx, ey - sy) <= r * 2) return@forEach
                val ux = cos(a).toFloat()
                val uy = sin(a).toFloat()
                val x1 = sx + ux * r
                val y1 = sy + uy * r
                val x2 = ex - ux * r
                val y2 = ey - uy * r
                canvas.drawLine(x1, y1, x2, y2, paint)
                for (d in doubleArrayOf(Math.PI * 0.82, -Math.PI * 0.82)) {
                    canvas.drawLine(
                        x2, y2,
                        (x2 + head * cos(a + d)).toFloat(), (y2 + head * sin(a + d)).toFloat(), paint,
                    )
                }
            }
        }
    }
}
