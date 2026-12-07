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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast

/** 오토콜 첫 화면: 띄우기, 공통 조건, 도착지 규칙 목록, 최근 기록. */
class MainActivity : Activity() {

    private lateinit var content: LinearLayout
    private val listener: () -> Unit = { runOnUiThread { render() } }
    private var editing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = vbox(16).apply { setPadding(dp(20), dp(24), dp(20), dp(32)) }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        setContentView(scroll)
        applyInsets(content)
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
        content.addView(header())
        (Updater.state as? Updater.State.Ready)?.let { content.addView(updateCard(it.release.version)) }
        if (CallService.instance == null) content.addView(serviceCard())
        content.addView(startCard())
        content.addView(commonCard())
        content.addView(sectionTitle("도착지 규칙", "+ 추가") { editRule(null) })
        content.addView(label("위에서부터 차례로 봐요. '안 잡음' 규칙에 걸리면 거기서 끝, '잡기' 규칙은 모든 조건이 맞아야 잡아요. " +
            "어느 규칙에도 안 맞으면 안 잡아요.", 12f, Palette.TEXT2).apply { setLineSpacing(0f, 1.3f); setPadding(dp(4), 0, dp(4), 0) })
        cfg.rules.forEachIndexed { i, r -> content.addView(ruleRow(i, r)) }
        content.addView(addressCard())
        content.addView(logCard())
        content.addView(aboutCard())
    }

    // region parts

    private fun header() = hbox().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(label("오토콜", 28f, Palette.TEXT, HEAVY).apply { letterSpacing = -0.02f }, lp(0, WRAP, 1f))
    }

    private fun sectionTitle(title: String, action: String?, onAction: () -> Unit = {}) = hbox().apply {
        setPadding(dp(4), dp(8), dp(4), 0)
        addView(label(title, 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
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
            "설정 › 접근성 › 설치된 앱 › 오토콜을 켜야 콜 화면을 읽고 누를 수 있어요.\n" +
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

    private fun startCard() = card(28, 20).apply {
        background = roundRect(Palette.ACCENT, dp(28).toFloat())
        val svc = CallService.instance
        val state = when {
            svc == null -> "접근성 서비스가 꺼져 있어요"
            svc.running -> "콜 찾는 중"
            svc.showing -> "메뉴가 떠 있어요 · 콜 화면에서 ▶"
            else -> "대기 중"
        }
        addView(label(state, 14f, Palette.CARD, MEDIUM))
        addView(label("콜 대기 화면을 띄운 뒤 메뉴의 ▶를 누르세요", 18f, Palette.CARD, HEAVY).apply {
            setPadding(0, dp(4), 0, dp(14))
        })
        addView(pillButton(if (svc?.showing == true) "메뉴 닫기" else "메뉴 띄우기", Palette.CARD, Palette.TEXT) {
            val s = CallService.instance
            if (s == null) {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            } else if (s.showing) {
                s.closeController()
            } else {
                s.showController()
                Toast.makeText(this@MainActivity, "콜 대기 화면에서 ▶를 누르세요", Toast.LENGTH_LONG).show()
                moveTaskToBack(true)
            }
        })
    }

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

    private fun unitRow(field: View, unit: String) = hbox(10).apply {
        addView(field, lp(0, WRAP, 1f))
        addView(label(unit, 15f, Palette.TEXT2, MEDIUM))
    }

    private fun switchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        isChecked = checked
        this.text = text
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

    /** 공통 조건: 누르면 편집 창. */
    private fun commonCard() = card().apply {
        val c = cfg
        addView(hbox().apply {
            addView(label("공통 조건", 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
            addView(label("편집", 14f, Palette.ACCENT, BOLD))
        }, lp(MATCH, WRAP))
        val lines = listOf(
            "출발지 ${if (c.maxStartKm > 0) Text.km(c.maxStartKm) + "km 넘으면 안 잡음" else "거리 제한 없음"}",
            "열기만(수락은 직접): ${Text.words(c.openOnly).joinToString(", ").ifEmpty { "없음" }}",
            "항상 안 잡음: ${Text.words(c.never).joinToString(", ").ifEmpty { "없음" }}",
            "새로고침: '${c.refreshText.ifEmpty { "안 함" }}' ${c.refreshMs / 1000.0}초마다" + if (c.jitter) " (±0.2초)" else "",
            "팝업이 공통 조건에 안 맞으면: " + if (c.popupSkip) "'넘기기'" else "그대로 둠",
        )
        lines.forEach { addView(label("• $it", 13f, Palette.TEXT2).apply { setPadding(0, dp(4), 0, 0) }) }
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
        val color = when (r.action) {
            Action.GRAB -> 0xFF1E9E5A.toInt()
            Action.OPEN -> 0xFF2F6FED.toInt()
            Action.SKIP -> Palette.TEXT2
        }
        addView(label("${i + 1}", 14f, Palette.CARD, HEAVY).apply {
            gravity = Gravity.CENTER
            background = oval(color)
        }, lp(dp(30), dp(30)))
        val texts = vbox(2)
        texts.addView(hbox(6).apply {
            addView(label(r.name, 15f, Palette.TEXT, BOLD).apply { maxLines = 2 }, lp(0, WRAP, 1f))
            addView(label(r.action.label, 12f, color, HEAVY))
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

    private fun addressCard() = card().apply {
        val n = AddressBook.size(context)
        addView(label("도로명 주소표", 15f, Palette.TEXT, BOLD))
        addView(label(
            if (n > 0) "도로 ${"%,d".format(n)}개 · 도로명 주소만 있는 콜은 이 표로 동을 찾아 판단해요."
            else "아직 없어요. 도로명 주소만 있는 콜은 '열기만'(수락은 직접)으로 처리해요.",
            12f, Palette.TEXT2,
        ).apply { setLineSpacing(0f, 1.3f); setPadding(0, dp(4), 0, 0) })
    }

    private fun logCard() = card().apply {
        val log = CallLog.all(context)
        addView(hbox().apply {
            addView(label("최근 기록", 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
            if (log.isNotEmpty()) addView(label("지우기", 14f, Palette.ACCENT, BOLD).apply {
                isClickable = true
                setOnClickListener { CallLog.clear(context) }
            })
        }, lp(MATCH, WRAP))
        if (log.isEmpty()) {
            addView(label("아직 없어요.", 13f, Palette.TEXT2).apply { setPadding(0, dp(6), 0, 0) })
            return@apply
        }
        log.take(30).forEach { e ->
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
                addView(label(e.call, 13f, Palette.TEXT))
                addView(label(e.reason, 12f, color))
            }, lp(MATCH, WRAP))
        }
    }

    private fun aboutCard() = card().apply {
        addView(label("오토콜 ${Updater.currentVersion(context)}", 14f, Palette.TEXT, BOLD))
        addView(label("업데이트 확인", 14f, Palette.ACCENT, BOLD).apply {
            minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            setOnClickListener {
                Toast.makeText(context, "업데이트를 확인해요", Toast.LENGTH_SHORT).show()
                Updater.check(this@MainActivity, download = true)
            }
        })
        addView(label("앱 이용 약관에 따라 자동 조작이 금지될 수 있어요. 사용 책임은 본인에게 있어요.", 11f, Palette.TEXT2))
    }

    // endregion

    // region dialogs

    private fun editCommon() {
        val c = cfg
        val km = decimalField(c.maxStartKm)
        val openOnly = textField(c.openOnly, "예: 제휴, 경유, 주소확인필요")
        val never = textField(c.never, "예: 예약")
        val refresh = textField(c.refreshText, "예: 새로고침")
        val interval = TimeField(this, c.refreshMs, listOf(TimeUnitChoice.SEC, TimeUnitChoice.MS))
        var jitter = c.jitter
        var popupSkip = c.popupSkip
        val box = vbox(2).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(fieldLabel("출발지까지 최대 거리"))
            addView(unitRow(km, "km 넘으면 안 잡음"), lp(MATCH, WRAP))
            addView(fieldLabel("열기만 할 글자 (쉼표로 여러 개)"))
            addView(openOnly, lp(MATCH, WRAP))
            addView(label("이 글자가 있는 콜은 조건이 맞아도 상세 화면만 열고 멈춰요. 수락은 직접 하세요.", 12f, Palette.TEXT2))
            addView(fieldLabel("항상 안 잡을 글자"))
            addView(never, lp(MATCH, WRAP))
            addView(fieldLabel("맞는 콜이 없을 때 누를 버튼"))
            addView(refresh, lp(MATCH, WRAP))
            addView(fieldLabel("새로고침 간격"))
            addView(interval.view, lp(MATCH, WRAP))
            addView(switchRow("탐지 방지 (간격 ±0.2초)", jitter) { jitter = it }, lp(MATCH, WRAP))
            addView(fieldLabel("팝업 콜이 공통 조건(거리 등)에 안 맞으면"))
            addView(Segment(context, listOf("그대로 둠", "넘기기"), if (popupSkip) 1 else 0) { popupSkip = it == 1 }.view)
        }
        AlertDialog.Builder(this)
            .setTitle("공통 조건")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                c.maxStartKm = km.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 1000.0) ?: 0.0
                c.openOnly = openOnly.text.toString().trim()
                c.never = never.text.toString().trim()
                c.refreshText = refresh.text.toString().trim()
                c.refreshMs = interval.valueMs(3000, 500, 600_000)
                c.jitter = jitter
                c.popupSkip = popupSkip
                save()
                render()
            }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    /** 규칙 편집. r이 null이면 새 규칙. */
    private fun editRule(r: Rule?) {
        val rule = r ?: Rule()
        val name = textField(rule.name, "규칙 이름")
        val places = textField(rule.places, "예: 청주 / 내수읍내수리, 오창읍양청리", multi = true)
        val except = textField(rule.except, "예: 산남동", multi = true)
        val km = decimalField(rule.maxStartKm)
        val minutes = numberField(rule.maxMinutes.toLong(), "0")
        val price = numberField(rule.minPrice.toLong(), "0")
        var action = rule.action
        val actions = Action.values()
        val box = vbox(2).apply {
            setPadding(dp(22), dp(4), dp(22), 0)
            addView(fieldLabel("이름"))
            addView(name, lp(MATCH, WRAP))
            addView(fieldLabel("동작"))
            addView(Segment(context, actions.map { it.label }, actions.indexOf(action)) { action = actions[it] }.view)
            addView(fieldLabel("도착지에 이 글자 중 하나라도 있으면 (쉼표로 여러 개, 비우면 모든 도착지)"))
            addView(places, lp(MATCH, WRAP))
            addView(label("동·읍·면·리 이름을 넣으세요. 띄어쓰기와 '시·군' 글자는 무시해요 (청주시흥덕구 = 청주 흥덕구).", 12f, Palette.TEXT2))
            addView(fieldLabel("그중 이 글자가 있으면 빼기"))
            addView(except, lp(MATCH, WRAP))
            addView(fieldLabel("출발지까지 거리 (0이면 안 봄)"))
            addView(unitRow(km, "km 이내"), lp(MATCH, WRAP))
            addView(fieldLabel("운행 예상 시간 (0이면 안 봄)"))
            addView(unitRow(minutes, "분 이내"), lp(MATCH, WRAP))
            addView(fieldLabel("최소 금액 (0이면 안 봄)"))
            addView(unitRow(price, "원 이상"), lp(MATCH, WRAP))
            addView(label("'안 잡음' 규칙은 도착지 글자만 보고 바로 빼요.", 12f, Palette.TEXT2).apply { setPadding(0, dp(8), 0, 0) })
        }
        val cfgNow = cfg
        val idx = cfgNow.rules.indexOf(rule)
        val b = AlertDialog.Builder(this)
            .setTitle(if (r == null) "새 규칙" else "${idx + 1}번 규칙")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("저장") { _, _ ->
                rule.name = name.text.toString().trim().ifEmpty { "규칙" }
                rule.places = places.text.toString().trim()
                rule.except = except.text.toString().trim()
                rule.maxStartKm = km.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 1000.0) ?: 0.0
                rule.maxMinutes = minutes.longValue(0, 0, 10_000).toInt()
                rule.minPrice = price.longValue(0, 0, 100_000_000).toInt()
                rule.action = action
                if (r == null) cfgNow.rules += rule
                save()
                render()
            }
            .setNegativeButton("취소", null)
        if (r != null) b.setNeutralButton("더 보기") { _, _ -> ruleMenu(rule) }
        b.showTinted()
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
                            .setTitle("'${rule.name}' 규칙을 삭제할까요?")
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
