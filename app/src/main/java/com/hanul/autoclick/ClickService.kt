package com.hanul.autoclick

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * 접근성 서비스. 플로팅 컨트롤러와 타깃 표시를 띄우고, 정한 위치에 동작(탭·길게·스와이프)을 보낸다.
 * 앱 화면·타일은 instance를 통해 이 서비스를 제어한다.
 */
class ClickService : AccessibilityService() {

    companion object {
        var instance: ClickService? = null
            private set

        private val listeners = mutableSetOf<() -> Unit>()
        fun addListener(l: () -> Unit) { listeners += l }
        fun removeListener(l: () -> Unit) { listeners -= l }
    }

    private val main = Handler(Looper.getMainLooper())
    private var overlay: Overlay? = null
    private var runner: Runner? = null
    private var finderRunner: FinderRunner? = null
    private val startSoon = Runnable { startRun() }

    val running: Boolean get() = runner?.running == true || finderRunner?.running == true
    val currentScenario: Scenario? get() = overlay?.scenario
    val actions: Int get() = runner?.actions ?: 0

    /** 컨트롤러의 설정 버튼: 이 시나리오 편집 화면을 연다. */
    fun openEditor() {
        closePanel()
        val s = currentScenario ?: return
        stopRun()
        Store.save(this)
        runCatching {
            startActivity(
                Intent(this, EditorActivity::class.java)
                    .putExtra(EditorActivity.EXTRA_ID, s.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        }
    }

    /** 설정에서 UI 크기·방향을 바꾸면 떠 있는 컨트롤러를 다시 만든다. */
    fun reloadOverlay() {
        val s = currentScenario ?: return
        overlay?.dismiss()
        overlay = Overlay(this, s).also {
            it.show()
            if (running) it.setRunning(true)
        }
    }

    private var panel: DisplayPanel? = null

    /** 컨트롤러의 설정 버튼: 크기·투명도·방향 설정 창을 열고 닫는다. */
    fun toggleDisplayPanel() {
        val p = panel
        if (p != null && p.isShown) {
            p.dismiss()
        } else {
            panel = DisplayPanel(this).also { it.show() }
        }
    }

    private var textPanel: TextPanel? = null

    /** 화면 글자 보기 창 (글자 인식이 되는 앱인지 확인용). */
    fun showTextPanel() {
        textPanel?.dismiss()
        textPanel = TextPanel(this).also { it.show() }
    }

    fun applyAlpha() {
        overlay?.applyAlpha()
    }

    private fun closePanel() {
        panel?.dismiss()
        panel = null
        textPanel?.dismiss()
        textPanel = null
    }

    private var lastScreen = ""
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            main.removeCallbacks(screenCheck)
            main.postDelayed(screenCheck, 300)
        }
    }

    /** 화면 크기가 바뀌면(폴드폰 접기·펼치기, 회전) 그 화면에 맞는 위치로 타깃을 다시 그린다. */
    private val screenCheck = Runnable {
        val p = Screen.size(this)
        val key = "${p.x}x${p.y}"
        if (key == lastScreen) return@Runnable
        lastScreen = key
        val s = currentScenario ?: return@Runnable
        if (s.adaptTo(p.x, p.y)) Store.save(this)
        reloadOverlay()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        lastScreen = Screen.size(this).let { "${it.x}x${it.y}" }
        Notifier.cancel(this)
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, main)
        changed()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        closePanel()
        main.removeCallbacks(screenCheck)
        runCatching { getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener) }
        main.removeCallbacks(startSoon)
        runner?.stop()
        runner = null
        finderRunner?.stop()
        finderRunner = null
        overlay?.dismiss()
        overlay = null
        Notifier.cancel(this)
        if (instance === this) instance = null
        changed()
    }

    /** 상태가 바뀌었음을 앱 화면·타일에 알린다. */
    fun changed() {
        listeners.toList().forEach { it() }
        ControlTile.refresh(this)
    }

    fun isShowing(scenarioId: String) = overlay?.scenario?.id == scenarioId

    /** 컨트롤러와 타깃 표시를 띄운다 (실행은 ▶를 눌러야 시작). */
    fun showController(scenario: Scenario) {
        closePanel()
        main.removeCallbacks(startSoon)
        runner?.stop()
        finderRunner?.stop()
        if (scenario.adaptTo(this)) Store.save(this)
        overlay?.dismiss()
        overlay = Overlay(this, scenario).also { it.show() }
        Prefs.of(this).lastScenarioId = scenario.id
        changed()
    }

    fun closeController() {
        closePanel()
        main.removeCallbacks(startSoon)
        runner?.stop()
        finderRunner?.stop()
        if (overlay != null) Store.save(this)
        overlay?.dismiss()
        overlay = null
        changed()
    }

    /** 앱에서 시나리오를 고쳤을 때 화면의 타깃 표시를 다시 그린다. */
    fun scenarioEdited(scenarioId: String) {
        if (isShowing(scenarioId)) overlay?.rebuildMarkers()
    }

    fun startRun() {
        val o = overlay ?: return
        if (running) return
        o.scenario.finder?.let { f ->
            Store.save(this)
            val r = FinderRunner(
                this, o.scenario, f,
                onEvent = { msg -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() },
                onFinish = {
                    finderRunner = null
                    overlay?.setRunning(false)
                    changed()
                },
            )
            finderRunner = r
            o.setRunning(true)
            r.start()
            changed()
            return
        }
        if (o.scenario.steps.isEmpty()) {
            Toast.makeText(this, "타깃을 먼저 추가해 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        Store.save(this)
        val r = Runner(
            this, o.scenario,
            onStep = { i -> overlay?.onStep(i, runner?.actions ?: 0) },
            onFinish = {
                runner = null
                overlay?.setRunning(false)
                changed()
            },
        )
        runner = r
        o.setRunning(true)
        r.start()
        changed()

    }

    fun stopRun() {
        main.removeCallbacks(startSoon)
        runner?.stop()
        finderRunner?.stop()
    }

    fun toggleRun() = if (running) stopRun() else startRun()

    /** 알림창(빠른 설정 타일)에서 시작할 때: 알림창을 닫고 잠시 뒤 시작한다 (알림창을 누르지 않도록). */
    fun startRunAfterShade() {
        if (overlay == null || running) return
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        main.removeCallbacks(startSoon)
        main.postDelayed(startSoon, 800)
    }

    /** 빠른 설정 타일을 눌렀을 때. */
    fun tileAction() {
        when {
            running -> stopRun()
            overlay != null -> startRunAfterShade()
            else -> {
                val store = Store.all(this)
                val s = Store.get(this, Prefs.of(this).lastScenarioId) ?: store.firstOrNull() ?: Store.create(this)
                showController(s)
                if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            }
        }
    }
}
