package com.hanul.autocall

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.random.Random

/**
 * 콜 찾기 실행.
 * - 목록: 1차로 걸러 맞을 만한 콜을 누른다. 없으면 새로고침을 정한 간격마다 누른다.
 * - 팝업(넘기기/확인): 1차로 걸러 '확인'을 누른다.
 * - 상세(닫기/수락): 최종 판정. 잡기 → 수락 후 멈춤, 열기만 → 멈춤(수락은 직접), 안 잡음 → 닫기 후 계속.
 * 시작할 때 화면에 있던 앱에서만 동작한다.
 */
class Engine(
    private val service: AccessibilityService,
    private val onEvent: (verdict: Verdict, message: String) -> Unit,
    private val onFinish: () -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val ctx = service.applicationContext
    var running = false
        private set
    private var target: String? = null

    private var nextRefreshAt = 0L
    /** 목록에서 콜을 누른 뒤 상세 화면을 기다리는 시간. */
    private var waitUntil = 0L
    /** 상세에서 '닫기'한 콜은 잠시 다시 열지 않는다. */
    private val rejected = HashMap<String, Long>()
    /** 팝업에서 이미 판정한 콜(같은 팝업을 계속 기록하지 않게). */
    private var lastPopupKey = ""

    private val tick = Runnable { loop() }

    fun start() {
        if (running) return
        running = true
        target = Snapshot.read(service).packages.firstOrNull()
        nextRefreshAt = SystemClock.uptimeMillis() + refreshDelay()
        waitUntil = 0L
        rejected.clear()
        lastPopupKey = ""
        loop()
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        onFinish()
    }

    private fun refreshDelay(): Long {
        val cfg = ConfigStore.get(ctx)
        var d = cfg.refreshMs
        if (cfg.jitter) d += Random.nextLong(-200, 201)
        return d.coerceAtLeast(500)
    }

    private fun later(ms: Long) = handler.postDelayed(tick, ms)

    private fun loop() {
        if (!running) return
        val now = SystemClock.uptimeMillis()
        val cfg = ConfigStore.get(ctx)
        // 팝업은 다른 창으로 뜰 수 있어 모든 앱 창을 읽고, 목록·새로고침은 시작한 앱에서만 누른다.
        val s = runCatching { Snapshot.read(service) }.getOrElse { Snapshot(emptyList(), emptySet()) }
        rejected.entries.removeAll { now - it.value > REJECT_MS }

        // 1) 상세 화면: 최종 결정
        val accept = s.button("수락")
        val close = s.button("닫기")
        if (accept != null) {
            val call = CallReader.detail(s)
            val j = Judge.judge(ctx, call, cfg, final = true)
            when (j.verdict) {
                Verdict.GRAB -> {
                    click(accept)
                    record(j, call)
                    stop()
                }
                Verdict.OPEN, Verdict.MAYBE -> {
                    record(Judgement(Verdict.OPEN, j.reason), call)
                    stop()
                }
                Verdict.SKIP -> {
                    record(j, call)
                    rejected[call.key] = now
                    if (close != null) click(close) else runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
                    waitUntil = 0L
                    later(600)
                }
            }
            return
        }

        // 2) 팝업: '확인'을 누를지 1차 판정
        val ok = s.button("확인")
        val pass = s.button("넘기기")
        if (ok != null && pass != null) {
            val call = CallReader.popup(s)
            val j = Judge.judge(ctx, call, cfg, final = false)
            if (j.verdict == Verdict.SKIP) {
                if (call.key != lastPopupKey) {
                    lastPopupKey = call.key
                    record(j, call)
                }
                if (cfg.popupSkip) {
                    click(pass)
                    later(500)
                } else {
                    later(SCAN_MS)
                }
            } else {
                lastPopupKey = call.key
                click(ok)
                waitUntil = now + WAIT_DETAIL_MS
                later(300)
            }
            return
        }

        // 3) 목록
        if (now < waitUntil) {
            later(150)
            return
        }
        val refreshWords = Text.words(cfg.refreshText)
        val app = s.only(target)
        val calls = CallReader.list(app, refreshWords)
        val pick = calls.firstOrNull { c ->
            c.row != null && c.key !in rejected && Judge.judge(ctx, c, cfg, final = false).verdict != Verdict.SKIP
        }
        if (pick != null) {
            click(pick.row!!)
            waitUntil = now + WAIT_DETAIL_MS
            later(300)
            return
        }
        if (refreshWords.isNotEmpty() && now >= nextRefreshAt) {
            refreshWords.firstNotNullOfOrNull { app.buttonContaining(it) }?.let { click(it) }
            nextRefreshAt = now + refreshDelay()
        }
        later(SCAN_MS)
    }

    private fun record(j: Judgement, call: Call) {
        CallLog.add(ctx, j.verdict.label, j.reason, call.describe())
        onEvent(j.verdict, "${j.verdict.label}: ${j.reason}")
    }

    private fun click(n: Node) {
        val ok = runCatching { n.info?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false }.getOrDefault(false)
        if (ok) return
        val path = Path().apply { moveTo(n.bounds.centerX().toFloat(), n.bounds.centerY().toFloat()) }
        runCatching {
            service.dispatchGesture(
                GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 40)).build(), null, handler,
            )
        }
    }

    companion object {
        private const val SCAN_MS = 250L
        private const val WAIT_DETAIL_MS = 3000L
        private const val REJECT_MS = 90_000L
    }
}
