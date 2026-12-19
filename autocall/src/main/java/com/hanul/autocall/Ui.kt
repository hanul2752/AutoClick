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

    // ---- 디자인 규칙 "깊이감·글로우" (선우 12-18): 색·그림자·모서리를 여기 한곳에서 정한다. ----
    /** 카드 가장자리 가는 선 (흰 카드가 크림 바탕에서 또렷하게). */
    val EDGE = 0xFFF0EBE2.toInt()
    /** 주 버튼 그라데이션: 위가 밝고 아래가 진함. */
    val ACCENT_TOP = 0xFFFF3B30.toInt()
    val ACCENT_BOTTOM = 0xFFE0001A.toInt()
    val ACCENT_EDGE = 0xFFC80015.toInt()
    /** 흰 버튼 그라데이션. */
    val RAISED_TOP = 0xFFFFFFFF.toInt()
    val RAISED_BOTTOM = 0xFFF1ECE2.toInt()
    val RAISED_EDGE = 0xFFE1D9CB.toInt()
    /** 보조(크림) 버튼 그라데이션. */
    val SOFT_TOP = 0xFFF4EFE6.toInt()
    val SOFT_BOTTOM = 0xFFE2DBCE.toInt()
    val SOFT_EDGE = 0xFFD9D1C2.toInt()
    /** 켜진 칸: 옅은 빨강 그라데이션 + 진한 빨강 글자. */
    val ON_TOP = 0xFFFFEAE7.toInt()
    val ON_BOTTOM = 0xFFFFCFCA.toInt()
    val ON_EDGE = 0xFFF4A7A0.toInt()
    val ON_TEXT = 0xFFB3001A.toInt()
    /** 그림자 색: 따뜻한 갈색(카드), 빨강(주 버튼·마크). */
    val SHADOW_WARM = 0xFF4A3A2A.toInt()
    val SHADOW_RED = 0xFFE0001A.toInt()
    /** 꺼진 칸의 점. */
    val DOT_OFF = 0xFFCFC8BC.toInt()
}

/** 카드 모서리(dp)·그림자 높이(dp) 기본값. */
object Look {
    const val CARD_RADIUS = 24
    const val TILE_RADIUS = 18
    const val CARD_LIFT = 3f
    const val BUTTON_LIFT = 4f
}

/** 그림자 띄우기: 높이(dp)와 그림자 색(spot). 배경 모양을 따라 그려진다. */
fun View.lift(dpValue: Float = Look.CARD_LIFT, spot: Int = Palette.SHADOW_WARM, alpha: Int = 0x40) {
    elevation = context.dp(dpValue).toFloat()
    outlineSpotShadowColor = (alpha shl 24) or (spot and 0xFFFFFF)
    outlineAmbientShadowColor = 0x14000000
}

/**
 * 입체 버튼 배경 (선우 12-18): 위→아래 그라데이션 + 윗선 하이라이트 + 아래 어두운 띠 + 가는 테두리.
 * 번쩍이는 광택은 쓰지 않는다. 그림자는 [lift]로 따로 준다.
 */
fun Context.raised(top: Int, bottom: Int, edge: Int, radius: Float, shade: Int = 0x26, shadeRgb: Int = 0x3A2A20): Drawable {
    val base = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
        cornerRadius = radius
        setStroke(dp(1), edge)
    }
    val sheen = GradientDrawable().apply {
        orientation = GradientDrawable.Orientation.TOP_BOTTOM
        cornerRadius = radius
        setColors(
            intArrayOf(0x4DFFFFFF, 0x00FFFFFF, shadeRgb and 0xFFFFFF, (shade shl 24) or (shadeRgb and 0xFFFFFF)),
            floatArrayOf(0f, 0.14f, 0.8f, 1f),
        )
    }
    return android.graphics.drawable.LayerDrawable(arrayOf(base, sheen))
}

/** 눌렀을 때 그림자가 줄어드는 높이 변화 (눌린 느낌). */
fun View.pressElevation(normalDp: Float, pressedDp: Float) {
    val n = context.dp(normalDp).toFloat()
    val p = context.dp(pressedDp).toFloat()
    val a = android.animation.StateListAnimator()
    a.addState(intArrayOf(android.R.attr.state_pressed), android.animation.ObjectAnimator.ofFloat(this, "elevation", p).setDuration(80))
    a.addState(intArrayOf(), android.animation.ObjectAnimator.ofFloat(this, "elevation", n).setDuration(80))
    stateListAnimator = a
}

/** 위아래 그라데이션 둥근 배경. */
fun gradientRect(top: Int, bottom: Int, radius: Float, strokeWidth: Int = 0, strokeColor: Int = 0) =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
        cornerRadius = radius
        if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
    }

/** 이미 만든 뷰를 흰 카드 모양(가는 선 + 그림자)으로 바꾼다. 눌리는 카드는 [press]. */
fun View.asCard(radiusDp: Int = Look.CARD_RADIUS, press: Boolean = false, fill: Int = Palette.CARD) {
    val d = roundRect(fill, context.dp(radiusDp).toFloat(), context.dp(1), Palette.RAISED_EDGE)
    background = if (press) pressable(d) else d
    lift(Look.CARD_LIFT, Palette.SHADOW_WARM, 0x40)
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

    /** 알림 권한(Android 13+)을 이미 물어봤는지 (한 번만 묻는다). */
    var notifAsked: Boolean
        get() = p.getBoolean("notif_asked", false)
        set(v) = p.edit().putBoolean("notif_asked", v).apply()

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

/** 바꿀 수 있는 값(입력 칸)의 바탕: 옅은 연분홍 + 붉은 얇은 테두리. 그냥 글씨와 구분된다 (선우 12-18). */
fun Context.inputBg(radiusDp: Int = 14) = roundRect(0xFFFFF3F0.toInt(), dp(radiusDp).toFloat(), dp(1), 0xFFEBA39B.toInt())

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
fun Context.card(radiusDp: Int = Look.CARD_RADIUS, padDp: Int = 18) = vbox().apply {
    asCard(radiusDp)
    setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
}

/** 버튼처럼 쓰는 텍스트 (둥근 알약). */
fun Context.pillButton(text: String, bg: Int, fg: Int, iconRes: Int = 0, heightDp: Int = 52, onClick: () -> Unit) =
    hbox(8).apply {
        gravity = Gravity.CENTER
        val r = dp(heightDp / 2).toFloat()
        when (bg) {
            // 주 버튼: 위가 밝은 빨강 그라데이션 + 빨간 그림자
            Palette.ACCENT -> {
                background = pressable(raised(Palette.ACCENT_TOP, Palette.ACCENT_BOTTOM, Palette.ACCENT_EDGE, r, 0x26, 0x960019), onDark = true)
                lift(6f, Palette.SHADOW_RED, 0x80); pressElevation(6f, 1f)
            }
            // 흰 버튼: 흰→크림 그라데이션 + 그림자
            Palette.CARD -> {
                background = pressable(raised(Palette.RAISED_TOP, Palette.RAISED_BOTTOM, Palette.RAISED_EDGE, r, 0x1A))
                lift(4f, Palette.SHADOW_WARM, 0x40); pressElevation(4f, 1f)
            }
            // 보조(크림) 버튼
            Palette.SOFT -> {
                background = pressable(raised(Palette.SOFT_TOP, Palette.SOFT_BOTTOM, Palette.SOFT_EDGE, r, 0x1A))
                lift(3f, Palette.SHADOW_WARM, 0x38); pressElevation(3f, 1f)
            }
            else -> background = pressable(roundRect(bg, r), onDark = true)
        }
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
    background = inputBg()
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
            if (on) t.lift(3f, Palette.SHADOW_WARM, 0x40) else t.elevation = 0f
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

/** 입력 창 보호 창을 밖에서 닫을 때 쓰는 손잡이. */
class GuardHandle { var closeThen: (() -> Unit) -> Unit = { it() } }

/**
 * 입력 창 보호 (선우): 바깥을 누르거나 뒤로가기로 닫을 때, 입력을 고쳤으면 "저장하지 않고 닫을까요?"를 묻는다.
 * 고친 게 없으면 바로 닫힌다. 취소·저장 버튼은 그대로.
 */
fun AlertDialog.Builder.showGuarded(root: View, handle: GuardHandle? = null): AlertDialog {
    val d = create()
    d.show()
    d.tint()
    val start = root.formState()
    val win = d.window ?: return d
    val cb = win.callback
    fun guard(after: (() -> Unit)? = null) {
        AlertDialog.Builder(d.context)
            .setTitle("저장하지 않고 닫을까요?")
            .setMessage("고친 내용이 사라집니다.")
            .setPositiveButton("닫기") { _, _ -> d.dismiss(); after?.invoke() }
            .setNegativeButton("계속 수정", null)
            .showTinted()
    }
    // 창 안 단추로 창을 닫고 다른 화면으로 갈 때도 바깥을 눌러 닫을 때와 같은 규칙 (고쳤으면 먼저 묻는다).
    handle?.closeThen = { after -> if (root.formState() != start) guard(after) else { d.dismiss(); after() } }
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
    // 손잡이: 테두리 없는 흰 동그라미 + 아래쪽에 은은한 그림자 (선우 12-18).
    val knob = android.graphics.drawable.LayerDrawable(arrayOf<Drawable>(
        GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x66000000) },
        GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Palette.CARD) },
    )).apply { setLayerInset(1, 0, 0, 0, c.dp(1)) }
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

/** 켜진 스위치 바탕색: 녹색. */
private const val SWITCH_ON = 0xFF2E9E5B.toInt()

/** 꺼진 스위치 바탕색: 빨간색. */
private const val SWITCH_OFF = 0xFFD64541.toInt()
