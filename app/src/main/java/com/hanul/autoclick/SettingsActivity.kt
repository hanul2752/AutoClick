package com.hanul.autoclick

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 설정: 새 시나리오 기본값, UI 크기, 컨트롤러 방향, 백업, 권한, 도움말. */
class SettingsActivity : Activity() {

    companion object {
        private const val REQ_EXPORT = 10
        private const val REQ_IMPORT = 11
    }

    private lateinit var prefs: Prefs
    private lateinit var delayField: TimeField
    private lateinit var tapField: TimeField
    private lateinit var longField: TimeField
    private lateinit var swipeField: TimeField
    private lateinit var countField: EditText
    private lateinit var durationField: TimeField
    private lateinit var countRow: View
    private lateinit var durationRow: View
    private var repeatMode = RepeatMode.INFINITE
    private var markerDp = 44
    private var scale = 100
    private var vertical = false
    private var markerT = 45
    private var ctrlT = 0
    private var markerColor = 0
    private var menuColor = 0
    private var uiChanged = false

    private lateinit var previewMarker: TextView
    private lateinit var previewPill: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.of(this)
        repeatMode = prefs.repeatMode
        markerDp = prefs.markerDp
        scale = prefs.controllerScale
        vertical = prefs.controllerVertical
        markerT = prefs.markerTransparency
        ctrlT = prefs.controllerTransparency
        markerColor = prefs.markerColor
        menuColor = prefs.menuColor

        val root = vbox()
        val content = vbox(16).apply { setPadding(dp(20), dp(8), dp(20), dp(32)) }
        root.addView(hbox(8).apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addView(circleButton(R.drawable.ic_back, "뒤로", Palette.BG, Palette.TEXT) { finish() })
            addView(label("설정", 17f, Palette.TEXT, HEAVY).apply { gravity = Gravity.CENTER }, lp(0, WRAP, 1f))
            addView(View(context), lp(dp(44), dp(44)))
        })
        root.addView(ScrollView(this).apply {
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        }, lp(MATCH, 0, 1f))
        setContentView(root)
        applyInsets(root)

        content.addView(section("새 시나리오 기본값", "새로 만드는 시나리오와 타깃에만 쓰여요."))
        content.addView(defaultsCard())
        content.addView(section("UI 크기", null))
        content.addView(sizeCard())
        content.addView(section("백업", "시나리오를 파일로 내보내거나, 내보낸 파일을 가져와요."))
        content.addView(backupCard())
        content.addView(section("업데이트", "GitHub에 새 버전이 올라오면 미리 받아 두고 설치를 물어봐요."))
        content.addView(updateCard())
        content.addView(section("권한과 도움말", null))
        content.addView(linksCard())
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        content.addView(label("자동클릭 $version", 12f, Palette.TEXT2).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }, lp(MATCH, WRAP))
    }

    private val updateListener: () -> Unit = { paintUpdate() }
    private lateinit var updateStatus: TextView
    private lateinit var updateButton: LinearLayout
    private lateinit var autoSwitch: android.widget.Switch

    override fun onResume() {
        super.onResume()
        Updater.addListener(updateListener)
        paintUpdate()
    }

    override fun onPause() {
        Updater.removeListener(updateListener)
        super.onPause()
        prefs.defaultDelayMs = delayField.valueMs(500, 0, 3_600_000)
        prefs.tapMs = tapField.valueMs(40, 1, 59_000)
        prefs.longMs = longField.valueMs(800, 100, 59_000)
        prefs.swipeMs = swipeField.valueMs(300, 50, 59_000)
        prefs.repeatMode = repeatMode
        prefs.repeatCount = countField.longValue(10, 1, 1_000_000).toInt()
        prefs.durationSec = (durationField.valueMs(600_000, 1000, 24 * 3_600_000L) / 1000).toInt()
        if (uiChanged) {
            prefs.markerDp = markerDp
            prefs.controllerScale = scale
            prefs.controllerVertical = vertical
            prefs.markerTransparency = markerT
            prefs.controllerTransparency = ctrlT
            prefs.markerColor = markerColor
            prefs.menuColor = menuColor
            uiChanged = false
            ClickService.instance?.reloadOverlay()
        }
    }

    // region parts

    private fun section(title: String, caption: String?) = vbox(2).apply {
        setPadding(dp(4), dp(8), dp(4), 0)
        addView(label(title, 17f, Palette.TEXT, HEAVY))
        if (caption != null) addView(label(caption, 12f, Palette.TEXT2))
    }

    private fun fieldLabel(text: String) = label(text, 13f, Palette.TEXT2, MEDIUM).apply {
        setPadding(0, dp(14), 0, dp(8))
    }

    private fun defaultsCard() = card().apply {
        setPadding(dp(18), dp(4), dp(18), dp(18))
        val both = listOf(TimeUnitChoice.MS, TimeUnitChoice.SEC)
        addView(fieldLabel("간격 (다음 동작까지)"))
        delayField = TimeField(context, prefs.defaultDelayMs).also { addView(it.view, lp(MATCH, WRAP)) }
        addView(fieldLabel("탭 누르는 시간"))
        tapField = TimeField(context, prefs.tapMs, both).also { addView(it.view, lp(MATCH, WRAP)) }
        addView(fieldLabel("길게 누르기 시간"))
        longField = TimeField(context, prefs.longMs, both).also { addView(it.view, lp(MATCH, WRAP)) }
        addView(fieldLabel("스와이프 시간"))
        swipeField = TimeField(context, prefs.swipeMs, both).also { addView(it.view, lp(MATCH, WRAP)) }
        addView(fieldLabel("정지 조건"))
        val modes = RepeatMode.values()
        addView(Segment(context, listOf("멈추지 않음", "횟수", "시간"), modes.indexOf(repeatMode)) { i ->
            repeatMode = modes[i]
            showRepeatRows()
        }.view)
        countField = numberField(prefs.repeatCount.toLong())
        durationField = TimeField(context, prefs.durationSec * 1000L, listOf(TimeUnitChoice.SEC, TimeUnitChoice.MIN))
        countRow = hbox(10).apply {
            setPadding(0, dp(12), 0, 0)
            addView(countField, lp(0, WRAP, 1f))
            addView(label("바퀴 돌면", 15f, Palette.TEXT2, MEDIUM))
        }
        durationRow = hbox(10).apply {
            setPadding(0, dp(12), 0, 0)
            addView(durationField.view, lp(0, WRAP, 1f))
            addView(label("동안", 15f, Palette.TEXT2, MEDIUM))
        }
        addView(countRow, lp(MATCH, WRAP))
        addView(durationRow, lp(MATCH, WRAP))
        showRepeatRows()
    }

    private fun showRepeatRows() {
        countRow.visibility = if (repeatMode == RepeatMode.COUNT) View.VISIBLE else View.GONE
        durationRow.visibility = if (repeatMode == RepeatMode.DURATION) View.VISIBLE else View.GONE
    }

    private fun sizeCard() = card().apply {
        setPadding(dp(18), dp(4), dp(18), dp(18))
        addView(fieldLabel("타깃 원"))
        addView(slider(Prefs.MARKER_MIN, Prefs.MARKER_MAX, markerDp, { "${it}dp" }) {
            markerDp = it
            uiChanged = true
            paintPreview()
        }, lp(MATCH, WRAP))
        addView(fieldLabel("타깃 원 투명도"))
        addView(slider(0, 100, markerT, { "$it%" }) {
            markerT = it
            uiChanged = true
            paintPreview()
        }, lp(MATCH, WRAP))
        addView(fieldLabel("컨트롤러"))
        addView(slider(Prefs.SCALE_MIN, Prefs.SCALE_MAX, scale, { "$it%" }) {
            scale = it
            uiChanged = true
            paintPreview()
        }, lp(MATCH, WRAP))
        addView(fieldLabel("컨트롤러 투명도"))
        addView(slider(0, 100, ctrlT, { "$it%" }) {
            ctrlT = it
            uiChanged = true
            paintPreview()
        }, lp(MATCH, WRAP))
        addView(label("100%로 해도 흐릿하게 보이도록 남겨 둬요. 플로팅 메뉴의 설정 버튼에서도 바꿀 수 있어요.", 12f, Palette.TEXT2).apply {
            setPadding(0, dp(4), 0, 0)
        })
        addView(fieldLabel("타깃 원 색"))
        addView(Segment(context, Palette.COLOR_NAMES, markerColor) { i ->
            markerColor = i
            uiChanged = true
            paintPreview()
        }.view)
        addView(fieldLabel("컨트롤러 색"))
        addView(Segment(context, Palette.COLOR_NAMES, menuColor) { i ->
            menuColor = i
            uiChanged = true
            paintPreview()
        }.view)
        addView(fieldLabel("컨트롤러 방향"))
        addView(Segment(context, listOf("가로", "세로"), if (vertical) 1 else 0) { i ->
            vertical = i == 1
            uiChanged = true
            paintPreview()
        }.view)

        // 미리보기
        val preview = FrameLayout(context).apply {
            background = roundRect(Palette.BG, dp(18).toFloat())
            minimumHeight = dp(150)
        }
        previewMarker = label("1", 15f, Palette.CARD, HEAVY).apply { gravity = Gravity.CENTER }
        previewPill = LinearLayout(context)
        preview.addView(previewMarker, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_VERTICAL or Gravity.START).apply {
            marginStart = dp(24)
        })
        preview.addView(previewPill, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_VERTICAL or Gravity.END).apply {
            marginEnd = dp(20)
            topMargin = dp(12)
            bottomMargin = dp(12)
        })
        addView(View(context), lp(1, dp(14)))
        addView(preview, lp(MATCH, WRAP))
        paintPreview()
    }

    private fun paintPreview() {
        val m = dp(markerDp)
        previewMarker.layoutParams = (previewMarker.layoutParams as FrameLayout.LayoutParams).apply { width = m; height = m }
        previewMarker.background = oval(Palette.marker(markerColor, StepType.TAP), dp(3), Palette.CARD)
        previewMarker.alpha = Prefs.alphaFor(markerT)
        previewPill.alpha = Prefs.alphaFor(ctrlT)
        previewMarker.textSize = 15f * markerDp / 44f
        val s = scale / 100f
        val b = dp(36 * s)
        previewPill.removeAllViews()
        previewPill.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        previewPill.background = roundRect(Palette.menu(menuColor), dp(30 * s).toFloat())
        val pad = dp(5 * s)
        previewPill.setPadding(pad, pad, pad, pad)
        listOf(R.drawable.ic_play, R.drawable.ic_save, R.drawable.ic_settings, R.drawable.ic_close).forEachIndexed { i, res ->
            previewPill.addView(icon(res, if (i == 0) Palette.menuPlayIcon(menuColor) else Palette.ON_DARK).apply {
                if (i == 0) background = oval(Palette.menuPlayBg(menuColor))
                val p = dp(9 * s)
                setPadding(p, p, p, p)
                layoutParams = lp(b, b)
            })
        }
        previewPill.requestLayout()
    }

    private fun updateCard() = card().apply {
        autoSwitch = android.widget.Switch(context).apply {
            text = "자동 업데이트"
            textSize = 16f
            setTextColor(Palette.TEXT)
            typeface = BOLD
            minHeight = dp(48)
            isChecked = Updater.isAutoEnabled(context)
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Palette.ACCENT, Palette.CARD),
            )
            trackTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0x66C8461F, Palette.LINE),
            )
            setOnCheckedChangeListener { _, on -> Updater.setAutoEnabled(context, on) }
        }
        addView(autoSwitch, lp(MATCH, WRAP))
        updateStatus = label("", 14f, Palette.TEXT2).apply { setPadding(0, dp(4), 0, dp(14)) }
        addView(updateStatus, lp(MATCH, WRAP))
        updateButton = pillButton("업데이트 확인", Palette.ACCENT, Palette.CARD, heightDp = 48) { onUpdateButton() }
        addView(updateButton, lp(MATCH, dp(48)))
    }

    private fun onUpdateButton() {
        when (val s = Updater.state) {
            is Updater.State.Idle, is Updater.State.UpToDate -> Updater.check(this, download = true)
            is Updater.State.Available -> Updater.download(this)
            is Updater.State.Ready -> Updater.install(this)
            is Updater.State.Failed -> if (s.release != null) Updater.download(this) else Updater.check(this, download = true)
            else -> Unit
        }
    }

    private fun paintUpdate() {
        if (!::updateStatus.isInitialized) return
        val current = Updater.currentVersion(this)
        val (status, button) = when (val s = Updater.state) {
            is Updater.State.Idle -> "지금 버전 $current" to "업데이트 확인"
            is Updater.State.Checking -> "확인하는 중…" to null
            is Updater.State.UpToDate -> "최신 버전이에요 ($current)" to "다시 확인"
            is Updater.State.Available -> "새 버전 ${s.release.version}이 있어요" to "받기"
            is Updater.State.Downloading -> "새 버전 ${s.release.version} 받는 중 ${s.progress}%" to null
            is Updater.State.Ready -> "새 버전 ${s.release.version}을 받아 뒀어요" to "설치하기"
            is Updater.State.Installing -> "설치하는 중…" to null
            is Updater.State.Failed -> s.message to "다시 시도"
        }
        updateStatus.text = status
        updateButton.isEnabled = button != null
        updateButton.alpha = if (button != null) 1f else 0.5f
        ((updateButton.getChildAt(updateButton.childCount - 1)) as? TextView)?.text = button ?: "잠시만요"
    }

    private fun backupCard() = card().apply {
        val row = hbox(8)
        row.addView(pillButton("내보내기", Palette.ACCENT, Palette.CARD, heightDp = 48) { exportFile() }, lp(0, dp(48), 1f))
        row.addView(pillButton("가져오기", Palette.SOFT, Palette.TEXT, heightDp = 48) { importFile() }, lp(0, dp(48), 1f))
        addView(row, lp(MATCH, WRAP))
    }

    private fun linkRow(iconRes: Int, text: String, onClick: () -> Unit) = hbox(14).apply {
        background = pressable(roundRect(Palette.CARD, dp(14).toFloat()))
        setPadding(dp(4), dp(10), dp(4), dp(10))
        minimumHeight = dp(52)
        isClickable = true
        addView(icon(iconRes, Palette.TEXT, 22))
        addView(label(text, 15f, Palette.TEXT, MEDIUM), lp(0, WRAP, 1f))
        addView(icon(R.drawable.ic_back, Palette.TEXT2, 18).apply { rotation = 180f })
        setOnClickListener { onClick() }
    }

    private fun linksCard() = card(22, 14).apply {
        addView(linkRow(R.drawable.ic_help, "사용 방법") {
            startActivity(Intent(this@SettingsActivity, HelpActivity::class.java))
        }, lp(MATCH, WRAP))
        addView(linkRow(R.drawable.ic_hand, "접근성 설정 열기") {
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }, lp(MATCH, WRAP))
        addView(linkRow(R.drawable.ic_target, "앱 정보 (제한된 설정 허용)") {
            runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        }, lp(MATCH, WRAP))
        if (Build.VERSION.SDK_INT >= 33) {
            addView(linkRow(R.drawable.ic_more, "알림 설정") {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                }
            }, lp(MATCH, WRAP))
        }
    }

    // endregion

    // region backup

    private fun exportFile() {
        val name = "autoclick-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, name)
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_EXPORT)
        }
    }

    private fun importFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_IMPORT)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQ_EXPORT -> {
                val ok = runCatching {
                    contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Store.exportJson(this).toByteArray()) }
                }.isSuccess
                val n = Store.all(this).size
                Toast.makeText(this, if (ok) "시나리오 ${n}개를 내보냈어요" else "내보내지 못했어요", Toast.LENGTH_SHORT).show()
            }
            REQ_IMPORT -> {
                val added = runCatching {
                    val text = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    Store.importJson(this, text)
                }.getOrNull()
                Toast.makeText(
                    this,
                    if (added != null) "시나리오 ${added}개를 가져왔어요" else "가져오지 못했어요. 자동클릭에서 내보낸 파일인지 확인해 주세요.",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    // endregion
}
