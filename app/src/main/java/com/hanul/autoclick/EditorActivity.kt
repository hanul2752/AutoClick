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
    private lateinit var durationField: EditText
    private lateinit var jitterField: EditText
    private lateinit var countRow: View
    private lateinit var durationRow: View
    private lateinit var stepsBox: LinearLayout
    private lateinit var stepsTitle: TextView
    private var deleted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val s = Store.get(this, intent.getStringExtra(EXTRA_ID))
        if (s == null) {
            finish()
            return
        }
        scenario = s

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
        content.addView(repeatCard())
        content.addView(jitterCard())
        content.addView(stepsHeader())
        stepsBox = vbox(10)
        content.addView(stepsBox, lp(MATCH, WRAP))
        content.addView(label(
            "타깃 위치는 아래 '화면에서 위치 정하기'를 눌러 실제 화면 위에서 끌어 옮기세요. " +
                "컨트롤러의 ⊕로 탭·길게 누르기·스와이프를 더하고, ⊖로 마지막 타깃을 뺄 수 있어요.",
            13f, Palette.TEXT2,
        ).apply { setLineSpacing(0f, 1.3f); setPadding(dp(4), dp(4), dp(4), 0) })
    }

    override fun onResume() {
        super.onResume()
        if (::scenario.isInitialized) renderSteps()
    }

    override fun onPause() {
        super.onPause()
        if (::scenario.isInitialized && !deleted) commit()
    }

    /** 입력값을 시나리오에 옮기고 저장한다. */
    private fun commit() {
        nameField.text.toString().trim().takeIf { it.isNotEmpty() }?.let { scenario.name = it }
        scenario.repeatCount = countField.longValue(10, 1, 1_000_000).toInt()
        scenario.durationSec = durationField.longValue(10, 1, 24 * 60).toInt() * 60
        scenario.jitterMs = jitterField.longValue(0, 0, 60_000).toInt()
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
        addView(label("시나리오 편집", 17f, Palette.TEXT, HEAVY).apply { gravity = Gravity.CENTER }, lp(0, WRAP, 1f))
        addView(circleButton(R.drawable.ic_delete, "삭제", Palette.BG, Palette.TEXT) { confirmDelete() })
    }

    private fun bottomBar() = vbox().apply {
        setPadding(dp(20), dp(10), dp(20), dp(12))
        background = roundRect(Palette.BG, 0f)
        addView(pillButton("화면에서 위치 정하기", Palette.ACCENT, Palette.CARD, R.drawable.ic_target) { placeOnScreen() })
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

    private fun unitRow(field: EditText, unit: String) = hbox(10).apply {
        addView(field, lp(0, WRAP, 1f))
        addView(label(unit, 15f, Palette.TEXT2, MEDIUM))
        setPadding(0, dp(12), 0, 0)
    }

    private fun repeatCard() = card().apply {
        addView(fieldLabel("반복"))
        addView(View(context), lp(1, dp(10)))
        countField = numberField(scenario.repeatCount.toLong())
        durationField = numberField((scenario.durationSec / 60).coerceAtLeast(1).toLong())
        countRow = unitRow(countField, "바퀴")
        durationRow = unitRow(durationField, "분 동안")
        val modes = RepeatMode.values()
        val seg = Segment(context, listOf("무한", "횟수", "시간"), modes.indexOf(scenario.repeatMode)) { i ->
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
        addView(fieldLabel("무작위 간격 오차"))
        jitterField = numberField(scenario.jitterMs.toLong())
        addView(unitRow(jitterField, "± ms"), lp(MATCH, WRAP))
        addView(label("간격마다 이 범위 안에서 무작위로 더하거나 빼서 사람이 누르는 것처럼 만들어요. 0이면 끔.", 12f, Palette.TEXT2).apply {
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
        if (step.type != StepType.TAP) parts += "${Format.ms(step.holdMs)} 동안"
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
        scenario.steps += Step(
            StepType.TAP,
            screen.x / 2 + ((n % 5) - 2) * dp(28),
            screen.y / 2 + ((n / 5) % 4) * dp(28),
            delayMs = Prefs.of(this).defaultDelayMs,
        )
        commit()
        renderSteps()
    }

    private fun editStep(i: Int) {
        val step = scenario.steps.getOrNull(i) ?: return
        var type = step.type
        val delay = numberField(step.delayMs)
        val hold = numberField(step.holdMs)
        val repeat = numberField(step.repeat.toLong())
        val holdRow = vbox(6).apply {
            addView(fieldLabel("누르는 시간 (ms)"))
            addView(hold, lp(MATCH, WRAP))
        }
        fun syncHold() {
            holdRow.visibility = if (type == StepType.TAP) View.GONE else View.VISIBLE
        }
        val types = StepType.values()
        val seg = Segment(this, types.map { it.label }, types.indexOf(type)) { idx ->
            type = types[idx]
            if (type != StepType.TAP && hold.longValue(0) < 50) hold.setText(Step.defaultHold(type).toString())
            syncHold()
        }
        val moveRow = hbox(8).apply {
            addView(pillButton("위로", Palette.SOFT, Palette.TEXT, heightDp = 40) { /* set below */ }, lp(0, dp(40), 1f))
            addView(pillButton("아래로", Palette.SOFT, Palette.TEXT, heightDp = 40) { }, lp(0, dp(40), 1f))
        }
        val box = vbox(12).apply {
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(seg.view)
            addView(vbox(6).apply {
                addView(fieldLabel("다음 동작까지 간격 (ms)"))
                addView(delay, lp(MATCH, WRAP))
            })
            addView(holdRow)
            addView(vbox(6).apply {
                addView(fieldLabel("연속으로 누르는 횟수"))
                addView(repeat, lp(MATCH, WRAP))
            })
            addView(moveRow, lp(MATCH, WRAP))
        }
        syncHold()
        val scroll = ScrollView(this).apply { addView(box) }

        fun applyEdits() {
            if (type == StepType.SWIPE && step.type != StepType.SWIPE) {
                // 스와이프로 바꾸면 끝점을 위쪽에 둔다.
                val screen = Screen.size(this)
                step.x2 = step.x
                step.y2 = (step.y - screen.y * 0.3f).toInt().coerceAtLeast(dp(40))
            }
            step.type = type
            step.delayMs = delay.longValue(500, 0, 3_600_000)
            step.holdMs = hold.longValue(Step.defaultHold(type), 50, 59_000)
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
        Toast.makeText(this, "번호 원을 끌어서 위치를 정하고, ▶로 시작하세요", Toast.LENGTH_LONG).show()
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
