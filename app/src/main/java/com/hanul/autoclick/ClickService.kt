package com.hanul.autoclick

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * 접근성 서비스. 플로팅 컨트롤러와 타깃 표시를 띄우고, 정한 위치에 동작(탭·길게·스와이프)을 보낸다.
 * 앱 화면·타일·알림은 instance를 통해 이 서비스를 제어한다.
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
    private val startSoon = Runnable { startRun() }
    /** 실행 중 알림 글자를 몇 초마다 새로 고친다. */
    private val notifyTicker = object : Runnable {
        override fun run() {
            if (!running) return
            Notifier.show(this@ClickService)
            main.postDelayed(this, 3000)
        }
    }

    val running: Boolean get() = runner?.running == true
    val currentScenario: Scenario? get() = overlay?.scenario
    val actions: Int get() = runner?.actions ?: 0

    /** 실행 상태 한 줄: "128회 · 0:42" (횟수 모드면 "3/10바퀴"도). */
    fun statusText(): String {
        val r = runner ?: return ""
        val s = r.elapsedMs() / 1000
        val time = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
        val sc = currentScenario
        val extra = when (sc?.repeatMode) {
            RepeatMode.COUNT -> " · ${r.cycles}/${sc.repeatCount}바퀴"
            RepeatMode.DURATION -> " · 남은 " + Format.duration(((sc.durationSec * 1000L - r.elapsedMs()) / 1000).toInt().coerceAtLeast(0))
            else -> ""
        }
        return "${r.actions}회 · $time$extra"
    }

    /** 컨트롤러의 설정 버튼: 이 시나리오 편집 화면을 연다. */
    fun openEditor() {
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
        if (running) return
        overlay?.dismiss()
        overlay = Overlay(this, s).also { it.show() }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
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
        main.removeCallbacks(startSoon)
        runner?.stop()
        runner = null
        overlay?.dismiss()
        overlay = null
        Notifier.cancel(this)
        if (instance === this) instance = null
        changed()
    }

    /** 상태가 바뀌었음을 앱 화면·타일·알림에 알린다. */
    fun changed() {
        listeners.toList().forEach { it() }
        ControlTile.refresh(this)
        if (overlay != null) Notifier.show(this) else Notifier.cancel(this)
    }

    fun isShowing(scenarioId: String) = overlay?.scenario?.id == scenarioId

    /** 컨트롤러와 타깃 표시를 띄운다 (실행은 ▶를 눌러야 시작). */
    fun showController(scenario: Scenario) {
        main.removeCallbacks(startSoon)
        runner?.stop()
        overlay?.dismiss()
        overlay = Overlay(this, scenario).also { it.show() }
        Prefs.of(this).lastScenarioId = scenario.id
        changed()
    }

    fun closeController() {
        main.removeCallbacks(startSoon)
        runner?.stop()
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
        if (o.scenario.steps.isEmpty()) {
            Toast.makeText(this, "타깃을 먼저 추가해 주세요", Toast.LENGTH_SHORT).show()
            return
        }
        Store.save(this)
        val r = Runner(
            this, o.scenario,
            onStep = { i -> o.onStep(i, runner?.actions ?: 0) },
            onFinish = {
                runner = null
                o.setRunning(false)
                changed()
            },
        )
        runner = r
        o.setRunning(true)
        r.start()
        changed()
        main.removeCallbacks(notifyTicker)
        main.postDelayed(notifyTicker, 3000)
    }

    fun stopRun() {
        main.removeCallbacks(startSoon)
        runner?.stop()
    }

    fun toggleRun() = if (running) stopRun() else startRun()

    /** 알림창에서 시작할 때: 알림창을 닫고 잠시 뒤 시작한다 (알림창을 누르지 않도록). */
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
