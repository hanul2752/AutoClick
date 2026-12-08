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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast

/** 바로콜 첫 화면: 띄우기, 공통 조건, 도착지 규칙 목록, 최근 기록. */
class MainActivity : Activity() {

    private lateinit var content: LinearLayout
    private val listener: () -> Unit = { runOnUiThread { render() } }
    private var editing = false

    private lateinit var scroll: ScrollView
    private lateinit var tabBar: LinearLayout
    /** 0 홈, 1 규칙, 2 기록 */
    private var tab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab") ?: 0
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
        setContentView(root)
        applyInsets(scroll, top = true, bottom = false)
        applyInsets(tabBar, top = false, bottom = true)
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
                content.addView(logCard())
                content.addView(spotCard())
                content.addView(commonCard())
                content.addView(lookCard())
                content.addView(aboutCard())
            }
            1 -> {
                content.addView(sectionTitle("콜 선택 지역", "+ 추가", 28f) { editRule(null) })
                content.addView(label("여기 체크한 지역으로 가는 콜만 잡아요 (공통 조건도 맞아야 해요). 체크하지 않은 곳은 안 잡아요. " +
                    "제휴와 경유가 둘 다 있는 콜은 조건이 맞아도 열기만 해요. 줄을 누르면 고치고, 고치는 창의 '더 보기'에서 순서를 바꿔요.", 12f, Palette.TEXT2)
                    .apply { setLineSpacing(0f, 1.3f); setPadding(dp(4), 0, dp(4), 0) })
                cfg.rules.forEachIndexed { i, r -> content.addView(ruleRow(i, r)) }
                fixedSection()
            }
            else -> mapTab()
        }
    }

    private fun renderTabs() {
        tabBar.removeAllViews()
        val on = cfg.rules.count { it.enabled }
        val items = listOf("●" to "홈", "☰" to "콜 선택 지역 $on", "▦" to "금액 지도")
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
                    if (tab != i) { tab = i; render(); scroll.scrollTo(0, 0) }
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
        texts.addView(label("받아 뒀어요. 눌러서 설치하세요.", 13f, Palette.TEXT2))
        addView(texts, lp(0, WRAP, 1f))
        addView(pillButton("설치", Palette.ACCENT, Palette.CARD, heightDp = 44) { Updater.install(this@MainActivity) }
            .apply { setPadding(dp(20), 0, dp(20), 0) }, lp(WRAP, dp(44)))
    }

    private fun serviceCard() = card(22, 18).apply {
        background = roundRect(Palette.CARD, dp(22).toFloat(), dp(2), Palette.ACCENT)
        addView(label("접근성 서비스를 켜 주세요", 16f, Palette.TEXT, BOLD))
        addView(label(
            "설정 › 접근성 › 설치된 앱 › 바로콜을 켜야 콜 화면을 읽고 누를 수 있어요.\n" +
                "켜지지 않으면 앱 정보 › 오른쪽 위 ⋮ › '제한된 설정 허용'을 먼저 눌러 주세요.",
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

    /** B형 홈: 큰 ▶ 하나. 누르면 플로팅 메뉴를 띄우고(또는 닫고) 콜 화면으로 돌아간다. */
    private fun startCard() = card(28, 20).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        val svc = CallService.instance
        val state = when {
            svc == null -> "접근성 서비스가 꺼져 있어요"
            svc.running && svc.refreshOnly -> "바로콜 꺼짐 · 새로고침만 누르는 중"
            svc.running -> if (cfg.practice) "연습 모드로 콜 찾는 중" else "콜 찾는 중"
            svc.showing -> "메뉴가 떠 있어요"
            else -> "대기 중"
        }
        addView(label(state, 13f, Palette.TEXT2, MEDIUM).apply { gravity = Gravity.CENTER })
        val ring = FrameLayout(context).apply {
            background = oval(0, dp(5), Palette.ACCENT_SOFT)
            val playing = svc?.showing == true
            addView(ImageView(context).apply {
                setImageResource(if (playing) R.drawable.ic_close else R.drawable.ic_play)
                imageTintList = android.content.res.ColorStateList.valueOf(Palette.CARD)
                background = pressable(oval(if (playing) Palette.DARK else Palette.ACCENT))
                val pad = dp(17)
                setPadding(pad, pad, pad, pad)
                contentDescription = if (playing) "메뉴 닫기" else "메뉴 띄우기"
                setOnClickListener { toggleMenu() }
            }, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        }
        addView(ring, lp(dp(75), dp(75)).apply { topMargin = dp(8) })
        addView(label(if (svc?.showing == true) "메뉴 닫기" else "메뉴 띄우기", 17f, Palette.TEXT, HEAVY).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(2))
        })
        addView(label("콜 대기 화면에서 메뉴의 ▶를 누르세요", 13f, Palette.TEXT2).apply { gravity = Gravity.CENTER })
        // 바로콜 끄기: 콜 판단 없이 새로고침만 (오토클릭처럼)
        addView(switchRow("바로콜 끄기", cfg.refreshOnly, "새로고침만 2초마다 눌러요") { on ->
            val svc = CallService.instance
            if (svc != null) svc.setRefreshOnly(on) else { cfg.refreshOnly = on; save() }
            render()
        }.apply { setPadding(dp(8), dp(4), dp(8), 0) }, lp(MATCH, WRAP))
        addView(label(
            if (cfg.practice) "연습 모드 · 수락은 누르지 않아요" else "실전 · 맞는 콜은 수락까지 눌러요",
            13f, if (cfg.practice) 0xFF2F6FED.toInt() else Palette.ACCENT, HEAVY,
        ).apply {
            gravity = Gravity.CENTER
            background = roundRect(if (cfg.practice) 0xFFE0E9FC.toInt() else Palette.ACCENT_SOFT, dp(14).toFloat())
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }, lp(WRAP, WRAP).apply { topMargin = dp(10) })
    }

    private fun toggleMenu() {
        val s = CallService.instance
        if (s == null) {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        } else if (s.showing) {
            s.closeController()
        } else {
            s.showController()
            Toast.makeText(this, "콜 대기 화면에서 ▶를 누르세요", Toast.LENGTH_LONG).show()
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
        hint = "0"
        setSingleLine()
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        typeface = BOLD
        setTextColor(Palette.TEXT)
    }

    /** 업단가 요약: '꺼짐' 또는 '~20분 +500 · ~40분 +800 · 그 이상 꺼짐'. */
    private fun upSummary(c: Config): String {
        if (!c.upOn) return "꺼짐"
        val t = c.upTiers
        return t.indices.joinToString(" · ") { i ->
            val name = if (i < t.size - 1) "~${t[i].maxMinutes}분" else "그 이상"
            name + " " + if (t[i].enabled) "+%,d원".format(t[i].price) else "꺼짐"
        }
    }

    private fun unitRow(field: View, unit: String) = hbox(10).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(field, lp(0, WRAP, 1f))
        addView(label(unit, 15f, Palette.TEXT2, MEDIUM), lp(0, WRAP, 1f))
    }

    /** 스위치 한 줄: 제목, 아래 줄에 작은 회색 설명 ([sub]). */
    private fun switchRow(text: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = checked
        this.text = if (sub == null) text else android.text.SpannableStringBuilder(text).apply {
            append("\n")
            val start = length
            append(sub)
            setSpan(android.text.style.AbsoluteSizeSpan(13, true), start, length, 0)
            setSpan(android.text.style.ForegroundColorSpan(Palette.TEXT2), start, length, 0)
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.NORMAL), start, length, 0)
        }
        setLineSpacing(0f, 1.2f)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(Palette.TEXT)
        typeface = BOLD
        minHeight = dp(48)
        thumbTintList = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Palette.ACCENT, Palette.CARD))
        trackTintList = android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0x66C8461F, Palette.LINE))
        setOnCheckedChangeListener { _, v -> onChange(v) }
    }

    /** 공통 조건 요약: 누르면 편집 창. */
    private fun commonCard() = card().apply {
        val c = cfg
        addView(hbox().apply {
            addView(label("공통 조건", 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
            addView(label("편집", 14f, Palette.ACCENT, BOLD))
        }, lp(MATCH, WRAP).apply { bottomMargin = dp(4) })
        val rows = listOf(
            "최대 출발지 거리" to Text.km(c.maxStartKm) + "km",
            "업단가" to upSummary(c),
            "단거리 수락 조건" to "${Text.km(c.baseMinutes)}분 이내 %,d원".format(c.basePrice) + if (c.baseMaxKm > 0) "\n출발지 ${Text.km(c.baseMaxKm)}km 안" else "",
            "설정 외 지역 계산" to "${Text.km(c.stepMinutes)}분마다 +%,d원".format(c.stepPrice),
            "제휴콜" to (if (c.excludeAffiliate) "제외" else if (c.affiliateOn) "일반 콜 + %,d원".format(c.affiliateExtra) else "일반 콜과 같게"),
            "자동 복귀" to if (c.autoReturn) "켜짐" else "꺼짐",
            "귀가지원콜" to if (c.homeCall) "판단해서 자동 수락" else "안 누르고 기다림",
            "새로고침 앱" to when (c.refreshApps) { "tmap" -> "티맵만"; "both" -> "카카오·티맵 둘 다"; else -> "카카오만" },
            "콜 제외" to listOfNotNull("티맵콜".takeIf { c.excludeTmap }, "오픈콜".takeIf { c.excludeOpen }, "제휴콜".takeIf { c.excludeAffiliate }).joinToString(", ").ifEmpty { "없음" },
            "열기만 (수락은 직접)" to Text.words(c.openOnly).joinToString(", ").ifEmpty { "없음" },
            "항상 안 잡음" to Text.words(c.never).joinToString(", ").ifEmpty { "없음" },
            "새로고침" to (if (c.refreshText.isEmpty()) "안 함" else (if (c.jitter) "${Text.km(c.refreshMs / 1000.0)}~${Text.km((c.refreshMs + 1000) / 1000.0)}초 무작위" else "${Text.km(c.refreshMs / 1000.0)}초마다")),
            "잡는 순서" to Ranking.label(c),
            "우선 선택 선호도착지" to Text.words(c.preferred).joinToString(", ").ifEmpty { "없음" },
            "선호도착지 범위" to "%,d원 싸도 · ${Text.km(c.prefKmMargin)}km 멀어도".format(c.prefPriceMargin),
            "팝업" to "확인 눌러 상세에서 판정",
            "콜 선택 지역" to "${c.rules.count { it.enabled }}개 켜짐",
            "고정 금액 지역" to "${c.fixedAreas.count { it.enabled }}개 켜짐",
            "연습 모드" to (if (c.practice) "켜짐 (수락 안 누름)" else "꺼짐 (수락 누름)"),
        )
        rows.forEachIndexed { i, (k, v) ->
            if (i > 0) addView(View(context).apply { setBackgroundColor(Palette.LINE) }, lp(MATCH, 1))
            addView(hbox(12).apply {
                setPadding(0, dp(8), 0, dp(8))
                addView(label(k, 13f, Palette.TEXT2))
                addView(label(v, 13f, Palette.TEXT, BOLD).apply { gravity = Gravity.END }, lp(0, WRAP, 1f))
            }, lp(MATCH, WRAP))
        }
        isClickable = true
        background = pressable(roundRect(Palette.CARD, dp(22).toFloat()))
        setOnClickListener { editCommon() }
    }

    private fun ruleRow(i: Int, r: Rule) = hbox(10).apply {
        background = pressable(roundRect(Palette.CARD, dp(18).toFloat()))
        setPadding(dp(14), dp(12), dp(8), dp(12))
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        alpha = if (r.enabled) 1f else 0.5f
        val color = Palette.ACCENT
        addView(label("${i + 1}", 14f, Palette.CARD, HEAVY).apply {
            gravity = Gravity.CENTER
            background = oval(color)
        }, lp(dp(30), dp(30)))
        val texts = vbox(2)
        texts.addView(hbox(6).apply {
            addView(label(r.name, 15f, Palette.TEXT, BOLD).apply { maxLines = 2 }, lp(0, WRAP, 1f))
            addView(label("잡음", 12f, color, HEAVY))
        }, lp(MATCH, WRAP))
        texts.addView(label(r.summary(), 12f, Palette.TEXT2).apply { setLineSpacing(0f, 1.2f) })
        addView(texts, lp(0, WRAP, 1f))
        addView(Switch(context).apply {
            isChecked = r.enabled
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Palette.ACCENT, Palette.CARD))
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0x66C8461F, Palette.LINE))
            setOnCheckedChangeListener { _, v ->
                r.enabled = v
                save()
                render()
            }
        })
        setOnClickListener { editRule(r) }
        layoutParams = lp(MATCH, WRAP)
    }

    /** 고정 금액 지역: 콜 선택 지역 아래 따로 둔 목록. */
    private fun fixedSection() {
        content.addView(sectionTitle("고정 금액 지역", "+ 추가", 22f) { editFixed(null) }, lp(MATCH, WRAP).apply { topMargin = dp(18) })
        content.addView(label("여기 넣은 지역으로 가는 콜은 동·읍·면·리와 상관없이 정한 금액 이상이면 무조건 수락해요. " +
            "최대 출발지 거리만 지키고, 다른 조건(안 잡을 글자·단거리·제휴 추가 금액·열기만)은 보지 않아요. " +
            "금액이 모자라면 일반 콜처럼 판단해요.", 12f, Palette.TEXT2)
            .apply { setLineSpacing(0f, 1.3f); setPadding(dp(4), 0, dp(4), dp(6)) })
        content.addView(card(18, 14).apply {
            addView(switchRow("제휴+경유 콜도 수락", cfg.fixedAffVia, "끄면 고정 금액 지역이어도 지금처럼 열기만 해요") { v -> cfg.fixedAffVia = v; save() }, lp(MATCH, WRAP))
            addView(switchRow("경유 콜도 수락", cfg.fixedVia, "끄면 고정 금액 지역이어도 일반 콜처럼 계산해요") { v -> cfg.fixedVia = v; save() }, lp(MATCH, WRAP))
        }, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        cfg.fixedAreas.forEach { content.addView(fixedRow(it)) }
    }

    private fun fixedRow(f: FixedArea) = hbox(10).apply {
        background = pressable(roundRect(Palette.CARD, dp(18).toFloat()))
        setPadding(dp(14), dp(12), dp(8), dp(12))
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        alpha = if (f.enabled) 1f else 0.5f
        val texts = vbox(2)
        texts.addView(hbox(6).apply {
            addView(label(f.name, 15f, Palette.TEXT, BOLD).apply { maxLines = 2 }, lp(0, WRAP, 1f))
            addView(label("%,d원 이상".format(f.price), 12f, Palette.ACCENT, HEAVY))
        }, lp(MATCH, WRAP))
        val w = Text.words(f.places)
        texts.addView(label(if (w.isEmpty()) "지역 없음" else "${w.size}곳 · " + w.joinToString(", "), 12f, Palette.TEXT2).apply { setLineSpacing(0f, 1.2f) })
        addView(texts, lp(0, WRAP, 1f))
        addView(Switch(context).apply {
            isChecked = f.enabled
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Palette.ACCENT, Palette.CARD))
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0x66C8461F, Palette.LINE))
            setOnCheckedChangeListener { _, v -> f.enabled = v; save(); render() }
        })
        setOnClickListener { editFixed(f) }
        layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(8) }
    }

    private fun editFixed(f: FixedArea?) {
        val item = f ?: FixedArea()
        val name = textField(item.name, "이름 (예: 세종)")
        val places = textField(item.places, "예: 세종시, 천안시 동남구", multi = true)
        val price = numberField(item.price.toLong(), "0")
        val box = vbox(2).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(fieldLabel("이름"))
            addView(name, lp(MATCH, WRAP))
            addView(fieldLabel("지역 · 쉼표로 여러 개"))
            addView(places, lp(MATCH, WRAP))
            addView(pickLink("지역에서 고르기 ›") { pick("고정 금액 지역", places, eupOnly = true) })
            addView(fieldLabel("금액"))
            addView(unitRow(price, "원 이상이면 수락"), lp(MATCH, WRAP))
        }
        val b = AlertDialog.Builder(this)
            .setTitle(if (f == null) "새 고정 금액 지역" else "고정 금액 지역")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                item.places = places.text.toString().trim()
                item.name = name.text.toString().trim().ifEmpty { Text.words(item.places).firstOrNull() ?: "지역" }
                item.price = price.longValue(0, 0, 10_000_000).toInt()
                if (f == null) cfg.fixedAreas += item
                save()
                render()
            }
            .setNegativeButton("취소", null)
        if (f != null) b.setNeutralButton("삭제") { _, _ ->
            AlertDialog.Builder(this)
                .setTitle("'${f.name}'을(를) 삭제할까요?")
                .setPositiveButton("삭제") { _, _ -> cfg.fixedAreas.remove(f); save(); render() }
                .setNegativeButton("취소", null)
                .showTinted()
        }
        b.showTinted()
    }

    /** 내 위치: 고르면 그 위치의 도착지 금액표로 판단. 대표지역 외면 운행 시간 요금. */
    private fun spotCard() = card().apply {
        val c = cfg
        val s = c.spot()
        addView(hbox().apply {
            addView(label("내 위치", 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
            addView(label(c.hereLabel(), 17f, Palette.ACCENT, HEAVY))
        })
        addView(label(
            if (s == null) "운행 시간 요금으로 판단해요. 누르면 내 위치를 바꿔요."
            else "금액 정한 도착지 ${s.prices.size}곳은 그 금액 이상이면 잡고, 못 미치면 안 잡아요. 나머지는 콜 선택 지역 + 운행 시간 요금. 누르면 바꿔요.",
            12f, Palette.TEXT2,
        ).apply { setLineSpacing(0f, 1.3f); setPadding(0, dp(4), 0, dp(6)) })
        isClickable = true
        background = pressable(roundRect(Palette.CARD, dp(22).toFloat()))
        setOnClickListener { pickSpot() }
    }

    private fun pickSpot() {
        val c = cfg
        val names = c.spots.map { "${it.name} (${it.prices.size}곳)" } + Spots.OUTSIDE
        val cur = c.spots.indexOfFirst { it.name == c.here }.let { if (it < 0) c.spots.size else it }
        AlertDialog.Builder(this)
            .setTitle("내 위치")
            .setSingleChoiceItems(names.toTypedArray(), cur) { d, which ->
                d.dismiss()
                val s = c.spots.getOrNull(which)
                val apply = {
                    c.here = s?.name ?: ""
                    save()
                    render()
                    Toast.makeText(this, "내 위치: ${c.hereLabel()}", Toast.LENGTH_SHORT).show()
                }
                if (s == null || s.name == c.here) apply() else checkHere(s, apply)
            }
            .setNegativeButton("닫기", null)
            .showTinted()
    }

    private var afterPerm: (() -> Unit)? = null
    private val REQ_LOCATION = 7

    /** 위치 권한이 있으면 바로, 없으면 물어본 뒤 (허용 안 해도) [block]. */
    private fun withLocation(block: () -> Unit) {
        if (Gps.allowed(this)) { block(); return }
        afterPerm = block
        requestPermissions(Gps.PERMS, REQ_LOCATION)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) { val b = afterPerm; afterPerm = null; b?.invoke() }
    }

    /** 대표지역에 기준 주소가 있으면 지금 위치를 한 번 보고, 1km 넘게 떨어져 있으면 물어본 뒤 [apply]. */
    private fun checkHere(s: Spot, apply: () -> Unit) {
        val lat = s.lat
        val lon = s.lon
        if (lat == null || lon == null) { apply(); return }
        withLocation {
            if (!Gps.allowed(this)) {
                Toast.makeText(this, "위치 권한이 없어 현재 위치 확인 없이 설정했어요", Toast.LENGTH_LONG).show()
                apply()
                return@withLocation
            }
            Toast.makeText(this, "현재 위치를 확인하는 중…", Toast.LENGTH_SHORT).show()
            Gps.once(this) { l ->
                if (isFinishing) return@once
                if (l == null) {
                    Toast.makeText(this, "현재 위치를 찾지 못해 확인 없이 설정했어요", Toast.LENGTH_LONG).show()
                    apply()
                    return@once
                }
                val m = Gps.meters(l.latitude, l.longitude, lat, lon)
                if (m < 1000) { apply(); return@once }
                AlertDialog.Builder(this)
                    .setTitle("대표 위치와 현재 위치가 달라요")
                    .setMessage("지금 위치가 ${s.name} 기준 주소(${s.addr})에서 %.1fkm 떨어져 있어요.\n그래도 ${s.name}(으)로 설정할까요?".format(m / 1000))
                    .setPositiveButton("설정") { _, _ -> apply() }
                    .setNegativeButton("취소", null)
                    .showTinted()
            }
        }
    }

    /** 대표지역의 기준 주소 정하기: 주소를 적거나 지금 위치로. */
    private fun editAddr(s: Spot) {
        val field = textField(s.addr, "예: 청주시 흥덕구 가경동 1500")
        AlertDialog.Builder(this)
            .setTitle("${s.name} 기준 주소")
            .setMessage("내 위치를 ${s.name}(으)로 고를 때, 지금 위치가 이 주소에서 1km 넘게 떨어져 있으면 물어봐요. 비우면 확인하지 않아요.")
            .setView(FrameLayout(this).apply { setPadding(dp(20), 0, dp(20), 0); addView(field) })
            .setPositiveButton("저장") { _, _ ->
                val a = field.text.toString().trim()
                if (a.isEmpty()) {
                    s.addr = ""; s.lat = null; s.lon = null
                    save(); render()
                    return@setPositiveButton
                }
                Gps.find(this, a) { p ->
                    if (p == null) {
                        Toast.makeText(this, "주소를 찾지 못했어요. 도로명이나 지번을 확인해 주세요.", Toast.LENGTH_LONG).show()
                        return@find
                    }
                    s.addr = a; s.lat = p.first; s.lon = p.second
                    save(); render()
                    Toast.makeText(this, "${s.name} 기준 주소를 저장했어요", Toast.LENGTH_SHORT).show()
                }
            }
            .setNeutralButton("지금 위치로") { _, _ ->
                withLocation {
                    if (!Gps.allowed(this)) {
                        Toast.makeText(this, "위치 권한이 없어요", Toast.LENGTH_SHORT).show()
                        return@withLocation
                    }
                    Toast.makeText(this, "현재 위치를 확인하는 중…", Toast.LENGTH_SHORT).show()
                    Gps.once(this) { l ->
                        if (l == null) {
                            Toast.makeText(this, "현재 위치를 찾지 못했어요", Toast.LENGTH_LONG).show()
                            return@once
                        }
                        Gps.name(this, l.latitude, l.longitude) { n ->
                            s.addr = n ?: "%.5f, %.5f".format(l.latitude, l.longitude)
                            s.lat = l.latitude; s.lon = l.longitude
                            save(); render()
                            Toast.makeText(this, "${s.name} 기준 주소: ${s.addr}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .setNegativeButton("취소", null)
            .showTinted()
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
                        .setTitle("기록을 모두 지울까요?")
                        .setPositiveButton("지우기") { _, _ -> CallLog.clear(context) }
                        .setNegativeButton("취소", null)
                        .showTinted()
                }
            })
        }, lp(MATCH, WRAP))
        if (log.isNotEmpty()) addView(pillButton("기록 보내기", Palette.ACCENT, Palette.CARD, heightDp = 44) { shareLog() }
            .apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(8) })
        if (log.isEmpty()) {
            addView(label("아직 없어요.", 13f, Palette.TEXT2).apply { setPadding(0, dp(6), 0, 0) })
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

    /** 기록(설정·판정·화면 글자)을 파일 하나로 만들어 카톡·메일 등으로 보낸다. */
    private fun shareLog() {
        val file = runCatching { CallLog.export(this) }.getOrNull()
        if (file == null) {
            Toast.makeText(this, "기록 파일을 만들지 못했어요", Toast.LENGTH_SHORT).show()
            return
        }
        val uri = LogProvider.uri(this)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "바로콜 기록")
            clipData = android.content.ClipData.newRawUri("바로콜 기록", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(send, "기록 보내기")) }
            .onFailure { Toast.makeText(this, "보낼 앱이 없어요", Toast.LENGTH_SHORT).show() }
    }

    /** 금액 지도 탭: 대표지역 목록과 지도 열기. */
    private fun mapTab() {
        val c = cfg
        content.addView(header("금액 지도"))
        content.addView(label("내 위치(대표지역)마다 도착지별 금액을 지도에 칠해요. 대표지역 추가, 운행 시간 요금도 지도에서 고쳐요.", 12f, Palette.TEXT2)
            .apply { setLineSpacing(0f, 1.3f); setPadding(dp(4), 0, dp(4), 0) })
        content.addView(pillButton("지도 열기", Palette.ACCENT, Palette.CARD, heightDp = 52) {
            startActivity(Intent(this, MapActivity::class.java))
        })
        content.addView(card().apply {
            addView(label("대표지역", 17f, Palette.TEXT, HEAVY))
            c.spots.forEach { s ->
                addView(vbox(2).apply {
                    setPadding(0, dp(10), 0, dp(4))
                    isClickable = true
                    background = pressable(roundRect(0, dp(10).toFloat()))
                    setOnClickListener { editAddr(s) }
                    addView(hbox(8).apply {
                        addView(label(if (s.name == c.here) "★ ${s.name}" else s.name, 15f,
                            if (s.name == c.here) Palette.ACCENT else Palette.TEXT, BOLD), lp(0, WRAP, 1f))
                        addView(label(if (s.prices.isEmpty()) "칠한 곳 없음" else "${s.prices.size}곳", 13f, Palette.TEXT2))
                    }, lp(MATCH, WRAP))
                    addView(label(if (s.lat != null) "기준 주소: ${s.addr}" else "기준 주소 없음", 12f, Palette.TEXT2))
                    addView(pickLink(if (s.lat != null) "기준 주소 바꾸기 ›" else "기준 주소 정하기 ›") { editAddr(s) })
                }, lp(MATCH, WRAP))
            }
            if (c.spots.isEmpty()) addView(label("아직 없어요. 지도에서 '+ 대표지역'으로 넣어요.", 13f, Palette.TEXT2))
        })
        content.addView(card().apply {
            addView(label("백업", 17f, Palette.TEXT, HEAVY))
            addView(label("대표지역·기준 주소·칠한 금액·운행 시간 요금을 파일 하나로 저장해요. 폰을 바꾸거나 앱을 지웠을 때 불러오면 돼요.", 12f, Palette.TEXT2)
                .apply { setLineSpacing(0f, 1.3f); setPadding(0, dp(4), 0, 0) })
            addView(pickLink("백업 파일로 저장 ›") { backupSave() })
            addView(pickLink("백업 파일 불러오기 ›") { backupOpen() })
        })
    }

    private val REQ_BACKUP_SAVE = 21
    private val REQ_BACKUP_OPEN = 22

    private fun backupSave() {
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.KOREA).format(java.util.Date())
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "바로콜_금액지도_$day.json")
        }
        runCatching { startActivityForResult(i, REQ_BACKUP_SAVE) }
            .onFailure { Toast.makeText(this, "파일을 저장할 앱이 없어요", Toast.LENGTH_SHORT).show() }
    }

    private fun backupOpen() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(i, REQ_BACKUP_OPEN) }
            .onFailure { Toast.makeText(this, "파일을 고를 앱이 없어요", Toast.LENGTH_SHORT).show() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_BACKUP_SAVE -> runCatching {
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Spots.mapJson(cfg).toByteArray()) }
            }.onSuccess { Toast.makeText(this, "백업 파일을 저장했어요", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(this, "저장하지 못했어요", Toast.LENGTH_SHORT).show() }
            REQ_BACKUP_OPEN -> {
                val text = runCatching { contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
                val ok = text != null && runCatching { org.json.JSONObject(text).getJSONArray("reps") }.isSuccess
                if (!ok) { Toast.makeText(this, "바로콜 백업 파일이 아니에요", Toast.LENGTH_LONG).show(); return }
                AlertDialog.Builder(this)
                    .setTitle("백업 불러오기")
                    .setMessage("지금 있는 대표지역·기준 주소·금액·운행 시간 요금을 이 파일 내용으로 바꿀까요?")
                    .setPositiveButton("불러오기") { _, _ ->
                        runCatching { Spots.load(cfg, text!!) }
                            .onSuccess { save(); render(); Toast.makeText(this, "불러왔어요: 대표지역 ${cfg.spots.size}곳", Toast.LENGTH_SHORT).show() }
                            .onFailure { Toast.makeText(this, "불러오지 못했어요", Toast.LENGTH_SHORT).show() }
                    }
                    .setNegativeButton("취소", null)
                    .showTinted()
            }
        }
    }

    /** 떠 있는 메뉴·누르는 자리 동그라미의 크기와 투명도 (오토클릭과 같은 방식). 바꾸면 바로 적용. */
    private fun lookCard() = card().apply {
        val p = Prefs.of(context)
        addView(label("메뉴·동그라미 보기", 17f, Palette.TEXT, HEAVY))
        val sample = android.view.View(context)
        fun paint() {
            val m = dp(p.markerDp)
            val dot = (m * 0.22f).toInt().coerceAtLeast(dp(6))
            val inset = (m - dot) / 2
            sample.background = android.graphics.drawable.LayerDrawable(arrayOf(oval(Palette.ACCENT, dp(3), Palette.CARD), oval(Palette.CARD))).apply {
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
        addView(fieldLabel("떠 있는 메뉴 크기"))
        addView(slider(Prefs.SCALE_MIN, Prefs.SCALE_MAX, p.controllerScale, { "$it%" }) { p.controllerScale = it; later() }, lp(MATCH, WRAP))
        addView(fieldLabel("떠 있는 메뉴 투명도"))
        addView(slider(0, 100, p.controllerTransparency, { "$it%" }) { p.controllerTransparency = it; later() }, lp(MATCH, WRAP))
        addView(label("100%로 해도 흐릿하게 보이도록 남겨 둬요. 메뉴가 떠 있으면 바로 바뀌어요.", 12f, Palette.TEXT2).apply { setPadding(0, dp(4), 0, 0) })
    }

    private fun aboutCard() = card().apply {
        addView(label("앱 이용 약관에 따라 자동 조작이 금지될 수 있어요. 사용 책임은 본인에게 있어요.", 11f, Palette.TEXT2))
    }

    // endregion

    // region dialogs

    private fun editCommon() {
        val c = cfg
        val km = decimalField(c.maxStartKm)
        val openOnly = textField(c.openOnly, "예: 주소확인필요")
        val never = textField(c.never, "예: 예약")
        val refresh = textField(c.refreshText, "예: 새로고침")
        val interval = TimeField(this, c.refreshMs, listOf(TimeUnitChoice.SEC, TimeUnitChoice.MS))
        var jitter = c.jitter
        val preferred = textField(c.preferred, "예: 흥덕구 복대동", multi = true)
        val prefPrice = numberField(c.prefPriceMargin.toLong(), "0")
        var affOn = c.affiliateOn
        var upOn = c.upOn
        // 업단가 단계 화면: 단계마다 체크, '몇 분까지' 줄(마지막 단계는 '나머지 전부' 글로 대신), 금액 줄.
        val upChecks = mutableListOf<CheckBox>()
        val upMins = mutableListOf<EditText>()
        val upPrices = mutableListOf<EditText>()
        val upMinRows = mutableListOf<View>()
        val upLastLabels = mutableListOf<View>()
        val upBox = vbox(2)
        fun addUpTier(t: UpTier) {
            val i = upChecks.size
            val check = CheckBox(this).apply {
                isChecked = t.enabled
                text = "${i + 1}단계"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(Palette.TEXT)
                typeface = BOLD
            }
            val min = numberField(t.maxMinutes.toLong(), "0")
            val price = numberField(t.price.toLong(), "0")
            val minRow = unitRow(min, if (i == 0) "분까지" else "분까지 (${i}단계 다음부터)")
            val lastLabel = label("${i}단계보다 긴 운행 전부", 13f, Palette.TEXT2)
            upChecks += check; upMins += min; upPrices += price; upMinRows += minRow; upLastLabels += lastLabel
            upBox.addView(check, lp(MATCH, WRAP))
            upBox.addView(minRow, lp(MATCH, WRAP))
            upBox.addView(lastLabel, lp(MATCH, WRAP))
            upBox.addView(unitRow(price, "원 더함"), lp(MATCH, WRAP))
            // 마지막 단계만 '나머지 전부', 그 앞 단계는 '몇 분까지'를 보인다.
            upMinRows.forEachIndexed { k, v -> v.visibility = if (k < upMinRows.size - 1) View.VISIBLE else View.GONE }
            upLastLabels.forEachIndexed { k, v -> v.visibility = if (k < upLastLabels.size - 1) View.GONE else View.VISIBLE }
        }
        c.upTiers.forEach { addUpTier(it) }
        val upAdd = label("+ 단계 추가", 14f, Palette.ACCENT, BOLD).apply {
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(44)
            isClickable = true
        }
        upAdd.visibility = if (upChecks.size < Config.UP_MAX) View.VISIBLE else View.GONE
        upAdd.setOnClickListener {
            if (upChecks.size >= Config.UP_MAX) return@setOnClickListener
            // 지금 마지막 단계는 '나머지 전부'였으니 '몇 분까지'를 채워 준다: 앞 단계 + 20분.
            val n = upMins.size
            val prevMax = if (n >= 2) upMins[n - 2].longValue(0, 0, 1000).toInt() else 0
            val lastMin = upMins[n - 1]
            if (lastMin.longValue(0, 0, 1000).toInt() <= prevMax) lastMin.setText((prevMax + 20).toString())
            addUpTier(UpTier(true, 0, 0))
            if (upChecks.size >= Config.UP_MAX) upAdd.visibility = View.GONE
        }
        val affExtra = numberField(c.affiliateExtra.toLong(), "0")
        val prefKm = decimalField(c.prefKmMargin)
        var practice = c.practice
        val basePrice = numberField(c.basePrice.toLong(), "0")
        val baseMin = decimalField(c.baseMinutes)
        val stepMin = decimalField(c.stepMinutes)
        val stepPrice = numberField(c.stepPrice.toLong(), "0")
        val baseKm = decimalField(c.baseMaxKm)
        var refreshApps = c.refreshApps
        var exTmap = c.excludeTmap
        var exOpen = c.excludeOpen
        var exAff = c.excludeAffiliate
        var tmapPractice = c.tmapPractice
        var autoReturn = c.autoReturn
        var homeCall = c.homeCall
        val appChoices = listOf("kakao" to "카카오만", "tmap" to "티맵만", "both" to "둘 다 (0.2초 차이로 하나씩)")
        val appGroup = android.widget.RadioGroup(this).apply {
            orientation = android.widget.RadioGroup.VERTICAL
            appChoices.forEachIndexed { i, (key, text) ->
                addView(android.widget.RadioButton(context).apply {
                    id = 1000 + i
                    this.text = text
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTextColor(Palette.TEXT)
                    buttonTintList = android.content.res.ColorStateList.valueOf(Palette.ACCENT)
                    minHeight = dp(44)
                    isChecked = key == refreshApps
                })
            }
            setOnCheckedChangeListener { _, id -> appChoices.getOrNull(id - 1000)?.let { refreshApps = it.first } }
        }
        val order = Ranking.order(c).toMutableList()
        val orderBox = vbox(4)
        fun drawOrder() {
            orderBox.removeAllViews()
            order.forEachIndexed { i, k ->
                orderBox.addView(hbox(6).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = roundRect(Palette.SOFT, dp(12).toFloat())
                    setPadding(dp(12), dp(2), dp(4), dp(2))
                    addView(label("${i + 1}. ${Ranking.KEYS.getValue(k)}", 15f, Palette.TEXT, BOLD), lp(0, WRAP, 1f))
                    listOf("▲" to -1, "▼" to 1).forEach { (t, d) ->
                        val j = i + d
                        addView(label(t, 16f, if (j in order.indices) Palette.ACCENT else Palette.LINE, BOLD).apply {
                            gravity = Gravity.CENTER
                            isClickable = j in order.indices
                            setOnClickListener {
                                java.util.Collections.swap(order, i, j)
                                drawOrder()
                            }
                        }, lp(dp(44), dp(44)))
                    }
                }, lp(MATCH, WRAP))
            }
        }
        drawOrder()
        val box = vbox(2).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(switchRow("연습 모드", practice, "수락은 누르지 않아요") { practice = it }, lp(MATCH, WRAP))
            addView(label("켜 두면 잡을 콜을 찾아 상세 화면까지 열고 멈춰요. 기록으로 판정이 맞는지 본 뒤 끄세요.", 12f, Palette.TEXT2))
            addView(section("1. 최대 출발지 거리"))
            addView(unitRow(km, "km 넘으면 안 잡음"), lp(MATCH, WRAP))
            addView(label("모든 콜에 적용돼요 (금액 지도 금액으로 잡는 콜 포함).", 12f, Palette.TEXT2))
            addView(section("2. 업단가 (운행 시간별 단계)"))
            addView(switchRow("업단가 사용", upOn, "끄면 모든 단계를 안 더해요") { upOn = it }, lp(MATCH, WRAP))
            addView(upBox, lp(MATCH, WRAP))
            addView(upAdd, lp(MATCH, WRAP))
            addView(label("콜의 운행 시간이 든 단계 하나의 금액을 금액 지도 금액과 운행 시간별 금액에 더해서, 그 이상이면 수락해요. 체크를 끈 단계는 안 더해요. 운행 시간을 못 읽으면 켠 단계 중 가장 큰 금액을 더해요. 고정 금액 지역은 더하지 않아요.", 12f, Palette.TEXT2).apply { setLineSpacing(0f, 1.2f) })
            addView(section("3. 단거리 수락 조건"))
            addView(unitRow(baseMin, "분 이내 운행은"), lp(MATCH, WRAP))
            addView(unitRow(basePrice, "원 이상이고"), lp(MATCH, WRAP))
            addView(unitRow(baseKm, "km 안 출발지만 잡음"), lp(MATCH, WRAP))
            addView(label("출발지 거리를 0으로 두면 최대 출발지 거리만 따라요.", 12f, Palette.TEXT2))
            addView(section("4. 설정 외 지역 계산"))
            addView(label("금액 지도에 칠하지 않은 도착지와 '대표지역 외'일 때: 단거리 금액에서", 12f, Palette.TEXT2))
            addView(unitRow(stepMin, "분 늘 때마다"), lp(MATCH, WRAP))
            addView(unitRow(stepPrice, "원씩 올림"), lp(MATCH, WRAP))
            addView(section("5. 제휴 콜"))
            addView(switchRow("제휴콜 추가 금액", affOn, "켜면 필요한 금액에 아래 금액을 더해서 판단") { affOn = it }, lp(MATCH, WRAP))
            addView(unitRow(affExtra, "원 더해서 그 이상이면 수락"), lp(MATCH, WRAP))
            addView(label("제휴콜도 일반 콜과 같게 판단해요 (금액지도 → 콜 선택 지역 + 운행 시간별 금액). 켜면 그 금액에 추가 금액을 더해요. 경유콜도 일반 콜과 똑같아요. 단, 제휴와 경유가 둘 다 있는 콜은 조건이 맞아도 수락하지 않고 5초 열어 두었다가 닫아요.", 12f, Palette.TEXT2).apply { setLineSpacing(0f, 1.2f) })
            addView(section("6. 콜 앱 (카카오·티맵)"))
            addView(fieldLabel("새로고침을 누를 앱"))
            addView(appGroup, lp(MATCH, WRAP))
            addView(label("폴드폰에 카카오와 티맵을 같이 띄웠을 때 어느 앱의 새로고침을 누를지 골라요. 둘 다면 왼쪽 것을 누르고 0.2초 뒤 오른쪽 것을 눌러요. 티맵만·둘 다를 고르면 티맵 콜도 판단해요 (콜수락·거절).", 12f, Palette.TEXT2).apply { setLineSpacing(0f, 1.2f) })
            addView(switchRow("티맵 연습 모드", tmapPractice, "티맵 콜은 잡을 콜이어도 콜수락을 누르지 않음") { tmapPractice = it }, lp(MATCH, WRAP))
            addView(switchRow("자동 복귀", autoReturn, "찾는 중 콜 대기 화면이면 '콜 리스트'를 눌러 들어가고, 운행이 끝나면 다시 시작할지 물음") { autoReturn = it }, lp(MATCH, WRAP))
            addView(switchRow("귀가지원콜 수락", homeCall, "켜면 일반 콜처럼 판단해 '자동 수락'을 누름 (안 맞으면 거절). 끄면 아무것도 안 누르고 기다림") { homeCall = it }, lp(MATCH, WRAP))
            addView(label("티맵 화면 읽기가 맞는지 기록으로 확인할 때까지 켜 두세요.", 12f, Palette.TEXT2))
            addView(switchRow("티맵콜 제외", exTmap, "'티맵콜'이라고 써 있는 콜은 안 잡음") { exTmap = it }, lp(MATCH, WRAP))
            addView(switchRow("오픈콜 제외", exOpen, "'오픈콜'이라고 써 있는 콜은 안 잡음") { exOpen = it }, lp(MATCH, WRAP))
            addView(switchRow("제휴콜 제외", exAff, "'제휴'라고 써 있는 콜은 안 잡음 (카카오)") { exAff = it }, lp(MATCH, WRAP))
            addView(label("끄면 일반 콜과 같게 계산해서 판단해요. 켜면 고정 금액 지역이어도 제외해요.", 12f, Palette.TEXT2))
            addView(section("7. 그 밖의 조건"))
            addView(fieldLabel("열기만 할 글자 · 쉼표로 여러 개"))
            addView(openOnly, lp(MATCH, WRAP))
            addView(label("이 글자가 있는 콜은 조건이 맞아도 상세 화면만 열고 멈춰요. 수락은 직접 하세요.", 12f, Palette.TEXT2))
            addView(fieldLabel("항상 안 잡을 글자"))
            addView(never, lp(MATCH, WRAP))
            addView(fieldLabel("맞는 콜이 없을 때 누를 버튼"))
            addView(refresh, lp(MATCH, WRAP))
            addView(fieldLabel("새로고침 간격"))
            addView(interval.view, lp(MATCH, WRAP))
            addView(switchRow("탐지 방지", jitter, "간격~간격+1초 무작위 (2초면 2~3초), 누르는 위치 ±30%") { jitter = it }, lp(MATCH, WRAP))
            addView(fieldLabel("잡는 순서\n맞는 콜이 여럿일 때 위가 먼저"))
            addView(orderBox, lp(MATCH, WRAP))
            addView(label("화살표로 순서를 바꿔요. 팝업은 늘 확인을 눌러 상세 화면에서 판정해요.", 12f, Palette.TEXT2))
            addView(fieldLabel("우선 선택 선호도착지"))
            addView(preferred, lp(MATCH, WRAP))
            addView(pickLink("선호도착지 고르기 ›") { pick("우선 선택 선호도착지", preferred) })
            addView(fieldLabel("선호도착지 범위\n순서대로 고른 1등 콜보다 이만큼은 손해여도 선호도착지를 먼저"))
            addView(unitRow(prefPrice, "원 싸도"), lp(MATCH, WRAP))
            addView(unitRow(prefKm, "km 멀어도"), lp(MATCH, WRAP))
        }
        AlertDialog.Builder(this)
            .setTitle("공통 조건")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                c.maxStartKm = km.text.toString().trim().toDoubleOrNull()?.takeIf { it > 0 }?.coerceAtMost(1000.0) ?: c.maxStartKm
                c.openOnly = openOnly.text.toString().trim()
                c.never = never.text.toString().trim()
                c.refreshText = refresh.text.toString().trim()
                c.refreshMs = interval.valueMs(2000, 500, 600_000)
                c.jitter = jitter
                c.preferred = preferred.text.toString().trim()
                c.order = order.joinToString(",")
                c.prefPriceMargin = prefPrice.longValue(0, 0, 1_000_000).toInt()
                c.affiliateOn = affOn
                c.upOn = upOn
                while (c.upTiers.size < upChecks.size) c.upTiers += UpTier()
                for (i in upChecks.indices) {
                    c.upTiers[i].enabled = upChecks[i].isChecked
                    c.upTiers[i].price = upPrices[i].longValue(0, 0, 1_000_000).toInt()
                    // 마지막 단계는 나머지 전부라 분은 안 씀. 앞 단계보다 짧게 못 넣는다.
                    if (i < upChecks.size - 1) c.upTiers[i].maxMinutes = upMins[i].longValue(0, 0, 1000).toInt()
                        .coerceAtLeast(if (i > 0) c.upTiers[i - 1].maxMinutes else 0)
                }
                c.affiliateExtra = affExtra.longValue(0, 0, 1_000_000).toInt()
                c.prefKmMargin = prefKm.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
                c.practice = practice
                c.refreshApps = refreshApps
                c.excludeTmap = exTmap
                c.excludeOpen = exOpen
                c.excludeAffiliate = exAff
                c.tmapPractice = tmapPractice
                c.autoReturn = autoReturn
                c.homeCall = homeCall
                c.basePrice = basePrice.longValue(0, 0, 100_000_000).toInt()
                c.baseMinutes = baseMin.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 10_000.0) ?: 0.0
                c.stepMinutes = stepMin.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 10_000.0) ?: 0.0
                c.stepPrice = stepPrice.longValue(0, 0, 100_000_000).toInt()
                c.baseMaxKm = baseKm.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 1000.0) ?: 0.0
                save()
                render()
            }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    /** 규칙 편집. r이 null이면 새 규칙. */
    /** 기준 지역 고르기: 청주시 구들과 군들, 그리고 여러 지역. null을 넘기면 여러 지역. */
    private fun chooseArea(title: String, onPick: (Region?) -> Unit) {
        val areas = Regions.areas(Regions.roots(this))
        if (areas.isEmpty()) { onPick(null); return }
        val names = areas.map { it.fullName } + "여러 지역 (전체에서 고르기)"
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(names.toTypedArray()) { _, which -> onPick(areas.getOrNull(which)) }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    private fun editRule(r: Rule?) {
        if (r == null) {
            chooseArea("어느 지역을 추가할까요?") { area ->
                editRule(Rule(name = area?.fullName ?: "새 지역", area = area?.token.orEmpty()), isNew = true)
            }
            return
        }
        editRule(r, isNew = false)
    }

    private fun editRule(rule: Rule, isNew: Boolean) {
        val r = if (isNew) null else rule
        val roots = Regions.roots(this)
        val areas = Regions.areas(roots)
        // 기준 지역: 저장된 것, 없으면 들어 있는 동으로 정한다 (여러 구에 걸치면 여러 지역).
        var area: Region? = areas.firstOrNull { Text.norm(it.token) == Text.norm(rule.area) }
            ?: if (rule.area.isEmpty()) Regions.commonArea(roots, Text.words(rule.places)) else null
        val name = textField(rule.name, "이름 (예: 청주 흥덕구)")
        val places = textField(rule.places, "예: 흥덕구 복대동, 청원구 오창읍 양청리", multi = true)
        val areaLabel = label("", 14f, Palette.TEXT, BOLD)
        fun showArea() { areaLabel.text = area?.fullName ?: "여러 지역" }
        showArea()
        val box = vbox(2).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(fieldLabel("기준 지역"))
            addView(hbox(8).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(areaLabel, lp(0, WRAP, 1f))
                addView(pickLink("바꾸기 ›") {
                    chooseArea("기준 지역") { a ->
                        // 이름이 기준 지역 이름 그대로면 같이 바꾼다.
                        val n = name.text.toString().trim()
                        if (n.isEmpty() || n == "새 지역" || n == area?.fullName) name.setText(a?.fullName ?: "새 지역")
                        area = a
                        showArea()
                    }
                })
            }, lp(MATCH, WRAP))
            addView(fieldLabel("이름"))
            addView(name, lp(MATCH, WRAP))
            addView(fieldLabel("잡을 도착지 · 쉼표로 여러 개"))
            addView(places, lp(MATCH, WRAP))
            addView(pickLink("지역에서 고르기 ›") { pick(area?.fullName ?: "잡을 지역", places, scope = area) })
            addView(label("동·읍·면·리 이름을 넣으세요. 띄어쓰기와 '시·군' 글자는 무시해요 (청주시흥덕구 = 청주 흥덕구).", 12f, Palette.TEXT2))
            addView(label("체크한 곳으로 가는 콜만 잡아요. 금액·거리는 공통 조건을 따라요.", 12f, Palette.TEXT2).apply { setPadding(0, dp(8), 0, 0) })
        }
        val cfgNow = cfg
        val idx = cfgNow.rules.indexOf(rule)
        val b = AlertDialog.Builder(this)
            .setTitle(if (r == null) "새 콜 선택 지역" else "${idx + 1}번 콜 선택 지역")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                rule.name = name.text.toString().trim().ifEmpty { "지역" }
                rule.places = places.text.toString().trim()
                rule.except = ""
                rule.maxStartKm = 0.0
                rule.maxMinutes = 0
                rule.minPrice = 0
                rule.area = area?.token.orEmpty()
                if (r == null) cfgNow.rules += rule
                save()
                render()
            }
            .setNegativeButton("취소", null)
        if (r != null) b.setNeutralButton("더 보기") { _, _ -> ruleMenu(rule) }
        b.showTinted()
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

    private fun ruleMenu(rule: Rule) {
        val list = cfg.rules
        AlertDialog.Builder(this)
            .setTitle(rule.name)
            .setItems(arrayOf("위로", "아래로", "복제", "삭제")) { _, which ->
                val i = list.indexOf(rule)
                when (which) {
                    0 -> if (i > 0) { list.removeAt(i); list.add(i - 1, rule) }
                    1 -> if (i in 0 until list.size - 1) { list.removeAt(i); list.add(i + 1, rule) }
                    2 -> list.add(i + 1, rule.copy().also { it.name = rule.name + " 사본" })
                    3 -> {
                        AlertDialog.Builder(this)
                            .setTitle("'${rule.name}'을(를) 삭제할까요?")
                            .setPositiveButton("삭제") { _, _ -> list.remove(rule); save(); render() }
                            .setNegativeButton("취소", null)
                            .showTinted()
                        return@setItems
                    }
                }
                save()
                render()
            }
            .showTinted()
    }

    // endregion
}
