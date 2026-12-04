package com.hanul.autoclick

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
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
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
    val ACCENT = 0xFFC8461F.toInt()
    val ACCENT_SOFT = 0xFFFBE3D9.toInt()
    val LONG = 0xFF2F6B4F.toInt()
    val SWIPE = 0xFF4B4FC9.toInt()
    val TINTS = intArrayOf(0xFFFBE3D9.toInt(), 0xFFE3ECE4.toInt(), 0xFFE4E5F7.toInt(), 0xFFF4ECD3.toInt())

    /** 사용자가 고르는 색: 0 기본, 1 빨강, 2 파랑, 3 녹색. */
    val COLOR_NAMES = listOf("기본", "빨강", "파랑", "녹색")
    private val CHOICES = intArrayOf(0, 0xFFE5393B.toInt(), 0xFF2F6FED.toInt(), 0xFF1E9E5A.toInt())
    private fun custom(choice: Int) = choice in 1..3

    /** 타깃 원 색. 기본이면 종류별 색(탭 주황, 길게 녹색, 스와이프 남색). */
    fun marker(choice: Int, type: StepType) = if (custom(choice)) CHOICES[choice] else forType(type)
    /** 스와이프 화살표 색. */
    fun swipeLine(choice: Int) = if (custom(choice)) CHOICES[choice] else SWIPE
    /** 메뉴 바탕색. */
    fun menu(choice: Int) = if (custom(choice)) CHOICES[choice] else DARK
    /** 메뉴의 ▶ 버튼: 기본은 주황 바탕, 색을 고르면 흰 바탕에 그 색 아이콘. */
    fun menuPlayBg(choice: Int) = if (custom(choice)) CARD else ACCENT
    fun menuPlayIcon(choice: Int) = if (custom(choice)) CHOICES[choice] else CARD
    /** 접은 원의 실행 중 테두리. */
    fun menuRunningRing(choice: Int) = if (custom(choice)) CARD else ACCENT

    fun forType(type: StepType) = when (type) {
        StepType.TAP -> ACCENT
        StepType.LONG -> LONG
        StepType.SWIPE -> SWIPE
    }
}

class Prefs private constructor(private val p: SharedPreferences) {
    var lastScenarioId: String?
        get() = p.getString("last_id", null)
        set(v) = p.edit().putString("last_id", v).apply()

    var defaultDelayMs: Long
        get() = p.getLong("default_delay", 500)
        set(v) = p.edit().putLong("default_delay", v).apply()

    /** 화면 크기("가로x세로")별 메뉴 위치. */
    fun controllerPos(screenKey: String): Point? {
        val v = p.getString("ctrl_pos_$screenKey", null) ?: return null
        val parts = v.split(",").mapNotNull { it.toIntOrNull() }
        return if (parts.size == 2) Point(parts[0], parts[1]) else null
    }

    fun setControllerPos(screenKey: String, x: Int, y: Int) {
        p.edit().putString("ctrl_pos_$screenKey", "$x,$y").putInt("ctrl_x", x).putInt("ctrl_y", y).apply()
    }

    var controllerX: Int
        get() = p.getInt("ctrl_x", Int.MIN_VALUE)
        set(v) = p.edit().putInt("ctrl_x", v).apply()

    var controllerY: Int
        get() = p.getInt("ctrl_y", Int.MIN_VALUE)
        set(v) = p.edit().putInt("ctrl_y", v).apply()

    var askedNotification: Boolean
        get() = p.getBoolean("asked_notif", false)
        set(v) = p.edit().putBoolean("asked_notif", v).apply()

    /** 새 타깃 기본 누르는 시간. */
    var tapMs: Long
        get() = p.getLong("tap_ms", 40)
        set(v) = p.edit().putLong("tap_ms", v).apply()

    var longMs: Long
        get() = p.getLong("long_ms", 800)
        set(v) = p.edit().putLong("long_ms", v).apply()

    var swipeMs: Long
        get() = p.getLong("swipe_ms", 300)
        set(v) = p.edit().putLong("swipe_ms", v).apply()

    /** 새 시나리오 기본 정지 조건. */
    var repeatMode: RepeatMode
        get() = runCatching { RepeatMode.valueOf(p.getString("repeat_mode", null) ?: "") }.getOrDefault(RepeatMode.INFINITE)
        set(v) = p.edit().putString("repeat_mode", v.name).apply()

    var repeatCount: Int
        get() = p.getInt("repeat_count", 10)
        set(v) = p.edit().putInt("repeat_count", v).apply()

    var durationSec: Int
        get() = p.getInt("duration_sec", 600)
        set(v) = p.edit().putInt("duration_sec", v).apply()

    /** 타깃 원 지름(dp). */
    var markerDp: Int
        get() = p.getInt("marker_dp", 44).coerceIn(MARKER_MIN, MARKER_MAX)
        set(v) = p.edit().putInt("marker_dp", v).apply()

    /** 컨트롤러 크기(%). */
    var controllerScale: Int
        get() = p.getInt("ctrl_scale", 100).coerceIn(SCALE_MIN, SCALE_MAX)
        set(v) = p.edit().putInt("ctrl_scale", v).apply()

    var controllerCollapsed: Boolean
        get() = p.getBoolean("ctrl_collapsed", false)
        set(v) = p.edit().putBoolean("ctrl_collapsed", v).apply()

    /** 타깃 원 투명도 (0~100, 클수록 투명). */
    var markerTransparency: Int
        get() = p.getInt("marker_transp", 45).coerceIn(0, 100)
        set(v) = p.edit().putInt("marker_transp", v).apply()

    /** 메뉴 투명도 (0~100, 클수록 투명). */
    var controllerTransparency: Int
        get() = p.getInt("ctrl_transp", 0).coerceIn(0, 100)
        set(v) = p.edit().putInt("ctrl_transp", v).apply()

    /** 타깃 원 색 (Palette.COLOR_NAMES 순서). */
    var markerColor: Int
        get() = p.getInt("marker_color", 0).coerceIn(0, 3)
        set(v) = p.edit().putInt("marker_color", v).apply()

    /** 메뉴 색 (Palette.COLOR_NAMES 순서). */
    var menuColor: Int
        get() = p.getInt("menu_color", 0).coerceIn(0, 3)
        set(v) = p.edit().putInt("menu_color", v).apply()

    var controllerVertical: Boolean
        get() = p.getBoolean("ctrl_vertical", false)
        set(v) = p.edit().putBoolean("ctrl_vertical", v).apply()

    fun holdFor(type: StepType): Long = when (type) {
        StepType.TAP -> tapMs
        StepType.LONG -> longMs
        StepType.SWIPE -> swipeMs
    }

    /** 기본값을 넣은 새 타깃. */
    fun newStep(type: StepType, x: Int, y: Int) =
        Step(type, x, y, delayMs = defaultDelayMs, holdMs = holdFor(type))

    companion object {
        /** 투명도 100%여도 이만큼은 보인다. */
        const val MIN_ALPHA = 0.15f

        /** 투명도(0~100) → 화면 불투명도. 100이어도 MIN_ALPHA는 남긴다. */
        fun alphaFor(transparency: Int): Float = 1f - transparency.coerceIn(0, 100) / 100f * (1f - MIN_ALPHA)

        const val MARKER_MIN = 28
        const val MARKER_MAX = 72
        const val SCALE_MIN = 40
        const val SCALE_MAX = 140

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

fun Context.numberField(value: Long, hint: String = "") = EditText(this).apply {
    setText(value.toString())
    this.hint = hint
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
                onChange(p + min)
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
        })
    }
    return hbox(8).apply {
        addView(bar, lp(0, dp(44), 1f))
        addView(valueText, lp(dp(56), WRAP))
        valueText.gravity = Gravity.END
    }
}
