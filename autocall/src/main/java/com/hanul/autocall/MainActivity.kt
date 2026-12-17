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
import android.widget.Toast

/** 바로콜 첫 화면: 띄우기, 기본설정, 도착지 규칙 목록, 최근 기록. */
/** 칸 파일 고르기 요청 번호. */
/** 설정 파일 고르기 요청 번호. */
private const val REQ_SETTINGS = 32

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
        tab = (savedInstanceState?.getInt("tab") ?: 0).coerceIn(0, 2)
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

    /** 시작 화면: 번개가 반짝이는 큰 마크 + 도는 테두리. 화면을 누르면 바로 걷지 않는다(3초 고정). */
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
                blink = true
            }, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(Spinner(context, dp(6).toFloat(), Palette.ON_DARK).apply { spin(true) }, FrameLayout.LayoutParams(MATCH, MATCH))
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

    override fun onPause() {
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
                content.addView(header("바로콜", Updater.currentVersion(this)))
                (Updater.state as? Updater.State.Ready)?.let { content.addView(updateCard(it.release.version)) }
                if (CallService.instance == null) content.addView(serviceCard())
                content.addView(startCard())
                content.addView(commonCard())
                content.addView(lookCard())
                content.addView(shareCard())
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
        val items = listOf("●" to "홈", "☰" to "자동수락지역", "💡" to "상세설명")
        items.forEachIndexed { i, (icon, name) ->
            val color = if (i == tab) Palette.ACCENT else Palette.TEXT2
            tabBar.addView(vbox().apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(10))
                background = pressable(roundRect(0, 0f))
                isClickable = true
                addView(label(icon, 18f, color, BOLD).apply { gravity = Gravity.CENTER })
                addView(label(name, 12f, color, if (i == tab) HEAVY else MEDIUM).apply { gravity = Gravity.CENTER })
                setOnClickListener {
                    // 자동수락지역은 누르면 바로 지도가 열린다 (선우).
                    if (i == 1) startActivity(android.content.Intent(this@MainActivity, GridActivity::class.java))
                    else if (tab != i) { tab = i; render(); scroll.scrollTo(0, 0) }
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
        background = roundRect(Palette.CARD, dp(22).toFloat())
        setPadding(dp(18), dp(14), dp(14), dp(14))
        val texts = vbox(2)
        texts.addView(label("새 버전 $version", 16f, Palette.TEXT, BOLD))
        texts.addView(label("받아 뒀습니다. 눌러서 설치하십시오.", 13f, Palette.TEXT2))
        addView(texts, lp(0, WRAP, 1f))
        addView(pillButton("설치", Palette.ACCENT, Palette.CARD, heightDp = 44) { Updater.install(this@MainActivity) }
            .apply { setPadding(dp(20), 0, dp(20), 0) }, lp(WRAP, dp(44)))
    }

    private fun serviceCard() = card(22, 18).apply {
        background = roundRect(Palette.CARD, dp(22).toFloat(), dp(2), Palette.ACCENT)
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
        val svc = CallService.instance
        val state = when {
            svc == null -> "접근성 서비스가 꺼져 있습니다"
            svc.running -> if (cfg.practice || cfg.tmapPractice) "수동 수락 모드" else "콜 찾는 중"
            svc.showing -> "메뉴가 떠 있습니다"
            else -> "대기 중"
        }
        addView(label(state, 13f, Palette.TEXT2, MEDIUM).apply { gravity = Gravity.CENTER })
        // 바로콜 마크 (선우 12-12): 작동 중이면 번개 반짝임, 아니면 마크만. 바탕 실전 빨강 / 수동 수락 녹색.
        val test = cfg.practice || cfg.tmapPractice
        val running = svc?.running == true
        val markBg = if (test) TEST_GREEN else Palette.ACCENT
        val soft = if (test) TEST_SOFT else Palette.ACCENT_SOFT
        val ring = FrameLayout(context).apply {
            background = oval(0, dp(5), if (running) (if (test) TEST_GLOW else LIVE_GLOW) else soft)
            val playing = svc?.showing == true
            addView(FrameLayout(context).apply {
                background = pressable(android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(markBg)
                })
                contentDescription = if (playing) "메뉴 닫기" else "메뉴 띄우기"
                setOnClickListener { toggleMenu() }
                addView(StateIcon(context, dp(4).toFloat()).apply {
                    shape = StateIcon.Shape.MARK
                    color = Palette.ON_DARK
                    this.markBg = markBg
                    blink = running
                }, FrameLayout.LayoutParams(MATCH, MATCH))
            }, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER))
        }
        addView(ring, lp(dp(75), dp(75)).apply { topMargin = dp(8) })
        addView(label(if (svc?.showing == true) "메뉴 닫기" else "메뉴 띄우기", 17f, Palette.TEXT, HEAVY).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(2))
        })
        addView(label("콜 리스트 화면에서 메뉴의 ▶를 누르십시오", 13f, Palette.TEXT2).apply { gravity = Gravity.CENTER })
        addView(boxMenu(), lp(MATCH, WRAP).apply { topMargin = dp(10) })
        // 테스트 모드일 때 안내 글자는 삭제 (선우). 실전일 때만 표시.
        if (!cfg.practice) addView(label("실전 · 자동 수락 모드", 13f, Palette.ACCENT, HEAVY).apply {
            gravity = Gravity.CENTER
            background = roundRect(Palette.ACCENT_SOFT, dp(14).toFloat())
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }, lp(WRAP, WRAP).apply { topMargin = dp(10) })
    }

    /** 메인 화면 체크박스 뒤 글씨 (선우 12-13). */
    private val APPLY = "적용"

    /** 눌러서 켜고 끄는 박스 하나: 켜짐은 색을 채우고 흰 글자, 꺼짐은 흰 바탕 (선우 12-17). */
    private fun toggleBox(name: String, on: Boolean, color: Int = Palette.ACCENT, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
        label(name, 14f, if (on) Palette.CARD else Palette.TEXT, HEAVY).apply {
            gravity = Gravity.CENTER
            minHeight = dp(52)
            setPadding(dp(4), dp(8), dp(4), dp(8))
            background = pressable(roundRect(if (on) color else Palette.CARD, dp(16).toFloat(), dp(2), if (on) color else Palette.LINE))
            isClickable = enabled
            alpha = if (enabled) 1f else 0.35f
            setOnClickListener { onChange(!on) }
        }

    private fun boxRow(vararg boxes: View) = hbox(8).apply {
        boxes.forEach { addView(it, lp(0, WRAP, 1f)) }
    }

    /**
     * 메인 박스 메뉴 (선우 12-17), 박스를 누르면 바로 켜고 끈 값이 저장된다.
     * 1줄 카카오 수동·티맵 수동 / 2줄 구간 할인·시외 할증·업단가 / 3줄 오픈콜 수동·제휴콜 수동·탈출모드.
     * 업단가 켜면 구간 할인 꺼짐, 끄면 켜짐 (함께 안 켜짐). 탈출모드를 켜면 2줄이 꺼지고 흐리게, 끄면 켜기 전 체크로 돌아옴.
     */
    private fun boxMenu() = vbox(8).apply {
        val esc = cfg.escapeOn
        addView(boxRow(
            toggleBox("카카오 수동", cfg.practice, TEST_GREEN) { cfg.practice = it; save(); render() },
            toggleBox("티맵 수동", cfg.tmapPractice, TEST_GREEN) { cfg.tmapPractice = it; save(); render() },
        ))
        addView(boxRow(
            toggleBox("구간 할인", cfg.stepDownOn, enabled = !esc) { cfg.setStepDown(it); save(); render() },
            toggleBox("시외 할증", cfg.ruralFareOn, enabled = !esc) { cfg.ruralFareOn = it; save(); render() },
            toggleBox("업단가", cfg.upOn, enabled = !esc) { cfg.setUp(it); save(); render() },
        ))
        addView(boxRow(
            toggleBox("오픈콜 수동", cfg.manualOpen) { cfg.manualOpen = it; save(); render() },
            toggleBox("제휴콜 수동", cfg.manualAffiliate) { cfg.manualAffiliate = it; save(); render() },
            // 탈출모드: 켤 때 지금 설정을 기억하고 세 칸을 끈다. 끌 때(직접 끄거나 시내 콜 수락) 그 설정으로 되돌린다.
            toggleBox("탈출모드", esc) { on ->
                if (on) ConfigStore.escapeStart(this@MainActivity) else ConfigStore.escapeEnd(this@MainActivity)
                render()
            },
        ))
        if (esc) addView(label("칠한 칸만 · ${minSec(cfg.baseMinutes)} %,d원 + 1분 %,d원".format(cfg.basePrice, Config.ESCAPE_FARE), 14f, Palette.ACCENT, HEAVY).apply {
            gravity = Gravity.CENTER
            background = roundRect(Palette.ACCENT_SOFT, dp(14).toFloat())
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }, lp(MATCH, WRAP).apply { topMargin = dp(4); bottomMargin = dp(4) })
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

    /** 업단가 요약. */
    private fun upSummary(c: Config): String = if (c.upOn) "운행 1분당 +${c.upFare}원" else "안 함"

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
                "귀환모드" to "도착지에 넣은 글자(예: 청주시)가 있고 정한 금액 이상이면, 다른 조건은 보지 않고 출발지 거리만 보고 수락합니다.",
                "콜 제외 단어" to "해당 단어가 있으면 콜을 제외합니다. '탁송'·'예약'은 설정과 상관없이 늘 제외합니다.",
                "콜수락지도" to "지도 위 250m 칸을 눌러 가는 곳을 빨갛게 칠합니다. 칠한 곳으로 가는 콜은 조건이 맞으면 자동 수락합니다. 칠하지 않은 곳은 조건이 맞아도 상세 창만 띄워 두고 수락은 직접 누릅니다. 다만 비선호지역이고 설정 금액 이상이면 자동 수락합니다. 아래 '편집모드'를 켜야만 칠할 수 있습니다. '동·리 단위'를 켜면 동·리를 한 번 눌러 걸친 칸을 모두 칠하거나 지우고, 끄면 칸 하나씩 고칩니다. '지도 세팅'에서 이름을 붙여 여러 개 저장하고 불러옵니다. '현재위치'는 내 위치로 지도를 옮깁니다. 지도를 볼 때만 인터넷을 씁니다.",
                "선호도착지" to "출발지 거리만 맞으면 금액이 모자라도 상세 창을 띄워 두고 기다립니다. 수락은 직접 누릅니다. 잡을 수 있는 콜이 여럿이면 자동 수락할 콜을 먼저, 그 안에서 콜 우선순위(금액 등)대로 고릅니다. 다만 맨 앞이 비선호지역으로 가는 콜이면 선호도착지 콜을 잡습니다. (예: 선호도착지 12,000원, 일반 20,000원 → 20,000원)",
                "선호도착지 추가 거리" to "선호도착지 콜은 최대 출발지 거리보다 '추가 거리'만큼 더 멀어도 잡습니다. 금액은 다른 콜과 같게 판단합니다(구간 할인 그대로). 비워 두면 쓰지 않습니다. (예: 최대 3km, 추가 0.5km → 선호도착지 콜은 3.5km까지)",
            ),
            "요금" to listOf(
                "기본요금" to "기본 시간까지는 정한 기본요금 이상이면 잡습니다.",
                "추가 요금" to "기본 시간을 넘으면, 넘은 시간을 정한 시간 단위로 나눠 그 횟수만큼 추가 금액을 더합니다. (예: 5분 12,000원, 이후 2분마다 800원 추가 → 8분 운행은 13,600원 이상)",
                "15분 이후 요금" to "체크하면 운행 15분까지는 위 계산 그대로, 15분이 넘으면 1분마다 정한 금액(기본 700원)씩 올립니다. 20분이 넘으면 그 단가에서 할인율(기본 10%)만큼 깎고, 30분이 넘으면 30분 이후 단가(기본 1,300원, 0이면 깎은 단가 그대로)로 올립니다. 100원 단위로 반올림합니다. 구간 할인·업단가·시외 할증은 그대로 따로 적용합니다.",
                "구간 할인 설정" to "운행 시간이 구간 안이면 계산 금액보다 할인 금액만큼 싸도 수락합니다. '+ 구간 추가'로 구간을 더 넣으면 겹치는 시간은 할인이 더해집니다. (예: 6~20분 800원, 15~20분 800원 → 6~14분 800원, 15~20분 1,600원 할인) 줄 끝 적용 체크를 끄면 그 줄은 쓰지 않습니다. 줄을 길게 누르면 지울 수 있습니다.",
                "할인 안 하는 콜" to "시외 콜(출발이나 도착이 군·읍·면·리)과 비선호지역 콜은 구간 할인을 하지 않습니다. 시외 할증을 꺼 두어도 같습니다.",
                "시외 할증" to "출발지나 도착지가 군·읍·면(리 포함)이면 총 운행 시간 1분당 정한 금액(기본 150원)을 추가합니다.",
                "업단가" to "비·눈 올 때처럼 단가가 오를 때 켭니다. 총 운행 시간 1분당 정한 금액(기본 150원)씩 추가합니다. 켜면 구간 할인이 꺼지고, 끄면 구간 할인이 다시 켜집니다. 귀환모드에는 더하지 않습니다.",
                null to "(시외 할증과 업단가를 둘 다 켜면 두 금액을 더합니다. 예: 150원 + 150원 = 1분당 300원)",
                "비선호지역" to "칸마다 지역명(쉼표로 여러 개)과 금액을 넣습니다. 정한 금액(예: 2만원) 이상이면 수락합니다. 그보다 적으면 상세 창만 띄워 두고 수락은 직접 누릅니다. 계산 금액보다 적으면 잡지 않습니다. 계산 금액이 더 크면 계산 금액을 쓰고, 여러 칸에 들면 가장 큰 금액을 씁니다.",
                "인접동" to "도착지가 칠한 곳이고 내 위치 근처(내가 있는 동·맞닿은 동)이면, 계산 금액보다 낮아도 '금액' 이상이면 자동 수락합니다. 금액 0은 안 씀입니다. 비선호지역과 칠하지 않은 곳, 출발이나 도착에 군·읍·면·리가 있는 콜은 쓰지 않고 기존 최저 요금을 따릅니다. 도로 비율(직선거리에 곱하는 값)과 반경을 넣으면, 운행 시간이 '어림 거리 운행 시간' 이내인 콜은 어림 거리(직선 × 비율)가 반경 안일 때도 근처로 봅니다. 도로 비율을 비우면 거리 방식은 안 씁니다. 내 위치는 폰이 가진 마지막 위치를 3분마다 읽고 위치 권한이 필요합니다.",
                "시내로 보기" to "면·리지만 시내 바로 옆인 곳(예: 가마리)을 넣습니다. 도착지(출발지)가 그 지역의 칠한 칸에 맞으면 시내 동처럼 판단합니다. 비선호지역·군·읍·면 대기·시외 할증을 보지 않고 구간 할인을 합니다. 번지 없이 '가마리'만 나오면 평소대로 판단합니다.",
            ),
            "상세 설정" to listOf(
                "전체 스위치" to "끄면 상세 설정 안의 것만 꺼집니다. 귀환모드·오픈콜·제휴콜 수동 수락·콜 제외 단어·선호도착지·비선호지역·시내로 보기를 쓰지 않습니다(탁송·예약은 늘 제외). 1. 콜 고르기·2. 요금·5. 앱 동작은 그대로입니다. 안에 넣어 둔 값은 기억해 두었다가 다시 켜면 그대로 씁니다.",
            ),
            "앱 동작" to listOf(
                "시작" to "콜 리스트에 직접 들어간 뒤 ▶를 누릅니다. 바로콜은 콜 앱을 열거나 '콜 리스트'를 대신 누르지 않습니다.",
                "찾는 순서" to "새로고침 → 팝업은 확인을 눌러 상세에서 판정 → 콜카드는 무조건 눌러 상세에서 판정 → 목록에서 맞을 만한 콜을 눌러 상세에서 판정합니다.",
                "자동 닫기" to "안 맞는 콜과 창만 띄워 두는 콜은 정한 시간(기본 3초) 보여 준 뒤 닫습니다. 직접 다른 콜로 바꿔 열면 시간을 처음부터 다시 셉니다.",
                "귀가지원콜" to "귀가지원콜 창은 알아보기만 하고 아무것도 누르지 않습니다. 수락·거절은 직접 누릅니다.",
                "본 콜" to "상세에서 본 콜은 5분 동안 다시 열지 않습니다. 금액이 오르면 다시 엽니다.",
                "수락 뒤" to "수락하면 찾기를 멈추고 플로팅 메뉴에 '운행 중'이 표시됩니다. 접었다 펴도 계속 보입니다. 운행이 끝나면 대기 상태가 되고, 다시 시작은 ▶를 직접 누릅니다.",
                "플로팅 메뉴 위치 초기화" to "메뉴가 화면 밖으로 숨었을 때 누르면 처음 자리(오른쪽 위쪽)로 돌아옵니다. 저장을 누르지 않아도 바로 적용됩니다.",
                "설정 공유" to "메인 화면 맨 아래 단추입니다. 콜수락지도·지역·요금 등 설정 전체를 파일 하나로 주고받습니다. PC에서 칠한 칸 파일도 가져올 수 있습니다.",
            ),
            "창만 띄워 두는 콜 (수락은 직접)" to listOf(
                "기본요금 이하" to "금액이 기본요금(예: 12,000원) 이하면 상세 창만 띄워 두고 기다립니다.",
                "제휴 + 경유" to "제휴와 경유가 둘 다 있는 콜은 상세 창만 띄워 두고 기다립니다.",
                "오픈콜·제휴콜 수동 수락" to "제휴콜은 '제휴' 표시나 '도착지를 확인해주세요!' 창이 뜨는 콜입니다. 적용에 체크하면 그 콜도 상세 창을 열어 조건을 봅니다. 조건이 맞아도 수락은 누르지 않고, 자동 닫기 시간(기본 3초) 뒤 닫습니다. 체크를 끄면 일반 콜과 같이 자동 수락합니다. 메인 화면의 '오픈콜 수동'·'제휴콜 수동' 박스와 같은 값입니다.",
            ),
            "탈출모드" to listOf(
                "잡는 콜" to "빨갛게 칠한 지역만 수락합니다.",
                "켤 때" to "구간 할인·시외 할증·업단가가 꺼집니다. 탈출모드를 끄면 켜기 전 체크로 돌아갑니다.",
                "금액" to "기본 시간까지는 기본요금, 그 뒤로 1분당 300원씩 더한 금액 이상이면 잡습니다. 추가 요금·업단가·시외 할증·비선호지역은 보지 않습니다. (예: 5분 12,000원이면 30분 운행은 12,000원 + 25분 × 300원 = 19,500원 이상)",
                "지키는 것" to "최대 출발지 거리는 그대로 지킵니다.",
                "끝날 때" to "콜수락지도에 칠한 곳으로 가는 콜을 수락하면(바로콜이든 직접이든) 저절로 꺼지고, 켜기 전 설정으로 돌아갑니다.",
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
        val rows = listOf(
            "최대 출발지 거리" to Text.km(c.maxStartKm) + "km",
            "자동 닫기" to "안 맞는 콜 ${c.closeSec}초 뒤",
            "업단가" to upSummary(c),
            "시외 할증" to (if (c.ruralFareOn) "군·읍·면 출발·도착 1분당 +${c.ruralFare}원" else "적용 안 함"),
            "기본요금" to "${minSec(c.baseMinutes)}까지 %,d원".format(c.basePrice),
            "추가 요금" to "${secText(c.stepMinutes)}마다 +%,d원".format(c.stepPrice),
            "15분 이후" to (if (c.lateOn) "분당 +%,d원, 20분~ %d%% 할인, 30분~ %s".format(c.lateFare, c.lateRate, if (c.late30Fare > 0) "분당 +%,d원".format(c.late30Fare) else "같은 단가") else "안 함"),
            "구간 할인" to (if (c.stepDownOn && c.discounts.isNotEmpty()) Config.discountPlan(c.discounts).joinToString("\n") { it.text() + " 할인" }.ifEmpty { "안 함" } else "안 함"),
            "상세 설정" to if (c.detailOn) "켜짐" else "꺼짐",
            "새로고침" to when (c.refreshApps) { "tmap" -> "티맵"; "both" -> "카카오, 티맵"; else -> "카카오" },
            "수동 수락" to listOfNotNull("오픈콜".takeIf { c.manualOpen }, "제휴콜".takeIf { c.manualAffiliate }).joinToString(", ").ifEmpty { "없음" },
            "콜 제외 단어" to Text.words(c.never).joinToString(", ").ifEmpty { "없음" },
            "콜 우선순위" to Ranking.label(c),
            "비선호지역" to (c.dislikes.filter { it.enabled }.takeIf { it.isNotEmpty() }?.joinToString("\n") { d -> Text.words(d.places).joinToString(", ") + " %,d원 이상".format(d.price) } ?: "없음"),
            "시내로 보기" to Text.words(c.city).joinToString(", ").ifEmpty { "없음" },
            "귀환모드" to "${c.fixedAreas.count { it.enabled }}개 사용",
        )
        rows.forEachIndexed { i, (k, v) ->
            if (i > 0) addView(View(context).apply { setBackgroundColor(Palette.LINE) }, lp(MATCH, 1))
            addView(hbox(12).apply {
                setPadding(0, dp(8), 0, dp(8))
                addView(label(k, 13f, Palette.TEXT2))
                addView(label(v, 13f, Palette.TEXT, BOLD).apply { gravity = Gravity.END }, lp(0, WRAP, 1f))
            }, lp(MATCH, WRAP))
        }
        // 계산 예 (선우 12-17): 할인·할증 수치를 넣었을 때 금액이 어떻게 바뀌는지.
        addView(View(context).apply { setBackgroundColor(Palette.LINE) }, lp(MATCH, 1))
        addView(label("계산 예", 13f, Palette.TEXT2).apply { setPadding(0, dp(8), 0, dp(2)) })
        c.fareExamples().forEach { addView(label(it, 12f, Palette.TEXT, MEDIUM).apply { setPadding(0, dp(2), 0, dp(2)) }) }
        isClickable = true
        background = pressable(roundRect(Palette.CARD, dp(22).toFloat()))
        setOnClickListener { editCommon() }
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
        background = pressable(roundRect(bg, dp(18).toFloat()))
        setPadding(dp(14), dp(12), dp(8), dp(12))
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
        val box = vbox(2).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(fieldLabel("도착지에 이 글자가 있으면 · 쉼표로 여러 개"))
            addView(places, lp(MATCH, WRAP))
            addView(pickLink("지역에서 고르기 ›") { pick("귀환모드", places, eupOnly = true) })
            addView(fieldLabel("금액"))
            addView(unitRow(price, "원 이상이면 무조건 수락"), lp(MATCH, WRAP))
        }
        val b = AlertDialog.Builder(this)
            .setTitle(if (f == null) "새 귀환모드 지역" else "귀환모드")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                item.places = places.text.toString().trim()
                item.name = Text.words(item.places).firstOrNull() ?: "지역"
                item.price = price.longValue(0, 0, 10_000_000).toInt()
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
        b.showTinted()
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
        AlertDialog.Builder(this)
            .setTitle("설정을 바꾸시겠습니까?")
            .setMessage("지금 설정을 파일의 설정으로 모두 바꿉니다 (칸·지역·요금 포함). 지도 세팅은 지금 것에 더합니다. 수동 수락 모드는 그대로입니다.")
            .setPositiveButton("바꾸기") { _, _ ->
                SettingsFile.apply(this, got, text?.let { SettingsFile.parseMapSets(it) })
                render()
                Toast.makeText(this, "설정을 가져왔습니다", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("취소", null)
            .showTinted()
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
        content.addView(header("콜수락지도"))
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
                    setOnClickListener { (this@apply.parent?.parent as? View)?.let { box.removeView(it) } }
                })
            }, lp(MATCH, WRAP))
            addView(pf, lp(MATCH, WRAP))
            addView(pickLink("비선호지역 고르기 ›") { pick("비선호지역", pf) })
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
        e.background = roundRect(Palette.CARD, dp(14).toFloat())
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
        val sample = android.view.View(context)
        fun paint() {
            val m = dp(p.markerDp)
            val dot = (m * 0.22f).toInt().coerceAtLeast(dp(6))
            val inset = (m - dot) / 2
            sample.background = android.graphics.drawable.LayerDrawable(arrayOf(oval(Palette.RED, dp(3), Palette.CARD), oval(Palette.CARD))).apply {
                setLayerInset(1, inset, inset, inset, inset)
            }
            sample.alpha = Prefs.alphaFor(p.markerTransparency)
            sample.layoutParams = LinearLayout.LayoutParams(m, m).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(8) }
        }
        paint()
        addView(sample)
        val reload = Runnable { CallService.instance?.reloadController() }
        fun later() { removeCallbacks(reload); postDelayed(reload, 400) }
        addView(fieldLabel("누르는 자리 동그라미 크기"))
        addView(slider(Prefs.MARKER_MIN, Prefs.MARKER_MAX, p.markerDp, { "${it}dp" }) { p.markerDp = it; paint(); sample.requestLayout() }, lp(MATCH, WRAP))
        addView(fieldLabel("동그라미 투명도"))
        addView(slider(0, 100, p.markerTransparency, { "$it%" }) { p.markerTransparency = it; paint() }, lp(MATCH, WRAP))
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
        addView(fieldLabel("떠 있는 메뉴 크기"))
        addView(slider(Prefs.SCALE_MIN, Prefs.SCALE_MAX, p.controllerScale, { "$it%" }) { p.controllerScale = it; paintMenu(); later() }, lp(MATCH, WRAP))
        addView(fieldLabel("떠 있는 메뉴 투명도"))
        addView(slider(0, 100, p.controllerTransparency, { "$it%" }) { p.controllerTransparency = it; paintMenu(); later() }, lp(MATCH, WRAP))
        addView(menuBox, lp(MATCH, dp(54 * Prefs.SCALE_MAX / 100f)).apply { topMargin = dp(4) })
    }

    private fun aboutCard() = card().apply {
        addView(label("이 앱 사용으로 발생하는 모든 책임은 사용자 본인에게 있습니다.", 12f, Palette.TEXT2))
    }

    // endregion

    // region dialogs

    private fun editCommon() {
        val c = cfg
        val km = decimalField(c.maxStartKm)
        val never = textField(c.never, "예: 예약, 대리운전 아님")
        var upOn = c.upOn
        var ruralFareOn = c.ruralFareOn
        // 시외 할증·업단가 1분당 금액 칸 (선우 12-12)
        val ruralFareField = numberField(c.ruralFare.toLong())
        val upFareField = numberField(c.upFare.toLong())
        val basePrice = numberField(c.basePrice.toLong())
        val baseMinField = numberField(Math.round(c.baseMinutes))
        // 그 뒤 시간은 분·초 두 칸 (예: 1분 30초)
        val stepTotal = Math.round(c.stepMinutes * 60)
        val stepMinField = numberField(stepTotal / 60)
        val stepSecField = numberField(stepTotal % 60)
        val stepPrice = numberField(c.stepPrice.toLong())
        var stepDownOn = c.stepDownOn
        // 15분 이후 요금 (선우 12-17): 체크 + 15분 뒤 분당·20분 뒤 할인율·30분 뒤 분당
        var lateOn = c.lateOn
        val lateFareField = numberField(c.lateFare.toLong())
        val lateRateField = numberField(c.lateRate.toLong())
        val late30Field = numberField(c.late30Fare.toLong())
        // 구간 할인과 업단가는 함께 안 켜짐 (요금 모드, 선우 12-12): 하나를 켜면 다른 칸의 체크가 꺼진다.
        var stepBox: CheckBox? = null
        var upBox: CheckBox? = null
        // 구간 할인 줄: 시작 분·끝 분·할인 금액 (+ 추가로 여러 줄, ✕로 지움)
        val discountRows = mutableListOf<Triple<EditText, EditText, EditText>>()
        val discountBox = vbox(6)
        // 줄마다 맨 끝 '적용' 체크 (선우)
        val discountOn = mutableMapOf<Triple<EditText, EditText, EditText>, CheckBox>()
        fun onOf(trip: Triple<EditText, EditText, EditText>) = discountOn[trip]?.isChecked ?: true
        // 겹치는 구간은 더해짐 (선우): 줄 아래에 실제 적용 '6~14분 800원 · 15~20분 1,600원'
        val discountPlan = label("", 13f, Palette.ACCENT, BOLD).apply { setPadding(dp(2), dp(6), 0, 0); setLineSpacing(0f, 1.3f) }
        // 계산 예 (선우 12-17): 수치를 바꾸면 바로 '기본 + 추가 + 업단가 − 구간 할인 = 금액'이 바뀐다.
        val fareView = label("", 12f, Palette.TEXT, MEDIUM).apply { setPadding(dp(2), dp(10), 0, 0); setLineSpacing(0f, 1.3f) }
        fun drawFare() {
            val t = Config.defaults()
            t.basePrice = basePrice.longValue(0, 0, 100_000_000).toInt()
            t.baseMinutes = baseMinField.longValue(0, 0, 10_000).toDouble()
            t.stepMinutes = stepMinField.longValue(0, 0, 10_000) + stepSecField.longValue(0, 0, 59) / 60.0
            t.stepPrice = stepPrice.longValue(0, 0, 100_000_000).toInt()
            t.stepDownOn = stepDownOn
            t.lateOn = lateOn
            t.lateFare = lateFareField.longValue(Config.LATE_FARE.toLong(), 0, 100_000).toInt()
            t.lateRate = lateRateField.longValue(Config.LATE_RATE.toLong(), 0, 100).toInt()
            t.late30Fare = late30Field.longValue(Config.LATE_30_FARE.toLong(), 0, 100_000).toInt()
            t.upOn = upOn
            t.ruralFareOn = ruralFareOn
            t.ruralFare = ruralFareField.longValue(Config.RURAL_FARE.toLong(), 0, 100_000).toInt()
            t.upFare = upFareField.longValue(Config.UP_FARE.toLong(), 0, 100_000).toInt()
            t.discounts.clear()
            discountRows.forEach { trip ->
                val (f, e, p) = trip
                val a = f.longValue(0, 0, 10_000).toInt(); val b = e.longValue(0, 0, 10_000).toInt()
                t.discounts += Discount(minOf(a, b), maxOf(a, b), p.longValue(0, 0, 100_000_000).toInt(), onOf(trip))
            }
            fareView.text = "계산 예\n" + t.fareExamples().joinToString("\n")
        }
        fun watchFare(e: EditText) = e.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { drawFare() }
        })
        listOf(basePrice, baseMinField, stepMinField, stepSecField, stepPrice, ruralFareField, upFareField, lateFareField, lateRateField, late30Field).forEach { watchFare(it) }
        fun drawSums() {
            drawFare()
            val list = discountRows.map { trip ->
                val (f, t, p) = trip
                val a = f.longValue(0, 0, 10_000).toInt(); val b = t.longValue(0, 0, 10_000).toInt()
                Discount(minOf(a, b), maxOf(a, b), p.longValue(0, 0, 100_000_000).toInt(), onOf(trip))
            }
            val plan = Config.discountPlan(list)
            discountPlan.text = if (plan.isEmpty()) "" else "적용: " + plan.joinToString(" · ") { it.text() }
            discountPlan.visibility = if (plan.isEmpty()) View.GONE else View.VISIBLE
        }
        fun addDiscountRow(d: Discount) {
            val f = numberField(d.from.toLong()); val t = numberField(d.to.toLong()); val p = numberField(d.price.toLong())
            listOf(f, t, p).forEach {
                compact(it) // 좁은 칸에도 숫자가 다 보이게 (선우 실기기: 잘림)
            }
            val trip = Triple(f, t, p)
            discountRows += trip
            listOf(f, t, p).forEach { e ->
                e.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) { drawSums() }
                })
            }
            val row = hbox(6)
            row.gravity = Gravity.CENTER_VERTICAL
            row.addView(f, lp(0, WRAP, 1f))
            row.addView(label("~", 15f, Palette.TEXT, BOLD))
            row.addView(t, lp(0, WRAP, 1f))
            row.addView(label("분", 15f, Palette.TEXT, BOLD))
            row.addView(p, lp(0, WRAP, 1.7f))
            row.addView(label("원", 15f, Palette.TEXT, BOLD))
            // 맨 끝 '적용' 체크: 끄면 그 줄은 계산에서 빠지고 흐리게 (선우)
            val onBox = CheckBox(this).apply {
                isChecked = d.on
                buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
                minWidth = 0; minimumWidth = 0
                setPadding(0, 0, 0, 0)
            }
            fun dim() { listOf(f, t, p).forEach { it.alpha = if (onBox.isChecked) 1f else 0.45f } }
            onBox.setOnCheckedChangeListener { _, _ -> dim(); drawSums() }
            discountOn[trip] = onBox
            dim()
            row.addView(onBox, lp(WRAP, dp(44)))
            // ✕ 대신 줄을 길게 눌러 지움 (선우: ✕ 없애기). 칸·글자 어디를 길게 눌러도 됨.
            val askDelete = View.OnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("구간 할인 설정")
                    .setMessage("${f.text}~${t.text}분 ${p.text}원 구간을 지우시겠습니까?")
                    .setPositiveButton("지우기") { _, _ ->
                        discountRows.remove(trip)
                        discountOn.remove(trip)
                        discountBox.removeView(row)
                        drawSums()
                    }
                    .setNegativeButton("취소", null)
                    .showTinted()
                true
            }
            row.setOnLongClickListener(askDelete)
            for (i in 0 until row.childCount) row.getChildAt(i).takeIf { it !== onBox }?.setOnLongClickListener(askDelete)
            discountBox.addView(row, lp(MATCH, WRAP))
            drawSums()
        }
        c.discounts.forEach { addDiscountRow(it) }
        var refreshApps = c.refreshApps
        var exOpen = c.manualOpen
        var exAff = c.manualAffiliate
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
        val order = Ranking.order(c).toMutableList()
        val orderBox = vbox(4)
        fun drawOrder() {
            orderBox.removeAllViews()
            order.forEachIndexed { i, k ->
                orderBox.addView(hbox(6).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundRect(Palette.CARD, dp(12).toFloat())
                    setPadding(dp(12), dp(8), 0, dp(8))
                    addView(label("${i + 1}. ${Ranking.KEYS.getValue(k)}", 15f, Palette.TEXT, BOLD), lp(0, WRAP, 1f))
                    // 이동 단추: 오른쪽 끝에 붙여 크게 (선우)
                    listOf("▲" to -1, "▼" to 1).forEach { (t, d) ->
                        val j = i + d
                        val ok = j in order.indices
                        addView(label(t, 13f, if (ok) Palette.CARD else Palette.TEXT2, BOLD).apply {
                            gravity = Gravity.CENTER
                            background = roundRect(if (ok) Palette.ACCENT else Palette.LINE, dp(8).toFloat())
                            isClickable = ok
                            setOnClickListener {
                                java.util.Collections.swap(order, i, j)
                                drawOrder()
                            }
                        }, lp(dp(28), dp(28)).apply { marginEnd = dp(6) })
                    }
                }, lp(MATCH, WRAP).apply { bottomMargin = dp(6) })
            }
        }
        drawOrder()
        // 고정 금액 지역: 스위치와 목록은 바꾸는 즉시 저장돼요 (예전 탭에 있을 때와 같음).
        val fixedBox = vbox(2)
        fun drawFixed() {
            fixedBox.removeAllViews()
            c.fixedAreas.forEach { fixedBox.addView(fixedRow(it, Palette.CARD) { drawFixed() }) }
        }
        drawFixed()
        // 비슷한 기능끼리 다섯 묶음, 묶음마다 배경 음영 (선우)
        fun group(title: String, color: Int, action: String? = null, onAction: () -> Unit = {}, body: LinearLayout.() -> Unit) = vbox(2).apply {
            background = roundRect(color, dp(18).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
            // 큰 제목(1~5번)은 크게 (선우)
            addView(if (action == null) label(title, 20f, Palette.ACCENT, HEAVY).apply { setPadding(0, 0, 0, dp(2)) }
                else sectionTitle(title, action, 20f, onAction).apply { (getChildAt(0) as? android.widget.TextView)?.setTextColor(Palette.ACCENT) }, lp(MATCH, WRAP))
            body()
        }
        // 항목 이름은 체크박스 줄과 같게 크고 굵게 (선우)
        // 중간 제목도 조금 크게 (선우)
        fun fieldLabel(text: String) = label(text, 17f, Palette.TEXT, BOLD).apply { setPadding(0, dp(10), 0, dp(4)) }
        // 이름 옆에 좁은 칸 + 단위 한 줄: '최대 출발지 거리 [ 5 ] km' (선우)
        fun unitLabel(text: String) = label(text, 16f, Palette.TEXT, BOLD)
        // 체크박스·스위치 줄의 이름도 중간 제목과 같은 크기로
        fun excludeRow(text: String, checked: Boolean, sub: String?, box: String = "제외", onChange: (Boolean) -> Unit) =
            this@MainActivity.excludeRow(text, checked, sub, box, onChange).apply {
                ((getChildAt(0) as? android.view.ViewGroup)?.getChildAt(0) as? android.widget.TextView)?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            }
        val box = vbox(10).apply {
            setPadding(dp(16), dp(4), dp(16), dp(8))
            addView(group("1. 콜 고르기", 0xFFFBE3DF.toInt()) {
                addView(inlineRow("최대 출발지 거리", km, "km", 72), lp(MATCH, WRAP))
                addView(fieldLabel("콜 우선순위"))
                addView(orderBox, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
            addView(group("2. 요금", 0xFFE6EEF8.toInt()) {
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
                // 추가 요금: '[2]분 [0]초마다 [800]원' 한 줄 (선우)
                addView(fieldLabel("추가 요금"))
                addView(hbox(6).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    listOf(stepMinField, stepSecField, stepPrice).forEach { compact(it) }
                    addView(stepMinField, lp(dp(48), WRAP))
                    addView(unitLabel("분"))
                    addView(stepSecField, lp(dp(48), WRAP))
                    addView(unitLabel("초마다"))
                    addView(stepPrice, lp(0, WRAP, 1f).apply { marginStart = dp(6) })
                    addView(unitLabel("원"))
                }, lp(MATCH, WRAP))
                addView(excludeRow("15분 이후 요금", lateOn, null, "") { lateOn = it; drawFare() }, lp(MATCH, WRAP))
                addView(inlineRow("15분 이후 분당", lateFareField, "원", 72), lp(MATCH, WRAP))
                addView(inlineRow("할인율 (20분~)", lateRateField, "%", 72), lp(MATCH, WRAP))
                addView(inlineRow("30분 이후 분당", late30Field, "원", 72), lp(MATCH, WRAP))
                addView(excludeRow("구간 할인 설정", stepDownOn, null, "") { stepDownOn = it; if (it) upBox?.isChecked = false; drawFare() }
                    .also { stepBox = it.getChildAt(1) as? CheckBox }, lp(MATCH, WRAP))
                addView(discountBox, lp(MATCH, WRAP))
                addView(discountPlan, lp(MATCH, WRAP))
                addView(pickLink("+ 구간 추가") {
                    val last = discountRows.lastOrNull()
                    val from = last?.second?.longValue(0, 0, 10_000)?.toInt() ?: 6
                    addDiscountRow(Discount(from, from + 5, 800))
                })
                addView(fareRow(excludeRow("시외 할증", ruralFareOn, null, "") { ruralFareOn = it; drawFare() }, ruralFareField), lp(MATCH, WRAP))
                addView(fareRow(excludeRow("업단가", upOn, null, "") { upOn = it; stepBox?.isChecked = !it; drawFare() }, upFareField)
                    .also { r -> upBox = (0 until r.childCount).map { r.getChildAt(it) }.filterIsInstance<CheckBox>().firstOrNull() }, lp(MATCH, WRAP))
                addView(fareView, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
            addView(group("3. 귀환모드", 0xFFE8F2E4.toInt(), "+ 추가", { editFixed(null) { drawFixed() } }) {
                addView(fixedBox, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
            addView(group("4. 콜 종류", 0xFFF3EAF7.toInt()) {
                addView(excludeRow("오픈콜 수동 수락", exOpen, null, "적용") { exOpen = it }, lp(MATCH, WRAP))
                addView(excludeRow("제휴콜 수동 수락", exAff, null, "적용") { exAff = it }, lp(MATCH, WRAP))
                addView(fieldLabel("콜 제외 단어"))
                addView(never, lp(MATCH, WRAP))
            }, lp(MATCH, WRAP))
            addView(group("5. 앱 동작", 0xFFECEAE6.toInt()) {
                addView(inlineRow("자동 닫기", closeSec, "초", 72), lp(MATCH, WRAP))
                addView(fieldLabel("새로고침"))
                addView(appGroup, lp(MATCH, WRAP))
                // 누르면 바로 적용 (저장 안 눌러도 됨, 선우 12-12)
                addView(pillButton("플로팅 메뉴 위치 초기화", Palette.CARD, Palette.ACCENT, heightDp = 48) { resetMenuPos() }.apply {
                    background = pressable(roundRect(Palette.CARD, dp(24).toFloat(), dp(2), Palette.ACCENT))
                }, lp(MATCH, dp(48)).apply { topMargin = dp(12) })
            }, lp(MATCH, WRAP))
        }
        // 입력 칸 바탕은 모두 흰색 (선우)
        fun whiten(v: View) {
            if (v === discountBox) return // 구간 할인 칸은 좁아서 따로 여백을 정함
            if (v is EditText && v.tag == COMPACT) return // 좁은 칸은 compact()가 정함
            if (v is EditText) {
                v.background = roundRect(Palette.CARD, dp(14).toFloat())
                v.setPadding(dp(14), dp(10), dp(14), dp(10))
                v.minHeight = dp(48)
            } else if (v is android.view.ViewGroup) for (i in 0 until v.childCount) whiten(v.getChildAt(i))
        }
        whiten(box)
        // 기본 설정(1. 콜 고르기·2. 요금) / 상세 설정(3·4번·선호도착지·비선호지역, 전체 스위치) / 5. 앱 동작 으로 나눔 (선우 12-11). 항목·체크·스위치는 그대로, 자리만 옮김.
        val groups = (0 until box.childCount).map { box.getChildAt(it) }
        box.removeAllViews()
        box.addView(label("기본 설정", 22f, Palette.TEXT, HEAVY).apply { setPadding(dp(4), dp(6), 0, 0) })
        box.addView(groups[0], lp(MATCH, WRAP))
        box.addView(groups[1], lp(MATCH, WRAP))
        var detailOn = c.detailOn
        val detailBody = vbox(10)
        listOf(groups[2], groups[3]).forEach { detailBody.addView(it, lp(MATCH, WRAP)) }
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
        val prefField = textField(c.preferred, "예: 흥덕구 복대동", multi = true)
        val prefKm = decimalField(c.preferKm)
        detailBody.addView(group("선호도착지", areaColor) {
            addView(this@MainActivity.fieldLabel("지역명 · 쉼표로 여러 개"))
            addView(prefField, lp(MATCH, WRAP))
            addView(pickLink("선호도착지 고르기 ›") { pick("선호도착지", prefField) })
            addView(inlineRow("추가 거리 +", prefKm, "km", 72, 16f), lp(MATCH, WRAP))
        }, lp(MATCH, WRAP))
        val dislikeBox = vbox(8)
        c.dislikes.forEach { addDislikeRow(dislikeBox, Text.words(it.places).joinToString(", "), it.price) }
        if (c.dislikes.isEmpty()) addDislikeRow(dislikeBox, "", 0)
        detailBody.addView(group("비선호지역", areaColor, "+ 칸 추가", { addDislikeRow(dislikeBox, "", 0) }) {
            addView(dislikeBox, lp(MATCH, WRAP))
        }, lp(MATCH, WRAP))
        val cityField = textField(c.city, "예: 가마리", multi = true)
        detailBody.addView(group("시내로 보기", areaColor) {
            addView(this@MainActivity.fieldLabel("지역명 · 쉼표로 여러 개"))
            addView(cityField, lp(MATCH, WRAP))
            addView(pickLink("시내로 보기 고르기 ›") { pick("시내로 보기", cityField) })
        }, lp(MATCH, WRAP))
        // 인접동 규칙 (선우 22번): 칸은 같은 모양. 금액 0이면 꺼짐, 도로 비율 비우면 거리 방식 꺼짐.
        val nearPrice = numberField(c.nearPrice.toLong())
        val nearKm = decimalField(c.nearKm)
        val nearRatio = decimalField(c.nearRatio)
        val nearMin = numberField(c.nearMin.toLong())
        detailBody.addView(group("인접동", areaColor) {
            addView(inlineRow("금액", nearPrice, "원", 96, 16f), lp(MATCH, WRAP))
            addView(inlineRow("반경", nearKm, "km", 72, 16f), lp(MATCH, WRAP))
            addView(inlineRow("도로 비율", nearRatio, "배", 72, 16f), lp(MATCH, WRAP))
            addView(inlineRow("어림 거리 운행 시간", nearMin, "분", 72, 16f), lp(MATCH, WRAP))
        }, lp(MATCH, WRAP))
        // 5. 앱 동작은 상세 설정 밖, 늘 적용 (선우)
        box.addView(detail, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        box.addView(groups[4], lp(MATCH, WRAP).apply { topMargin = dp(6) })
        AlertDialog.Builder(this)
            .setTitle("기본설정")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                c.maxStartKm = km.text.toString().trim().toDoubleOrNull()?.takeIf { it > 0 }?.coerceAtMost(1000.0) ?: c.maxStartKm
                c.never = never.text.toString().trim()
                c.order = order.joinToString(",")
                c.upOn = upOn
                c.ruralFareOn = ruralFareOn
                c.ruralFare = ruralFareField.longValue(Config.RURAL_FARE.toLong(), 0, 100_000).toInt()
                c.upFare = upFareField.longValue(Config.UP_FARE.toLong(), 0, 100_000).toInt()
                c.refreshApps = refreshApps
                c.manualOpen = exOpen
                c.manualAffiliate = exAff
                c.closeSec = closeSec.longValue(3, 1, 30).toInt()
                c.basePrice = basePrice.longValue(0, 0, 100_000_000).toInt()
                c.baseMinutes = baseMinField.longValue(0, 0, 10_000).toDouble()
                c.stepMinutes = stepMinField.longValue(0, 0, 10_000) + stepSecField.longValue(0, 0, 59) / 60.0
                c.stepPrice = stepPrice.longValue(0, 0, 100_000_000).toInt()
                c.stepDownOn = stepDownOn
                c.lateOn = lateOn
                c.lateFare = lateFareField.longValue(Config.LATE_FARE.toLong(), 0, 100_000).toInt()
                c.lateRate = lateRateField.longValue(Config.LATE_RATE.toLong(), 0, 100).toInt()
                c.late30Fare = late30Field.longValue(Config.LATE_30_FARE.toLong(), 0, 100_000).toInt()
                c.detailOn = detailOn
                c.preferKm = prefKm.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 1000.0) ?: 0.0
                c.preferred = prefField.text.toString().trim()
                c.city = Text.words(cityField.text.toString()).joinToString(", ")
                c.nearPrice = nearPrice.longValue(0, 0, 100_000_000).toInt()
                c.nearKm = nearKm.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 1000.0) ?: 0.0
                c.nearRatio = nearRatio.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
                c.nearMin = nearMin.longValue(10, 0, 10_000).toInt()
                // 내 위치를 쓰는 규칙을 켜면 위치 권한을 한 번 묻는다.
                if (c.nearPrice > 0 && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), 8)
                c.dislikes.clear()
                (0 until dislikeBox.childCount).forEach { i ->
                    val (places, price) = dislikeBox.getChildAt(i).tag as Pair<*, *>
                    val w = Text.words((places as EditText).text.toString())
                    val won = (price as EditText).longValue(0, 0, 10_000_000).toInt()
                    if (w.isNotEmpty() && won > 0) c.dislikes += FixedArea(name = w.joinToString(", "), places = w.joinToString(", "), price = won)
                }
                c.discounts.clear()
                discountRows.forEach { trip ->
                    val (f, t, p) = trip
                    val a = f.longValue(0, 0, 10_000).toInt(); val b = t.longValue(0, 0, 10_000).toInt()
                    val won = p.longValue(0, 0, 100_000_000).toInt()
                    c.discounts += Discount(minOf(a, b), maxOf(a, b), won, onOf(trip))
                }
                save()
                render()
            }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    private fun pickLink(text: String, onClick: () -> Unit) = label(text, 14f, Palette.ACCENT, BOLD).apply {
        minHeight = dp(40)
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        setOnClickListener { onClick() }
    }

    /** 지역 고르기 창을 열고, 고른 결과를 칸에 넣는다. */
    private fun pick(title: String, field: EditText, locked: List<String> = emptyList(), scope: Region? = null, eupOnly: Boolean = false) {
        RegionPicker(this, title, Text.words(field.text.toString()), { words ->
            field.setText(words.joinToString(", "))
        }, locked, scope, eupOnly).show()
    }

    // endregion
}

/** 앱을 켠 뒤 시작 화면을 이미 보였는지 (화면을 다시 만들 때 또 보이지 않게). */
private var splashShown = false

/** 메인 동그라미 색 (선우 12-12): 수동 수락 모드는 녹색 바탕, 작동 중이면 바깥 링을 조금 진하게. */
private const val TEST_GREEN = 0xFF1E9E5A.toInt()
private const val TEST_SOFT = 0xFFDDF3E6.toInt()
private const val TEST_GLOW = 0xFF6FD19B.toInt()
private const val LIVE_GLOW = 0xFFF09090.toInt()

/** 좁은 입력 칸 표시 (흰 바탕 칠할 때 여백을 덮어쓰지 않게). */
private const val COMPACT = "compact"
