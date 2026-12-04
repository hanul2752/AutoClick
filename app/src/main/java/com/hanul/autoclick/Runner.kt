package com.hanul.autoclick

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.random.Random

/**
 * 시나리오를 실행한다. 타깃을 순서대로 누르고, 한 바퀴가 끝나면 처음부터 다시 돈다.
 * 반복 조건(무한 / 횟수 / 시간)을 채우거나 stop()을 부르면 멈춘다.
 */
class Runner(
    private val service: AccessibilityService,
    private val scenario: Scenario,
    private val onStep: (index: Int) -> Unit,
    private val onFinish: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var stepIndex = 0
    private var repeatLeft = 1
    private var startedAt = 0L

    var running = false
        private set
    /** 보낸 동작 수. */
    var actions = 0
        private set
    /** 끝낸 바퀴 수. */
    var cycles = 0
        private set

    private val nextRunnable = Runnable { next() }
    private val deadline = Runnable { stop() }

    private val callback = object : AccessibilityService.GestureResultCallback() {
        override fun onCompleted(gestureDescription: GestureDescription?) = afterGesture()
        // 사용자가 화면을 만지면 취소될 수 있다. 그래도 다음으로 넘어간다.
        override fun onCancelled(gestureDescription: GestureDescription?) = afterGesture()
    }

    fun start() {
        if (running || scenario.steps.isEmpty()) return
        running = true
        actions = 0
        cycles = 0
        stepIndex = 0
        repeatLeft = scenario.steps[0].repeat.coerceAtLeast(1)
        startedAt = SystemClock.elapsedRealtime()
        if (scenario.repeatMode == RepeatMode.DURATION) {
            handler.postDelayed(deadline, scenario.durationSec * 1000L)
        }
        next()
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(nextRunnable)
        handler.removeCallbacks(deadline)
        onFinish()
    }

    fun elapsedMs(): Long = if (running) SystemClock.elapsedRealtime() - startedAt else 0

    private fun finished(): Boolean = when (scenario.repeatMode) {
        RepeatMode.INFINITE -> false
        RepeatMode.COUNT -> cycles >= scenario.repeatCount
        RepeatMode.DURATION -> elapsedMs() >= scenario.durationSec * 1000L
    }

    private fun next() {
        if (!running) return
        val steps = scenario.steps
        if (steps.isEmpty() || finished()) {
            stop()
            return
        }
        if (stepIndex >= steps.size) stepIndex = 0
        val step = steps[stepIndex]
        val sent = runCatching { service.dispatchGesture(build(step), callback, handler) }.getOrDefault(false)
        onStep(stepIndex)
        // 보내기에 실패하면 콜백이 오지 않으므로 바로 다음으로 넘긴다.
        if (!sent) afterGesture()
    }

    private fun afterGesture() {
        if (!running) return
        val steps = scenario.steps
        if (steps.isEmpty()) {
            stop()
            return
        }
        actions++
        val step = steps[stepIndex.coerceAtMost(steps.size - 1)]
        var delay = step.delayMs
        if (scenario.jitterMs > 0) delay += Random.nextLong(-scenario.jitterMs.toLong(), scenario.jitterMs.toLong() + 1)
        repeatLeft--
        if (repeatLeft <= 0) {
            stepIndex++
            if (stepIndex >= steps.size) {
                stepIndex = 0
                cycles++
            }
            repeatLeft = steps[stepIndex].repeat.coerceAtLeast(1)
        }
        handler.postDelayed(nextRunnable, delay.coerceAtLeast(0))
    }

    private fun build(step: Step): GestureDescription {
        // 위치 무작위 오차: 시작·끝을 같은 만큼 옮긴다.
        val j = scenario.posJitterPx
        val dx = if (j > 0) Random.nextInt(-j, j + 1) else 0
        val dy = if (j > 0) Random.nextInt(-j, j + 1) else 0
        val path = Path()
        path.moveTo((step.x + dx).coerceAtLeast(0).toFloat(), (step.y + dy).coerceAtLeast(0).toFloat())
        val duration: Long = when (step.type) {
            StepType.TAP -> step.holdMs.coerceIn(1, 59_000)
            StepType.LONG -> step.holdMs.coerceIn(100, 59_000)
            StepType.SWIPE -> {
                path.lineTo((step.x2 + dx).coerceAtLeast(0).toFloat(), (step.y2 + dy).coerceAtLeast(0).toFloat())
                step.holdMs.coerceIn(50, 59_000)
            }
        }
        return GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
    }
}
