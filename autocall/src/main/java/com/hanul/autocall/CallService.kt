package com.hanul.autocall

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/** 접근성 서비스: 플로팅 메뉴를 띄우고 콜 찾기(Engine)를 돌린다. */
class CallService : AccessibilityService() {

    companion object {
        var instance: CallService? = null
            private set

        private val listeners = mutableSetOf<() -> Unit>()
        fun addListener(l: () -> Unit) { listeners += l }
        fun removeListener(l: () -> Unit) { listeners -= l }
    }

    private var controller: Controller? = null
    private var engine: Engine? = null
    private var textPanel: TextPanel? = null
    private var judgePanel: JudgePanel? = null

    val running: Boolean get() = engine?.running == true
    val showing: Boolean get() = controller != null

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val screenCheck = Runnable { controller?.onScreenChanged() }
    private val displayListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            main.removeCallbacks(screenCheck)
            main.postDelayed(screenCheck, 300)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        getSystemService(android.hardware.display.DisplayManager::class.java).registerDisplayListener(displayListener, main)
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
        main.removeCallbacks(screenCheck)
        runCatching { getSystemService(android.hardware.display.DisplayManager::class.java).unregisterDisplayListener(displayListener) }
        engine?.stop()
        engine = null
        closePanels()
        controller?.dismiss()
        controller = null
        if (instance === this) instance = null
        changed()
    }

    fun changed() {
        listeners.toList().forEach { it() }
    }

    fun showController() {
        if (controller == null) controller = Controller(this).also { it.show() }
        changed()
    }

    fun closeController() {
        engine?.stop()
        closePanels()
        controller?.dismiss()
        controller = null
        changed()
    }

    fun startRun() {
        if (running) return
        closePanels()
        val e = Engine(
            this,
            onEvent = { verdict, msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                if (verdict == Verdict.GRAB || verdict == Verdict.OPEN) buzz(verdict == Verdict.GRAB)
            },
            onFinish = {
                engine = null
                controller?.setRunning(false)
                changed()
            },
        )
        engine = e
        controller?.setRunning(true)
        e.start()
        changed()
    }

    fun stopRun() {
        engine?.stop()
    }

    fun toggleRun() = if (running) stopRun() else startRun()

    fun toggleTextPanel() {
        val p = textPanel
        if (p != null && p.isShown) { p.dismiss(); textPanel = null; return }
        judgePanel?.dismiss(); judgePanel = null
        textPanel = TextPanel(this).also { it.show() }
    }

    fun toggleJudgePanel() {
        val p = judgePanel
        if (p != null && p.isShown) { p.dismiss(); judgePanel = null; return }
        textPanel?.dismiss(); textPanel = null
        judgePanel = JudgePanel(this).also { it.show() }
    }

    private fun closePanels() {
        textPanel?.dismiss(); textPanel = null
        judgePanel?.dismiss(); judgePanel = null
    }

    /** 잡았을 때 길게 두 번, 열어 뒀을 때 짧게 세 번 진동. */
    private fun buzz(grab: Boolean) {
        val v = getSystemService(Vibrator::class.java) ?: return
        val pattern = if (grab) longArrayOf(0, 400, 150, 400) else longArrayOf(0, 120, 100, 120, 100, 120)
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }
}
