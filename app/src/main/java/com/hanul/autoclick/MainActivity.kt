package com.hanul.autoclick

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** 첫 화면: 가운데 큰 ▶(최근 시나리오) + 옆으로 넘기는 내 시나리오 칩. */
class MainActivity : Activity() {

    private lateinit var content: LinearLayout
    private val listener: () -> Unit = { runOnUiThread { render() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = vbox(20).apply { setPadding(dp(20), dp(24), dp(20), dp(32)) }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }
        setContentView(scroll)
        applyInsets(content)
    }

    override fun onResume() {
        super.onResume()
        ClickService.addListener(listener)
        Store.addListener(listener)
        Updater.addListener(listener)
        Updater.autoCheck(this)
        render()
    }

    override fun onPause() {
        ClickService.removeListener(listener)
        Store.removeListener(listener)
        Updater.removeListener(listener)
        super.onPause()
    }

    private fun render() {
        content.removeAllViews()
        content.addView(header())
        (Updater.state as? Updater.State.Ready)?.let { content.addView(updateCard(it.release.version)) }
        if (ClickService.instance == null) content.addView(serviceCard())
        val list = Store.all(this)
        val hero = Store.get(this, Prefs.of(this).lastScenarioId) ?: list.firstOrNull()
        content.addView(heroCard(hero))
        if (list.isNotEmpty()) {
            content.addView(sectionHeader())
            content.addView(chips(list, hero))
        }
    }

    // region parts

    private fun header() = hbox().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(label("자동클릭", 28f, Palette.TEXT, HEAVY).apply { letterSpacing = -0.02f }, lp(0, WRAP, 1f))
        addView(circleButton(R.drawable.ic_more, "설정", Palette.SOFT, Palette.TEXT) {
            startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
        })
    }

    /** 새 버전을 받아 뒀을 때만 보이는 카드. */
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
            "설정 › 접근성 › 설치된 앱 › 자동클릭을 켜야 대신 누를 수 있어요.\n" +
                "켜지지 않으면 앱 정보 › 오른쪽 위 ⋮ › '제한된 설정 허용'을 먼저 눌러 주세요.",
            13f, Palette.TEXT2,
        ).apply {
            setLineSpacing(0f, 1.3f)
            setPadding(0, dp(6), 0, dp(14))
        })
        val row = hbox(8)
        row.addView(pillButton("접근성 설정", Palette.ACCENT, Palette.CARD, heightDp = 44) { openAccessibility() }, lp(0, dp(44), 1f))
        row.addView(pillButton("앱 정보", Palette.SOFT, Palette.TEXT, heightDp = 44) { openAppInfo() }, lp(0, dp(44), 1f))
        addView(row, lp(MATCH, WRAP))
    }

    private fun heroCard(s: Scenario?) = vbox().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        if (s == null) {
            background = roundRect(Palette.CARD, dp(28).toFloat())
            setPadding(dp(22), dp(26), dp(22), dp(22))
            addView(label("첫 시나리오를 만들어 보세요", 20f, Palette.TEXT, HEAVY).apply { gravity = Gravity.CENTER })
            addView(label("누를 위치를 화면에 놓고, 간격과 반복을 정하면 끝이에요.", 14f, Palette.TEXT2).apply {
                gravity = Gravity.CENTER
                setLineSpacing(0f, 1.3f)
                setPadding(0, dp(6), 0, dp(18))
            })
            val row = hbox(8)
            row.addView(pillButton("1개 포인트", Palette.ACCENT, Palette.CARD) { createScenario(true) }, lp(0, dp(52), 1f))
            row.addView(pillButton("다중 포인트", Palette.SOFT, Palette.TEXT) { createScenario(false) }, lp(0, dp(52), 1f))
            addView(row, lp(MATCH, WRAP))
            return@apply
        }
        setPadding(0, dp(8), 0, 0)
        // 이름을 누르면 편집
        val texts = vbox(3).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            contentDescription = "${s.name} 편집"
            setOnClickListener { openEditor(s) }
            addView(label("최근 시나리오", 13f, Palette.TEXT2, MEDIUM))
            addView(label(s.name, 22f, Palette.TEXT, HEAVY).apply { gravity = Gravity.CENTER; maxLines = 2 })
            addView(label(s.summary(), 13f, Palette.TEXT2).apply { gravity = Gravity.CENTER })
        }
        addView(texts, lp(WRAP, WRAP))
        // 큰 시작 버튼: 옅은 원 안에 주황 원
        val running = ClickService.instance?.let { it.isShowing(s.id) && it.running } == true
        val ring = FrameLayout(context).apply { background = oval(Palette.ACCENT_SOFT) }
        val play = FrameLayout(context).apply {
            background = pressable(oval(Palette.ACCENT), onDark = true)
            elevation = dp(8).toFloat()
            isClickable = true
            contentDescription = if (running) "정지" else "${s.name} 시작"
            addView(icon(if (running) R.drawable.ic_stop else R.drawable.ic_play, Palette.CARD, 44),
                FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER))
            setOnClickListener { if (running) ClickService.instance?.stopRun() else launch(s) }
        }
        ring.addView(play, FrameLayout.LayoutParams(dp(112), dp(112), Gravity.CENTER))
        addView(ring, lp(dp(150), dp(150)).apply { topMargin = dp(22) })
        addView(label(if (running) "실행 중 · 눌러서 정지" else "눌러서 시작 · 편집은 이름을 탭", 12f, Palette.TEXT2).apply {
            setPadding(0, dp(12), 0, 0)
        })
    }

    private fun sectionHeader() = hbox().apply {
        setPadding(dp(4), dp(8), dp(4), 0)
        addView(label("내 시나리오", 17f, Palette.TEXT, HEAVY), lp(0, WRAP, 1f))
        addView(label("+ 추가", 14f, Palette.ACCENT, BOLD).apply {
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setPadding(dp(8), 0, dp(4), 0)
            isClickable = true
            setOnClickListener { chooseKind() }
        })
    }

    /** 옆으로 넘기는 시나리오 칩. 누르면 위의 큰 버튼 대상으로, 길게 누르면 메뉴. */
    private fun chips(list: List<Scenario>, hero: Scenario?) = android.widget.HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        val row = hbox(10)
        var selectedView: View? = null
        list.forEachIndexed { i, s ->
            val chip = chip(s, i, s.id == hero?.id)
            if (s.id == hero?.id) selectedView = chip
            row.addView(chip, lp(dp(124), WRAP))
        }
        addView(row, FrameLayout.LayoutParams(WRAP, WRAP))
        selectedView?.let { v -> post { smoothScrollTo((v.left - dp(20)).coerceAtLeast(0), 0) } }
    }

    private fun chip(s: Scenario, index: Int, selected: Boolean) = vbox(10).apply {
        background = pressable(
            if (selected) roundRect(Palette.CARD, dp(20).toFloat(), dp(2), Palette.ACCENT)
            else roundRect(Palette.CARD, dp(20).toFloat()),
        )
        setPadding(dp(14), dp(14), dp(14), dp(14))
        isClickable = true
        isLongClickable = true
        contentDescription = s.name
        val box = FrameLayout(context).apply {
            background = roundRect(Palette.TINTS[index % Palette.TINTS.size], dp(12).toFloat())
            addView(icon(R.drawable.ic_hand, Palette.TEXT, 18), FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER))
        }
        addView(box, lp(dp(36), dp(36)))
        val texts = vbox(2)
        texts.addView(label(s.name, 14f, Palette.TEXT, BOLD).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        texts.addView(label(s.shortSummary(), 12f, Palette.TEXT2).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        addView(texts, lp(MATCH, WRAP))
        setOnClickListener {
            if (selected) openEditor(s) else {
                Prefs.of(this@MainActivity).lastScenarioId = s.id
                render()
            }
        }
        setOnLongClickListener { showTileMenu(s); true }
    }

    // endregion

    // region actions

    private fun createScenario(single: Boolean) {
        openEditor(Store.create(this, single))
    }

    private fun chooseKind() {
        AlertDialog.Builder(this)
            .setTitle("새 시나리오")
            .setItems(arrayOf(
                "1개 포인트 — 한 점을 정한 간격으로 반복해서 탭",
                "다중 포인트 — 여러 탭·길게 누르기·스와이프를 순서대로",
                "글자 찾기 — 조건(금액·거리·글자)에 맞는 항목을 찾아 누르기",
            )) { _, which ->
                if (which == 2) openEditor(Store.create(this, finder = true)) else createScenario(which == 0)
            }
            .showTinted()
    }

    private fun openEditor(s: Scenario) {
        startActivity(Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_ID, s.id))
    }

    /** 컨트롤러를 띄우고 앱을 뒤로 보낸다. 누를 앱에서 ▶를 누르면 시작된다. */
    private fun launch(s: Scenario) {
        val svc = ClickService.instance
        if (svc == null) {
            askService()
            return
        }
        svc.showController(s)
        Toast.makeText(this, "누를 화면에서 컨트롤러의 ▶를 누르세요", Toast.LENGTH_LONG).show()
        moveTaskToBack(true)
    }

    private fun askService() {
        AlertDialog.Builder(this)
            .setTitle("접근성 서비스가 꺼져 있어요")
            .setMessage("자동클릭이 화면을 대신 누르려면 접근성 서비스를 켜야 해요.")
            .setPositiveButton("설정 열기") { _, _ -> openAccessibility() }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    private fun showTileMenu(s: Scenario) {
        AlertDialog.Builder(this)
            .setTitle(s.name)
            .setItems(arrayOf("시작", "편집", "이름 바꾸기", "복제", "삭제")) { _, which ->
                when (which) {
                    0 -> launch(s)
                    1 -> openEditor(s)
                    2 -> rename(s)
                    3 -> Store.duplicate(this, s)
                    4 -> confirmDelete(s)
                }
            }
            .showTinted()
    }

    private fun rename(s: Scenario) {
        val field = EditText(this).apply {
            setText(s.name)
            setSelection(s.name.length)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val box = FrameLayout(this).apply {
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(field)
        }
        AlertDialog.Builder(this)
            .setTitle("이름 바꾸기")
            .setView(box)
            .setPositiveButton("저장") { _, _ ->
                field.text.toString().trim().takeIf { it.isNotEmpty() }?.let {
                    s.name = it
                    Store.save(this)
                    ClickService.instance?.changed()
                }
            }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    private fun confirmDelete(s: Scenario) {
        AlertDialog.Builder(this)
            .setTitle("'${s.name}'을(를) 삭제할까요?")
            .setPositiveButton("삭제") { _, _ ->
                ClickService.instance?.let { if (it.isShowing(s.id)) it.closeController() }
                Store.delete(this, s)
            }
            .setNegativeButton("취소", null)
            .showTinted()
    }

    private fun openAccessibility() {
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    }

    private fun openAppInfo() {
        runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    // endregion
}
