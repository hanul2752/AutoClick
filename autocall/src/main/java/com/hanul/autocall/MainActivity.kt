package com.hanul.autocall

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.widget.Toast

/** 바로콜 첫 화면: 띄우기, 기본설정, 도착지 규칙 목록, 최근 기록. */
/** 칸 파일 고르기 요청 번호. */
/** 설정 파일 고르기 요청 번호. */
private const val REQ_SETTINGS = 32

/** 기본 설정의 구간 할인·할증 한 줄: 시작 분·끝 분 칸과 단계(1~3). 금액은 단계 x 800원. */
private class DRow(val f: EditText, val t: EditText, var step: Int)

class MainActivity : Activity() {

    private lateinit var content: LinearLayout
    private val listener: () -> Unit = { runOnUiThread { render() } }
    private var editing = false

    private lateinit var scroll: ScrollView
    private lateinit var tabBar: LinearLayout
    /** 0 홈, 1 자동수락지역(누르면 지도 화면이 바로 열림), 2 상세설명 */
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = (savedInstanceState?.getInt("tab") ?: 0).coerceIn(0, 4)
        content = vbox(14).apply { setPadding(dp(20), dp(24), dp(20), dp(24)) }
        scroll = ScrollView(this).apply {
            clipToPadding = true
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        tabBar = hbox().apply {
            setBackgroundColor(Palette.CARD)
            elevation = dp(8).toFloat()
        }
        val root = vbox().apply {
            addView(scroll, lp(MATCH, 0, 1f))
            addView(tabBar, lp(MATCH, WRAP))
        }
        val frame = FrameLayout(this).apply { addView(root, FrameLayout.LayoutParams(MATCH, MATCH)) }
        setContentView(frame)
        applyInsets(scroll, top = true, bottom = false)
        applyInsets(tabBar, top = false, bottom = true)
        // 바로콜을 처음 열 때(앱을 새로 켤 때)만 번개가 반짝이는 큰 마크가 3초 로딩 효과 (선우 12-17). 콜 잡기와는 상관없는 화면 효과.
        if (savedInstanceState == null && !splashShown) {
            splashShown = true
            frame.addView(splashView(), FrameLayout.LayoutParams(MATCH, MATCH))
            val splash = frame.getChildAt(frame.childCount - 1)
            splash.postDelayed({
                splash.animate().alpha(0f).setDuration(250).withEndAction { frame.removeView(splash) }.start()
            }, 3000)
        }
    }

    /** 시작 화면: 번개가 반짝이는 큰 마크 (접힌 플로팅 메뉴의 찾는 중 마크와 같은 효과, 도는 테두리 없음, 선우 12-17). 화면을 누르면 바로 걷지 않는다(3초 고정). */
    private fun splashView() = FrameLayout(this).apply {
        setBackgroundColor(Palette.BG)
        isClickable = true
        val size = dp(200)
        val mark = FrameLayout(context).apply {
            background = oval(Palette.ACCENT)
            addView(StateIcon(context, dp(10).toFloat()).apply {
                shape = StateIcon.Shape.MARK
                color = Palette.ON_DARK
                markBg = Palette.ACCENT
                depth = true
                blink = true
            }, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        addView(vbox(16).apply {
            gravity = Gravity.CENTER
            addView(mark, lp(size, size))
            addView(label("바로콜", 24f, Palette.TEXT, HEAVY).apply { gravity = Gravity.CENTER })
        }, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tab != 0) { tab = 0; render(); return }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        CallService.addListener(listener)
        Updater.addListener(listener)
        CallLog.addListener(listener)
        Updater.autoCheck(this)
        render()
    }

    /** 메인 마크 후광 애니메이션 (작동 중에만). 앱이 뒤로 가면 멈춘다. */
    private val haloAnims = mutableListOf<android.animation.Animator>()

    override fun onPause() {
        haloAnims.forEach { it.cancel() }
        haloAnims.clear()
        CallService.removeListener(listener)
        Updater.removeListener(listener)
        CallLog.removeListener(listener)
        super.onPause()
    }

    private val cfg get() = ConfigStore.get(this)

    private fun save() {
        ConfigStore.save(this)
    }

    private fun render() {
        if (editing) return
        content.removeAllViews()
        renderTabs()
        when (tab) {
            0 -> {
                content.addView(homeHeader())
                (Updater.state as? Updater.State.Ready)?.let { content.addView(updateCard(it.release.version)) }
                if (CallService.instance == null) content.addView(serviceCard())
                content.addView(startCard())
                content.addView(presetCard())
                content.addView(fareTableCard())
                content.addView(commonCard())
            }
            4 -> {
                content.addView(backHeader("기록"))
                content.addView(logCard())
            }
            2 -> {
                content.addView(detailCard())
                // 경고 문구는 상세설명 맨 아래 (선우)
                content.addView(aboutCard())
            }
            else -> areaTab()
        }
    }

    private fun renderTabs() {
        tabBar.removeAllViews()
        val items = listOf("⚙" to "설정", "☰" to "자동수락지역", "?" to "도움말")
        items.forEachIndexed { i, (icon, name) ->
            // 탭 번호: 설정=3, 자동수락지역=1, 도움말=2
            val target = when (i) { 0 -> 3; 1 -> 1; else -> 2 }
            val color = if (target == tab) Palette.ACCENT else Palette.TEXT2
            tabBar.addView(vbox().apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(10))
                background = pressable(roundRect(0, 0f))
                isClickable = true
                addView(label(icon, 18f, color, BOLD).apply { gravity = Gravity.CENTER })
                addView(label(name, 12f, color, if (target == tab) HEAVY else MEDIUM).apply { gravity = Gravity.CENTER })
                setOnClickListener {
                    // 자동수락지역은 누르면 바로 지도가 열린다 (선우).
                    if (target == 1) startActivity(android.content.Intent(this@MainActivity, GridActivity::class.java))
                    // 설정은 요금설정 카드를 누른 것과 같은 기본 설정 변경 창이 열린다 (선우).
                    else if (target == 3) editCommon()
                    else if (tab != target) { tab = target; render(); scroll.scrollTo(0, 0) }
                }
            }, lp(0, WRAP, 1f))
        }
    }

    // region parts

    private fun header(title: String, sub: String = "") = hbox(8).apply {
        gravity = Gravity.BOTTOM
        addView(label(title, 28f, Palette.TEXT, HEAVY).apply { letterSpacing = -0.02f })
        if (sub.isNotEmpty()) addView(label(sub, 14f, Palette.TEXT2, BOLD).apply { setPadding(0, 0, 0, dp(5)) })
    }

    /** 메인 머리: 바로콜·버전, 오른쪽 위에 기록 한 칸 (시안). */
    private fun homeHeader() = hbox(8).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(header("바로콜", Updater.currentVersion(this@MainActivity)), lp(0, WRAP, 1f))
        addView(pillButton("기록 ▤", Palette.CARD, Palette.TEXT, heightDp = 40) { tab = 4; render(); scroll.scrollTo(0, 0) }
            .apply { setPadding(dp(16), 0, dp(16), 0) }, lp(WRAP, dp(40)))
    }

    private fun backHeader(title: String) = hbox(8).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(label("‹ $title", 24f, Palette.TEXT, HEAVY).apply {
            isClickable = true
            setOnClickListener { tab = 0; render(); scroll.scrollTo(0, 0) }
        })
    }

    private fun sectionTitle(title: String, action: String?, size: Float = 17f, onAction: () -> Unit = {}) = hbox().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(label(title, size, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
        if (action != null) addView(label(action, 14f, Palette.ACCENT, BOLD).apply {
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setPadding(dp(8), 0, dp(4), 0)
            isClickable = true
            setOnClickListener { onAction() }
        })
    }

    private fun updateCard(version: String) = hbox(12).apply {
        asCard()
        setPadding(dp(18), dp(14), dp(14), dp(14))
        val texts = vbox(2)
        texts.addView(label("새 버전 $version", 16f, Palette.TEXT, BOLD))
        texts.addView(label("받아 뒀습니다. 눌러서 설치하십시오.", 13f, Palette.TEXT2))
        addView(texts, lp(0, WRAP, 1f))
        addView(pillButton("설치", Palette.ACCENT, Palette.CARD, heightDp = 44) { Updater.install(this@MainActivity) }
            .apply { setPadding(dp(20), 0, dp(20), 0) }, lp(WRAP, dp(44)))
    }

    private fun serviceCard() = card(22, 18).apply {
        asCard()
        background = roundRect(Palette.CARD, dp(Look.CARD_RADIUS).toFloat(), dp(2), Palette.ACCENT)
        addView(label("접근성 서비스를 켜 주십시오", 16f, Palette.TEXT, BOLD))
        addView(label(
            "설정 › 접근성 › 설치된 앱 › 바로콜을 켜야 콜 화면을 읽고 누를 수 있습니다.\n" +
                "켜지지 않으면 앱 정보 › 오른쪽 위 ⋮ › '제한된 설정 허용'을 먼저 눌러 주십시오.",
            13f, Palette.TEXT2,
        ).apply { setLineSpacing(0f, 1.3f); setPadding(0, dp(6), 0, dp(14)) })
        val row = hbox(8)
        row.addView(pillButton("접근성 설정", Palette.ACCENT, Palette.CARD, heightDp = 44) {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }, lp(0, dp(44), 1f))
        row.addView(pillButton("앱 정보", Palette.SOFT, Palette.TEXT, heightDp = 44) {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        }, lp(0, dp(44), 1f))
        addView(row, lp(MATCH, WRAP))
    }

    /** B형 홈: 큰 바로콜 마크 하나. 누르면 플로팅 메뉴를 띄우고(또는 닫고) 콜 화면으로 돌아간다. */
    private fun startCard() = card(28, 20).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false // 후광이 마크 밖으로 퍼질 때 잘리지 않게
        val svc = CallService.instance
        // 마크 위 좌우: 티맵 수동(왼쪽)·카카오 수동(오른쪽). 상태 글자('대기 중' 등)는 뺐다 (선우 12-18).
        addView(boxRow(
            toggleBox("티맵 수동", cfg.tmapPractice, TEST_GREEN) { cfg.tmapPractice = it; save(); render() },
            toggleBox("카카오 수동", cfg.practice, TEST_GREEN) { cfg.practice = it; save(); render() },
        ), lp(MATCH, WRAP))
        // 바로콜 마크 (선우 12-12): 작동 중이면 번개 반짝임, 아니면 마크만. 바탕 실전 빨강 / 수동 수락 녹색.
        val test = cfg.practice || cfg.tmapPractice
        val running = svc?.running == true
        val markBg = if (test) TEST_GREEN else Palette.ACCENT
        val soft = if (test) TEST_SOFT else Palette.ACCENT_SOFT
        val ring = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            // 후광 (깊이감 디자인): 겹겹의 옅은 원. 작동 중이면 예전처럼 진한 테두리 빛.
            background = if (running) oval(0, dp(7), if (test) TEST_GLOW else LIVE_GLOW)
            else android.graphics.drawable.LayerDrawable(arrayOf<Drawable>(
                oval((if (test) TEST_GREEN else Palette.ACCENT) and 0xFFFFFF or 0x0D000000),
                oval((if (test) TEST_GREEN else Palette.ACCENT) and 0xFFFFFF or 0x14000000),
            )).apply { setLayerInset(1, dp(9), dp(9), dp(9), dp(9)) }
            val playing = svc?.showing == true
            // 퍼지는 후광 (선우 12-18): 작동 중일 때만, 3겹이 2.4초 주기로 0.8초씩 늦게 마크에서 바깥으로 퍼지며 옅어진다.
            if (running && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                val haloColor = if (test) TEST_GREEN else Palette.ACCENT
                haloAnims.forEach { it.cancel() }
                haloAnims.clear()
                for (i in 0 until 3) {
                    val h = View(context).apply {
                        background = oval(haloColor and 0xFFFFFF or 0x1F000000, dp(3), haloColor and 0xFFFFFF or 0x66000000)
                        alpha = 0f
                    }
                    addView(h, FrameLayout.LayoutParams(dp(126), dp(126), Gravity.CENTER))
                    val a = android.animation.ObjectAnimator.ofPropertyValuesHolder(
                        h,
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.55f),
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.55f),
                        android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 0.9f, 0f),
                    ).apply {
                        duration = 2400
                        startDelay = i * 800L
                        repeatCount = android.animation.ValueAnimator.INFINITE
                        interpolator = android.view.animation.DecelerateInterpolator()
                    }
                    haloAnims += a
                    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) { if (!a.isStarted) a.start() }
                        override fun onViewDetachedFromWindow(v: View) { a.cancel() }
                    })
                }
            }
            addView(FrameLayout(context).apply {
                background = pressable(android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(markBg)
                })
                // 완전한 원형으로 잘라 팔각형처럼 보이지 않게 (선우 12-18)
                outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) }
                }
                clipToOutline = true
                // 마크 아래 부드러운 그림자 (마크 모양·색은 그대로)
                lift(10f, if (test) TEST_GREEN else Palette.SHADOW_RED, 0x73)
                contentDescription = if (playing) "메뉴 닫기" else "바로콜 시작하기"
                setOnClickListener { toggleMenu() }
                addView(StateIcon(context, dp(8).toFloat()).apply {
                    shape = StateIcon.Shape.MARK
                    color = Palette.ON_DARK
                    this.markBg = markBg
                    depth = true
                    noBoltEdge = true
                    blinkMs = 1600L // 번개 반짝임: 1.6초 주기로 천천히, 100%↔35% (선우 12-18)
                    blinkMin = 0.35f
                    blink = running
                }, FrameLayout.LayoutParams(MATCH, MATCH))
            }, FrameLayout.LayoutParams(dp(126), dp(126), Gravity.CENTER))
        }
        // 마크 크기: 직전(180dp)의 70% = 126dp (선우 12-18, 30% 축소).
        addView(ring, lp(dp(158), dp(158)).apply { topMargin = dp(10) })
        // 자동 수락일 때만 표시. 마크와 '바로콜 시작하기' 글자 사이에 둔다 (선우 12-17).
        // 흰 알약 + 붉은 점. 작동 중일 때만 점이 천천히 깜빡인다 (깊이감 디자인).
        if (!cfg.practice) addView(label("자동 수락 모드", 13f, Palette.ACCENT, HEAVY).apply {
            gravity = Gravity.CENTER
            background = roundRect(Palette.CARD, dp(14).toFloat(), dp(1), 0xFFF0CFCB.toInt())
            lift(3f, Palette.SHADOW_RED, 0x33)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            val dot = oval(Palette.ACCENT).apply { setSize(dp(7), dp(7)) }
            setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
            compoundDrawablePadding = dp(8)
            if (running && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                val pulse = android.animation.ValueAnimator.ofInt(255, 90).apply {
                    duration = 1000
                    repeatMode = android.animation.ValueAnimator.REVERSE
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    addUpdateListener { dot.alpha = it.animatedValue as Int }
                }
                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) { pulse.start() }
                    override fun onViewDetachedFromWindow(v: View) { pulse.cancel() }
                })
            }
        }, lp(WRAP, WRAP).apply { topMargin = dp(6); bottomMargin = dp(4) })
        // 큰 제목 + 짧은 빨간 선
        addView(label(if (svc?.showing == true) "메뉴 닫기" else "바로콜 시작하기", 22f, Palette.TEXT, HEAVY).apply {
            gravity = Gravity.CENTER
            letterSpacing = -0.02f
            setPadding(0, dp(12), 0, dp(2))
        })
        addView(View(context).apply { background = roundRect(Palette.ACCENT, dp(2).toFloat()) }, lp(dp(28), dp(3)).apply { topMargin = dp(8) })
        addView(boxMenu(), lp(MATCH, WRAP).apply { topMargin = dp(10) })
    }

    /** 메인 화면 체크박스 뒤 글씨 (선우 12-13). */
    private val APPLY = "적용"

    /**
     * 눌러서 켜고 끄는 박스 하나 (깊이감 디자인): 켜짐은 옅은 색 그라데이션 + 진한 글자 + 색 점, 꺼짐은 흰 입체 버튼 + 회색 점.
     * [color]가 초록이면 초록 계열, 아니면 빨강 계열.
     */
    private fun toggleBox(name: String, on: Boolean, color: Int = Palette.ACCENT, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
        label(name, 15f, Palette.TEXT, MEDIUM).apply {
            val green = color == TEST_GREEN
            val textOn = if (green) 0xFF17703F.toInt() else Palette.ON_TEXT
            val dotOn = if (green) TEST_GREEN else Palette.ACCENT
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(54)
            setPadding(dp(16), dp(8), dp(12), dp(8))
            val r = dp(Look.TILE_RADIUS).toFloat()
            background = pressable(
                if (on) {
                    if (green) raised(0xFFEFFAF3.toInt(), 0xFFCDEFD9.toInt(), 0xFFA9DDBE.toInt(), r)
                    else raised(Palette.ON_TOP, Palette.ON_BOTTOM, Palette.ON_EDGE, r)
                } else raised(Palette.RAISED_TOP, Palette.RAISED_BOTTOM, Palette.RAISED_EDGE, r, 0x1A),
            )
            lift(4f, if (on && !green) Palette.SHADOW_RED else Palette.SHADOW_WARM, 0x40)
            pressElevation(4f, 1f)
            setTextColor(if (on) textOn else Palette.TEXT)
            typeface = if (on) BOLD else MEDIUM
            val dot = oval(if (on) dotOn else Palette.DOT_OFF).apply { setSize(dp(8), dp(8)) }
            setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
            compoundDrawablePadding = dp(10)
            isClickable = enabled
            alpha = if (enabled) 1f else 0.35f
            setOnClickListener { onChange(!on) }
        }

    private fun boxRow(vararg boxes: View) = hbox(8).apply {
        boxes.forEach { addView(it, lp(0, WRAP, 1f)) }
    }

    /**
     * 메인 박스 메뉴 (선우 12-17), 박스를 누르면 바로 켜고 끈 값이 저장된다.
     * 마크 위에 티맵 수동·카카오 수동, 마크 아래 1줄 구간 할인·할증·시외 할증 / 2줄 오픈콜 수동·제휴콜 수동.
     * 귀환모드는 기본 설정 안으로 옮겼다 (선우 12-18).
     */
    private fun boxMenu() = vbox(8).apply {
        addView(boxRow(
            toggleBox("구간 할인·할증", cfg.stepDownOn) { cfg.stepDownOn = it; save(); render() },
            toggleBox("시외 할증", cfg.ruralFareOn) { cfg.ruralFareOn = it; save(); render() },
        ))
        addView(boxRow(
            toggleBox("오픈콜 수동", cfg.manualOpen) { cfg.manualOpen = it; save(); render() },
            toggleBox("제휴콜 수동", cfg.manualAffiliate) { cfg.manualAffiliate = it; save(); render() },
        ))
    }

    private fun toggleMenu() {
        val s = CallService.instance
        if (s == null) {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        } else if (s.showing) {
            s.closeController()
        } else {
            s.showController()
            Toast.makeText(this, "콜 리스트 화면에서 ▶를 누르십시오", Toast.LENGTH_LONG).show()
            moveTaskToBack(true)
        }
    }

    private fun section(text: String) = label(text, 16f, Palette.TEXT, HEAVY).apply { setPadding(0, dp(18), 0, dp(2)) }

    private fun fieldLabel(text: String) = label(text, 13f, Palette.TEXT2, MEDIUM).apply { setPadding(0, dp(10), 0, dp(2)) }

    private fun textField(value: String, hint: String, multi: Boolean = false) = EditText(this).apply {
        setText(value)
        this.hint = hint
        if (multi) {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
        } else {
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
        }
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTextColor(Palette.TEXT)
        setHintTextColor(Palette.TEXT2)
    }

    private fun decimalField(value: Double) = EditText(this).apply {
        setText(if (value > 0) Text.km(value) else "")
        // 흐린 예시 숫자(hint) 없음: 지운 칸에 숫자가 흐릿하게 남아 보임 (선우 12-12)
        setSingleLine()
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        typeface = BOLD
        setTextColor(Palette.TEXT)
    }

    private fun unitRow(field: View, unit: String) = hbox(10).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(field, lp(0, WRAP, 1f))
        addView(label(unit, 15f, Palette.TEXT2, MEDIUM), lp(0, WRAP, 1f))
    }

    /** 켜고 끄는 줄: 스위치 대신 오른쪽 체크박스 (선우). */
    private fun switchRow(text: String, checked: Boolean, sub: String? = null, box: String = "", onChange: (Boolean) -> Unit) =
        excludeRow(text, checked, sub, box, onChange)

    /** 왼쪽에 이름·설명, 오른쪽에 '제외' 체크박스. */
    private fun excludeRow(text: String, checked: Boolean, sub: String?, box: String = "제외", onChange: (Boolean) -> Unit) = hbox(8).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        addView(vbox(0).apply {
            addView(label(text, 15f, Palette.TEXT, BOLD))
            if (!sub.isNullOrEmpty()) addView(label(sub, 13f, Palette.TEXT2).apply { setLineSpacing(0f, 1.2f) })
        }, lp(0, WRAP, 1f))
        addView(CheckBox(context).apply {
            this.text = box
            isChecked = checked
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Palette.TEXT)
            buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
            minHeight = dp(44)
            setOnCheckedChangeListener { _, v -> onChange(v) }
        }.also { box ->
            // 이름을 눌러도 체크가 바뀜 (흐린 줄은 안 바뀜)
            setOnClickListener { if (box.isEnabled) box.toggle() }
        })
    }

    /** 바로콜 상세설명: 설정 칸 없이 늘 그렇게 동작하는 것들 (선우: 맨 아래에, 알 수 있게만). */
    private fun detailCard() = card().apply {
        addView(label("바로콜 상세설명", 17f, Palette.TEXT, HEAVY))
        // 칸마다 이름 옆에 설명 (선우). 이름 null이면 설명만 한 줄.
        val parts: List<Pair<String, List<Pair<String?, String>>>> = listOf(
            "" to listOf(
                "최대 출발지 거리" to "콜을 잡는 최대 거리입니다. 모든 콜에 적용됩니다(귀환모드 포함).",
                "귀환모드" to "도착지에 넣은 글자(예: 청주시)가 있고 정한 금액 이상이면, 다른 조건은 보지 않고 출발지 거리만 보고 수락합니다. 지역 이름 하나로 그 안의 모든 구·동·읍·면·리가 잡힙니다(예: '청주시' 하나로 청주 전체, '진천읍'은 진천읍만). 도착지에 시·구 이름이 없어도 충북·충남·세종은 앱의 지역 목록으로 찾아 맞춥니다. 대전은 지역 목록이 없어 '대전시'와 함께 '대덕구, 유성구, 서구, 중구, 동구'도 넣어 주세요. 지역마다 '해당 시의 모든 지역'(기본) 또는 '콜수락지역만'(콜수락지도에 칠한 곳으로 가는 콜만, 칠한 칸이 없으면 모두)을 고릅니다. '요금설정' 바로 아래 칸에서 지역을 고치고, 켜고 끄는 것은 기본 설정 > 귀환모드의 '귀환모드 사용' 체크로만 합니다(상세 설정 체크와는 상관없습니다).",
                "콜 제외 단어" to "해당 단어가 있으면 콜을 제외합니다. '탁송'·'예약'은 설정과 상관없이 늘 제외합니다.",
                "동단위 색칠하기" to "지도 위 250m 칸을 눌러 가는 곳을 빨갛게 칠합니다. 칠한 곳으로 가는 콜은 조건이 맞으면 자동 수락합니다. 칠하지 않은 곳은 조건이 맞아도 상세 창만 띄워 두고 수락은 직접 누릅니다. 다만 비선호지역이고 설정 금액 이상이면 자동 수락합니다. 아래 '편집모드'를 켜야만 칠할 수 있습니다. 지도에 주황색 행정구역 경계가 보입니다. 아래 '동단위' 단추를 켜면 경계 안을 누를 때 그 동·리의 칸(경계가 지나가는 칸 포함)이 모두 칠해지거나 지워지고, 끄면 칸 하나씩 칠하고 지웁니다. 경계 정보가 없는 곳은 켜 둬도 칸 하나씩 칠합니다. '지도 세팅'에서 이름을 붙여 여러 개 저장하고 불러옵니다(삭제·같은 이름 덮어쓰기·칠한 칸을 저장하지 않고 불러올 때는 확인 창이 뜹니다). 지도 '저장'도 확인 후 저장됩니다. '현재위치'는 내 위치로 지도를 옮깁니다. 지도를 볼 때만 인터넷을 씁니다.",
                "선호도착지" to "출발지 거리만 맞으면 금액이 모자라도 상세 창을 띄워 두고 기다립니다. 수락은 직접 누릅니다. 잡을 수 있는 콜이 여럿이면 자동 수락할 콜을 먼저 고릅니다. 다만 맨 앞이 비선호지역으로 가는 콜이면 선호도착지 콜을 잡습니다. (예: 선호도착지 12,000원, 일반 20,000원 → 20,000원)",
                "선호도착지 할인 요금" to "선호도착지로 가는 콜은 기준 금액(구간 할인·할증 반영)보다 정한 금액(800·1,600·2,400원)만큼 싸도 자동 수락합니다. 선호도착지 전체에 값 하나입니다. 안 함이면 예전처럼 금액이 모자라면 상세를 열어 두고 수락은 직접 합니다. (예: 기준 20,000원, 할인 800원 → 19,200원부터 수락) 비선호지역 설정 금액과 기본요금 이하 수동 수락 규칙은 그대로입니다.",
                "선호도착지 추가 거리" to "선호도착지 콜은 최대 출발지 거리보다 '추가 거리'만큼 더 멀어도 잡습니다. 금액은 다른 콜과 같게 판단합니다(구간 할인·할증 그대로). 비워 두면 쓰지 않습니다. (예: 최대 3km, 추가 0.5km → 선호도착지 콜은 3.5km까지)",
            ),
            "요금설정" to listOf(
                "기본요금" to "금액이 기본요금(예: 12,000원) 이하인 콜은 상세 창만 띄워 두고 수락은 직접 합니다. 구간 할인을 해도 이 금액 밑으로는 내려가지 않습니다.",
                "구간 할인·할증 설정" to "운행 시간이 구간 안이면 기준표 금액에서 할인은 빼고 할증은 더합니다. '+ 구간 추가'로 구간을 더 넣으면(앞 구간 끝 다음 분부터 시작해 겹치지 않습니다) 종류 버튼을 누르면 할인(녹색)과 할증(빨강)이 바뀝니다. 금액은 단계 버튼으로 고르며 1단계 800원, 2단계 1,600원, 3단계 2,400원입니다. 겹치는 시간은 금액이 모두 합산됩니다. (예: 6~20분 할인 1단계, 15~20분 할인 1단계 → 6~14분 800원, 15~20분 1,600원 할인) 줄 끝 적용 체크를 끄면 그 줄은 쓰지 않습니다. 줄을 길게 누르면 확인 후 지울 수 있습니다.",
                "구간 조정 안 하는 콜" to "시외 콜(출발이나 도착이 군·읍·면·리)과 비선호지역 콜은 구간 할인·할증을 하지 않습니다. 시외 할증을 꺼 두어도 같습니다.",
                "시외 할증" to "출발지나 도착지가 군·읍·면(리 포함)이면 기준표 금액에 총 운행 시간 1분당 정한 금액(기본 +100원)을 더합니다.",
                "비선호지역" to "칸마다 지역명(쉼표로 여러 개, 글씨로 직접 입력)과 금액을 넣습니다. 정한 금액(예: 2만원) 이상이면 수락합니다. 그보다 적으면 상세 창만 띄워 두고 수락은 직접 누릅니다. 계산 금액(기준표 + 시외 할증)보다 적으면 잡지 않습니다. 계산 금액이 더 크면 계산 금액을 쓰고, 여러 칸에 들면 가장 큰 금액을 씁니다.",
                "인접동" to "줄 끝 적용 체크를 끄면 쓰지 않습니다. 도착지가 칠한 곳이고 출발지 동과 같거나 맞닿은 동이면, 기준표 금액보다 낮아도 '금액' 이상이면 자동 수락합니다. 금액 0은 안 씀입니다. 비선호지역과 칠하지 않은 곳, 출발이나 도착에 군·읍·면·리가 있는 콜은 쓰지 않고 기존 최저 요금을 따릅니다.",
                "시내로 보기" to "면·리지만 시내 바로 옆인 곳(예: 가마리)을 넣습니다. 도착지(출발지)가 그 지역의 칠한 칸에 맞으면 시내 동처럼 판단합니다. 비선호지역·군·읍·면 대기·시외 할증을 보지 않고 구간 할인·할증을 합니다. 번지 없이 '가마리'만 나오면 평소대로 판단합니다.",
            ),
            "상세 설정" to listOf(
                "전체 스위치" to "끄면 상세 설정 안의 것만 꺼집니다(귀환모드는 영향 없음). 콜 제외 단어·선호도착지·비선호지역·시내로 보기를 쓰지 않습니다(탁송·예약은 늘 제외). 요금설정·앱 동작은 그대로입니다. 안에 넣어 둔 값은 기억해 두었다가 다시 켜면 그대로 씁니다.",
            ),
            "앱 동작" to listOf(
                "시작" to "콜 리스트에 직접 들어간 뒤 ▶를 누릅니다. 바로콜은 콜 앱을 열거나 '콜 리스트'를 대신 누르지 않습니다.",
                "찾는 순서" to "새로고침 → 팝업은 확인을 눌러 상세에서 판정 → 콜카드는 무조건 눌러 상세에서 판정 → 목록에서 맞을 만한 콜을 눌러 상세에서 판정합니다.",
                "새로고침 간격" to "새로고침 버튼을 누르는 간격입니다(1~10초, 기본 3초). 눌렀다는 것을 들키지 않게 실제로는 여기에 0~1초가 더 붙습니다.",
                "자동 닫기" to "안 맞는 콜과 창만 띄워 두는 콜은 정한 시간(기본 3초) 보여 준 뒤 닫습니다. 직접 다른 콜로 바꿔 열면 시간을 처음부터 다시 셉니다.",
                "운행 끝난 뒤 재시작 창" to "켜 두면(기본) 운행이 끝나고 30초 뒤에 '바로콜을 재시작 하시겠습니까?' 창이 뜹니다. 끄면 창을 띄우지 않습니다.",
                "귀가지원콜" to "귀가지원콜 창은 알아보기만 하고 아무것도 누르지 않습니다. 수락·거절은 직접 누릅니다.",
                "본 콜" to "상세에서 본 콜은 5분 동안 다시 열지 않습니다. 금액이 오르면 다시 엽니다.",
                "수락 뒤" to "수락하면 찾기를 멈추고 플로팅 메뉴에 '운행 중'이 표시됩니다. 접었다 펴도 계속 보입니다. 운행이 끝나면 대기 상태가 되고 30초 뒤에 '바로콜을 재시작 하시겠습니까?' 창이 뜹니다. 재시작을 누르면 다시 시작하고 취소는 닫기만 합니다.",
                "플로팅 메뉴 위치 초기화" to "메뉴가 화면 밖으로 숨었을 때 누르면 처음 자리(오른쪽 위쪽)로 돌아옵니다. 저장을 누르지 않아도 바로 적용됩니다.",
                "설정 프리셋" to "메인 화면에서 현재 설정 전체(지도 칸·지도 세팅 포함)를 이름을 붙여 저장해 두고, 이름 버튼을 누르면 바로 그 설정으로 바뀝니다. 불러오거나 저장한 프리셋이 ●로 표시되고, 설정을 고치면 '수정됨'이 뜹니다. '저장' 버튼은 확인 후 현재 설정을 그 프리셋에 바로 덮어씁니다(자동 저장은 아닙니다). 수정한 채 다른 프리셋을 누르면 수정이 사라진다고 먼저 묻습니다. 길게 누르면 덮어쓰기·이름 바꾸기·삭제. 카카오·티맵 수동 수락 스위치는 바뀌지 않습니다. 폰에만 저장됩니다.",
                "설정 공유" to "기본 설정 맨 아래(앱 동작) 단추입니다. 콜수락지도·지역·요금 등 설정 전체를 파일 하나로 주고받습니다. '설정 가져오기'는 현재 설정을 바꾸지 않고 이름을 정해 새 프리셋으로 넣은 뒤 '바로 적용할까요?'를 묻습니다(같은 이름이면 덮어쓸지 확인). PC에서 칠한 칸 파일은 확인 후 칸만 바꿉니다.",
                "확인 창" to "되돌리기 어려운 동작(프리셋·지도 세팅 저장·삭제·덮어쓰기, 구간·비선호지역 칸 삭제 등) 앞에서는 한 번 더 묻습니다. 기본설정·귀환모드 편집·프리셋 이름 창은 고친 뒤 바깥을 누르거나 뒤로가기로 닫을 때만 '저장하지 않고 닫을까요?'를 묻습니다. 콜 수락·누르기 같은 운행 중 동작에는 묻지 않습니다.",
            ),
            "창만 띄워 두는 콜 (수락은 직접)" to listOf(
                "기본요금 이하" to "금액이 기본요금(예: 12,000원) 이하면 상세 창만 띄워 두고 기다립니다.",
                "제휴 + 경유" to "제휴와 경유가 둘 다 있는 콜은 상세 창만 띄워 두고 기다립니다.",
                "오픈콜·제휴콜 수동 수락" to "제휴콜은 '제휴' 표시나 '도착지를 확인해주세요!' 창이 뜨는 콜입니다. 적용에 체크하면 그 콜도 상세 창을 열어 조건을 봅니다. 조건이 맞아도 수락은 누르지 않고, 자동 닫기 시간(기본 3초) 뒤 닫습니다. 체크를 끄면 일반 콜과 같이 자동 수락합니다. 메인 화면의 '오픈콜 수동'·'제휴콜 수동' 박스와 같은 값입니다.",
            ),
        )
        parts.forEach { (title, rows) ->
            if (title.isEmpty()) addView(View(context), lp(MATCH, dp(8)))
            else addView(label(title, 14f, Palette.ACCENT, HEAVY).apply { setPadding(0, dp(14), 0, dp(4)) })
            rows.forEach { (name, text) ->
                if (name == null) {
                    addView(label(text, 12f, Palette.TEXT2).apply { setLineSpacing(0f, 1.3f); setPadding(0, dp(2), 0, dp(4)) })
                } else addView(hbox(10).apply {
                    gravity = Gravity.TOP
                    setPadding(0, dp(4), 0, dp(4))
                    addView(label(name, 13f, Palette.TEXT, BOLD), lp(dp(100), WRAP))
                    addView(label(text, 13f, Palette.TEXT2).apply { setLineSpacing(0f, 1.3f) }, lp(0, WRAP, 1f))
                }, lp(MATCH, WRAP))
            }
        }
    }

    /** 기본설정 요약: 누르면 편집 창. */
    private fun commonCard() = card().apply {
        val c = cfg
        addView(hbox().apply {
            addView(label("기본설정 변경", 17f, Palette.ACCENT, HEAVY), lp(0, WRAP, 1f))
            addView(label("›", 20f, Palette.ACCENT, HEAVY))
        }, lp(MATCH, WRAP).apply { bottomMargin = dp(4) })
        // 순서 (선우 12-18): 기본설정 창과 같은 순서. 요금설정 → 상세 설정 → 수동 수락 → 앱 동작(맨 아래). 새로고침 앱과 간격은 한 줄.
        val groups = listOf(
            "요금설정" to listOf(
                "최대 출발지 거리" to Text.km(c.maxStartKm) + "km",
                "기본요금" to "${minSec(c.baseMinutes)}까지 %,d원".format(c.basePrice),
                "구간 할인·할증" to (if (c.stepDownOn && c.discounts.isNotEmpty()) Config.discountPlan(c.discounts).joinToString("\n") { (if (it.from == it.to) "${it.from}분" else "${it.from}~${it.to}분") + (if (it.plus) " 할증 " else " 할인 ") + "${Math.round(it.price / Discount.STEP.toDouble()).toInt().coerceAtLeast(1)}단계" }.ifEmpty { "안 함" } else "안 함"),
            ),
            "상세 설정" to listOf(
                "상세 설정" to if (c.detailOn) "켜짐" else "꺼짐",
                "선호도착지" to (Text.words(c.preferred).joinToString(", ").ifEmpty { "없음" } + (if (c.preferKm > 0) " · 추가 ${Text.km(c.preferKm)}km" else "") + (if (c.preferDiscount > 0) " · 할인 %,d원".format(c.preferDiscount) else "")),
                "비선호지역" to (c.dislikes.filter { it.enabled }.takeIf { it.isNotEmpty() }?.joinToString("\n") { d -> Text.words(d.places).joinToString(", ") + " %,d원 이상".format(d.price) } ?: "없음"),
                "콜 제외 단어" to Text.words(c.never).joinToString(", ").ifEmpty { "없음" },
                "시내로 보기" to Text.words(c.city).joinToString(", ").ifEmpty { "없음" },
            ),
            "수동 수락" to listOf(
                "제휴콜 수동" to if (c.manualAffiliate) "켜짐" else "꺼짐",
                "오픈콜 수동" to if (c.manualOpen) "켜짐" else "꺼짐",
                "티맵 수동" to if (c.tmapPractice) "켜짐" else "꺼짐",
                "카카오 수동" to if (c.practice) "켜짐" else "꺼짐",
            ),
            "앱 동작" to listOf(
                "새로고침" to (when (c.refreshApps) { "tmap" -> "티맵"; "both" -> "카카오, 티맵"; else -> "카카오" } + " · ${c.refreshMs / 1000}초마다"),
                "자동 닫기" to "안 맞는 콜 ${c.closeSec}초 뒤",
            ),
        )
        // 묶음 제목·굵은 선·값 칩은 쓰지 않는다: 순서만 묶음대로 이어 붙이고, 줄 모양은 2.54.0과 같다 (선우 12-18).
        groups.flatMap { it.second }.forEachIndexed { i, (k, v) ->
            if (i > 0) addView(View(context).apply { setBackgroundColor(Palette.LINE) }, lp(MATCH, 1))
            addView(hbox(12).apply {
                setPadding(0, dp(8), 0, dp(8))
                addView(label(k, 13f, Palette.TEXT2))
                addView(label(v, 13f, Palette.TEXT, BOLD).apply { gravity = Gravity.END }, lp(0, WRAP, 1f))
            }, lp(MATCH, WRAP))
        }
        isClickable = true
        asCard(press = true)
        setOnClickListener { editCommon() }
    }

    /** 현재 적용된 요금표 (선우 12-17, 이름 12-18): 5~60분 수락 최소 요금표. 계산은 Config.fareTable. */
    private fun fareTableCard() = card().apply {
        addView(hbox().apply {
            addView(label("현재 적용된 요금표", 17f, Palette.ACCENT, HEAVY), lp(0, WRAP, 1f))
            addView(label("›", 20f, Palette.ACCENT, HEAVY))
        }, lp(MATCH, WRAP))
        isClickable = true
        asCard(press = true)
        setOnClickListener { showFareTable() }
    }

    private fun showFareTable() {
        val rows = cfg.fareTable()
        val rural = rows.any { it.ruralFare != null }
        // 글씨는 전부 크고 굵게(분 20, 요금 21, 기준·조정·시외 17, 머리글 16), 줄 간격은 좁게 (선우 12-18).
        fun cell(text: String, w: Float, color: Int = Palette.TEXT, face: Typeface = BOLD, end: Boolean = false, size: Float = 17f) =
            label(text, size, color, face).apply {
                // 적용된 설정이 둘 이상이면 줄을 바꿔 여러 줄, 한 줄 안에서는 칸에 맞춰 글씨를 줄임
                maxLines = text.count { it == '\n' } + 1
                if (end) gravity = Gravity.END
                setLineSpacing(0f, 1.1f)
                // 칸보다 길면 글씨를 줄여 한 줄에 맞춘다 (최소 10sp).
                setAutoSizeTextTypeUniformWithConfiguration(13, size.toInt(), 1, TypedValue.COMPLEX_UNIT_SP)
            }.let { it to w }
        fun line(a: Pair<TextView, Float>, b: Pair<TextView, Float>, c: Pair<TextView, Float>, pad: Int = 9) = hbox(8).apply {
            setPadding(0, dp(pad), 0, dp(pad))
            listOf(a, b, c).forEach { (v, w) -> addView(v, lp(0, WRAP, w)) }
        }
        val box = vbox().apply {
            setPadding(dp(14), dp(4), dp(14), 0)
            addView(line(cell("분", 1.3f, Palette.TEXT2, size = 16f), cell("기준표 · 구간 조정", 5f, Palette.TEXT2, size = 16f), cell("요금", 3f, Palette.TEXT2, end = true, size = 16f), pad = 4))
            rows.forEach { r ->
                addView(View(context).apply { setBackgroundColor(Palette.EDGE) }, lp(MATCH, 1))
                addView(line(
                    cell("${r.minutes}", 1.3f, face = BOLD, size = 20f),
                    cell("기준 %,d".format(r.base) + (if (r.adjust != 0) "\n구간 ${if (r.adjust > 0) "할증 +" else "할인 -"}%,d".format(Math.abs(r.adjust)) else ""), 5f),
                    cell("%,d원".format(r.fare), 3f, if (r.adjust != 0) Palette.ACCENT else Palette.TEXT, BOLD, end = true, size = 21f),
                ))
                r.ruralFare?.let {
                    addView(line(cell("", 1.3f), cell("시외", 5f, Palette.TEXT2), cell("+%,d원".format(it), 3f, Palette.TEXT2, end = true), pad = 5))
                }
            }
        }
        AlertDialog.Builder(this)
            .setTitle("현재 적용된 요금표")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("닫기", null)
            .showTinted()
    }

    /**
     * 설정 프리셋 (선우 12-17): 이름 붙여 저장한 설정(지도 포함 전체)을 버튼 한 번으로 바꾼다.
     * 버튼을 누르면 바로 적용, 길게 누르면 덮어쓰기·이름 바꾸기·삭제. '+ 현재 설정 저장'으로 계속 추가.
     */
    private fun presetCard() = card().apply {
        addView(label("설정 프리셋", 17f, Palette.TEXT, HEAVY))
        val names = Presets.names(context)
        if (names.isEmpty()) addView(label("현재 설정을 이름 붙여 저장해 두면 버튼 한 번으로 바꿀 수 있습니다. 불러온 프리셋은 ●로 표시되고, 설정을 고치면 '수정됨'과 함께 '저장' 버튼으로 한 번에 덮어씁니다.", 13f, Palette.TEXT2).apply { setPadding(0, dp(6), 0, dp(2)) })
        val active = Presets.active(context)
        names.forEach { name ->
            // 활성 프리셋: 마지막으로 불러오거나 저장한 것. 설정을 고쳐서 달라졌으면 '수정됨'을 붙이고 저장 버튼을 강조한다.
            val on = name == active
            val changed = on && !Presets.matches(context, name, cfg)
            addView(hbox(8).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(pillButton((if (on) "● " else "") + name + (if (changed) " · 수정됨" else ""), if (on) Palette.ACCENT else Palette.CARD, if (on) Palette.CARD else Palette.TEXT, heightDp = 48) {
                    val load = {
                        if (Presets.apply(this@MainActivity, name)) {
                            render()
                            Toast.makeText(this@MainActivity, "'$name' 설정으로 바꿨습니다", Toast.LENGTH_SHORT).show()
                        } else Toast.makeText(this@MainActivity, "불러오지 못했습니다", Toast.LENGTH_SHORT).show()
                    }
                    // 활성 프리셋을 고친 뒤 저장 안 했으면 불러올 때 그 수정이 사라지므로 한 번 묻는다
                    val lost = active.isNotEmpty() && !Presets.matches(context, active, cfg)
                    if (lost) confirmAction("저장하지 않은 수정이 사라집니다. '$name'(으)로 바꾸시겠습니까?", "바꾸기") { load() } else load()
                }.apply { setOnLongClickListener { presetMenu(name); true } }, lp(0, dp(48), 1f))
                // 바로 저장 (선우): 이름을 다시 넣지 않고 현재 설정을 이 프리셋에 바로 덮어쓴다
                addView(pillButton("저장", if (changed) Palette.ACCENT else Palette.SOFT, if (changed) Palette.CARD else Palette.ACCENT, heightDp = 48) { confirmAction("현재 설정을 '$name'에 덮어쓰시겠습니까?", "저장") { savePreset(name) } }, lp(dp(72), dp(48)))
            }, lp(MATCH, dp(48)).apply { topMargin = dp(8) })
        }
        addView(pillButton("+ 현재 설정 저장", Palette.SOFT, Palette.ACCENT, heightDp = 44) { askPresetName("") { n -> savePreset(n) } }, lp(MATCH, dp(44)).apply { topMargin = dp(10) })
    }

    /** 실수로 누르기 쉬운 버튼 앞에서 다시 묻는 창 (선우). */
    private fun confirmAction(title: String, ok: String, onOk: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setPositiveButton(ok) { _, _ -> onOk() }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    private fun savePreset(name: String) {
        if (Presets.save(this, name, cfg, MapSets.all(this))) {
            render()
            Toast.makeText(this, "'${name.trim()}' 저장했습니다", Toast.LENGTH_SHORT).show()
        }
    }

    /** 이름 입력 창. */
    private fun askPresetName(initial: String, rename: Boolean = false, onName: (String) -> Unit) {
        val field = textField(initial, "예: 낮 근무, 야간")
        val frame = FrameLayout(this).apply { setPadding(dp(22), dp(8), dp(22), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle("프리셋 이름")
            .setView(frame)
            .setPositiveButton("저장") { _, _ ->
                val n = field.text.toString().trim()
                if (n.isEmpty()) { Toast.makeText(this, "이름을 넣어 주세요", Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                if (!rename && n in Presets.names(this) && n != initial) {
                    AlertDialog.Builder(this).setTitle("'$n'을(를) 덮어쓰시겠습니까?")
                        .setPositiveButton("덮어쓰기") { _, _ -> onName(n) }
                        .setNegativeButton("취소", null).showTinted()
                } else onName(n)
            }
            .setNegativeButton("취소", null)
            .showGuarded(frame)
    }

    private fun presetMenu(name: String) {
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(arrayOf("현재 설정으로 덮어쓰기", "이름 바꾸기", "삭제")) { _, i ->
                when (i) {
                    0 -> confirmAction("현재 설정을 '$name'에 덮어쓰시겠습니까?", "덮어쓰기") { savePreset(name) }
                    1 -> askPresetName(name, rename = true) { n -> if (Presets.rename(this, name, n)) render() else Toast.makeText(this, "이름을 바꾸지 못했습니다", Toast.LENGTH_SHORT).show() }
                    else -> AlertDialog.Builder(this).setTitle("'$name'을(를) 삭제하시겠습니까?")
                        .setPositiveButton("삭제") { _, _ -> Presets.delete(this, name); render() }
                        .setNegativeButton("취소", null).showTinted()
                }
            }
            .showTinted()
    }

    /** 설정 공유하기 / 가져오기: 메인 맨 아래 (선우 12-17). 지도·지역·요금 등 설정 전체를 파일 하나로. */
    private fun shareCard() = card().apply {
        addView(hbox(8).apply {
            addView(pillButton("설정 공유하기", Palette.ACCENT, Palette.CARD, heightDp = 48) { shareSettings() }, lp(0, WRAP, 1f))
            addView(pillButton("설정 가져오기", Palette.CARD, Palette.TEXT, heightDp = 48) { pickSettingsFile() }, lp(0, WRAP, 1f))
        }, lp(MATCH, WRAP))
    }

    /** 고정 금액 지역 한 줄. onChange: 고치거나 지운 뒤 다시 그리기. */
    private fun fixedRow(f: FixedArea, bg: Int, dislike: Boolean = false, onChange: () -> Unit) = hbox(10).apply {
        asCard(press = true, fill = bg)
        setPadding(dp(18), dp(12), dp(10), dp(12))
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        alpha = if (f.enabled) 1f else 0.5f
        val texts = vbox(2)
        texts.addView(hbox(6).apply {
            // 귀환모드도 이름 대신 넣은 글자를 굵게 (선우: 이름 글자 삭제)
            addView(label(Text.words(f.places).joinToString(", ") { if (dislike) Korea.short(it) else it }.ifEmpty { "지역 없음" }, 15f, Palette.TEXT, BOLD).apply { maxLines = 3 }, lp(0, WRAP, 1f))
            addView(label("%,d원 이상".format(f.price), 12f, Palette.ACCENT, HEAVY))
        }, lp(MATCH, WRAP))
        addView(texts, lp(0, WRAP, 1f))
        addView(CheckBox(context).apply {
            isChecked = f.enabled
            buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
            setOnCheckedChangeListener { _, v -> f.enabled = v; save(); render(); onChange() }
        })
        setOnClickListener { editFixed(f, onChange) }
        layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(8) }
    }

    private fun editFixed(f: FixedArea?, onChange: () -> Unit = {}) {
        val item = f ?: FixedArea()
        val places = textField(item.places, "예: 청주시, 세종시", multi = true)
        val price = numberField(item.price.toLong())
        lateinit var allBox: CheckBox
        lateinit var paintedBox: CheckBox
        val box = vbox(2).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(fieldLabel("지역명 · 쉼표로 여러 개"))
            addView(places, lp(MATCH, WRAP))
            addView(fieldLabel("금액"))
            addView(unitRow(price, "원 이상이면 무조건 수락"), lp(MATCH, WRAP))
            // 옵션 (선우): 이 지역에 속한 모든 곳 / 콜수락지도에 칠한 곳만. 둘 중 하나만 체크.
            addView(fieldLabel("잡을 곳"))
            fun check(text: String, on: Boolean) = CheckBox(context).apply {
                this.text = text
                isChecked = on
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(Palette.TEXT)
                buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
                minHeight = dp(44)
            }
            allBox = check("해당 시에 속한 모든 지역", !item.paintedOnly)
            paintedBox = check("해당 지역 콜수락지역만", item.paintedOnly)
            allBox.setOnCheckedChangeListener { _, v -> if (v) paintedBox.isChecked = false else if (!paintedBox.isChecked) allBox.isChecked = true }
            paintedBox.setOnCheckedChangeListener { _, v -> if (v) allBox.isChecked = false else if (!allBox.isChecked) paintedBox.isChecked = true }
            addView(allBox, lp(MATCH, WRAP))
            addView(paintedBox, lp(MATCH, WRAP))
        }
        val b = AlertDialog.Builder(this)
            .setTitle(if (f == null) "새 귀환모드 지역" else "귀환모드")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                item.places = places.text.toString().trim()
                item.name = Text.words(item.places).firstOrNull() ?: "지역"
                item.price = price.longValue(0, 0, 10_000_000).toInt()
                item.paintedOnly = paintedBox.isChecked
                if (f == null) cfg.fixedAreas += item
                save()
                render()
                onChange()
            }
            .setNegativeButton("취소", null)
        if (f != null) b.setNeutralButton("삭제") { _, _ ->
            AlertDialog.Builder(this)
                .setTitle("'${Text.words(f.places).joinToString(", ").ifEmpty { f.name }}'을(를) 삭제하시겠습니까?")
                .setPositiveButton("삭제") { _, _ -> cfg.fixedAreas.remove(f); save(); render(); onChange() }
                .setNegativeButton("취소", null)
                .showTinted()
        }
        b.showGuarded(box)
    }

    private fun logCard() = card().apply {
        val log = CallLog.all(context)
        addView(hbox().apply {
            addView(label("기록", 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
            if (log.isNotEmpty()) addView(label("지우기", 14f, Palette.TEXT2, BOLD).apply {
                minHeight = dp(44)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), 0, dp(8), 0)
                isClickable = true
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("기록을 모두 지우시겠습니까?")
                        .setPositiveButton("지우기") { _, _ -> CallLog.clear(context) }
                        .setNegativeButton("취소", null)
                        .showTinted()
                }
            })
        }, lp(MATCH, WRAP))
        if (log.isNotEmpty()) addView(hbox(8).apply {
            addView(pillButton("기록 보내기", Palette.ACCENT, Palette.CARD, heightDp = 44) { shareLog() }, lp(0, WRAP, 1f))
            addView(pillButton("기록 저장 (txt)", Palette.CARD, Palette.TEXT, heightDp = 44) { saveLog() }, lp(0, WRAP, 1f))
        }, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        if (log.isEmpty()) {
            addView(label("아직 없습니다.", 13f, Palette.TEXT2).apply { setPadding(0, dp(6), 0, 0) })
            return@apply
        }
        log.forEach { e ->
            val color = when (e.verdict) {
                Verdict.GRAB.label -> 0xFF1E9E5A.toInt()
                Verdict.OPEN.label -> 0xFF2F6FED.toInt()
                else -> Palette.TEXT2
            }
            addView(vbox(2).apply {
                setPadding(0, dp(10), 0, 0)
                addView(hbox(8).apply {
                    addView(label(CallLog.time(e.time), 12f, Palette.TEXT2), lp(0, WRAP, 1f))
                    addView(label(e.verdict, 13f, color, HEAVY))
                }, lp(MATCH, WRAP))
                if (e.where.isNotEmpty()) addView(label(e.where, 12f, Palette.TEXT2))
                addView(label(e.call, 13f, Palette.TEXT))
                addView(label(e.reason, 12f, color))
                // 조건마다 맞았는지(✓)·안 맞았는지(✗).
                if (e.details.isNotEmpty()) addView(label(e.details, 12f, Palette.TEXT2).apply {
                    setLineSpacing(0f, 1.25f)
                    setPadding(0, dp(2), 0, 0)
                })
            }, lp(MATCH, WRAP))
        }
    }

    /** 기록을 휴대폰 '다운로드' 폴더에 텍스트 파일(바로콜기록_날짜_시간.txt)로 저장한다. 권한 필요 없음 (안드로이드 10+). */
    @Deprecated("Activity 기본 방식")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == REQ_SETTINGS) data?.data?.let { importSettings(it) }
    }

    private fun confirmCells(list: List<String>) {
        AlertDialog.Builder(this)
            .setTitle("칸을 파일로 바꾸시겠습니까?")
            .setMessage("지금 앱의 칸 ${cfg.cells.size}칸을 파일의 ${list.size}칸으로 바꿉니다.")
            .setPositiveButton("바꾸기") { _, _ ->
                cfg.cells.clear(); cfg.cells += list; cfg.cellsSaved = true
                save(); render()
                Toast.makeText(this, "칸 ${list.size}칸으로 바꿨습니다", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    private fun saveLog() {
        val name = "바로콜기록_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.KOREA).format(java.util.Date()) + ".txt"
        val ok = runCatching {
            val file = CallLog.export(this)
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("no uri")
            contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        }.isSuccess
        Toast.makeText(this, if (ok) "다운로드 폴더에 저장했습니다: $name" else "기록을 저장하지 못했습니다", Toast.LENGTH_LONG).show()
    }

    /** 설정 전체를 파일로 만들어 카톡·메일 등으로 보낸다. */
    private fun shareSettings() {
        val ok = runCatching { SettingsFile.write(this) }.isSuccess
        if (!ok) {
            Toast.makeText(this, "설정 파일을 만들지 못했습니다", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = LogProvider.settingsUri(this)
        // text/plain이면 카톡 등이 파일이 아니라 글로 보내려 해서 파일이 안 감 → 파일 형식으로 보냄.
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "바로콜 설정")
            clipData = android.content.ClipData.newRawUri("바로콜 설정", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(send, "설정 공유하기")) }
            .onFailure { Toast.makeText(this, "보낼 앱이 없습니다", Toast.LENGTH_SHORT).show() }
    }

    private fun pickSettingsFile() {
        val i = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(android.content.Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(i, REQ_SETTINGS) }
            .onFailure { Toast.makeText(this, "파일을 고를 수 없습니다", Toast.LENGTH_SHORT).show() }
    }

    private fun importSettings(uri: android.net.Uri) {
        val text = runCatching { contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        val got = text?.let { SettingsFile.parse(it) }
        // 설정 파일이 아니면 PC에서 칠한 칸 파일(barocall_cells.txt)인지 본다.
        val cells = if (got == null && text != null) runCatching { Grid.parseFile(text) }.getOrElse { emptyList() } else emptyList()
        if (got == null && cells.isNotEmpty()) { confirmCells(cells); return }
        if (got == null) {
            Toast.makeText(this, "바로콜 설정 파일이 아닙니다", Toast.LENGTH_LONG).show()
            return
        }
        askImportPreset(got, text?.let { SettingsFile.parseMapSets(it) })
    }

    /**
     * 설정 파일 가져오기 (선우): 현재 설정을 덮어쓰지 않고, 이름을 정해 새 프리셋으로 넣는다.
     * 넣고 나면 '바로 적용할까요?'를 묻는다 (아니오면 현재 설정 유지).
     */
    private fun askImportPreset(got: Config, mapSets: org.json.JSONObject?) {
        val field = textField("", "프리셋 이름 (예: 친구 설정)")
        val frame = vbox(4).apply {
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(label("파일의 설정을 새 프리셋으로 넣습니다. 넣은 뒤 바로 적용할지 물어봅니다.", 13f, Palette.TEXT2))
            addView(field, lp(MATCH, WRAP))
        }
        AlertDialog.Builder(this)
            .setTitle("설정 가져오기")
            .setView(ScrollView(this).apply { addView(frame) })
            .setPositiveButton("가져오기") { _, _ ->
                val n = field.text.toString().trim()
                if (n.isEmpty()) { Toast.makeText(this, "이름을 넣어 주세요", Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                val go = {
                    Presets.addImported(this, n, got, mapSets)
                    render()
                    // 가져온 뒤 바로 적용할지 묻는다. 아니오면 현재 설정 그대로.
                    AlertDialog.Builder(this)
                        .setTitle("'$n' 프리셋으로 가져왔습니다")
                        .setMessage("이 프리셋으로 지금 바로 적용하시겠습니까?\n아니오를 누르면 현재 설정을 그대로 두고, 프리셋 버튼을 눌러 나중에 적용할 수 있습니다.")
                        .setPositiveButton("예") { _, _ ->
                            if (Presets.apply(this, n)) { render(); Toast.makeText(this, "'$n' 설정으로 바꿨습니다", Toast.LENGTH_SHORT).show() }
                        }
                        .setNegativeButton("아니오", null)
                        .showTinted()
                }
                if (n in Presets.names(this)) confirmAction("'$n' 프리셋을 가져온 설정으로 덮어쓰시겠습니까?", "덮어쓰기") { go() } else go()
            }
            .setNegativeButton("취소", null)
            .showGuarded(frame)
    }

    /** 기록(설정·판정·화면 글자)을 파일 하나로 만들어 카톡·메일 등으로 보낸다. */
    private fun shareLog() {
        val file = runCatching { CallLog.export(this) }.getOrNull()
        if (file == null) {
            Toast.makeText(this, "기록 파일을 만들지 못했습니다", Toast.LENGTH_SHORT).show()
            return
        }
        // 놓친 순간 화면 사진이 있으면 기록과 함께 zip 하나로 묶는다 (카톡으로 파일 하나만 보내면 되게).
        val shots = Shot.all(this)
        val zip = if (shots.isEmpty()) null else runCatching {
            java.io.File(file.parentFile, LogProvider.ZIP_FILE).also { z ->
                java.util.zip.ZipOutputStream(z.outputStream()).use { out ->
                    for (f in listOf(file) + shots) {
                        out.putNextEntry(java.util.zip.ZipEntry(f.name))
                        f.inputStream().use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
            }
        }.getOrNull()
        val uri = if (zip != null) LogProvider.zipUri(this) else LogProvider.uri(this)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = if (zip != null) "application/zip" else "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "바로콜 기록")
            clipData = android.content.ClipData.newRawUri("바로콜 기록", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(send, "기록 보내기")) }
            .onFailure { Toast.makeText(this, "보낼 앱이 없습니다", Toast.LENGTH_SHORT).show() }
    }

    private fun resetMenuPos() {
        val svc = CallService.instance
        if (svc != null) svc.resetControllerPos() else Prefs.of(this).clearControllerPos()
        android.widget.Toast.makeText(this, "플로팅 메뉴 위치를 초기화했습니다", android.widget.Toast.LENGTH_SHORT).show()
    }

    /** 지역 설정 탭: 콜수락지도. */
    private fun areaTab() {
        val c = cfg
        content.addView(header("동단위 색칠하기"))
        content.addView(pillButton(if (c.cells.isEmpty()) "지도 열기 (칠한 칸 없음)" else "지도 열기 (가는 곳 ${c.cells.size}칸)",
            Palette.CARD, Palette.TEXT, heightDp = 52) {
            startActivity(android.content.Intent(this, GridActivity::class.java))
        })
    }

    /** 비선호지역 한 칸: 지역명(쉼표로 여러 개, 길게 눌러 복사·붙여넣기) + 금액 + 삭제. */
    private fun addDislikeRow(box: LinearLayout, places: String, price: Int) {
        // 넣은 지역명이 가려지지 않게: 줄을 바꿔 가며 칸이 늘어난다 (옆으로 밀리거나 잘리지 않음).
        val pf = textField(places, "예: 용암동, 용정동, 금천동", multi = true).apply {
            maxLines = Int.MAX_VALUE
            setHorizontallyScrolling(false)
            isVerticalScrollBarEnabled = false
        }
        val mf = numberField(price.toLong())
        val row = card().apply {
            addView(hbox().apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(fieldLabel("지역명 · 쉼표로 여러 개"), lp(0, WRAP, 1f))
                addView(label("삭제", 14f, Palette.TEXT2, BOLD).apply {
                    minHeight = dp(44); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), 0, dp(4), 0)
                    isClickable = true
                    setOnClickListener { confirmAction("이 비선호지역 칸을 지우시겠습니까?", "삭제") { (this@apply.parent?.parent as? View)?.let { box.removeView(it) } } }
                })
            }, lp(MATCH, WRAP))
            addView(pf, lp(MATCH, WRAP))
            addView(fieldLabel("금액"))
            addView(unitRow(mf, "원 이상만 잡음"), lp(MATCH, WRAP))
            tag = pf to mf
        }
        box.addView(row, lp(MATCH, WRAP))
    }

    /** 이름 옆에 좁은 칸 + 단위 한 줄: '최대 출발지 거리 [ 5 ] km' (선우). */
    private fun inlineRow(name: String, field: EditText, unit: String, width: Int, size: Float = 17f) = hbox(8).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(52)
        addView(label(name, size, Palette.TEXT, BOLD), lp(0, WRAP, 1f))
        compact(field)
        addView(field, lp(dp(width), WRAP))
        addView(label(unit, 16f, Palette.TEXT, BOLD), lp(dp(28), WRAP))
    }

    /** 체크 줄에 '1분 [150]원' 칸을 이름과 체크 사이에 끼운다: '시외 할증  1분 [150]원  ☑' (선우 12-12). */
    private fun fareRow(row: LinearLayout, field: EditText): LinearLayout = row.apply {
        compact(field)
        addView(label("1분", 16f, Palette.TEXT, BOLD), 1)
        addView(field, 2, lp(dp(72), WRAP).apply { marginStart = dp(6); marginEnd = dp(4) })
        addView(label("원", 16f, Palette.TEXT, BOLD), 3)
    }

    /** 좁은 입력 칸: 흰 바탕, 가운데 정렬, 옆 여백 작게 (숫자가 잘리지 않게). */
    private fun compact(e: EditText) {
        e.tag = COMPACT
        e.background = inputBg()
        e.setPadding(dp(4), dp(10), dp(4), dp(10))
        e.minHeight = dp(48)
        e.gravity = Gravity.CENTER
    }

    /** 분 → '5분' (예전에 초까지 넣은 값은 가까운 분으로). */
    private fun minSec(m: Double): String = "${Math.round(m)}분"

    /** 분(소수) → '2분', '1분 30초', '45초'. */
    private fun secText(m: Double): String {
        val t = Math.round(m * 60).toInt()
        return when { t % 60 == 0 -> "${t / 60}분"; t < 60 -> "${t}초"; else -> "${t / 60}분 ${t % 60}초" }
    }

    /** 떠 있는 메뉴·누르는 자리 동그라미의 크기와 투명도 (오토클릭과 같은 방식). 바꾸면 바로 적용. */
    private fun lookCard() = card().apply {
        val p = Prefs.of(context)
        addView(label("플로팅 메뉴 설정", 17f, Palette.TEXT, HEAVY))
        // 견본 둘(누르는 자리 동그라미 · 떠 있는 메뉴 마크)은 위에 한 줄로 나란히, 적당히 띄워서 (선우): 세로 공간을 줄임.
        val sampleRow = hbox().apply { gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL }
        addView(sampleRow, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        val sample = android.view.View(context)
        fun paint() {
            val m = dp(p.markerDp)
            val dot = (m * 0.22f).toInt().coerceAtLeast(dp(6))
            val inset = (m - dot) / 2
            sample.background = android.graphics.drawable.LayerDrawable(arrayOf(oval(Palette.RED, dp(3), Palette.CARD), oval(Palette.CARD))).apply {
                setLayerInset(1, inset, inset, inset, inset)
            }
            sample.alpha = Prefs.alphaFor(p.markerTransparency)
            sample.layoutParams = LinearLayout.LayoutParams(m, m).apply { gravity = Gravity.CENTER_VERTICAL }
        }
        paint()
        sampleRow.addView(sample)
        val reload = Runnable { CallService.instance?.reloadController() }
        fun later() { removeCallbacks(reload); postDelayed(reload, 400) }
        // 이름과 슬라이더를 한 줄에 (선우 12-18: 크기·투명도 설정칸이 너무 큼)
        fun sliderRow(name: String, bar: LinearLayout) = hbox(6).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label(name, 13f, Palette.TEXT2, MEDIUM), lp(dp(84), WRAP))
            addView(bar, lp(0, WRAP, 1f))
        }
        addView(sliderRow("자리 크기", slider(Prefs.MARKER_MIN, Prefs.MARKER_MAX, p.markerDp, { "${it}dp" }) { p.markerDp = it; paint(); sample.requestLayout() }), lp(MATCH, WRAP))
        addView(sliderRow("자리 투명도", slider(0, 100, p.markerTransparency, { "$it%" }) { p.markerTransparency = it; paint() }), lp(MATCH, WRAP))
        // 떠 있는 메뉴 견본: 접힌 동그라미를 실제 크기·투명도로 바로 보여 준다 (선우).
        val menuBox = FrameLayout(context)
        val menuSample = FrameLayout(context).apply {
            background = oval(Palette.RED)
            addView(StateIcon(context, dp(7).toFloat()).apply { shape = StateIcon.Shape.MARK; color = Palette.ON_DARK }, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        menuBox.addView(menuSample)
        fun paintMenu() {
            val d = dp(54 * p.controllerScale / 100f)
            menuSample.layoutParams = FrameLayout.LayoutParams(d, d, Gravity.CENTER)
            menuSample.alpha = Prefs.alphaFor(p.controllerTransparency)
        }
        paintMenu()
        addView(sliderRow("메뉴 크기", slider(Prefs.SCALE_MIN, Prefs.SCALE_MAX, p.controllerScale, { "$it%" }) { p.controllerScale = it; paintMenu(); later() }), lp(MATCH, WRAP))
        addView(sliderRow("메뉴 투명도", slider(0, 100, p.controllerTransparency, { "$it%" }) { p.controllerTransparency = it; paintMenu(); later() }), lp(MATCH, WRAP))
        sampleRow.addView(menuBox, lp(dp(54 * Prefs.SCALE_MAX / 100f), dp(54 * Prefs.SCALE_MAX / 100f)).apply { marginStart = dp(36) })
    }

    private fun aboutCard() = card().apply {
        addView(label("이 앱 사용으로 발생하는 모든 책임은 사용자 본인에게 있습니다.", 12f, Palette.TEXT2))
    }

    // endregion

    // region dialogs

    private fun editCommon() {
        val c = cfg
        val km = decimalField(c.maxStartKm)
        val never = textField(c.never, "예: 예약, 대리운전 아님", multi = true)
        var ruralFareOn = c.ruralFareOn
        // 시외 할증 1분당 금액 칸 (선우 12-12)
        val ruralFareField = numberField(c.ruralFare.toLong())
        val basePrice = numberField(c.basePrice.toLong())
        val nearPrice = numberField(c.nearPrice.toLong())
        var nearOn = c.nearOn
        var returnOn = c.returnOn
        var restartAskOn = c.restartAskOn
        val baseMinField = numberField(Math.round(c.baseMinutes))
        var stepDownOn = c.stepDownOn
        // 구간 할인·할증 줄: 시작 분·끝 분·단계 1~3 (+ 추가로 여러 줄, 길게 눌러 지움). 종류 버튼: 할인(녹색)↔할증(빨강) (선우 12-18)
        val discountRows = mutableListOf<DRow>()
        val discountBox = vbox(6)
        // 줄마다 맨 끝 '적용' 체크 (선우)
        val discountOn = mutableMapOf<DRow, CheckBox>()
        fun onOf(trip: DRow) = discountOn[trip]?.isChecked ?: true
        val discountPlus = mutableMapOf<DRow, Boolean>()
        fun plusOf(trip: DRow) = discountPlus[trip] ?: false
        fun addDiscountRow(d: Discount) {
            val f = numberField(d.from.toLong()); val t = numberField(d.to.toLong())
            listOf(f, t).forEach {
                compact(it) // 좁은 칸에도 숫자가 다 보이게 (선우 실기기: 잘림)
            }
            // 기존에 800원 단위가 아닌 금액이 저장돼 있었으면 가장 가까운 1~3단계로 맞춘다.
            val trip = DRow(f, t, Discount.stepOf(d.price))
            discountRows += trip
            discountPlus[trip] = d.plus
            val row = hbox(6)
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(f, lp(0, WRAP, 1f))
            row.addView(label("~", 15f, Palette.TEXT, BOLD))
            row.addView(t, lp(0, WRAP, 1f))
            row.addView(label("분", 15f, Palette.TEXT, BOLD))
            // 종류 버튼 (선우 12-18): 누를 때마다 할인(녹색 바탕)↔할증(빨강 바탕, 글씨는 흰색)
            val kind = label("", 14f, Color.WHITE, HEAVY).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                isClickable = true
            }
            fun paintKind() {
                kind.text = if (plusOf(trip)) "할증" else "할인"
                kind.background = if (plusOf(trip)) raised(Palette.ACCENT_TOP, Palette.ACCENT_BOTTOM, Palette.ACCENT_EDGE, dp(16).toFloat(), 0x26, 0x960019)
                    else raised(0xFF3DBD7B.toInt(), 0xFF157A44.toInt(), 0xFF127040.toInt(), dp(16).toFloat())
            }
            paintKind()
            kind.setOnClickListener { discountPlus[trip] = !plusOf(trip); paintKind() }
            row.addView(kind, lp(WRAP, dp(36)).apply { marginStart = dp(6) })
            // 단계 버튼: 누르면 1·2·3단계 중에서 고른다. 화면에는 단계만 보이고 금액은 단계 x 800원 (선우 12-18). 금액 앞 부호(-)는 뺐다.
            val stepBtn = label("", 14f, Palette.TEXT, HEAVY).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                isClickable = true
                background = pressable(raised(Palette.RAISED_TOP, Palette.RAISED_BOTTOM, Palette.RAISED_EDGE, dp(16).toFloat(), 0x1A))
                lift(3f, Palette.SHADOW_WARM, 0x38)
            }
            fun paintStep() { stepBtn.text = "${trip.step}단계 ▾" }
            paintStep()
            stepBtn.setOnClickListener {
                AlertDialog.Builder(this)
                    .setTitle("구간 단계")
                    .setItems(arrayOf("1단계", "2단계", "3단계")) { _, i -> trip.step = i + 1; paintStep() }
                    .showTinted()
            }
            row.addView(stepBtn, lp(WRAP, dp(36)).apply { marginStart = dp(6) })
            // 맨 끝 '적용' 체크: 끄면 그 줄은 계산에서 빠지고 흐리게 (선우)
            val onBox = CheckBox(this).apply {
                isChecked = d.on
                buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
                minWidth = 0; minimumWidth = 0
                setPadding(0, 0, 0, 0)
            }
            fun dim() { listOf(f, t, kind, stepBtn).forEach { it.alpha = if (onBox.isChecked) 1f else 0.45f } }
            onBox.setOnCheckedChangeListener { _, _ -> dim() }
            discountOn[trip] = onBox
            dim()
            row.addView(onBox, lp(WRAP, dp(44)))
            // ✕ 대신 줄을 길게 눌러 지움 (선우: ✕ 없애기). 칸·글자 어디를 길게 눌러도 됨.
            val askDelete = View.OnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("구간 할인·할증 설정")
                    .setMessage("${f.text}~${t.text}분 ${if (plusOf(trip)) "할증" else "할인"} ${trip.step}단계 구간을 지우시겠습니까?")
                    .setPositiveButton("지우기") { _, _ ->
                        discountRows.remove(trip)
                        discountOn.remove(trip)
                        discountPlus.remove(trip)
                        discountBox.removeView(row)
                    }
                    .setNegativeButton("취소", null)
                    .showTinted()
                true
            }
            row.setOnLongClickListener(askDelete)
            for (i in 0 until row.childCount) row.getChildAt(i).takeIf { it !== onBox }?.setOnLongClickListener(askDelete)
            discountBox.addView(row, lp(MATCH, WRAP))
        }
        c.discounts.forEach { addDiscountRow(it) }
        var refreshApps = c.refreshApps
        val refreshSec = numberField(c.refreshMs / 1000)
        val closeSec = numberField(c.closeSec.toLong())
        // 새로고침 앱: 카카오·티맵 체크박스 (둘 다 체크 = 0.2초 차이로 하나씩). 둘 다 끄면 마지막 것을 다시 켬
        val appBoxes = mutableListOf<CheckBox>()
        fun syncApps(changed: CheckBox) {
            val k = appBoxes[0].isChecked; val t = appBoxes[1].isChecked
            if (!k && !t) { changed.isChecked = true; return }
            refreshApps = if (k && t) "both" else if (t) "tmap" else "kakao"
        }
        val appGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf("카카오" to (refreshApps != "tmap"), "티맵" to (refreshApps != "kakao")).forEach { (text, on) ->
                val cb = CheckBox(context).apply {
                    this.text = text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTextColor(Palette.TEXT)
                    buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
                    minHeight = dp(44)
                    isChecked = on
                }
                cb.setOnCheckedChangeListener { v, _ -> syncApps(v as CheckBox) }
                appBoxes += cb
                addView(cb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
        }
        // 고정 금액 지역: 스위치와 목록은 바꾸는 즉시 저장돼요 (예전 탭에 있을 때와 같음).
        val fixedBox = vbox(2)
        fun drawFixed() {
            fixedBox.removeAllViews()
            c.fixedAreas.forEach { fixedBox.addView(fixedRow(it, Palette.CARD) { drawFixed() }) }
        }
        drawFixed()
        // 비슷한 기능끼리 다섯 묶음, 묶음마다 배경 음영 (선우)
        fun group(title: String, color: Int, action: String? = null, onAction: () -> Unit = {}, body: LinearLayout.() -> Unit) = vbox(2).apply {
            asCard() // 묶음 바탕색([color])은 쓰지 않는다: 모두 같은 흰 카드 (깊이감 디자인)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            // 큰 제목(1~5번)은 크게 (선우)
            if (title.isNotEmpty()) addView(if (action == null) label(title, 20f, Palette.ACCENT, HEAVY).apply { setPadding(0, 0, 0, dp(2)) }
                else sectionTitle(title, action, 20f, onAction).apply { (getChildAt(0) as? android.widget.TextView)?.setTextColor(Palette.ACCENT) }, lp(MATCH, WRAP))
            body()
        }
        // 항목 이름은 체크박스 줄과 같게 크고 굵게 (선우)
        // 중간 제목도 조금 크게 (선우)
        fun fieldLabel(text: String) = label(text, 17f, Palette.TEXT, BOLD).apply { setPadding(0, dp(10), 0, dp(4)) }
        // 이름 옆에 좁은 칸 + 단위 한 줄: '최대 출발지 거리 [ 5 ] km' (선우)
        fun unitLabel(text: String) = label(text, 16f, Palette.TEXT, BOLD)
        // 기본설정 공통 모양 (선우): 묶음 제목(20) > 작은 제목(18, 선호 초록·비선호 빨강·그 밖 검정) > 흰 박스 안에 '라벨(13 회색) + 입력 칸'.
        fun subTitle(text: String, color: Int = Palette.TEXT) = label(text, 18f, color, HEAVY).apply { setPadding(dp(2), dp(10), 0, dp(4)) }
        fun whiteBox(body: LinearLayout.() -> Unit) = card().apply {
            // 묶음 카드 안의 입력 상자: 크림 바탕 + 가는 선, 그림자 없음
            background = roundRect(Palette.BG, dp(Look.TILE_RADIUS).toFloat(), dp(1), Palette.LINE)
            elevation = 0f
            body()
        }
        // 체크박스·스위치 줄의 이름도 중간 제목과 같은 크기로
        fun excludeRow(text: String, checked: Boolean, sub: String?, box: String = "제외", onChange: (Boolean) -> Unit) =
            this@MainActivity.excludeRow(text, checked, sub, box, onChange).apply {
                ((getChildAt(0) as? android.view.ViewGroup)?.getChildAt(0) as? android.widget.TextView)?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            }
        val box = vbox(10).apply {
            setPadding(dp(16), dp(4), dp(16), dp(8))
            addView(group("요금설정", 0xFFE6EEF8.toInt()) {
                addView(inlineRow("최대 출발지 거리", km, "km", 72).apply {
                    // 아래(−)·위(＋) 단추: 한 번에 100m(0.1km). 직접 입력도 그대로 (선우)
                    fun step(d: Double) {
                        val cur = km.text.toString().trim().toDoubleOrNull() ?: 0.0
                        val v = (Math.round((cur + d) * 10) / 10.0).coerceIn(0.1, 1000.0)
                        km.setText(Text.km(v))
                    }
                    addView(pillButton("−", Palette.SOFT, Palette.ACCENT, heightDp = 44) { step(-0.1) }, 1, lp(dp(44), dp(44)))
                    addView(pillButton("＋", Palette.SOFT, Palette.ACCENT, heightDp = 44) { step(0.1) }, lp(dp(44), dp(44)).apply { marginStart = dp(6) })
                }, lp(MATCH, WRAP))
                // 기본요금: '[5]분까지 [12000]원' 한 줄 (선우)
                addView(fieldLabel("기본요금"))
                addView(hbox(6).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    listOf(baseMinField, basePrice).forEach { compact(it) }
                    addView(baseMinField, lp(dp(56), WRAP))
                    addView(unitLabel("분까지"))
                    addView(basePrice, lp(0, WRAP, 1f).apply { marginStart = dp(6) })
                    addView(unitLabel("원"))
                }, lp(MATCH, WRAP))
                addView(excludeRow("구간 할인·할증 설정", stepDownOn, null, "") { stepDownOn = it }, lp(MATCH, WRAP))
                addView(discountBox, lp(MATCH, WRAP))
                addView(pickLink("+ 구간 추가") {
                    val last = discountRows.lastOrNull()
                    // 새 구간은 앞 구간 끝 다음 분부터 (끝 분도 구간에 들어가므로 같은 분이면 겹침, 선우)
                    // 앞 구간의 시작·끝을 거꾸로 넣었어도(20~6) 저장 때와 같게 큰 쪽을 끝으로 본다
                    val from = last?.let { maxOf(it.f.longValue(0, 0, 10_000), it.t.longValue(0, 0, 10_000)).toInt() + 1 } ?: 6
                    addDiscountRow(Discount(from, from + 5, 800, plus = last?.let { plusOf(it) } ?: false))
                })
                addView(fareRow(excludeRow("시외 할증", ruralFareOn, null, "") { ruralFareOn = it }, ruralFareField), lp(MATCH, WRAP))
                // 인접동 규칙 (선우 22번): 칸은 같은 모양. 금액 0이면 꺼짐. 요금설정 안으로 옮김.
                addView(excludeRow("인접동 금액", nearOn, null, "") { nearOn = it }.apply {
                    // 이름과 체크 사이에 '[금액]원' 칸 (시외 할증 줄과 같은 모양)
                    compact(nearPrice)
                    addView(nearPrice, 1, lp(dp(96), WRAP).apply { marginStart = dp(6); marginEnd = dp(4) })
                    addView(label("원", 16f, Palette.TEXT, BOLD), 2)
                }, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
            addView(group("귀환모드", 0xFFE8F2E4.toInt(), "+ 추가", { editFixed(null) { drawFixed() } }) {
                // 메인 박스에서 옮겨 온 켜고 끄기 (선우 12-18). 지역별 체크는 아래 목록.
                addView(excludeRow("귀환모드 사용", returnOn, null, "") { returnOn = it }, lp(MATCH, WRAP))
                addView(fixedBox, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
            addView(group("앱 동작", 0xFFECEAE6.toInt()) {
                addView(inlineRow("새로고침 간격", refreshSec, "초", 72), lp(MATCH, WRAP))
                addView(inlineRow("자동 닫기", closeSec, "초", 72), lp(MATCH, WRAP))
                addView(excludeRow("운행 끝난 뒤 재시작 창", restartAskOn, null, "") { restartAskOn = it }, lp(MATCH, WRAP))
                addView(fieldLabel("새로고침"))
                addView(appGroup, lp(MATCH, WRAP))
                // 누르면 바로 적용 (저장 안 눌러도 됨, 선우 12-12)
                // 플로팅 메뉴 설정은 메인에서 빼고 여기 앱 동작 안으로 (선우 12-18).
                addView(lookCard(), lp(MATCH, WRAP).apply { topMargin = dp(12) })
                addView(pillButton("플로팅 메뉴 위치 초기화", Palette.CARD, Palette.ACCENT, heightDp = 48) { resetMenuPos() }.apply {
                    // 빨간 테두리 흰 입체 버튼
                    background = pressable(raised(Palette.RAISED_TOP, 0xFFFBEFEC.toInt(), Palette.ACCENT, dp(24).toFloat(), 0x14))
                }, lp(MATCH, dp(48)).apply { topMargin = dp(12) })
                addView(shareCard(), lp(MATCH, WRAP).apply { topMargin = dp(12) })
            }, lp(MATCH, WRAP))
        }
        // 입력 칸 바탕은 모두 흰색 (선우)
        fun whiten(v: View) {
            if (v === discountBox) return // 구간 할인 칸은 좁아서 따로 여백을 정함
            if (v is EditText && v.tag == COMPACT) return // 좁은 칸은 compact()가 정함
            if (v is EditText) {
                v.background = inputBg()
                v.setPadding(dp(14), dp(10), dp(14), dp(10))
                v.minHeight = dp(48)
            } else if (v is android.view.ViewGroup) for (i in 0 until v.childCount) whiten(v.getChildAt(i))
        }
        whiten(box)
        // 기본 설정(요금설정·귀환모드) / 상세 설정(선호/비선호·시내로 보기, 전체 스위치) / 앱 동작 으로 나눔 (선우 12-11). 항목·체크·스위치는 그대로, 자리만 옮김.
        val groups = (0 until box.childCount).map { box.getChildAt(it) }
        box.removeAllViews()
        box.addView(label("기본 설정", 22f, Palette.TEXT, HEAVY).apply { setPadding(dp(4), dp(6), 0, 0) })
        box.addView(groups[0], lp(MATCH, WRAP))
        // 귀환모드는 요금설정 바로 아래 (선우)
        box.addView(groups[1], lp(MATCH, WRAP))
        var detailOn = c.detailOn
        val detailBody = vbox(10)
        val detail = vbox(10).apply {
            setPadding(dp(10), dp(10), dp(10), dp(10))
            fun paint() {
                background = roundRect(if (detailOn) 0xFFFFF8F6.toInt() else 0xFFEFEBE4.toInt(), dp(22).toFloat(), dp(2), if (detailOn) Palette.ACCENT else 0xFFCFC8BD.toInt())
                detailBody.alpha = if (detailOn) 1f else 0.4f
            }
            addView(hbox().apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), 0, 0, 0)
                addView(label("상세 설정", 22f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
                // 켜고 끄는 모양은 앱 전체에서 오른쪽 빨간 체크 하나 (선우 12-12)
                addView(CheckBox(context).apply {
                    isChecked = detailOn
                    buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
                    minHeight = dp(44)
                    setOnCheckedChangeListener { _, v -> detailOn = v; paint() }
                })
            }, lp(MATCH, WRAP))
            addView(detailBody, lp(MATCH, WRAP))
            paint()
        }
        // 선호도착지·비선호지역·시내로 보기: 상세 설정 안에 나란히, 같은 모양 (선우 12-12). 저장은 아래 '저장'으로.
        val areaColor = 0xFFF2E6E1.toInt()
        val cityField = textField(c.city, "예: 가마리", multi = true)
        val prefField = textField(c.preferred, "예: 복대동, 가경동", multi = true)
        val prefKm = decimalField(c.preferKm)
        var prefDiscount = c.preferDiscount
        val dislikeBox = vbox(8)
        c.dislikes.forEach { addDislikeRow(dislikeBox, Text.words(it.places).joinToString(", "), it.price) }
        if (c.dislikes.isEmpty()) addDislikeRow(dislikeBox, "", 0)
        detailBody.addView(group("", areaColor) {
            // 선호(초록)와 비선호(빨강)는 제목 색으로 구분하고, 둘 다 흰 박스에 같은 모양으로 담는다 (선우).
            addView(subTitle("선호도착지", TEST_GREEN))
            addView(whiteBox {
                addView(this@MainActivity.fieldLabel("지역명 · 쉼표로 여러 개"))
                addView(prefField, lp(MATCH, WRAP))
                addView(inlineRow("추가 거리", prefKm, "km", 72, 16f), lp(MATCH, WRAP))
                // 할인 요금: 선호도착지 전체에 값 하나, 800원 단위로 고름 (선우 12-18).
                val discBtn = label("", 14f, Palette.TEXT, HEAVY).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(10), 0, dp(10), 0)
                    isClickable = true
                    background = pressable(raised(Palette.RAISED_TOP, Palette.RAISED_BOTTOM, Palette.RAISED_EDGE, dp(16).toFloat(), 0x1A))
                    lift(3f, Palette.SHADOW_WARM, 0x38)
                }
                fun paintDisc() { discBtn.text = (if (prefDiscount > 0) "%,d원".format(prefDiscount) else "안 함") + " ▾" }
                paintDisc()
                discBtn.setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("선호도착지 할인 요금")
                        .setItems(arrayOf("안 함", "800원", "1,600원", "2,400원")) { _, i -> prefDiscount = i * 800; paintDisc() }
                        .showTinted()
                }
                addView(hbox(8).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(52)
                    addView(this@MainActivity.label("할인 요금", 16f, Palette.TEXT, BOLD), lp(0, WRAP, 1f))
                    addView(discBtn, lp(WRAP, dp(36)))
                }, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
            addView(hbox(8).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(subTitle("비선호지역", Palette.ACCENT), lp(0, WRAP, 1f))
                addView(pickLink("+ 칸 추가") { addDislikeRow(dislikeBox, "", 0) })
            }, lp(MATCH, WRAP))
            addView(dislikeBox, lp(MATCH, WRAP))
            addView(subTitle("콜 제외 단어"))
            addView(whiteBox {
                addView(this@MainActivity.fieldLabel("단어 · 쉼표로 여러 개"))
                addView(never, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
        }, lp(MATCH, WRAP))
        whiten(never)
        detailBody.addView(group("시내로 보기", areaColor) {
            addView(whiteBox {
                addView(this@MainActivity.fieldLabel("지역명 · 쉼표로 여러 개"))
                addView(cityField, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        }, lp(MATCH, WRAP))
        // 앱 동작은 상세 설정 밖, 늘 적용 (선우)
        box.addView(detail, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        box.addView(groups[2], lp(MATCH, WRAP).apply { topMargin = dp(6) })
        AlertDialog.Builder(this)
            .setTitle("기본설정")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                c.maxStartKm = km.text.toString().trim().toDoubleOrNull()?.takeIf { it > 0 }?.coerceAtMost(1000.0) ?: c.maxStartKm
                c.never = never.text.toString().trim()
                c.ruralFareOn = ruralFareOn
                c.ruralFare = ruralFareField.longValue(Config.RURAL_FARE.toLong(), 0, 100_000).toInt()
                c.refreshApps = refreshApps
                c.refreshMs = refreshSec.longValue(3, 1, 10) * 1000L
                c.closeSec = closeSec.longValue(3, 1, 30).toInt()
                c.basePrice = basePrice.longValue(0, 0, 100_000_000).toInt()
                c.baseMinutes = baseMinField.longValue(0, 0, 10_000).toDouble()
                c.stepDownOn = stepDownOn
                c.detailOn = detailOn
                c.preferKm = prefKm.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 1000.0) ?: 0.0
                c.preferDiscount = prefDiscount
                c.preferred = prefField.text.toString().trim()
                c.city = Text.words(cityField.text.toString()).joinToString(", ")
                c.nearPrice = nearPrice.longValue(0, 0, 100_000_000).toInt()
                c.nearOn = nearOn
                c.returnOn = returnOn
                c.restartAskOn = restartAskOn
                c.dislikes.clear()
                (0 until dislikeBox.childCount).forEach { i ->
                    val (places, price) = dislikeBox.getChildAt(i).tag as Pair<*, *>
                    val w = Text.words((places as EditText).text.toString())
                    val won = (price as EditText).longValue(0, 0, 10_000_000).toInt()
                    if (w.isNotEmpty() && won > 0) c.dislikes += FixedArea(name = w.joinToString(", "), places = w.joinToString(", "), price = won)
                }
                c.discounts.clear()
                discountRows.forEach { trip ->
                    val a = trip.f.longValue(0, 0, 10_000).toInt(); val b = trip.t.longValue(0, 0, 10_000).toInt()
                    val won = trip.step * Discount.STEP
                    c.discounts += Discount(minOf(a, b), maxOf(a, b), won, onOf(trip), plusOf(trip))
                }
                save()
                render()
            }
            .setNegativeButton("취소", null)
            .showGuarded(box)
    }

    private fun pickLink(text: String, onClick: () -> Unit) = label(text, 14f, Palette.ACCENT, BOLD).apply {
        minHeight = dp(40)
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        setOnClickListener { onClick() }
    }

    // endregion
}

/** 앱을 켠 뒤 시작 화면을 이미 보였는지 (화면을 다시 만들 때 또 보이지 않게). */
private var splashShown = false

/** 앱을 끝낸 뒤 다시 열면 시작 화면이 또 나오게 한다 (플로팅 메뉴 ✕). */
fun resetSplash() { splashShown = false }

/** 메인 동그라미 색 (선우 12-12): 수동 수락 모드는 녹색 바탕, 작동 중이면 바깥 링을 조금 진하게. */
private const val TEST_GREEN = 0xFF1E9E5A.toInt()
private const val TEST_SOFT = 0xFFDDF3E6.toInt()
private const val TEST_GLOW = 0xFF6FD19B.toInt()
private const val LIVE_GLOW = 0xFFF09090.toInt()

/** 좁은 입력 칸 표시 (흰 바탕 칠할 때 여백을 덮어쓰지 않게). */
private const val COMPACT = "compact"
