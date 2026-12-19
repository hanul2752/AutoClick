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
        /** 바로콜이 누른 직후 이 시간(ms) 안에 오는 클릭 알림은 바로콜 자신의 누름으로 본다. */
        private const val OWN_TAP_MS = 700L
        var instance: CallService? = null
            private set

        private val listeners = mutableSetOf<() -> Unit>()
        fun addListener(l: () -> Unit) { listeners += l }
        fun removeListener(l: () -> Unit) { listeners -= l }
    }

    private var controller: Controller? = null
    private var engine: Engine? = null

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
        // 판정 자료를 뒤에서 미리 읽어 둔다 (첫 콜이 늦지 않게).
        // (낮은 우선순위로 두면 늦게 끝나 시작 직후 첫 판정이 자료 읽기를 기다렸다. 보통 우선순위로.)
        Thread({ runCatching { Judge.warm(applicationContext) } }, "barocall-warm").apply { isDaemon = true }.start()
        getSystemService(android.hardware.display.DisplayManager::class.java).registerDisplayListener(displayListener, main)
        // 메뉴를 띄워 둔 채 바로콜이 다시 켜졌으면(앱 업데이트, 오류로 꺼짐, 휴대폰이 정리) 메뉴도 되살린다.
        // 예전엔 메뉴 없이 클릭만 지켜보다가, '운행 완료' 뒤 다시 시작하면 메뉴 없이 새로고침만 돌았다 (선우).
        if (prefs.controllerOn) {
            CallLog.add(this, "메뉴", "바로콜이 다시 켜짐 → 메뉴 되살림", "", "시작", "")
            ensureController()
        }
        changed()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 알림 처리 중 오류가 나도 서비스가 꺼지지 않게 (꺼지면 접근성을 다시 켤 때까지 콜을 못 잡음).
        try { handleEvent(event) } catch (t: Throwable) { CallLog.crash(this, "화면 알림 처리", t) }
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        // 바로콜이 누른 게 눌렸는지: 그 앱의 눌림·화면 바뀜 알림이면 눌린 것 (안 오면 Engine이 바로 다시 누름).
        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.takeIf { it != packageName }?.let { Press.seen(it, event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) }
        }
        when (event?.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                // 바로콜이 누른 게 아닌 클릭 = 사용자가 직접 누름: 새로고침 터치가 막 뜨는 상세의 '수락'에 맞지 않게 잠깐 미룬다 (선우 12-17).
                val pkg = event.packageName?.toString()
                if (pkg != null && pkg != packageName && android.os.SystemClock.uptimeMillis() - ownTapAt > OWN_TAP_MS && engine?.watches(pkg) == true) engine?.noteUserTouch()
                onClicked(event)
            }
            // 상단에 뜬 콜 알림: 찾는 중이면 눌러서 상세에서 판정한다.
            AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED -> {
                val pkg = event.packageName?.toString() ?: return
                if (pkg == packageName) return
                engine?.onNotification(pkg, event.parcelableData as? android.app.Notification, event.text.orEmpty().map { it.toString() })
            }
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
    /** 바로콜이 마지막으로 직접 누른 때 (이 직후의 클릭 알림은 바로콜 자신의 것). */
    @Volatile private var ownTapAt = 0L
    private var lastStartSeen = 0L

    /** 운행 중: 콜 앱에서 '운행 시작'을 누른 뒤 '운행 완료'를 누를 때까지. 이동안 새로고침을 멈추고 메뉴에 '운행 중'을 보인다. */
    var onTrip = false
        private set

    private fun setTrip(on: Boolean) {
        onTrip = on
        controller?.setTrip(on)
        changed()
    }

    /**
     * 콜 앱에서 누른 버튼을 본다.
     * '운행 시작': 찾는 중이면 멈추고(새로고침 그만) 메뉴에 '운행 중'.
     * '운행 완료': 찾기를 멈춘 대기 상태로 둔다. 다시 시작할지 묻는 창은 띄우지 않는다 (선우 12-12: 창 삭제).
     */
    private var lastAcceptSeen = 0L

    private fun onClicked(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        // 대리 콜 앱에서 누른 것만 (다른 앱의 '운행 시작'·'수락' 글자는 무시).
        if (pkg != prefs.callApp && !CallApps.isCallName(pkg) && engine?.watches(pkg) != true) return
        val words = clickWords(e)
        val now = android.os.SystemClock.uptimeMillis()
        when (TripButton.of(words)) {
            TripButton.START -> {
                if (now - lastStartSeen < 3000) return
                closeRestartAsk()
                lastStartSeen = now
                val was = running
                if (was) engine?.stop()
                stopWatch()
                CallLog.add(this, "운행", "'운행 시작' 누름 → " + (if (was) "새로고침 멈춤, " else "") + "운행 중", "", "화면", "")
                // 운행 시작 뒤에도 그 앱을 지켜본다: 운행이 끝나 카카오는 '콜 리스트', 티맵은 새로고침이 보이면 '운행 중'을 끈다 (선우 12-17).
                watchTrip(pkg, assigned = true)
            }
            TripButton.DONE -> {
                if (now - lastDoneAsk < 5000) return
                lastDoneAsk = now
                if (running) engine?.stop()
                stopWatch()
                setTrip(false)
                controller?.setRunning(false)
                CallLog.add(this, "운행", "'운행 완료' 누름 → 대기, 재시작 창", "", "화면", "")
                askRestart()
            }
            TripButton.ACCEPT -> {
                // 카카오든 티맵이든 한쪽에서 콜을 잡으면 바로 멈추고 ⏸ — 다른 앱 콜을 또 잡지 않게 (선우).
                if (now - lastAcceptSeen < 3000) return
                lastAcceptSeen = now
                val was = running
                if (was) engine?.stop()
                CallLog.add(this, "수락", "수락 누름 → " + (if (was) "찾기 멈춤, " else "") + "운행 중(⏸)", "", "화면", "")
                // 카카오든 티맵이든 어느 앱에서 수락해도 그 앱을 지켜본다: 배정되면 운행 중, 수락이 안 됐으면 콜 찾기를 다시 시작 (선우 12-17).
                if (watchPkg != pkg) watchTrip(pkg, assigned = false) else setTrip(true)
            }
            null -> Unit
        }
    }

    /** 누른 버튼의 글자: 이벤트 글자, 설명, 버튼과 그 안쪽 글자 (몇 단계까지). */
    private fun clickWords(e: AccessibilityEvent): List<String> {
        val out = mutableListOf<String>()
        e.text.orEmpty().forEach { out += it.toString() }
        e.contentDescription?.let { out += it.toString() }
        runCatching {
            fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
                if (n == null || depth > 2) return
                n.text?.let { out += it.toString() }
                n.contentDescription?.let { out += it.toString() }
                for (i in 0 until minOf(n.childCount, 8)) walk(n.getChild(i), depth + 1)
            }
            walk(e.source, 0)
        }
        return out
    }
    override fun onInterrupt() = Unit

    /** 회전·폴드: 화면 크기가 바뀌면 떠 있는 메뉴를 화면 안으로 다시 맞춘다 (아래로 숨지 않게). */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        main.removeCallbacks(screenCheck)
        main.postDelayed(screenCheck, 300)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    // 테스트 모드는 앱을 끄거나 메뉴를 닫아도 저절로 끄지 않는다 (선우 12-12): 메인 화면에서 바꾼 그대로 저장·유지.

    private fun shutdown() {
        main.removeCallbacks(screenCheck)
        runCatching { getSystemService(android.hardware.display.DisplayManager::class.java).unregisterDisplayListener(displayListener) }
        engine?.stop()
        engine = null
        controller?.dismiss()
        controller = null
        if (instance === this) instance = null
        changed()
    }

    fun changed() {
        listeners.toList().forEach { it() }
    }

    fun showController() {
        ensureController()
        changed()
    }

    /**
     * 메뉴가 꼭 화면에 떠 있게 한다. 메뉴를 닫았거나(✕·메뉴 닫기) 띄우기에 실패해 안 보이는 채로
     * 찾기가 돌면 멈출 길이 없어서, 시작할 때마다 이걸 부른다 (선우).
     */
    private fun ensureController() {
        val c = controller
        prefs.controllerOn = true
        // 떠 있으면 지금 화면 크기에 맞는 자리로 (화면 밖에 남지 않게).
        if (c != null && c.isVisible) { c.onScreenChanged(); return }
        c?.dismiss()
        controller = Controller(this).also { it.show(); it.setTrip(onTrip); if (running) it.setRunning(true) }
        val ok = controller?.isVisible == true
        if (c != null || !ok) CallLog.add(this, "메뉴", if (ok) "메뉴가 안 보여 다시 띄움" else "메뉴를 띄우지 못함", "", "시작", "")
    }

    /** 메뉴 크기·투명도를 바꿨을 때: 떠 있으면 다시 그린다. */
    fun reloadController() {
        val c = controller ?: return
        c.dismiss()
        controller = Controller(this).also { it.show(); it.setTrip(onTrip); if (running) it.setRunning(true) }
    }

    /** 플로팅 메뉴 위치 초기화: 저장한 위치를 모두 지우고, 떠 있으면 처음 자리로 다시 띄운다. */
    fun resetControllerPos() {
        prefs.clearControllerPos()
        reloadController()
    }

    /**
     * 메뉴를 닫는다. [quit]이면(플로팅 메뉴의 ✕) 앱을 끝낸 것처럼: 찾기·운행 지켜보기를 멈추고 앱 화면(최근 앱 목록 포함)을 닫는다.
     * 다음에 앱을 열면 로딩 화면이 다시 나온다 (선우 12-17). 접근성 서비스는 시스템이 유지하므로 프로세스는 남는다.
     */
    fun closeController(quit: Boolean = false) {
        prefs.controllerOn = false
        closeRestartAsk()
        engine?.stop()
        // 배정 화면이 아직 떠 있어도 다시 지켜보지 않게 (stopAll과 같음).
        if (quit) { stoppedOnAssigned = true; stopWatch(); if (onTrip) setTrip(false) }
        controller?.dismiss()
        controller = null
        if (quit) {
            resetSplash()
            runCatching { getSystemService(android.app.ActivityManager::class.java).appTasks.forEach { it.finishAndRemoveTask() } }
        }
        changed()
    }

    private val tapMark by lazy { TapMark(this) }
    private val prefs by lazy { Prefs.of(this) }
    private var refreshCount = 0

    fun startRun(target: String? = null) {
        if (running) return
        if (!Trial.canRun(this)) {
            Toast.makeText(this, "사용 기간이 없습니다. 바로콜 앱에서 코드를 받으십시오", Toast.LENGTH_LONG).show()
            return
        }
        closeRestartAsk()
        stoppedOnAssigned = false
        stopWatch()
        if (onTrip) setTrip(false)
        // 콜 앱을 열거나 '콜 리스트'를 대신 누르지 않는다: 콜 리스트는 사용자가 직접 들어간다 (선우 12-12).
        // 지금 화면에서 그대로 찾기 시작하고, 목록(새로고침)이 보이면 그 앱을 대상으로 잡는다.
        val words = Text.words(ConfigStore.get(this).refreshText)
        val now = runCatching { Snapshot.read(this) }.getOrNull()
        if (now != null) CallApps.mainPackage(now, words)?.let { if (prefs.callApp != it) prefs.callApp = it }
        val startTarget = target
        // 테스트 모드면 ▶ 누를 때 2초쯤 알림만 (버튼 없음, 찾기는 기다리지 않고 바로 시작 — 선우 12-12).
        // 글자는 '수동 수락 모드'만 (선우 12-12).
        ConfigStore.get(this).let { c ->
            if (c.practice || c.tmapPractice) Toast.makeText(this, "수동 수락 모드", Toast.LENGTH_SHORT).show()
        }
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
            onTap = { x, y -> ownTapAt = android.os.SystemClock.uptimeMillis(); tapMark.show(x, y) },
            startTarget = startTarget,
            onCallApp = { pkg -> if (prefs.callApp != pkg) prefs.callApp = pkg },
            onWatch = { pkg, assigned -> watchTrip(pkg, assigned) },
            onRefresh = { found -> if (found) refreshCount++; controller?.onRefresh(refreshCount, found) },
            covered = { x, y -> controller?.covers(x, y) == true },
        )
        refreshCount = 0
        engine = e
        // 메뉴 없이 찾기만 돌면 멈출 수 없다: 닫혀 있으면 다시 띄운다.
        ensureController()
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
    private val RESTART_ASK_DELAY_MS = 30_000L

    /**
     * 운행을 지켜본다. [assigned]면 배정 완료 화면을 이미 본 것.
     * 수락을 누르자마자 내비로 넘어가면 배정 화면을 못 볼 수 있어, 시간 제한은 길게 둔다 (운행이 길어도 끝나면 묻게).
     */
    private fun watchTrip(pkg: String?, assigned: Boolean) {
        // 콜을 잡은 순간부터 운행 완료까지 ⏸ (선우 규칙: 정지 ■는 사용자가 정지를 눌렀을 때만).
        if (!onTrip) setTrip(true)
        if (pkg == null) return
        watchPkg = pkg
        watchAssigned = assigned
        listSeen = 0
        watchUntil = android.os.SystemClock.uptimeMillis() + WATCH_MS
        main.removeCallbacks(watchTick)
        main.postDelayed(watchTick, watchGapMs())
    }

    /** 배정(도착알림) 화면을 아직 못 봤으면 1초마다, 본 뒤에는 3초마다 본다 (수락이 안 됐을 때 빨리 다시 찾으려고). */
    private fun watchGapMs() = if (watchAssigned) 3000L else 1000L

    /** 배정 화면을 못 본 채 콜 목록·대기 화면이 연달아 보인 횟수. */
    private var listSeen = 0

    private var lastAssignedCheck = 0L
    /** 동그라미로 완전히 멈춘 뒤: 배정 화면이 남아 있어도 다시 지켜보지 않음 (배정 화면이 사라지면 풀림). */
    private var stoppedOnAssigned = false

    /**
     * 바로콜이 멈춰 있을 때 콜 앱에 배정 완료 화면이 뜨면 (직접 수락했거나 다른 길로 수락) 운행을 지켜본다.
     * 그래야 운행이 끝났을 때 대기 상태로 돌려놓을 수 있다.
     */
    private fun noticeAssigned(pkg: String) {
        if (watchPkg != null || pkg != prefs.callApp) return
        val now = android.os.SystemClock.uptimeMillis()
        // '운행 완료'를 누른 직후 남은 배정 화면을 보고 다시 ⏸로 돌아가지 않게.
        if (lastDoneAsk != 0L && now - lastDoneAsk < 60_000) return
        if (now - lastAssignedCheck < 2000) return
        lastAssignedCheck = now
        val s = runCatching { Snapshot.read(this, pkg) }.getOrNull() ?: return
        val assigned = Engine.assigned(s)
        // 동그라미로 정지한 뒤에는 그 배정 화면이 사라질 때까지 다시 ⏸로 돌리지 않는다.
        if (!assigned) stoppedOnAssigned = false
        if (assigned && stoppedOnAssigned) return
        if (assigned) {
            CallLog.add(this, "배정", "배정 완료 화면 봄 → 운행 중(⏸)", "", "화면", "")
            watchTrip(pkg, assigned = true)
        }
    }

    private var tripPopup: TripPopup? = null

    /** 운행이 끝나고 30초 뒤에 '바로콜을 재시작 하시겠습니까?' 창을 띄운다 (선우 12-18). 재시작=▶, 취소=닫기만. */
    private fun askRestart() {
        if (tripPopup?.shown == true) return
        if (!ConfigStore.get(this).restartAskOn) return // 앱 동작에서 끄면 띄우지 않음
        main.removeCallbacks(restartAskTick)
        main.postDelayed(restartAskTick, RESTART_ASK_DELAY_MS)
    }

    // 3초 사이에 다시 시작했거나 운행이 또 시작됐으면 띄우지 않는다.
    private val restartAskTick = Runnable {
        if (running || onTrip || tripPopup?.shown == true || !ConfigStore.get(this).restartAskOn) return@Runnable
        tripPopup = TripPopup(this) { startRun() }.also { it.show() }
    }

    private fun closeRestartAsk() {
        main.removeCallbacks(restartAskTick)
        tripPopup?.dismiss(); tripPopup = null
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
                // '고객에게 도착알림' 화면이 처음 보이면 콜을 잡은 것으로 본다 (선우 4번).
                if (!watchAssigned) CallLog.add(this, "배정", "도착알림 화면 확인 → 콜 잡기 성공 (운행 중)", "", "화면", "")
                watchAssigned = true
                listSeen = 0
            } else if (Engine.listScreen(s, Text.words(ConfigStore.get(this).refreshText)) || Engine.waitScreen(s)) {
                // 운행이 끝나면 콜 대기 첫 화면(콜 리스트 버튼)이나 콜 목록으로 돌아온다.
                // 운행이 끝났거나 수락이 안 된 채 목록으로 돌아옴: 다시 시작할지 묻지 않고 대기 상태로 (선우 12-12: 창 삭제).
                val done = watchAssigned
                // 배정(도착알림) 화면 없이 목록으로 돌아왔다 = 수락 실패 (남이 먼저 잡음 등).
                // 화면이 넘어가는 중일 수 있어 연달아 두 번 보이면 실패로 보고 콜 찾기를 다시 시작한다 (선우 4번).
                if (!done && ++listSeen < 2) { main.postDelayed(watchTick, watchGapMs()); return }
                stopWatch()
                if (onTrip) setTrip(false)
                controller?.setRunning(false)
                if (done) {
                    CallLog.add(this, "운행", "콜 대기 화면으로 돌아옴 → 대기, 재시작 창", "", "화면", "")
                    askRestart()
                } else {
                    CallLog.add(this, "운행", "도착알림 화면 없이 콜 목록으로 돌아옴 → 수락 실패로 보고 콜 찾기를 다시 시작", "", "화면", "")
                    startRun()
                }
                return
            }
        }
        if (now > watchUntil) {
            CallLog.add(this, "운행", "${WATCH_MS / 3_600_000}시간 동안 콜 대기 화면으로 안 돌아와 지켜보기 끝 → 대기", "", "화면", "")
            stopWatch()
            // 지켜보기만 끝내고 '운행 중' 표시가 남지 않게 (선우 12-17).
            if (onTrip) setTrip(false)
            controller?.setRunning(false)
            return
        }
        main.postDelayed(watchTick, watchGapMs())
    }
    // endregion

    fun stopRun() {
        engine?.stop()
    }

    /**
     * 접힌 동그라미를 눌러 펼칠 때: 찾는 중이든 운행 중(⏸)이든 완전히 멈춘 정지 상태로 (선우 12-12).
     * ■ 누른 것과 같은 길 + 운행 중 표시·운행 지켜보기도 끈다.
     */
    fun stopAll() {
        closeRestartAsk()
        stoppedOnAssigned = true
        stopRun()
        stopWatch()
        if (onTrip) setTrip(false)
        controller?.setRunning(false)
    }

    fun toggleRun() = if (running) stopRun() else startRun()

    /** 잡았을 때 길게 두 번, 열어 뒀을 때 짧게 세 번 진동. */
    private fun buzz(grab: Boolean) {
        val v = getSystemService(Vibrator::class.java) ?: return
        val pattern = if (grab) longArrayOf(0, 400, 150, 400) else longArrayOf(0, 120, 100, 120, 100, 120)
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }
}
