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
        // 바로콜이 누른 게 눌렸는지: 그 앱의 눌림·화면 바뀜 알림이면 눌린 것 (안 오면 Engine이 바로 다시 누름).
        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.takeIf { it != packageName }?.let { Press.seen(it, event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) }
        }
        when (event?.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> onClicked(event)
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
     * '운행 완료': 바로콜을 다시 시작할지, 대기 모드로 둘지 묻는다.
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
                lastStartSeen = now
                val was = running
                if (was) engine?.stop()
                stopWatch()
                CallLog.add(this, "운행", "'운행 시작' 누름 → " + (if (was) "새로고침 멈춤, " else "") + "운행 중", "", "화면", "")
                setTrip(true)
            }
            TripButton.DONE -> {
                if (now - lastDoneAsk < 5000) return
                lastDoneAsk = now
                if (running) engine?.stop()
                stopWatch()
                setTrip(false)
                CallLog.add(this, "운행", "'운행 완료' 누름 → 다시 시작할지 물음", "", "화면", "")
                OverlayAsk.show(this, "운행 완료", "바로콜을 다시 시작하시겠습니까, 대기 모드로 두시겠습니까?\n다시 시작을 누르면 콜 리스트로 가서 찾습니다.",
                    "다시 시작", "대기 모드", onYes = { restartAfterTrip(pkg) })
            }
            TripButton.ACCEPT -> {
                // 카카오든 티맵이든 한쪽에서 콜을 잡으면 바로 멈추고 ⏸ — 다른 앱 콜을 또 잡지 않게 (선우).
                if (now - lastAcceptSeen < 3000) return
                lastAcceptSeen = now
                // 탈출모드: 직접 누른 수락도 시내(칠한 칸) 콜이면 탈출모드를 끄고 원래대로 (선우). 누른 순간의 상세 화면에서 도착지를 읽는다.
                val cfg = ConfigStore.get(this)
                if (cfg.escapeOn) runCatching { CallReader.detail(Snapshot.read(this, pkg)) }.getOrNull()?.let { call ->
                    if (Judge.escapeOver(this, call.dest, cfg)) {
                        ConfigStore.escapeEnd(this)
                        CallLog.add(this, "탈출", "시내(칠한 칸) 콜 직접 수락 → 탈출모드 끔, 설정 되돌림", call.describe(), "화면", "")
                    }
                }
                val was = running
                if (was) engine?.stop()
                CallLog.add(this, "수락", "수락 누름 → " + (if (was) "찾기 멈춤, " else "") + "운행 중(⏸)", "", "화면", "")
                if (watchPkg == null && pkg == prefs.callApp) watchTrip(pkg, assigned = false) else setTrip(true)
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

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    /** 앱을 완전히 끄면 테스트 모드·티맵테스트모드도 끈다 (다음엔 실전으로 시작). */
    private fun endTestModes() {
        val c = ConfigStore.get(this)
        if (!c.practice && !c.tmapPractice) return
        c.practice = false
        c.tmapPractice = false
        ConfigStore.save(this)
        CallLog.add(this, "종료", "앱을 꺼서 테스트 모드 꺼짐", "", "시작", "")
    }

    private fun shutdown() {
        main.removeCallbacks(screenCheck)
        endTestModes()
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
     * 찾기가 돌면 멈출 길이 없어서, 시작할 때마다 이걸 부른다 (운행 완료 뒤 '다시 시작' 등, 선우).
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

    fun closeController() {
        prefs.controllerOn = false
        engine?.stop()
        endTestModes()
        controller?.dismiss()
        controller = null
        changed()
    }

    private val tapMark by lazy { TapMark(this) }
    private val prefs by lazy { Prefs.of(this) }
    private var refreshCount = 0

    fun startRun(target: String? = null) {
        if (running) return
        stoppedOnAssigned = false
        stopWatch()
        if (onTrip) setTrip(false)
        // 운행이 끝나 다시 시작할 때: 지켜보던 콜 앱을 기억해 둔다 (첫 화면에서도 열고 들어갈 수 있게).
        if (target != null && prefs.callApp == null) prefs.callApp = target
        // 콜 목록 화면이 아니면 기억한 콜 앱을 열고, 엔진이 '콜 리스트'를 눌러 들어간다.
        val words = Text.words(ConfigStore.get(this).refreshText)
        val app = prefs.callApp
        val now = runCatching { Snapshot.read(this) }.getOrNull()
        fun showsRefresh(snap: Snapshot) = snap.nodes.any { n -> !n.desc && words.any { w -> Text.norm(n.text).contains(Text.norm(w)) } }
        // 카카오를 새로고침하는 설정(카카오만·둘 다)인데 카카오가 콜 대기 첫 화면이면, 옆의 티맵 목록과 상관없이 카카오로 들어간다.
        // (예전엔 화면 어디든 새로고침이 보이면 목록으로 보고 티맵을 대상으로 잡아, 카카오는 '콜 리스트'를 안 눌렀음)
        val mode = ConfigStore.get(this).refreshApps
        val kakao = if (mode != "tmap" && now != null && words.isNotEmpty())
            now.packages.firstOrNull { pkg ->
                "kakao" in pkg.lowercase() || (CallApps.kind(pkg, now) == CallApps.Kind.KAKAO &&
                    now.only(pkg).nodes.any { Text.norm(it.text).contains(Text.norm("콜 리스트")) })
            } else null
        val kakaoWaiting = kakao != null && !showsRefresh(now!!.only(kakao))
        // 목록 화면(새로고침 글자가 보임)이면 그대로 시작.
        val onList = !kakaoWaiting && (words.isEmpty() || now == null || showsRefresh(now))
        // 목록 화면이면 그 앱을 콜 앱으로 기억해 둔다 (다음에 다른 화면에서 시작할 때 열 수 있게).
        if (onList && now != null) {
            CallApps.mainPackage(now, words)?.let { if (prefs.callApp != it) prefs.callApp = it }
        }
        // 콜 앱이 이미 앞에 있으면(콜 대기 첫 화면 등) 열지 않고 '콜 리스트'만 눌러 들어간다.
        val appInFront = !onList && app != null && now != null && app in now.packages
        var nav = false
        var startTarget = target
        if (kakaoWaiting) {
            nav = true
            startTarget = kakao
            if (prefs.callApp != kakao) prefs.callApp = kakao
            CallLog.add(this, "이동", "카카오가 콜 대기 화면 → '콜 리스트' 눌러 들어감", "", "시작", "")
        } else if (appInFront) {
            nav = true
            startTarget = app
        } else if (!onList) {
            val launch = app?.let { packageManager.getLaunchIntentForPackage(it) }
            when {
                app == null -> {
                    CallLog.add(this, "이동", "콜 앱을 아직 몰라 열지 못함", "", "시작", "")
                    Toast.makeText(this, "콜 리스트 화면에서 한 번 시작해 주십시오 (그다음부터는 자동으로 콜 앱을 엽니다)", Toast.LENGTH_LONG).show()
                }
                launch == null -> {
                    CallLog.add(this, "이동", "콜 앱($app)을 여는 방법을 못 찾음", "", "시작", "")
                    Toast.makeText(this, "콜 앱을 열지 못했습니다", Toast.LENGTH_LONG).show()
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
                            Toast.makeText(this, "콜 앱을 열지 못했습니다", Toast.LENGTH_LONG).show()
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
                engine = null
                controller?.setRunning(false)
                changed()
            },
            onTap = { x, y -> tapMark.show(x, y) },
            startTarget = startTarget,
            navigate = nav,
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

    /**
     * 운행을 지켜본다. [assigned]면 배정 완료 화면을 이미 본 것.
     * 수락을 누르자마자 내비로 넘어가면 배정 화면을 못 볼 수 있어, 시간 제한은 길게 둔다 (운행이 길어도 끝나면 묻게).
     */
    private fun watchTrip(pkg: String?, assigned: Boolean) {
        // 콜을 잡은 순간부터 운행 완료까지 ⏸ (선우 규칙: 정지 ■는 사용자가 정지를 눌렀을 때만).
        if (!onTrip) setTrip(true)
        if (pkg == null || !ConfigStore.get(this).autoReturn) return
        watchPkg = pkg
        watchAssigned = assigned
        watchUntil = android.os.SystemClock.uptimeMillis() + WATCH_MS
        main.removeCallbacks(watchTick)
        main.postDelayed(watchTick, 3000)
    }

    private var lastAssignedCheck = 0L
    /** 동그라미로 완전히 멈춘 뒤: 배정 화면이 남아 있어도 다시 지켜보지 않음 (배정 화면이 사라지면 풀림). */
    private var stoppedOnAssigned = false

    /**
     * 바로콜이 멈춰 있을 때 콜 앱에 배정 완료 화면이 뜨면 (직접 수락했거나 다른 길로 수락) 운행을 지켜본다.
     * 그래야 운행이 끝났을 때 다시 시작할지 물을 수 있다.
     */
    private fun noticeAssigned(pkg: String) {
        if (watchPkg != null || pkg != prefs.callApp) return
        if (onTrip && !ConfigStore.get(this).autoReturn) return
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
                if (onTrip) setTrip(false)
                OverlayAsk.show(this,
                    if (done) "운행이 끝난 것 같습니다" else "콜 목록으로 돌아왔습니다",
                    if (done) "콜 대기 화면으로 돌아왔습니다. 바로콜을 다시 시작하시겠습니까?\n시작을 누르면 콜 리스트로 들어가서 찾습니다." else "배정 완료 화면이 안 보였습니다 (수락이 안 됐을 수 있습니다). 바로콜을 다시 시작하시겠습니까?",
                    "시작", "아니요", onYes = { restartAfterTrip(pkg) })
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

    /**
     * 운행이 끝나 '다시 시작'(시작)을 눌렀을 때: ⏸에서 바로 이어 가지 않고,
     * 사용자가 정지(■)를 누른 것과 같게 멈춘 뒤, ▶(시작)을 누른 것과 같게 새로 시작한다 (선우).
     */
    private fun restartAfterTrip(pkg: String) {
        CallLog.add(this, "운행", "다시 시작 → 정지 후 시작", "", "화면", "")
        // 1) 정지: ■ 누른 것과 같은 길 + 운행 중 표시 끄기, 메뉴가 떠 있게.
        stopRun()
        stopWatch()
        if (onTrip) setTrip(false)
        ensureController()
        controller?.setRunning(false)
        // 2) 시작: 메뉴가 정지 상태로 그려진 뒤 ▶ 누른 것과 같은 길로.
        main.postDelayed({ if (!running) startRun(target = pkg) }, 400)
    }

    fun stopRun() {
        engine?.stop()
    }

    /**
     * 접힌 동그라미를 눌러 펼칠 때: 찾는 중이든 운행 중(⏸)이든 완전히 멈춘 정지 상태로 (선우 12-12).
     * ■ 누른 것과 같은 길 + 운행 중 표시·운행 지켜보기도 끈다.
     */
    fun stopAll() {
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
