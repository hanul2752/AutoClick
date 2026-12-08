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
            // (화면이 바뀔 때마다 와서, 여기서 운행 지켜보기를 끄면 운행이 끝나도 다시 묻지 못한다.)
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        when (event?.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> onClicked(event)
            // 콜 앱 화면이 바뀌면 (콜 목록 갱신, 상세·팝업이 뜸) 기다리지 않고 바로 다시 본다.
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val pkg = event.packageName?.toString() ?: return
                if (pkg == packageName) return
                val e = engine
                // 멈춰 있으면 배정 완료 화면이 떴는지 본다 (화면 안 내용만 바뀌는 경우도 있어 두 알림 모두).
                if (e != null) { if (e.watches(pkg)) e.poke() }
                else noticeAssigned(pkg)
            }
        }
    }

    private var lastDoneAsk = 0L

    /** 콜 앱에서 '운행 완료'를 누르면: 콜 찾기를 다시 시작할지 묻는다. */
    private fun onClicked(e: AccessibilityEvent) {
        if (running || !ConfigStore.get(this).autoReturn) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        val words = (e.text.orEmpty().map { it.toString() } + listOfNotNull(e.contentDescription?.toString(), runCatching { e.source?.text?.toString() }.getOrNull()))
        if (words.none { Text.norm(it).contains("운행완료") }) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastDoneAsk < 5000) return
        lastDoneAsk = now
        stopWatch()
        CallLog.add(this, "운행", "'운행 완료' 누름 → 다시 시작할지 물음", "", "화면", "")
        OverlayAsk.show(this, "운행 완료", "콜 대기를 다시 시작할까요?\n확인을 누르면 콜 리스트로 가서 시작해요.",
            "확인", "취소", onYes = { startRun() })
    }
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

    /** 메뉴 크기·투명도를 바꿨을 때: 떠 있으면 다시 그린다. */
    fun reloadController() {
        val c = controller ?: return
        c.dismiss()
        controller = Controller(this).also { it.show(); if (running) it.setRunning(true) }
    }

    fun closeController() {
        engine?.stop()
        closePanels()
        controller?.dismiss()
        controller = null
        changed()
    }

    private val tapMark by lazy { TapMark(this) }
    private val prefs by lazy { Prefs.of(this) }
    private var refreshCount = 0

    /** 지금 새로고침만 누르는 중인지. */
    val refreshOnly get() = engine?.refreshOnly == true

    /** 떠 있는 메뉴의 '새로고침만': 바로콜 끄기를 켜고 바로 시작, 켜져 있으면 끄고 멈춘다. */
    fun toggleRefreshOnly() {
        val on = !ConfigStore.get(this).refreshOnly
        setRefreshOnly(on)
        if (on && !running) startRun()
        if (!on && running) stopRun()
    }

    /** 바로콜 끄기(새로고침만) 설정. 돌고 있으면 바뀐 방식으로 다시 시작한다. */
    fun setRefreshOnly(on: Boolean) {
        val c = ConfigStore.get(this)
        c.refreshOnly = on
        ConfigStore.save(this)
        // 바로콜 화면에서 스위치를 바꿔도 하던 앱(콜 앱)을 계속 누르게 대상을 이어 받는다.
        val e = engine
        if (e != null && e.running) { val t = e.target; e.stop(); startRun(target = t) }
    }

    fun startRun(refreshOnly: Boolean = ConfigStore.get(this).refreshOnly, target: String? = null) {
        if (running) return
        stopWatch()
        closePanels()
        // 운행이 끝나 다시 시작할 때: 지켜보던 콜 앱을 기억해 둔다 (첫 화면에서도 열고 들어갈 수 있게).
        if (target != null && prefs.callApp == null) prefs.callApp = target
        if (!refreshOnly) { lastSpotAsk = ""; suggestSpot() }
        // 콜 목록 화면이 아니면 기억한 콜 앱을 열고, 엔진이 '콜 리스트'를 눌러 들어간다.
        val words = Text.words(ConfigStore.get(this).refreshText)
        val app = prefs.callApp
        val now = runCatching { Snapshot.read(this) }.getOrNull()
        // 목록 화면(새로고침 글자가 보임)이면 그대로 시작.
        val onList = words.isEmpty() || now == null ||
            now.nodes.any { n -> !n.desc && words.any { w -> Text.norm(n.text).contains(Text.norm(w)) } }
        // 목록 화면이면 그 앱을 콜 앱으로 기억해 둔다 (다음에 다른 화면에서 시작할 때 열 수 있게).
        if (onList && now != null) {
            CallApps.mainPackage(now, words)?.let { if (prefs.callApp != it) prefs.callApp = it }
        }
        // 콜 앱이 이미 앞에 있으면(콜 대기 첫 화면 등) 열지 않고 '콜 리스트'만 눌러 들어간다.
        val appInFront = !onList && app != null && now != null && app in now.packages
        var nav = false
        var startTarget = target
        if (appInFront) {
            nav = true
            startTarget = app
        } else if (!onList) {
            val launch = app?.let { packageManager.getLaunchIntentForPackage(it) }
            when {
                app == null -> {
                    CallLog.add(this, "이동", "콜 앱을 아직 몰라 열지 못함", "", "시작", "")
                    Toast.makeText(this, "콜 리스트 화면에서 한 번 시작해 주세요 (그다음부터는 자동으로 콜 앱을 열어요)", Toast.LENGTH_LONG).show()
                }
                launch == null -> {
                    CallLog.add(this, "이동", "콜 앱($app)을 여는 방법을 못 찾음", "", "시작", "")
                    Toast.makeText(this, "콜 앱을 열지 못했어요", Toast.LENGTH_LONG).show()
                }
                else -> {
                    launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { startActivity(launch) }
                        .onSuccess {
                            nav = true
                            startTarget = app
                            CallLog.add(this, "이동", "콜 앱($app) 여는 중", "", "시작", "")
                            Toast.makeText(this, "콜 앱을 여는 중…", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure {
                            CallLog.add(this, "이동", "콜 앱을 열지 못함: ${it.message}", "", "시작", "")
                            Toast.makeText(this, "콜 앱을 열지 못했어요", Toast.LENGTH_LONG).show()
                        }
                }
            }
        }
        val e = Engine(
            this,
            onEvent = { verdict, msg ->
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                if (verdict == Verdict.GRAB || verdict == Verdict.OPEN) buzz(verdict == Verdict.GRAB)
            },
            onFinish = {
                main.removeCallbacks(spotTick)
                engine = null
                controller?.setRunning(false)
                changed()
            },
            onTap = { x, y -> tapMark.show(x, y) },
            refreshOnly = refreshOnly,
            startTarget = startTarget,
            navigate = nav,
            onCallApp = { pkg -> if (prefs.callApp != pkg) prefs.callApp = pkg },
            onWatch = { pkg, assigned -> watchTrip(pkg, assigned) },
            onRefresh = { found -> if (found) refreshCount++; controller?.onRefresh(refreshCount, found) },
            covered = { x, y -> controller?.covers(x, y) == true },
        )
        if (refreshOnly) {
            if (Text.words(ConfigStore.get(this).refreshText).isEmpty()) {
                Toast.makeText(this, "공통 조건에서 '맞는 콜이 없을 때 누를 버튼'을 먼저 정하세요", Toast.LENGTH_LONG).show()
                return
            }
            Toast.makeText(this, "바로콜 꺼짐: 새로고침만 누르는 중 (2초마다)", Toast.LENGTH_SHORT).show()
        }
        refreshCount = 0
        main.removeCallbacks(spotTick)
        if (!refreshOnly) main.postDelayed(spotTick, SPOT_MS)
        engine = e
        controller?.setRunning(true)
        e.start()
        changed()
    }

    // region 수락 뒤 지켜보기: 배정 완료 화면을 봤는지, 콜 목록으로 돌아왔는지 3초마다 본다.
    private var watchPkg: String? = null
    private var watchAssigned = false
    private var watchUntil = 0L
    private val watchTick = Runnable { checkTrip() }
    private val WATCH_MS = 3 * 60 * 60_000L

    /**
     * 운행을 지켜본다. [assigned]면 배정 완료 화면을 이미 본 것.
     * 수락을 누르자마자 내비로 넘어가면 배정 화면을 못 볼 수 있어, 시간 제한은 길게 둔다 (운행이 길어도 끝나면 묻게).
     */
    private fun watchTrip(pkg: String?, assigned: Boolean) {
        if (pkg == null || !ConfigStore.get(this).autoReturn) return
        watchPkg = pkg
        watchAssigned = assigned
        watchUntil = android.os.SystemClock.uptimeMillis() + WATCH_MS
        main.removeCallbacks(watchTick)
        main.postDelayed(watchTick, 3000)
    }

    private var lastAssignedCheck = 0L

    /**
     * 바로콜이 멈춰 있을 때 콜 앱에 배정 완료 화면이 뜨면 (직접 수락했거나 다른 길로 수락) 운행을 지켜본다.
     * 그래야 운행이 끝났을 때 다시 시작할지 물을 수 있다.
     */
    private fun noticeAssigned(pkg: String) {
        if (watchPkg != null || pkg != prefs.callApp || !ConfigStore.get(this).autoReturn) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastAssignedCheck < 2000) return
        lastAssignedCheck = now
        val s = runCatching { Snapshot.read(this, pkg) }.getOrNull() ?: return
        if (Engine.assigned(s)) {
            CallLog.add(this, "배정", "배정 완료 화면 봄 → 운행이 끝나면 다시 시작할지 물음", "", "화면", "")
            watchTrip(pkg, assigned = true)
        }
    }

    private fun stopWatch() {
        watchPkg = null
        main.removeCallbacks(watchTick)
    }

    private fun checkTrip() {
        val pkg = watchPkg ?: return
        if (running) { stopWatch(); return }
        val now = android.os.SystemClock.uptimeMillis()
        val s = runCatching { Snapshot.read(this).only(pkg) }.getOrNull()
        if (s != null && s.nodes.isNotEmpty()) {
            if (Engine.assigned(s)) {
                // 배정되면 운행이 끝날 때까지 (시간 제한 없이) 지켜본다.
                watchAssigned = true
            } else if (Engine.listScreen(s, Text.words(ConfigStore.get(this).refreshText)) || Engine.waitScreen(s)) {
                // 운행이 끝나면 콜 대기 첫 화면(콜 리스트 버튼)이나 콜 목록으로 돌아온다.
                val done = watchAssigned
                stopWatch()
                OverlayAsk.show(this,
                    if (done) "운행이 끝난 것 같아요" else "콜 목록으로 돌아왔어요",
                    if (done) "콜 대기 화면으로 돌아왔어요. 바로콜을 다시 시작할까요?\n시작을 누르면 콜 리스트로 들어가서 찾아요." else "배정 완료 화면이 안 보였어요 (수락이 안 됐을 수 있어요). 바로콜을 다시 시작할까요?",
                    "시작", "아니요", onYes = { startRun(target = pkg) })
                return
            }
        }
        if (now > watchUntil) {
            CallLog.add(this, "운행", "${WATCH_MS / 3_600_000}시간 동안 콜 대기 화면으로 안 돌아와 지켜보기 끝", "", "화면", "")
            stopWatch()
            return
        }
        main.postDelayed(watchTick, 3000)
    }
    // endregion

    fun stopRun() {
        engine?.stop()
    }

    /** 콜 찾는 동안 1분마다 위치를 보고 대표지역을 바꿀지 묻는다. */
    private val SPOT_MS = 60_000L
    private val spotTick = object : Runnable {
        override fun run() {
            if (!running || refreshOnly) return
            suggestSpot()
            main.postDelayed(this, SPOT_MS)
        }
    }
    /** 마지막으로 물어본 것 (같은 것을 1분마다 또 묻지 않게). 다른 곳으로 바뀌면 다시 묻는다. */
    private var lastSpotAsk = ""

    /** 지금 위치를 보고, 가까운 대표지역이 지금 내 위치와 다르면 바꿀지 묻는다 (시작할 때, 그 뒤 1분마다). */
    private fun suggestSpot() {
        val c = ConfigStore.get(this)
        if (c.spots.none { it.lat != null } || !Gps.allowed(this)) return
        Gps.once(this) { l ->
            if (l == null) return@once
            val near = Near.closest(c, l.latitude, l.longitude)
            val cur = c.spot()
            // 물어볼 것: 가까운 대표지역 이름, 또는 대표지역 외. 없으면 다음에 같은 것을 다시 물을 수 있게 비운다.
            val ask = when {
                near != null && near.first.name != c.here -> "near:" + near.first.name
                near == null && cur != null && cur.lat != null && (Near.meters(cur, l.latitude, l.longitude) ?: 0.0) > 0 -> "out:" + cur.name
                else -> ""
            }
            if (ask.isEmpty() || ask == lastSpotAsk) { lastSpotAsk = ask; return@once }
            lastSpotAsk = ask
            when {
                near != null && near.first.name != c.here -> OverlayAsk.show(this, "가까운 대표지역이 있어요",
                    "지금 위치는 ${near.first.name} 기준 주소에서 ${Near.km(near.second)}예요.\n내 위치를 ${c.hereLabel()}에서 ${near.first.name}(으)로 바꿀까요?",
                    "바꾸기", "그대로", onYes = {
                        c.here = near.first.name
                        ConfigStore.save(this)
                        Toast.makeText(this, "내 위치: ${c.hereLabel()}", Toast.LENGTH_SHORT).show()
                    })
                near == null && cur != null && cur.lat != null -> {
                    val m = Near.meters(cur, l.latitude, l.longitude) ?: return@once
                    OverlayAsk.show(this, "대표 위치와 현재 위치가 달라요",
                        "지금 위치가 ${cur.name} 기준 주소에서 ${Near.km(m)} 떨어져 있어요.\n1km 안에 다른 대표지역도 없어요. ${Spots.OUTSIDE}(으)로 바꿀까요?",
                        "바꾸기", "그대로", onYes = {
                            c.here = ""
                            ConfigStore.save(this)
                            Toast.makeText(this, "내 위치: ${c.hereLabel()}", Toast.LENGTH_SHORT).show()
                        })
                }
            }
        }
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
