package com.hanul.autoclick

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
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
import android.widget.TextView
import android.widget.Toast

/** 시나리오 편집: 이름, 반복, 무작위 오차, 타깃 목록. 위치는 '화면에서 위치 정하기'로 정한다. */
class EditorActivity : Activity() {

    companion object {
        const val EXTRA_ID = "id"
    }

    private lateinit var scenario: Scenario
    private lateinit var nameField: EditText
    private lateinit var countField: EditText
    private lateinit var durationField: TimeField
    private lateinit var antiDetect: android.widget.Switch
    private lateinit var posJitterField: EditText
    private lateinit var countRow: View
    private lateinit var durationRow: View
    private lateinit var stepsBox: LinearLayout
    private lateinit var stepsTitle: TextView
    private var singleDelay: TimeField? = null
    private var finderFields: (() -> Unit)? = null
    private var singleHold: TimeField? = null
    private var deleted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val s = Store.get(this, intent.getStringExtra(EXTRA_ID))
        if (s == null) {
            finish()
            return
        }
        scenario = s
        // 지금 화면 크기에 맞는 위치로 보여 준다 (폴드폰 접힘/펼침).
        if (s.adaptTo(this)) Store.save(this)
        if (s.single && s.steps.isEmpty()) {
            val screen = Screen.size(this)
            s.steps += Prefs.of(this).newStep(StepType.TAP, screen.x / 2, screen.y / 2)
        }

        val root = vbox()
        val content = vbox(16).apply { setPadding(dp(20), dp(8), dp(20), dp(24)) }
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        root.addView(topBar())
        root.addView(scroll, lp(MATCH, 0, 1f))
        root.addView(bottomBar())
        setContentView(root)
        applyInsets(root)

        content.addView(nameCard())
        val f = s.finder
        if (f != null) {
            // 글자 찾기: 조건 + 버튼 글자 + 새로고침. 반복·타깃은 쓰지 않는다.
            content.addView(finderCard(f))
            content.addView(finderButtonsCard(f))
            val repeat = repeatCard()
            content.addView(jitterCard())
            stepsBox = vbox(10)
            content.addView(label(
                "'자동클릭 띄우기'를 누르고 찾을 앱 화면에서 ▶를 누르세요. 조건에 맞는 항목을 찾으면 누르고, " +
                    "확인 버튼 글자들을 나오는 순서대로 모두 누른 뒤 멈춰요. 플로팅 메뉴의 화면 설정 › '화면 글자 보기'로 " +
                    "그 앱에서 글자가 읽히는지 먼저 확인할 수 있어요.",
                13f, Palette.TEXT2,
            ).apply { setLineSpacing(0f, 1.3f); setPadding(dp(4), dp(4), dp(4), 0) })
            repeat.visibility = View.GONE
            return
        }
        if (s.single) content.addView(singleCard())
        content.addView(repeatCard())
        content.addView(jitterCard())
        stepsBox = vbox(10)
        if (!s.single) {
            content.addView(stepsHeader())
            content.addView(stepsBox, lp(MATCH, WRAP))
        }
        content.addView(label(
            if (s.single) {
                "'화면에서 위치 정하기'를 누르고 누를 앱에서 번호 원을 끌어 옮긴 뒤 ▶를 누르세요."
            } else {
                "타깃 위치는 아래 '화면에서 위치 정하기'를 눌러 실제 화면 위에서 끌어 옮기세요. " +
                    "컨트롤러의 ⊕로 탭·길게 누르기·스와이프를 더하고, ⊖로 마지막 타깃을 뺄 수 있어요."
            },
            13f, Palette.TEXT2,
        ).apply { setLineSpacing(0f, 1.3f); setPadding(dp(4), dp(4), dp(4), 0) })
    }

    override fun onResume() {
        super.onResume()
        if (::scenario.isInitialized && !scenario.single && scenario.finder == null) renderSteps()
    }

    override fun onPause() {
        super.onPause()
        if (::scenario.isInitialized && !deleted) commit()
    }

    /** 입력값을 시나리오에 옮기고 저장한다. */
    private fun commit() {
        nameField.text.toString().trim().takeIf { it.isNotEmpty() }?.let { scenario.name = it }
        scenario.repeatCount = countField.longValue(10, 1, 1_000_000).toInt()
        scenario.durationSec = (durationField.valueMs(600_000, 1000, 24 * 3_600_000L) / 1000).toInt()
        scenario.jitterMs = if (antiDetect.isChecked) Scenario.ANTI_DETECT_MS else 0
        scenario.posJitterPx = posJitterField.longValue(0, 0, 500).toInt()
        finderFields?.invoke()
        scenario.steps.firstOrNull()?.let { step ->
            singleDelay?.let { step.delayMs = it.valueMs(500, 0, 3_600_000) }
            singleHold?.let { step.holdMs = it.valueMs(40, 1, 59_000) }
        }
        Store.save(this)
        ClickService.instance?.let {
            it.scenarioEdited(scenario.id)
            it.changed()
        }
    }

    // region layout

    private fun topBar() = hbox(8).apply {
        setPadding(dp(12), dp(8), dp(12), dp(8))
        addView(circleButton(R.drawable.ic_back, "뒤로", Palette.BG, Palette.TEXT) { finish() })
        addView(label(when {
            scenario.finder != null -> "글자 찾기 편집"
            scenario.single -> "1개 포인트 편집"
            else -> "시나리오 편집"
        }, 17f, Palette.TEXT, HEAVY).apply {
            gravity = Gravity.CENTER
        }, lp(0, WRAP, 1f))
        addView(circleButton(R.drawable.ic_delete, "삭제", Palette.BG, Palette.TEXT) { confirmDelete() })
    }

    private fun bottomBar() = vbox().apply {
        setPadding(dp(20), dp(10), dp(20), dp(12))
        background = roundRect(Palette.BG, 0f)
        addView(pillButton(if (scenario.finder != null) "자동클릭 띄우기" else "화면에서 위치 정하기",
            Palette.ACCENT, Palette.CARD, R.drawable.ic_target) { placeOnScreen() })
    }

    private fun fieldLabel(text: String) = label(text, 13f, Palette.TEXT2, MEDIUM)

    private fun nameCard() = card().apply {
        addView(fieldLabel("이름"))
        nameField = EditText(context).apply {
            setText(scenario.name)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = HEAVY
            setTextColor(Palette.TEXT)
            background = null
            setPadding(0, dp(6), 0, 0)
        }
        addView(nameField, lp(MATCH, WRAP))
    }

    /** 1개 포인트 모드: 간격과 누르는 시간만. */
    private fun singleCard() = card().apply {
        val step = scenario.steps[0]
        addView(fieldLabel("누르는 간격"))
        addView(View(context), lp(1, dp(8)))
        singleDelay = TimeField(context, step.delayMs).also { addView(it.view, lp(MATCH, WRAP)) }
        addView(View(context), lp(1, dp(14)))
        addView(fieldLabel("한 번 누르는 시간"))
        addView(View(context), lp(1, dp(8)))
        singleHold = TimeField(context, step.holdMs, listOf(TimeUnitChoice.MS, TimeUnitChoice.SEC)).also {
            addView(it.view, lp(MATCH, WRAP))
        }
    }

    private fun textField(value: String, hint: String) = EditText(this).apply {
        setText(value)
        this.hint = hint
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTextColor(Palette.TEXT)
        setHintTextColor(Palette.TEXT2)
    }

    private fun caption(text: String) = label(text, 12f, Palette.TEXT2).apply {
        setLineSpacing(0f, 1.3f)
        setPadding(0, dp(4), 0, dp(10))
    }

    /** 글자 찾기 조건. 비우거나 0이면 그 조건은 쓰지 않는다. */
    private fun finderCard(f: Finder) = card().apply {
        addView(fieldLabel("찾을 조건 (비우면 사용 안 함)"))
        val price = numberField(f.minPrice.toLong(), "0")
        addView(unitRow(price, "원 이상"), lp(MATCH, WRAP))
        addView(caption("항목의 금액(예: 20,000)이 이 값 이상일 때만"))
        val km = EditText(context).apply {
            setText(if (f.maxKm > 0) Finder.fmtKm(f.maxKm) else "")
            hint = "0"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = BOLD
            setTextColor(Palette.TEXT)
        }
        addView(unitRow(km, "km 이내"), lp(MATCH, WRAP))
        addView(caption("항목에 처음 나오는 거리(예: 2.5km)가 이 값 이하일 때만"))
        addView(fieldLabel("포함할 글자"))
        val include = textField(f.include, "예: 현금, 확정")
        addView(include, lp(MATCH, WRAP))
        addView(caption("쉼표로 여러 개. 모두 들어 있어야 해요"))
        addView(fieldLabel("제외할 글자"))
        val exclude = textField(f.exclude, "예: 카드, 예약")
        addView(exclude, lp(MATCH, WRAP))
        addView(caption("쉼표로 여러 개. 하나라도 있으면 건너뛰어요"))
        val prev = finderFields
        finderFields = {
            prev?.invoke()
            f.minPrice = price.longValue(0, 0, 100_000_000).toInt()
            f.maxKm = km.text.toString().trim().toDoubleOrNull()?.coerceIn(0.0, 10_000.0) ?: 0.0
            f.include = include.text.toString().trim()
            f.exclude = exclude.text.toString().trim()
        }
    }

    /** 누를 버튼 글자와 새로고침. */
    private fun finderButtonsCard(f: Finder) = card().apply {
        addView(fieldLabel("항목을 누른 뒤 누를 버튼"))
        val confirm = textField(f.confirm, "예: 수락, 확인")
        addView(confirm, lp(MATCH, WRAP))
        addView(caption("쉼표로 여러 개. 나오는 순서대로 모두 누르고 멈춰요. 비우면 항목만 누르고 멈춰요"))
        addView(fieldLabel("맞는 항목이 없을 때 누를 버튼"))
        val refresh = textField(f.refresh, "예: 새로고침")
        addView(refresh, lp(MATCH, WRAP))
        addView(caption("비우면 누르지 않고 화면만 계속 살펴봐요"))
        addView(fieldLabel("새로고침 간격"))
        addView(View(context), lp(1, dp(8)))
        val interval = TimeField(context, f.refreshMs)
        addView(interval.view, lp(MATCH, WRAP))
        addView(caption("너무 짧으면 앱에서 막힐 수 있어요. 탐지 방지를 켜면 ±0.2초 흔들어요"))
        val prev = finderFields
        finderFields = {
            prev?.invoke()
            f.confirm = confirm.text.toString().trim()
            f.refresh = refresh.text.toString().trim()
            f.refreshMs = interval.valueMs(3000, 300, 3_600_000)
        }
    }

    private fun unitRow(field: View, unit: String?) = hbox(10).apply {
        addView(field, lp(0, WRAP, 1f))
        if (unit != null) addView(label(unit, 15f, Palette.TEXT2, MEDIUM))
        setPadding(0, dp(12), 0, 0)
    }

    private fun repeatCard() = card().apply {
        addView(fieldLabel("정지 조건"))
        addView(View(context), lp(1, dp(10)))
        countField = numberField(scenario.repeatCount.toLong())
        durationField = TimeField(context, scenario.durationSec * 1000L, listOf(TimeUnitChoice.SEC, TimeUnitChoice.MIN))
        countRow = unitRow(countField, if (scenario.single) "번 누르면" else "바퀴 돌면")
        durationRow = unitRow(durationField.view, "동안")
        val modes = RepeatMode.values()
        val seg = Segment(context, listOf("멈추지 않음", "횟수", "시간"), modes.indexOf(scenario.repeatMode)) { i ->
            scenario.repeatMode = modes[i]
            showRepeatRows()
        }
        addView(seg.view)
        addView(countRow, lp(MATCH, WRAP))
        addView(durationRow, lp(MATCH, WRAP))
        showRepeatRows()
    }

    private fun showRepeatRows() {
        countRow.visibility = if (scenario.repeatMode == RepeatMode.COUNT) View.VISIBLE else View.GONE
        durationRow.visibility = if (scenario.repeatMode == RepeatMode.DURATION) View.VISIBLE else View.GONE
    }

    private fun jitterCard() = card().apply {
        addView(fieldLabel("사람처럼 누르기"))
        antiDetect = android.widget.Switch(context).apply {
            isChecked = scenario.jitterMs > 0
            text = "탐지 방지"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(Palette.TEXT)
            typeface = BOLD
            minHeight = dp(48)
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Palette.ACCENT, Palette.CARD),
            )
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x66C8461F, Palette.LINE),
            )
        }
        addView(antiDetect, lp(MATCH, WRAP))
        addView(label("켜면 누를 때마다 간격을 기준값에서 ±0.2초 안에서 무작위로 바꿔요.", 12f, Palette.TEXT2).apply {
            setLineSpacing(0f, 1.3f)
        })
        posJitterField = numberField(scenario.posJitterPx.toLong())
        addView(unitRow(posJitterField, "± px 위치 오차"), lp(MATCH, WRAP))
        addView(label("누르는 위치를 이 범위 안에서 무작위로 옮겨요. 0이면 끔.", 12f, Palette.TEXT2).apply {
            setLineSpacing(0f, 1.3f)
            setPadding(0, dp(8), 0, 0)
        })
    }

    private fun stepsHeader() = hbox().apply {
        setPadding(dp(4), dp(8), dp(4), 0)
        stepsTitle = label("타깃", 17f, Palette.TEXT, HEAVY)
        addView(stepsTitle, lp(0, WRAP, 1f))
        addView(label("+ 추가", 14f, Palette.ACCENT, BOLD).apply {
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setPadding(dp(8), 0, dp(4), 0)
            isClickable = true
            setOnClickListener { addStep() }
        })
    }

    private fun renderSteps() {
        stepsBox.removeAllViews()
        stepsTitle.text = "타깃 ${scenario.steps.size}개"
        if (scenario.steps.isEmpty()) {
            stepsBox.addView(card().apply {
                addView(label("타깃이 없어요. + 추가를 눌러 만들어 보세요.", 14f, Palette.TEXT2))
            })
        }
        scenario.steps.forEachIndexed { i, step -> stepsBox.addView(stepRow(i, step)) }
    }

    private fun stepRow(i: Int, step: Step) = hbox(14).apply {
        background = pressable(roundRect(Palette.CARD, dp(18).toFloat()))
        setPadding(dp(14), dp(12), dp(14), dp(12))
        isClickable = true
        val badge = label((i + 1).toString(), 15f, Palette.CARD, HEAVY).apply {
            gravity = Gravity.CENTER
            background = oval(Palette.forType(step.type))
        }
        addView(badge, lp(dp(36), dp(36)))
        val texts = vbox(2)
        texts.addView(label(step.type.label, 15f, Palette.TEXT, BOLD))
        val parts = mutableListOf("간격 ${Format.ms(step.delayMs)}")
        parts += "${Format.ms(step.holdMs)} 누름"
        if (step.repeat > 1) parts += "${step.repeat}번 연속"
        texts.addView(label(parts.joinToString(" · "), 12f, Palette.TEXT2))
        addView(texts, lp(0, WRAP, 1f))
        addView(label("(${step.x}, ${step.y})", 12f, Palette.TEXT2).apply { fontFeatureSettings = "tnum" })
        contentDescription = "${i + 1}번 ${step.type.label}"
        setOnClickListener { editStep(i) }
        layoutParams = lp(MATCH, WRAP)
    }

    // endregion

    // region actions

    private fun addStep() {
        val screen = Screen.size(this)
        val n = scenario.steps.size
        scenario.steps += Prefs.of(this).newStep(
            StepType.TAP,
            screen.x / 2 + ((n % 5) - 2) * dp(28),
            screen.y / 2 + ((n / 5) % 4) * dp(28),
        )
        commit()
        renderSteps()
    }

    private fun editStep(i: Int) {
        val step = scenario.steps.getOrNull(i) ?: return
        val prefs = Prefs.of(this)
        var type = step.type
        val delay = TimeField(this, step.delayMs)
        var hold = TimeField(this, step.holdMs, listOf(TimeUnitChoice.MS, TimeUnitChoice.SEC))
        val holdBox = FrameLayout(this).apply { addView(hold.view) }
        val holdLabel = fieldLabel("누르는 시간")
        val repeat = numberField(step.repeat.toLong())
        val types = StepType.values()
        val seg = Segment(this, types.map { it.label }, types.indexOf(type)) { idx ->
            type = types[idx]
            // 종류를 바꾸면 누르는 시간을 그 종류의 기본값으로 바꾼다.
            hold = TimeField(this, prefs.holdFor(type), listOf(TimeUnitChoice.MS, TimeUnitChoice.SEC))
            holdBox.removeAllViews()
            holdBox.addView(hold.view)
        }
        val moveRow = hbox(8).apply {
            addView(pillButton("위로", Palette.SOFT, Palette.TEXT, heightDp = 40) { }, lp(0, dp(40), 1f))
            addView(pillButton("아래로", Palette.SOFT, Palette.TEXT, heightDp = 40) { }, lp(0, dp(40), 1f))
        }
        val box = vbox(12).apply {
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(seg.view)
            addView(vbox(6).apply {
                addView(fieldLabel("다음 동작까지 간격"))
                addView(delay.view, lp(MATCH, WRAP))
            })
            addView(vbox(6).apply {
                addView(holdLabel)
                addView(holdBox, lp(MATCH, WRAP))
            })
            addView(vbox(6).apply {
                addView(fieldLabel("연속으로 누르는 횟수"))
                addView(repeat, lp(MATCH, WRAP))
            })
            addView(moveRow, lp(MATCH, WRAP))
        }
        val scroll = ScrollView(this).apply { addView(box) }

        fun applyEdits() {
            if (type == StepType.SWIPE && step.type != StepType.SWIPE) {
                // 스와이프로 바꾸면 끝점을 위쪽에 둔다.
                val screen = Screen.size(this)
                step.x2 = step.x
                step.y2 = (step.y - screen.y * 0.3f).toInt().coerceAtLeast(dp(40))
            }
            step.type = type
            step.delayMs = delay.valueMs(500, 0, 3_600_000)
            step.holdMs = hold.valueMs(prefs.holdFor(type), 1, 59_000)
            step.repeat = repeat.longValue(1, 1, 100_000).toInt()
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("${i + 1}번 타깃")
            .setView(scroll)
            .setPositiveButton("저장") { _, _ ->
                applyEdits()
                commit()
                renderSteps()
            }
            .setNeutralButton("삭제") { _, _ ->
                scenario.steps.removeAt(i)
                commit()
                renderSteps()
            }
            .setNegativeButton("취소", null)
            .showTinted()

        fun move(to: Int) {
            if (to !in scenario.steps.indices) return
            applyEdits()
            scenario.steps.removeAt(i)
            scenario.steps.add(to, step)
            commit()
            renderSteps()
            dialog.dismiss()
        }
        moveRow.getChildAt(0).setOnClickListener { move(i - 1) }
        moveRow.getChildAt(1).setOnClickListener { move(i + 1) }
        moveRow.getChildAt(0).alpha = if (i > 0) 1f else 0.4f
        moveRow.getChildAt(1).alpha = if (i < scenario.steps.size - 1) 1f else 0.4f
    }

    private fun placeOnScreen() {
        commit()
        val svc = ClickService.instance
        if (svc == null) {
            AlertDialog.Builder(this)
                .setTitle("접근성 서비스가 꺼져 있어요")
                .setMessage("화면 위에 타깃을 띄우려면 접근성 서비스를 켜야 해요.")
                .setPositiveButton("설정 열기") { _, _ ->
                    runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                }
                .setNegativeButton("취소", null)
                .showTinted()
            return
        }
        svc.showController(scenario)
        Toast.makeText(this,
            if (scenario.finder != null) "찾을 앱 화면에서 ▶를 누르세요" else "번호 원을 끌어서 위치를 정하고, ▶로 시작하세요",
            Toast.LENGTH_LONG).show()
        moveTaskToBack(true)
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle("'${scenario.name}'을(를) 삭제할까요?")
            .setPositiveButton("삭제") { _, _ ->
                deleted = true
                ClickService.instance?.let { if (it.isShowing(scenario.id)) it.closeController() }
                Store.delete(this, scenario)
                finish()
            }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    // endregion
}
