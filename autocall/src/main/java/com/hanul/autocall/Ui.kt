package com.hanul.autocall

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** 디자인 시안 C(웜 소프트)의 색. */
object Palette {
    val BG = 0xFFF5F2EC.toInt()
    val CARD = 0xFFFFFFFF.toInt()
    val TEXT = 0xFF24211D.toInt()
    val TEXT2 = 0xFF6B655C.toInt()
    val SOFT = 0xFFEAE5DC.toInt()
    val LINE = 0xFFE4DED3.toInt()
    val DARK = 0xFF24211D.toInt()
    val ON_DARK = 0xFFF5F2EC.toInt()
    /** 강조색 = 바로콜 빨강 (선우: 앱 아이콘·접힌 동그라미·누른 자리 표시·버튼 모두 같은 빨강). 예전 파랑 #2F6FB5. */
    val ACCENT = 0xFFE00000.toInt()
    val ACCENT_SOFT = 0xFFFBE0E0.toInt()
    val RED = ACCENT
    val LONG = 0xFF2F6B4F.toInt()
    val SWIPE = 0xFF4B4FC9.toInt()
}

class Prefs private constructor(private val p: SharedPreferences) {
    /** 화면 크기("가로x세로")별 메뉴 위치. */
    fun controllerPos(screenKey: String): Point? {
        val v = p.getString("ctrl_pos_$screenKey", null) ?: return null
        val parts = v.split(",").mapNotNull { it.toIntOrNull() }
        return if (parts.size == 2) Point(parts[0], parts[1]) else null
    }

    fun setControllerPos(screenKey: String, x: Int, y: Int) {
        p.edit().putString("ctrl_pos_$screenKey", "$x,$y").apply()
    }

    /** 저장해 둔 메뉴 위치를 화면별로 모두 지운다 (플로팅 메뉴 위치 초기화). */
    fun clearControllerPos() {
        val e = p.edit()
        p.all.keys.filter { it.startsWith("ctrl_pos_") }.forEach { e.remove(it) }
        e.apply()
    }

    /** 메뉴를 띄워 둔 상태인지 (✕·메뉴 닫기로만 꺼짐). 바로콜이 다시 켜지면(업데이트·오류·휴대폰 정리) 이걸 보고 메뉴를 되살린다. */
    var controllerOn: Boolean
        get() = p.getBoolean("ctrl_on", false)
        set(v) = p.edit().putBoolean("ctrl_on", v).apply()

    var controllerCollapsed: Boolean
        get() = p.getBoolean("ctrl_collapsed", false)
        set(v) = p.edit().putBoolean("ctrl_collapsed", v).apply()

    /** 누르는 자리 동그라미 지름(dp). */
    var markerDp: Int
        get() = p.getInt("marker_dp", 56).coerceIn(MARKER_MIN, MARKER_MAX)
        set(v) = p.edit().putInt("marker_dp", v).apply()

    /** 동그라미 투명도 (0~100, 클수록 투명). */
    var markerTransparency: Int
        get() = p.getInt("marker_transp", 10).coerceIn(0, 100)
        set(v) = p.edit().putInt("marker_transp", v).apply()

    /** 떠 있는 메뉴 크기(%). */
    var controllerScale: Int
        get() = p.getInt("ctrl_scale", 100).coerceIn(SCALE_MIN, SCALE_MAX)
        set(v) = p.edit().putInt("ctrl_scale", v).apply()

    /** 떠 있는 메뉴 투명도 (0~100, 클수록 투명). */
    var controllerTransparency: Int
        get() = p.getInt("ctrl_transp", 0).coerceIn(0, 100)
        set(v) = p.edit().putInt("ctrl_transp", v).apply()

    /** 콜 앱(새로고침을 찾은 앱) 패키지. 시작할 때 다른 화면이면 이 앱을 연다. */
    var callApp: String?
        get() = p.getString("call_app", null)
        set(v) = p.edit().putString("call_app", v).apply()

    companion object {
        const val MARKER_MIN = 28
        const val MARKER_MAX = 80
        const val SCALE_MIN = 60
        const val SCALE_MAX = 140
        /** 투명도 100%여도 이만큼은 보인다. */
        private const val MIN_ALPHA = 0.15f

        /** 투명도(0~100) → 불투명도. */
        fun alphaFor(transparency: Int): Float = 1f - transparency.coerceIn(0, 100) / 100f * (1f - MIN_ALPHA)

        fun of(context: Context) =
            Prefs(context.applicationContext.getSharedPreferences("prefs", Context.MODE_PRIVATE))
    }
}

object Screen {
    /** 화면 전체 크기(px, 상태바·내비게이션 바 포함). */
    fun size(context: Context): Point {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val p = Point()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(p)
            p
        }
    }

    /**
     * 지금 화면 크기(px). 떠 있는 메뉴 위치용: 회전·폴드 직후에도 바로 바뀐 값을 준다.
     * ([size]는 서비스 설정이 늦게 바뀌면 잠깐 예전 크기를 줘서, 메뉴가 화면 아래로 숨을 수 있었다.)
     */
    fun now(context: Context): Point {
        val p = Point()
        runCatching {
            val d = context.getSystemService(android.hardware.display.DisplayManager::class.java)
                .getDisplay(android.view.Display.DEFAULT_DISPLAY)
            @Suppress("DEPRECATION") d.getRealSize(p)
        }
        return if (p.x > 0 && p.y > 0) p else size(context)
    }
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())

val BOLD: Typeface = Typeface.create(Typeface.DEFAULT, 700, false)
val HEAVY: Typeface = Typeface.create(Typeface.DEFAULT, 800, false)
val MEDIUM: Typeface = Typeface.create(Typeface.DEFAULT, 500, false)

fun roundRect(color: Int, radius: Float, strokeWidth: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
}

fun oval(color: Int, strokeWidth: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
    if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
}

fun pressable(content: Drawable, onDark: Boolean = false): Drawable =
    RippleDrawable(ColorStateList.valueOf(if (onDark) 0x33FFFFFF else 0x1A000000), content, null)

fun Context.label(text: CharSequence, sizeSp: Float, color: Int = Palette.TEXT, face: Typeface = Typeface.DEFAULT) =
    TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = face
        includeFontPadding = true
    }

fun Context.icon(res: Int, tint: Int, sizeDp: Int = 24) = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(tint)
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

/** 원형 아이콘 버튼 (44dp). */
fun Context.circleButton(res: Int, description: String, bg: Int, tint: Int, onClick: () -> Unit) = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(tint)
    background = pressable(oval(bg), onDark = bg == Palette.DARK)
    val pad = dp(12)
    setPadding(pad, pad, pad, pad)
    contentDescription = description
    setOnClickListener { onClick() }
    layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
}

fun Context.vbox(gap: Int = 0) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    if (gap > 0) {
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = GradientDrawable().apply { setSize(0, dp(gap)); setColor(0) }
    }
}

fun Context.hbox(gap: Int = 0) = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    if (gap > 0) {
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = GradientDrawable().apply { setSize(dp(gap), 0); setColor(0) }
    }
}

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)

/** 흰 카드. */
fun Context.card(radiusDp: Int = 22, padDp: Int = 18) = vbox().apply {
    background = roundRect(Palette.CARD, dp(radiusDp).toFloat())
    setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
}

/** 버튼처럼 쓰는 텍스트 (둥근 알약). */
fun Context.pillButton(text: String, bg: Int, fg: Int, iconRes: Int = 0, heightDp: Int = 52, onClick: () -> Unit) =
    hbox(8).apply {
        gravity = Gravity.CENTER
        background = pressable(roundRect(bg, dp(heightDp / 2).toFloat()), onDark = bg != Palette.CARD && bg != Palette.SOFT)
        isClickable = true
        isFocusable = true
        contentDescription = text
        if (iconRes != 0) addView(icon(iconRes, fg, 18))
        addView(label(text, 16f, fg, BOLD))
        setOnClickListener { onClick() }
        layoutParams = lp(MATCH, dp(heightDp))
    }

/** 숫자 칸. 흐린 예시 숫자(hint)는 넣지 않는다: 지운 칸에 숫자가 흐릿하게 남아 보임 (선우 12-12). */
fun Context.numberField(value: Long) = EditText(this).apply {
    setText(value.toString())
    inputType = InputType.TYPE_CLASS_NUMBER
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    setTextColor(Palette.TEXT)
    typeface = BOLD
    background = roundRect(Palette.BG, dp(14).toFloat())
    setPadding(dp(14), dp(10), dp(14), dp(10))
    minHeight = dp(48)
    setSingleLine()
    setSelectAllOnFocus(true)
}

fun EditText.longValue(default: Long, min: Long = 0, max: Long = Long.MAX_VALUE): Long =
    (text.toString().trim().toLongOrNull() ?: default).coerceIn(min, max)

fun EditText.onChange(block: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
    override fun afterTextChanged(s: Editable?) = block(s?.toString() ?: "")
})

/**
 * 알약 모양 선택 버튼 묶음. 고른 칸은 흰 바탕 + 굵은 글씨.
 * 반환값의 select(i)로 바꾸면 onSelect가 불린다.
 */
class Segment(context: Context, labels: List<String>, selected: Int, private val onSelect: (Int) -> Unit) {
    val view = context.hbox().apply {
        background = roundRect(Palette.SOFT, context.dp(24).toFloat())
        setPadding(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
        layoutParams = lp(MATCH, context.dp(48))
    }
    private val items = labels.mapIndexed { i, text ->
        context.label(text, 14f, Palette.TEXT2, MEDIUM).apply {
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { select(i) }
            view.addView(this, lp(0, MATCH, 1f))
        }
    }
    var index = selected
        private set

    init { paint() }

    fun select(i: Int) {
        if (i == index) return
        index = i
        paint()
        onSelect(i)
    }

    private fun paint() {
        items.forEachIndexed { i, t ->
            val on = i == index
            t.background = if (on) roundRect(Palette.CARD, t.context.dp(20).toFloat()) else null
            t.setTextColor(if (on) Palette.TEXT else Palette.TEXT2)
            t.typeface = if (on) BOLD else MEDIUM
        }
    }
}

/** 시스템 바 영역만큼 안쪽 여백을 더한다 (화면 끝까지 그리는 레이아웃용). */
fun Activity.applyInsets(view: View, top: Boolean = true, bottom: Boolean = true) {
    if (Build.VERSION.SDK_INT >= 30) {
        window.setDecorFitsSystemWindows(false)
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }
    val base = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
    view.setOnApplyWindowInsetsListener { v, insets ->
        val b: IntArray = if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            intArrayOf(i.left, i.top, i.right, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            intArrayOf(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
        }
        v.setPadding(base[0] + b[0], base[1] + if (top) b[1] else 0, base[2] + b[2], base[3] + if (bottom) b[3] else 0)
        insets
    }
    view.requestApplyInsets()
}

fun AlertDialog.tint(): AlertDialog {
    getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Palette.ACCENT)
    getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(Palette.TEXT2)
    getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(Palette.TEXT2)
    return this
}

fun AlertDialog.Builder.showTinted(): AlertDialog = show().tint()

/** 입력 창의 지금 상태(글자·체크·줄 수)를 한 줄로. 열 때와 달라졌는지 비교하는 데 쓴다. */
private fun View.formState(sb: StringBuilder = StringBuilder()): String {
    when (this) {
        is CompoundButton -> sb.append(isChecked).append('|')
        is TextView -> sb.append(text).append('|')
    }
    if (this is ViewGroup) { sb.append(childCount).append('['); for (i in 0 until childCount) getChildAt(i).formState(sb); sb.append(']') }
    return sb.toString()
}

/**
 * 입력 창 보호 (선우): 바깥을 누르거나 뒤로가기로 닫을 때, 입력을 고쳤으면 "저장하지 않고 닫을까요?"를 묻는다.
 * 고친 게 없으면 바로 닫힌다. 취소·저장 버튼은 그대로.
 */
fun AlertDialog.Builder.showGuarded(root: View): AlertDialog {
    val d = create()
    d.show()
    d.tint()
    val start = root.formState()
    val win = d.window ?: return d
    val cb = win.callback
    fun guard() {
        AlertDialog.Builder(d.context)
            .setTitle("저장하지 않고 닫을까요?")
            .setMessage("고친 내용이 사라집니다.")
            .setPositiveButton("닫기") { _, _ -> d.dismiss() }
            .setNegativeButton("계속 수정", null)
            .showTinted()
    }
    win.callback = object : android.view.Window.Callback by cb {
        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK && root.formState() != start) {
                if (e.action == KeyEvent.ACTION_UP) guard()
                return true
            }
            return cb.dispatchKeyEvent(e)
        }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            val v = win.decorView
            val outside = e.action == MotionEvent.ACTION_OUTSIDE ||
                (e.action == MotionEvent.ACTION_DOWN && (e.x < 0 || e.y < 0 || e.x > v.width || e.y > v.height))
            if (outside && root.formState() != start) { if (e.action == MotionEvent.ACTION_OUTSIDE || e.action == MotionEvent.ACTION_DOWN) guard(); return true }
            return cb.dispatchTouchEvent(e)
        }
    }
    return d
}

/** 시간 단위. */
enum class TimeUnitChoice(val label: String, val ms: Long) {
    MS("ms", 1),
    SEC("초", 1000),
    MIN("분", 60_000),
}

/**
 * 숫자 입력 + 단위 버튼(눌러서 ms → 초 → 분 순으로 바꿈). 값은 ms로 주고받는다.
 * 초·분에서는 소수(0.5초 등)도 넣을 수 있다.
 */
class TimeField(
    context: Context,
    valueMs: Long,
    private val units: List<TimeUnitChoice> = TimeUnitChoice.values().toList(),
) {
    private val field = context.numberField(0).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }
    private val unitButton = context.label("", 15f, Palette.TEXT, BOLD).apply {
        gravity = Gravity.CENTER
        background = pressable(roundRect(Palette.SOFT, context.dp(14).toFloat()))
        minWidth = context.dp(64)
        setPadding(context.dp(12), 0, context.dp(12), 0)
        isClickable = true
        contentDescription = "단위 바꾸기"
    }
    private var unit = bestUnit(valueMs)

    val view = context.hbox(8).apply {
        addView(field, lp(0, WRAP, 1f))
        addView(unitButton, lp(WRAP, context.dp(48)))
    }

    init {
        show(valueMs)
        unitButton.setOnClickListener {
            val current = valueMs(0)
            unit = units[(units.indexOf(unit) + 1) % units.size]
            show(current)
        }
    }

    private fun bestUnit(ms: Long): TimeUnitChoice =
        units.lastOrNull { ms >= it.ms && ms % (it.ms / 10).coerceAtLeast(1) == 0L } ?: units.first()

    private fun show(ms: Long) {
        unitButton.text = unit.label
        val v = ms.toDouble() / unit.ms
        field.setText(if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(v).trimEnd('0').trimEnd('.'))
    }

    fun valueMs(default: Long, min: Long = 0, max: Long = Long.MAX_VALUE): Long {
        val v = field.text.toString().trim().replace(',', '.').toDoubleOrNull() ?: return default.coerceIn(min, max)
        return (v * unit.ms).toLong().coerceIn(min, max)
    }
}


/** 값 표시가 붙은 슬라이더. */
fun Context.slider(min: Int, max: Int, value: Int, format: (Int) -> String, onChange: (Int) -> Unit): LinearLayout {
    val valueText = label(format(value), 14f, Palette.TEXT, BOLD)
    val bar = android.widget.SeekBar(this).apply {
        this.max = max - min
        progress = value - min
        progressTintList = ColorStateList.valueOf(Palette.ACCENT)
        thumbTintList = ColorStateList.valueOf(Palette.ACCENT)
        progressBackgroundTintList = ColorStateList.valueOf(Palette.LINE)
        setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, p: Int, fromUser: Boolean) {
                valueText.text = format(p + min)
                if (fromUser) onChange(p + min)
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
        })
    }
    return hbox(8).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(bar, lp(0, dp(44), 1f))
        addView(valueText, lp(dp(56), WRAP))
        valueText.gravity = Gravity.END
    }
}

/** 스위치 모양: 크게, 켜짐은 주황 꽉 채움·꺼짐은 진한 회색, 안에 '켜짐/꺼짐' 글자. */
fun android.widget.Switch.warmStyle() {
    val c = context
    // 손잡이: 흰 동그라미에 진한 테두리 (바탕이 흰색이어도 또렷하게).
    val knob = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Palette.CARD); setStroke(c.dp(2), SWITCH_KNOB_EDGE) }
    thumbDrawable = SizedDrawable(android.graphics.drawable.InsetDrawable(knob, c.dp(3)), c.dp(32), c.dp(32))
    trackDrawable = SwitchTrack(c)
    thumbTintList = null
    trackTintList = null
    showText = false
    switchMinWidth = c.dp(72)
}

/** 크기를 정해 둔 감싸기 드로어블. */
private class SizedDrawable(d: Drawable, private val w: Int, private val h: Int) :
    android.graphics.drawable.DrawableWrapper(d) {
    override fun getIntrinsicWidth() = w
    override fun getIntrinsicHeight() = h
}

/** 스위치 바탕: 상태에 따라 색과 글자를 바꿔 그린다. */
private class SwitchTrack(private val c: Context) : Drawable() {
    private var on = false
    private var a = 255
    private val bg = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val txt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.CARD
        typeface = HEAVY
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, c.resources.displayMetrics)
        textAlign = android.graphics.Paint.Align.CENTER
    }
    private val rect = android.graphics.RectF()

    override fun isStateful() = true
    override fun onStateChange(state: IntArray): Boolean {
        val v = state.contains(android.R.attr.state_checked)
        if (v == on) return false
        on = v
        invalidateSelf()
        return true
    }

    override fun draw(canvas: android.graphics.Canvas) {
        val b = bounds
        rect.set(b)
        val r = b.height() / 2f
        bg.color = if (on) SWITCH_ON else SWITCH_OFF
        bg.alpha = a
        canvas.drawRoundRect(rect, r, r, bg)
        val knob = b.height().toFloat()
        val cx = if (on) b.left + (b.width() - knob) / 2f + c.dp(2) else b.right - (b.width() - knob) / 2f - c.dp(2)
        val cy = b.exactCenterY() - (txt.descent() + txt.ascent()) / 2f
        canvas.drawText(if (on) "켜짐" else "꺼짐", cx, cy, txt)
    }

    override fun getIntrinsicWidth() = c.dp(72)
    override fun getIntrinsicHeight() = c.dp(32)
    override fun setAlpha(alpha: Int) { a = alpha; txt.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) { bg.colorFilter = cf; txt.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** 스위치 손잡이 테두리: 진한 글자색. */
private const val SWITCH_KNOB_EDGE = 0xFF24211D.toInt()

/** 켜진 스위치 바탕색: 녹색. */
private const val SWITCH_ON = 0xFF2E9E5B.toInt()

/** 꺼진 스위치 바탕색: 빨간색. */
private const val SWITCH_OFF = 0xFFD64541.toInt()
