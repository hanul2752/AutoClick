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
    /** 누른 자리 (화면 좌표). 동그라미 표시용. */
    private val onTap: (Float, Float) -> Unit = { _, _ -> },
    /** 누를 앱. 비우면 시작할 때 맨 앞 앱 (바꿔서 다시 시작할 때 이어 받음). */
    private val startTarget: String? = null,
    /** 수락했거나 배정 완료 화면을 봤을 때: 운행을 지켜보게 한다 ([assigned]: 배정 완료 화면을 봤는지). */
    private val onWatch: (pkg: String?, assigned: Boolean) -> Unit = { _, _ -> },
    /** 새로고침을 누를 때마다 (버튼을 찾았는지). 메뉴에 횟수 표시용. */
    private val onRefresh: (found: Boolean) -> Unit = {},
    /** 콜 앱을 찾았을 때 (다음에 열 수 있게 기억). */
    private val onCallApp: (String) -> Unit = {},
    /** 바로콜 메뉴가 그 자리를 덮고 있는지. */
    private val covered: (Float, Float) -> Boolean = { _, _ -> false },
) {
    private val handler = Handler(Looper.getMainLooper())
    private val ctx = service.applicationContext
    var running = false
        private set
    var target: String? = null
        private set
    /** 대상 앱이 정해졌는지 (새로고침을 그 앱에서 찾음). */
    private var locked = false

    private var nextRefreshAt = 0L
    /** 목록에서 콜을 누른 뒤 상세 화면을 기다리는 시간. */
    private var waitUntil = 0L
    /**
     * 보고 닫은(안 잡은) 콜은 5분 동안 다시 열지 않는다 (선우 12-12, 예전 90초).
     * 멈췄다 다시 시작하거나 다른 앱에 갔다 온 사이 바로콜이 새로 떠도 잊지 않게 저장한다 ([SeenCalls]).
     */
    private val rejected by lazy { SeenCalls(ctx) }
    /** 눌렀는데 상세를 못 알아본 콜: 멈출 때까지 다시 누르지 않는다 (선우 요청). */
    private val stuck = HashSet<String>()
    /** 팝업에서 이미 판정한 콜(같은 팝업을 계속 기록하지 않게). */
    private var lastPopupKey = ""
    /** 목록·팝업에서 마지막으로 연 콜 (상세에서 거리 채우기·다시 안 열기용). */
    private var opened: Call? = null
    private var openedAt = 0L
    /** 팝업에서 연 콜의 팝업 표식 (비었으면 목록에서 연 것이거나 글자를 못 읽은 팝업). */
    private var openedFromPopup = ""
    /** 상단 알림에서 연 콜인지. */
    private var openedFromNote = false
    /** 글자를 못 읽은 팝업을 상세에서 안 잡고 닫은 때. */
    private var lastPopupRejectAt = 0L
    /** 목록에서 이미 기록한 콜. */
    private val seen = HashSet<String>()
    /** 목록에서 연 콜의 목록 판정 (잡기였으면 상세에서 다시 판정하지 않는다). */
    private var openedJ: Judgement? = null
    /** 콜을 누른 뒤 상세 화면이 처음 보인 때 (시간 기록용, 0이면 아직). */
    private var detailSeenAt = 0L
    /** 상세를 못 알아본 것을 기록한 때의 [openedAt] (한 번만 기록). */
    private var missAt = 0L
    /** '확인'을 기다린다고 기록한 프로 단독배정 콜카드 (한 번만 기록). */
    private var confirmWaitKey = ""

    /** 누른 뒤 0.5초 때 화면 (상세를 못 알아봤을 때 기록용). [probeFor]는 그 누른 시각. */
    private var probe: Snapshot? = null
    private var probeFor = 0L

    /** 상세를 못 알아봤을 때 남길 화면 글자: 누른 뒤 0.5초 화면 + 지금 화면. 글자는 기록 쪽(뒤)에서 만든다. */
    private fun missDump(now: Snapshot): () -> String {
        val p = probe?.takeIf { probeFor == openedAt }
        return { (if (p != null) "[누른 뒤 0.5초]\n" + p.dump() + "\n[지금]\n" else "") + now.dump() }
    }
    /** 마지막으로 화면을 읽은 때 (화면 바뀜 알림이 너무 잦을 때 거르기). */
    private var lastLoopAt = 0L
    /** 이때까지는 화면 바뀜 알림으로 앞당기지 않는다 (닫기 뒤 화면이 자리 잡는 동안). */
    private var quietUntil = 0L
    /** 모든 앱 창을 마지막으로 읽은 때. 그 사이에는 콜 앱 창만 읽는다. */
    private var lastFullRead = 0L
    /** 콜 앱 창들 (대상 앱, 티맵, 팝업이 뜬 앱). */
    private val callPkgs = HashSet<String>()
    private val popupPkgs = HashSet<String>()

    /**
     * 화면 읽기 한 번. 안에서 오류가 나면(콜 앱 화면이 읽는 도중 바뀌는 등) 예전엔 앱 전체가 꺼져
     * 다시 켤 때까지 콜을 하나도 못 잡았다. 오류는 기록하고 다음 화면 읽기를 그대로 이어 간다.
     */
    private val tick: Runnable = Runnable {
        try {
            loop()
        } catch (t: Throwable) {
            CallLog.crash(ctx, "화면 읽기", t)
            if (running) later(SCAN_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        val first = callOnly(Snapshot.read(service))
        target = startTarget ?: refreshPackage(first, Text.words(ConfigStore.get(ctx).refreshText)) ?: first.packages.firstOrNull { CallApps.isCallApp(it, first) }
        nextRefreshAt = SystemClock.uptimeMillis() + refreshDelay()
        waitUntil = 0L
        // 보고 닫은 콜은 다시 시작해도 기억한다. 상세를 못 알아본 콜만 다시 시작하면 다시 누를 수 있게 푼다.
        stuck.clear()
        holdKey = ""
        cardKey = ""
        cardTapKey = ""
        cardMiss.clear()
        confirmWaitKey = ""
        locked = false
        lastPopupKey = ""
        seen.clear()
        openedJ = null
        detailSeenAt = 0L
        lastFullRead = 0L
        callPkgs.clear()
        popupPkgs.clear()
        tick.run()
    }

    fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(tick)
        onFinish()
    }

    /** 사용자가 콜 앱에서 직접 눌렀다: 상세가 뜨는 동안 새로고침을 누르지 않게 미룬다 ([REFRESH_GUARD_MS], 바로콜 자신의 누름과 같은 보호). */
    fun noteUserTouch() {
        if (running) lastCallActAt = SystemClock.uptimeMillis()
    }

    private fun refreshDelay(): Long {
        val cfg = ConfigStore.get(ctx)
        var d = cfg.refreshMs
        // 탐지 방지: 정한 간격 ~ 간격+1초 사이에서 무작위 (2초면 2~3초).
        d += Random.nextLong(0, 1001)
        return d.coerceAtLeast(500)
    }

    private fun later(ms: Long): Boolean = handler.postDelayed(tick, ms)


    /** 콜 앱 화면이 바뀌었을 때: 기다리지 않고 바로 다시 본다 (너무 잦으면 거름). */
    fun poke() {
        if (!running) return
        val now = SystemClock.uptimeMillis()
        if (now < quietUntil || now - lastLoopAt < POKE_GAP_MS) return
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    /** X로 지운 콜카드 (한 번만 누르게). */
    private var cardKey = ""
    /** 마지막으로 누른 콜카드와 그 때. */
    private var cardTapKey = ""
    /** 콜카드를 눌러 연 때 ([openedAt]과 같으면 지금 연 콜이 콜카드). */
    private var cardOpenedAt = 0L
    /** 콜카드마다 눌렀는데 상세가 안 뜬 횟수. 콜카드는 무조건 누른다: 안 떠도 막지 않고 다시 누른다 (선우 12-11). */
    private val cardMiss = HashMap<String, Int>()
    /** 상세를 열어 판정까지 하고 닫은 콜카드와 그 때 (남아 있으면 X로 지운다, 다시 열기 반복 막기). */
    private val cardDone by lazy { SeenCalls(ctx, "seen_cards") }
    /** 지금 상세가 뜰 때까지 누르고 있는 콜카드, 처음 누른 때, 그때의 [presses] (몇 번째 누름에 떴는지 기록용). */
    private var cardSeqKey = ""
    /** 지금 누르고 있는 것이 '콜카드'인지 '목록' 콜인지, 그리고 마지막으로 누른 때의 [openedAt]. */
    private var seqKind = ""
    private var seqFor = 0L
    /** 누른 뒤 창이 바뀐 화면을 한 번 더 읽은 때의 [openedAt]. */
    private var windowReadFor = 0L
    private var cardSeqAt = 0L
    private var cardSeqBase = 0
    /** 누르기 시작 때의 눌림 확인 표 번호 (몇 번째 누름이 실제로 눌렸는지 계산용). */
    private var cardSeqTok = 0
    /** 이번 콜카드 상세가 몇 번째 누름에 떴는지 (0이면 아직·콜카드 아님). 수락 기록 시간에도 쓴다. */
    private var cardSeqN = 0
    /** 콜을 연 누르기 횟수 (처음 누름 + 안 눌려서 바로 다시 누름 모두). */
    private var presses = 0

    /** 마지막으로 누른 상단 알림 콜 (같은 알림을 또 누르지 않게)과 그 때. */
    private var lastNoteKey = ""
    private var lastNoteAt = 0L
    /** 마지막으로 콜을 누르거나(목록·콜카드·팝업 확인·상단 알림) 상세를 닫은 때. 이 직후엔 새로고침을 누르지 않는다. */
    private var lastCallActAt = 0L
    /** 콜 줄·콜카드를 마지막으로 누른 때 (다시 누르기 간격 [OPEN_GAP_MS]). */
    private var openPressAt = 0L
    /** 팝업 '확인'·'넘기기'를 마지막으로 누른 때 (다시 누르기 간격 [RETRY_GAP_MS]). */
    private var popupPressAt = 0L
    /** 안 눌려서 다시 누른 때 ([retry]). 팝업도 이 뒤 0.3초는 다시 안 누름 (재시도 직후 화면 읽기가 또 누르지 않게). */
    private var retryAt = 0L

    /**
     * 상단에 뜬 콜 알림: 콜 앱이 올린 알림이고 콜처럼 보이면(금액·거리·'콜') 눌러서 상세 화면을 연다.
     * 그다음은 상세 화면 판정 그대로: 조건이 맞으면 수락, 안 맞으면 자동 닫기 시간(기본 3초) 보여 준 뒤 닫는다.
     * 상단 알림 창(시스템 화면)에서 그 알림을 찾으면 손가락처럼 누르고, 못 찾으면 알림의 열기 동작을 보낸다.
     */
    fun onNotification(pkg: String, n: android.app.Notification?, texts: List<String>) {
        if (!running) return
        val cfg = ConfigStore.get(ctx)
        // 카카오 콜 앱 알림은 대상 앱(새로고침으로 고른 앱)이 아니어도 본다.
        val callApp = pkg == target || (CallApps.isCallName(pkg) && "kakao" in pkg.lowercase()) || (cfg.refreshApps != "kakao" && "tmap" in pkg.lowercase())
        if (!callApp) return
        if (n != null && (n.flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0) return
        val ex = n?.extras
        val words = (texts + listOfNotNull(
            ex?.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
            ex?.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
            ex?.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT)?.toString(),
        )).map { Text.space(it).trim() }.filter { it.isNotEmpty() }.distinct()
        val all = words.joinToString(" ")
        if (all.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        val key = Text.norm(all)
        if (key == lastNoteKey && now - lastNoteAt < NOTE_AGAIN_MS) return
        lastNoteKey = key
        lastNoteAt = now
        // 금액·거리가 있는 알림만 콜로 본다. '리스트에 새로운 콜이 등록되었습니다'처럼 내용 없는 알림을 열면
        // 목록을 보던 중에 3초씩 기다리고 상세도 못 알아봐(12-11 기록 19:38~21:07 여러 번) 콜을 놓친다 → 열지 않고 목록을 바로 다시 본다.
        val looksCall = CallReader.price(words) != null || CallReader.km(all) != null
        if (!looksCall) {
            val news = Text.norm(all).contains("콜")
            CallLog.add(ctx, "알림", if (news) "상단 알림 (새 콜 소식, 콜 내용 없음) → 안 누르고 목록 다시 봄" else "상단 알림 (콜 아님) → 안 누름", all,
                "${CallApps.kind(pkg, Snapshot(emptyList(), setOf(pkg))).label} · 상단 알림", "")
            if (news) poke()
            return
        }
        Text.containsAny(all, Text.words(cfg.activeNever))?.let {
            CallLog.add(ctx, Verdict.SKIP.label, "상단 알림: 콜 제외 단어 '$it' → 안 누름", all, "상단 알림", "")
            return
        }
        // 이미 상세를 열었거나 기다리는 중이면 그 콜부터 끝낸다.
        if (now < waitUntil || (holdKey.isNotEmpty() && now - holdSeen < HOLD_GONE_MS)) {
            CallLog.add(ctx, "알림", "상단 알림 콜 (다른 콜을 보는 중이라 안 누름)", all, "상단 알림", "")
            return
        }
        val head = headsUp(words)
        val how = if (head != null) { tap(head, check = false); "알림 누름" } else {
            val ok = runCatching { n?.contentIntent?.send(); n?.contentIntent != null }.getOrDefault(false)
            if (ok) "알림 열기" else "열 수 없음"
        }
        if (how == "열 수 없음") {
            CallLog.add(ctx, "알림", "상단 알림 콜을 열 수 없음", all, "상단 알림", "")
            return
        }
        lastCallActAt = now
        opened = Call(CallReader.km(all), CallReader.minutes(words), CallReader.price(words), "", "", all)
        openedJ = null
        openedFromPopup = ""
        openedFromNote = true
        openedAt = now
        detailSeenAt = 0L
        waitUntil = now + WAIT_DETAIL_MS
        CallLog.add(ctx, Verdict.MAYBE.label, "상단 알림 콜 → $how, 상세에서 판정", all, "상단 알림", "")
        handler.removeCallbacks(tick)
        later(WAIT_POLL_MS)
    }

    /** 마지막으로 읽은 목록 콜과 그때 (스스로 뜬 상세에 없는 금액·거리 채우기용). */
    private var lastList: List<Call> = emptyList()
    private var lastListAt = 0L

    /** 상단 알림 창(시스템 화면)에서 그 알림 글자가 든 누를 수 있는 칸. */
    private fun headsUp(words: List<String>): Node? {
        val keys = words.map { Text.norm(it) }.filter { it.length >= 2 }
        if (keys.isEmpty()) return null
        val roots = runCatching { service.windows.mapNotNull { it.root }.filter { it.packageName?.toString() == "com.android.systemui" } }.getOrDefault(emptyList())
        for (root in roots) {
            val hit = find(root) { info -> info.isVisibleToUser && keys.any { k -> Text.norm(info.text?.toString().orEmpty()).let { it.isNotEmpty() && (it.contains(k) || k.contains(it)) } } }
                ?: continue
            val target = clickable(hit) ?: hit
            val r = android.graphics.Rect().also { target.getBoundsInScreen(it) }
            if (r.isEmpty) continue
            return Node("com.android.systemui", target, hit.text?.toString().orEmpty(), hit.text?.toString().orEmpty(), Box(r.left, r.top, r.right, r.bottom), true)
        }
        return null
    }

    private fun find(n: AccessibilityNodeInfo, depth: Int = 0, ok: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (depth > 30) return null
        if (ok(n)) return n
        for (i in 0 until n.childCount) {
            val c = runCatching { n.getChild(i) }.getOrNull() ?: continue
            find(c, depth + 1, ok)?.let { return it }
        }
        return null
    }

    /** 탈출모드에서 시내(칠한 칸)로 가는 콜을 수락했으면 탈출모드를 끈다. */
    private fun escapeDone(call: Call, cfg: Config) {
        if (!Judge.escapeOver(ctx, call.dest, cfg)) return
        ConfigStore.escapeEnd(ctx)
        CallLog.add(ctx, "탈출", "시내(칠한 칸) 콜 수락 → 탈출모드 끔, 설정 되돌림", call.describe(), "화면", "")
    }

    /** 대리 콜 앱(과 그 앱의 팝업 창)만 남긴 화면. */
    private fun callOnly(s: Snapshot): Snapshot {
        val keep = s.packages.filter { it == target || it in popupPkgs || CallApps.isCallApp(it, s) }.toSet()
        return if (keep.size == s.packages.size) s else Snapshot(s.nodes.filter { it.pkg in keep }, keep)
    }

    /** 콜카드가 화면 밖에서 들어오는 중이라고 처음 본 때 (0이면 아님). */
    private var arrivingSince = 0L

    /** 콜카드 같은 글자('출발'·'도착')가 보이는데 콜카드로 못 알아본 화면을 마지막으로 기록한 때. */
    private var unreadCardAt = 0L

    /**
     * 콜카드를 못 알아본 화면을 기록에 남긴다 (원인 확인용, 30초에 한 번). 누르기·판정은 바꾸지 않는다.
     * 12-12 22:04 기록: 다른 화면에서 콜카드를 못 잡았는데 기록에 아무것도 없어 원인을 볼 수 없었다.
     */
    private fun unreadCard(s: Snapshot, pkgs: List<String>, now: Long) {
        if (now - unreadCardAt < UNREAD_CARD_MS) return
        // 카카오만 (티맵 목록은 줄마다 '출발'·'도착'이 있을 수 있어 뺀다).
        for (pkg in pkgs) {
            if (CallApps.kind(pkg, s) != CallApps.Kind.KAKAO) continue
            val app = s.only(pkg)
            val texts = app.nodes.filter { !it.desc }.map { Text.norm(it.text) }
            if ("출발" !in texts || "도착" !in texts) continue
            unreadCardAt = now
            Shot.take(service, "콜카드못알아봄")
            CallLog.addLater(ctx, "콜카드⚠", "'출발'·'도착' 글자가 보이는데 콜카드로 못 알아봄 (아래 화면 글자 확인용)", "", appWhere(pkg, app, "콜카드?")) { app.dump() to "" }
            return
        }
    }

    /** '넘기기'는 보이는데 팝업으로 못 알아본 화면을 마지막으로 기록한 때. */
    private var unreadPopupAt = 0L

    /** 팝업(넘기기+확인)으로 못 알아본 화면을 기록에 남긴다 (30초에 한 번, 누르기·판정은 안 바꿈). 12-17 21:40 '단독배정 확인' 버튼 글자를 몰랐다. */
    private fun unreadPopup(s: Snapshot, pkgs: List<String>, now: Long) {
        if (now - unreadPopupAt < UNREAD_CARD_MS) return
        for (pkg in pkgs) {
            if (CallApps.kind(pkg, s) != CallApps.Kind.KAKAO) continue
            val app = s.only(pkg)
            if (app.button("넘기기") == null || Flow.okButton(app) != null) continue
            unreadPopupAt = now
            Shot.take(service, "팝업못알아봄")
            CallLog.addLater(ctx, "팝업⚠", "'넘기기' 버튼은 보이는데 확인 버튼 글자를 못 알아봄 (아래 화면 글자 확인용)", "", appWhere(pkg, app, "팝업?")) { app.dump() to "" }
            return
        }
    }

    /** 마지막으로 찍은 단독배정 창 글자 (바뀔 때마다 찍기). */
    private var soloSig = ""
    private var soloLogAt = 0L

    /**
     * 카카오 단독배정 창(첫 창·스크롤 중·확인 뒤 수락 창)이 보이는 동안 글자가 바뀔 때마다 화면을 찍는다 (선우 12-12:
     * 잠깐 떴다 사라져 직접 캡처할 수 없고, 접은 화면에선 도착지가 스크롤 아래라 어떤 모양인지 봐야 함).
     * 기록에는 화면에 안 보이는(스크롤 밖) 글자까지 남긴다 (1초에 한 번까지). 읽고 찍기만 하고 누르지 않는다.
     * 목록 화면(새로고침 보임)의 '프로 단독배정 적용중' 글자는 뺀다. 사진은 누르기·판정이 끝난 뒤 찍힌다.
     */
    private val SOLO_WORD = Regex("단독배정(?!권)")

    private fun soloShots(s: Snapshot, now: Long, refreshWords: List<String>) {
        for (pkg in s.packages) {
            if (!CallApps.isCallName(pkg) || "kakao" !in pkg.lowercase()) continue
            val app = s.only(pkg)
            val texts = app.nodes.filter { !it.desc && it.text.isNotEmpty() }.map { Text.norm(it.text) }
            // '단독배정권 21개'(콜 대기 메뉴)는 단독배정 창이 아님 (12-13 01:02 기록: 메뉴 화면을 단독배정 창으로 찍음).
            if (texts.none { SOLO_WORD.containsMatchIn(it) }) continue
            val detail = CallReader.acceptButton(app) != null
            // 카카오 홈 화면('콜 찾기 종료' 버튼)의 '프로 단독배정 적용중'·남은 시간은 단독배정 창이 아님 (12-17 기록: 초마다 사진·글자를 남겨 기록을 채움).
            if (!detail && texts.any { it.contains("콜찾기종료") }) continue
            if (!detail && refreshWords.any { w -> texts.any { it.contains(Text.norm(w)) } }) continue
            val sig = texts.joinToString("|")
            if (sig == soloSig) return
            soloSig = sig
            Shot.take(service, Shot.SOLO + if (detail) "수락창" else "창")
            if (now - soloLogAt >= 1000L) {
                soloLogAt = now
                val hidden = runCatching { Snapshot.dumpAll(service, pkg) }.getOrDefault("")
                CallLog.addLater(ctx, "단독배정창", if (detail) "단독배정 수락 창 (사진·안 보이는 글자 기록)" else "단독배정 창 (사진·안 보이는 글자 기록, 스크롤 중이면 여러 번)", "", appWhere(pkg, app, "단독배정 창")) {
                    app.dump() + "\n[안 보이는 글자 포함 전부]\n" + hidden to ""
                }
            }
            return
        }
    }

    /** 이 앱 창이 바뀌면 알려 달라는 것인지 (콜 앱만). 모르면(시작 직후) 전부. */
    fun watches(pkg: String): Boolean {
        if (callPkgs.isEmpty() || pkg in callPkgs || pkg in popupPkgs) return true
        // 카카오 콜 앱 창이 새로 떴으면(카카오 앱을 안 켜 둔 때 다른 앱 위에 뜨는 단독배정 창 등) 1초 기다리지 않고
        // 다음 화면 읽기에서 모든 창을 읽는다. 잠깐 떴다 다른 기사에게 배정되면 사라지는 창이라 바로 봐야 한다 (선우 12-12).
        if (CallApps.isCallName(pkg) && "kakao" in pkg.lowercase()) {
            lastFullRead = 0L
            return true
        }
        return false
    }

    private fun loop() {
        if (!running) return
        handler.removeCallbacks(tick)
        val now = SystemClock.uptimeMillis()
        lastLoopAt = now
        val cfg = ConfigStore.get(ctx)
        // 팝업은 다른 창으로 뜰 수 있어 가끔(1초마다)은 모든 앱 창을 읽고, 그 사이에는 콜 앱 창만 읽는다.
        // 목록·새로고침은 시작한 앱에서만 누른다.
        val full = !locked || callPkgs.isEmpty() || now - lastFullRead >= FULL_READ_MS
        val read = runCatching { if (full) Snapshot.read(service) else Snapshot.read(service, callPkgs + popupPkgs) }
            .getOrElse { Snapshot(emptyList(), emptySet()) }
        // 대리 콜 앱 화면만 본다 (선우): 같이 띄운 채팅·브라우저 등의 글자는 읽지도 누르지도 않는다.
        val raw = callOnly(read)
        // 콜카드가 옆에서 밀려 들어오는 중이면 새로고침을 잠깐 미룬다 (처음 본 때부터 [CARD_ARRIVE_MS]까지만).
        if (read.arriving) { if (arrivingSince == 0L) arrivingSince = now } else arrivingSince = 0L
        fixTarget(raw, Text.words(cfg.refreshText))
        // 누른 뒤 0.5초가 지나도 상세를 못 봤으면 그때 화면을 한 번 잡아 둔다 (못 알아봤을 때 원인 확인용).
        if (opened != null && detailSeenAt == 0L && probeFor != openedAt && now - openedAt >= PROBE_MS) {
            probe = raw
            probeFor = openedAt
        }
        if (full) {
            lastFullRead = now
            callPkgs.clear()
            target?.let { callPkgs += it }
            // 카카오 콜 앱은 대상 앱(새로고침으로 고른 앱)이 아니어도 늘 읽는다: 콜카드·목록은 새로고침과 상관없이 본다.
            callPkgs += raw.packages.filter { CallApps.isCallApp(it, raw) && CallApps.kind(it, raw) == CallApps.Kind.KAKAO }
            if (cfg.refreshApps != "kakao") callPkgs += raw.packages.filter { CallApps.isCallApp(it, raw) && CallApps.kind(it, raw) == CallApps.Kind.TMAP }
        }
        rejected.prune()
        soloShots(raw, now, Text.words(cfg.refreshText))
        // 배정 완료 화면('밀어서 고객에게 도착알림')이면 수락된 것: 멈춘다 (직접 수락한 경우도).
        if (assigned(raw.only(target))) {
            // 콜을 누르고 상세 화면을 못 본 채 배정 화면이 뜨면 (직접 더 빨리 눌렀거나 상세를 못 읽음) 시간도 남긴다.
            val missed = opened != null && detailSeenAt == 0L && now - openedAt < OPENED_MS
            val why = if (missed) "배정 완료 화면 (상세 화면을 못 보고 누름 후 ${sec(now - openedAt)}초) → 멈춤" else "배정 완료 화면 → 멈춤"
            val dump = if (missed) missDump(raw) else ({ "" })
            CallLog.addLater(ctx, "배정", why, opened?.takeIf { missed }?.describe() ?: "", "화면") { dump() to "" }
            onWatch(target, true)
            stop()
            return
        }

        // 티맵: 새로고침 앱에 티맵을 골랐을 때만 티맵 화면도 판단한다. 아니면 티맵 화면은 안 본다.
        val tmapPkgs = raw.packages.filter { it != target && CallApps.isCallApp(it, raw) && CallApps.kind(it, raw) == CallApps.Kind.TMAP }.toSet()
        val judgeTmap = cfg.refreshApps != "kakao"
        // 콜카드·목록을 볼 앱: 대상 앱과 화면에 있는 카카오 콜 앱(늘), 골랐으면 티맵.
        // 예전엔 대상 앱만 봐서, ▶를 티맵 화면에서 누르면 대상이 티맵으로 고정돼 카카오 콜카드·목록을 다시 시작할 때까지 안 봤다.
        val kakaoPkgs = raw.packages.filter { it !in tmapPkgs && CallApps.isCallApp(it, raw) && CallApps.kind(it, raw) == CallApps.Kind.KAKAO }
        val judgePkgs = (listOfNotNull(target) + kakaoPkgs + (if (judgeTmap) tmapPkgs else emptySet())).distinct()
        val whole = raw
        val s = if (judgeTmap || tmapPkgs.isEmpty()) raw else Snapshot(raw.nodes.filter { it.pkg !in tmapPkgs }, raw.packages - tmapPkgs)
        fun isTmap(pkg: String?) = pkg != null && CallApps.kind(pkg, whole) == CallApps.Kind.TMAP
        // 티맵을 판단하지 않을 때도 티맵 화면에 뜬 콜은 한 번씩 기록한다 (판단했다면 어땠는지까지). 누르지는 않는다.
        if (!judgeTmap && tmapPkgs.isNotEmpty()) noteTmap(raw, tmapPkgs, cfg, Text.words(cfg.refreshText))

        // 0) 귀가지원콜 (버튼: 'n 초 뒤 자동수락'·거절). 알아보기만 하고 아무것도 누르지 않는다 (선우 12-12: 수락 기능 삭제).
        // 콜카드로 잘못 보고 카드를 계속 누르지 않게 콜카드·목록보다 먼저 본다.
        val homeBtn = homeCallAccept(s)
        if (homeBtn != null) {
            // 알아봤는지 기록으로 알 수 있게 (선우 12-12): 새 귀가지원콜마다 한 번 콜 내용·화면 글자·판정(참고)·캡처를 남긴다.
            val call = CallReader.detail(s.only(homeBtn.pkg))
            if (call.key != homeKey || now - homeSeenAt > 3000) {
                homeKey = call.key
                val cfg0 = ConfigStore.get(ctx)
                CallLog.addLater(ctx, "귀가지원콜", "귀가지원콜 인식 → 아무것도 안 누름 (수락·거절은 직접)", call.describe(), appWhere(homeBtn.pkg, s, "귀가지원콜")) {
                    s.dump() to runCatching { (listOf("[참고] 일반 콜이었다면 판정:") + Judge.details(ctx, call, cfg0)).joinToString("\n") }.getOrDefault("")
                }
                Shot.take(service, "귀가지원콜")
            }
            homeSeenAt = now
            later(300)
            return
        }

        // 1) 상세 화면: 최종 결정 (카카오: 수락·닫기, 티맵: 콜수락·거절)
        val accept = Flow.accept(s)
        val tmap = isTmap(accept?.pkg)
        // 티맵 상세는 '닫기'·'콜 수락하기' (예전 모양은 '거절'·'콜수락').
        val close = Flow.close(s, accept, tmap)
        val dw = "상세"
        if (accept != null) {
            var call = CallReader.detail(if (tmap) s.only(accept.pkg) else s)
            // 방금 닫은 상세가 닫히는 중이면(아직 화면에 남음) 아무것도 안 하고 다음 화면을 읽는다.
            // '상세 뜸'으로도 세지 않는다: 12/12 15:09 기록에서 닫히는 상세를 콜카드 상세로 잘못 셌다.
            if (call.key == closedKey && now - closedAt < CLOSING_MS) {
                later(WAIT_POLL_MS)
                return
            }
            if (opened != null && detailSeenAt == 0L && now - openedAt < OPENED_MS) {
                detailSeenAt = now
                // 콜카드·목록 콜: 몇 번째 누름에 상세가 떴는지 남긴다 (선우 12-12: 한 번에 떠야 정상, 여러 번이면 고칠 것).
                if (seqFor == openedAt && cardSeqKey.isNotEmpty()) {
                    val n = presses - cardSeqBase
                    // 실제로 눌린(앱이 눌림·화면 바뀜으로 답한) 첫 누름이 몇 번째인지. 0이면 답이 없었음.
                    val hit = Press.check.firstConfirmed.let { if (it == 0) 0 else it - cardSeqTok }
                    cardSeqN = if (hit > 0) hit else n
                    // 손가락 터치는 '눌림' 알림이 안 와서 hit이 0이다. 1번 눌러 떴으면 정상 (12-17 기록: 22건 전부 1번인데 ⚠로 찍힘).
                    val once = hit == 0 && n == 1
                    val tag = if (hit == 1 || once) seqKind else "$seqKind⚠"
                    val got = if (hit > 0) "${hit}번째 누름에 눌림" else if (once) "1번째 누름에 상세 (손가락 터치)" else "눌림 답 없음"
                    CallLog.add(ctx, tag, "$seqKind 상세 뜸: $got, 처음 누른 뒤 ${sec(now - cardSeqAt)}초 (상세 뜰 때까지 누른 횟수 ${n}번)", opened?.describe().orEmpty(), appWhere(accept.pkg, s, seqKind), "")
                    if (seqKind == "콜카드") Shot.take(service, Shot.FLOW + "콜카드_상세")
                    cardSeqKey = ""
                }
            }
            // 상단 알림에서 연 콜은 알림에 도착지가 없을 수 있어 도착지가 같은지 안 본다 (거리만 가져온다).
            val src = opened?.takeIf { now - openedAt < OPENED_MS && (openedFromNote || CallReader.sameDest(it.dest, call.dest)) }
            if (call.startKm == null && src?.startKm != null) call = call.withStartKm(src.startKm)
            // 상세에 금액·운행 시간이 없으면(카카오 '도착지를 확인해주세요!' 창) 연 화면(목록·팝업·콜카드)에서 읽은 값을 쓴다. 알림 글자는 안 씀.
            if (src != null && !openedFromNote && (call.price == null || call.minutes == null)) call = CallReader.fill(call, src)
            // 바로콜이 연 콜이 아닌데(카카오가 스스로 띄운 단독배정 창) 금액·거리가 없으면, 방금 읽은 목록의 같은 콜 값으로 채운다.
            if (src == null && (call.price == null || call.startKm == null) && now - lastListAt < LIST_MEMORY_MS) {
                CallReader.match(call, lastList)?.let { call = CallReader.fill(call, it) }
            }
            // 목록에서 이미 '잡기'로 본 콜을 방금 눌러 연 것이면, 도착지가 같은지와 목록에 없던 글자만 보고 바로 수락한다.
            val listJ = openedJ
            if (src != null && listJ?.verdict == Verdict.GRAB && src.row != null && src.startKm != null && now - openedAt < FAST_MS) {
                val q = Judge.quick(ctx, src, call, cfg)
                if (q == null) {
                    if (cfg.practice || (tmap && cfg.tmapPractice)) {
                        val why = if (cfg.practice) "카카오 수동 수락" else "티맵 수동 수락"
                        hold(Judgement(Verdict.GRAB, listJ.reason + " (목록 판정 · $why: 수락 안 누름)"), call, s, close, now, accept.pkg, cfg.closeSec * 1000L)
                    } else {
                        click(accept)
                        val t = SystemClock.uptimeMillis()
                        record(Judgement(Verdict.GRAB, listJ.reason + " (목록 판정 · 도착지 같음) · " + timing(t)), call, s, dw, pkg = accept.pkg)
                        escapeDone(call, cfg)
                        onWatch(target, false)
                        stop()
                    }
                    return
                }
            }
            var j = Judge.judge(ctx, call, cfg, final = true)
            // 상세 지도 위 거리 글자는 못 읽을 때가 많다. 목록·팝업에서 거리를 못 가져왔으면 수락하지 않고 멈춘다.
            if (j.verdict == Verdict.GRAB && call.startKm == null) {
                j = Judgement(Verdict.OPEN, j.reason + " · 출발지 거리를 몰라 직접 판단")
            }
            when (j.verdict) {
                Verdict.GRAB -> if (cfg.practice || (tmap && cfg.tmapPractice)) {
                    // 수동 수락 모드: 수락은 안 누르고, 직접 수락할 시간을 준 뒤 닫고 계속 찾는다.
                    val why = if (cfg.practice) "카카오 수동 수락" else "티맵 수동 수락"
                    hold(Judgement(Verdict.GRAB, j.reason + " ($why: 수락 안 누름)"), call, s, close, now, accept.pkg, cfg.closeSec * 1000L)
                } else {
                    click(accept)
                    val t = SystemClock.uptimeMillis()
                    record(Judgement(j.verdict, j.reason + " · " + timing(t)), call, s, dw, pkg = accept.pkg)
                    escapeDone(call, cfg)
                    onWatch(target, false)
                    stop()
                }
                // 열기만(제휴·경유·군·읍·면·비선호)·직접 판단: 수락은 직접. 자동 닫기 시간 안에 수락하지 않으면 닫고 콜 대기로 돌아간다.
                Verdict.OPEN, Verdict.MAYBE -> hold(Judgement(Verdict.OPEN, j.reason), call, s, close, now, accept.pkg, cfg.closeSec * 1000L)
                // 안 맞는 콜: 바로 닫지 않고 자동 닫기 시간(설정, 기본 3초) 보여 준 뒤 닫는다.
                Verdict.SKIP -> hold(j, call, s, close, now, accept.pkg, cfg.closeSec * 1000L)
            }
            return
        }

        // 2) 팝업: '확인'을 누를지 1차 판정
        val buttons = Flow.popupButtons(s)
        if (buttons != null) {
            val (ok, pass) = buttons
            // 팝업 '확인'·'넘기기'도 다시 누르기는 0.3초 간격 (선우 12-12). 예전엔 팝업이 닫히는(상세가 뜨는) 동안 화면 읽기마다
            // (0.05초) 또 눌렀다: 12-13 01:35 기록(2.33.4)에서 '많이 눌린다'의 원인. 화면은 계속 읽는다.
            if (now - maxOf(popupPressAt, retryAt) < RETRY_GAP_MS) {
                later(WAIT_POLL_MS)
                return
            }
            // 팝업은 무조건 '확인'을 눌러 상세 화면에서 판정한다.
            // 다만 상세에서 안 잡고 닫은 바로 그 팝업이 다시 뜨면 '넘기기' (확인·닫기 반복 막기).
            val call = CallReader.popup(s)
            // (팝업은 카카오 모양: 확인·넘기기)
            val pk = popupKey(call)
            // 콜 제외 단어는 팝업 글자에서만 본다. 예전엔 화면 전체(뒤에 깔린 목록 포함)를 봐서, 목록에 '예약콜 리스트' 제목이나
            // '탁송' 줄이 보이면 모든 팝업을 '넘기기' 했다 (12-12 점검). 팝업 위쪽 글자는 상세에서 다시 본다 (상세 판정도 콜 제외 단어 확인).
            val never = CallReader.popupNever(call, cfg)
            val again = never != null || (pk.isNotEmpty() && (pk in rejected || pk in stuck)) || (call.dest.isNotEmpty() && rejected.seen(call)) || (pk.isEmpty() && now - lastPopupRejectAt < POPUP_AGAIN_MS)
            if (again) {
                val why = if (never != null) "콜 제외 단어 '$never' → 넘기기" else "상세에서 안 잡은 콜 → 넘기기"
                if (pk != lastPopupKey) record(Judgement(Verdict.SKIP, why), call, s, "팝업", notify = false, pkg = pass.pkg)
                lastPopupKey = pk
                popupPressAt = now
                tap(pass)
                later(WAIT_POLL_MS)
                return
            }
            // 팝업에서 읽은 금액·거리를 목록 기억에 같이 둔다: 이어 뜨는 '도착지를 확인해주세요!' 창에는 금액·거리가 없다 (12-17 21:41 기록).
            if (call.dest.isNotEmpty()) { lastList = listOf(call) + lastList; lastListAt = now }
            ok.pkg?.let { if (it != target) popupPkgs += it }
            val okAt = SystemClock.uptimeMillis()
            lastCallActAt = okAt
            popupPressAt = now
            tap(ok) { opening(okAt) }
            val first = pk != lastPopupKey
            lastPopupKey = pk
            opened = call
            openedJ = null
            openedFromPopup = pk
            openedFromNote = false
            openedAt = now
            detailSeenAt = 0L
            waitUntil = now + WAIT_DETAIL_MS
            later(WAIT_POLL_MS)
            if (first) record(Judgement(Verdict.MAYBE, "팝업은 확인 후 상세에서 판정"), call, s, "팝업 → 확인 누름", notify = false, pkg = ok.pkg)
            return
        }

        // 3) 목록
        if (now < waitUntil) {
            // 단독배정 콜카드 몸통을 누르고 기다리는 중에 '확인'이 보이면 기다리지 않고 바로 '확인'을 누른다.
            val confirmNow = cardOpenedAt == openedAt && cardTapKey.endsWith("|몸통") &&
                CallReader.card(s.only(opened?.row?.pkg ?: target))?.let { !it.waitConfirm && it.call.key + "|몸통" == cardTapKey } == true
            if (!confirmNow) {
                later(WAIT_POLL_MS)
                return
            }
            waitUntil = 0L
            missAt = openedAt
        }
        // 눌렀는데 상세 화면을 못 알아봤으면: 그때 화면 글자를 기록하고, 그 콜은 멈출 때까지 다시 누르지 않는다 (계속 열기 막기).
        val o = opened
        // 콜 줄·콜카드를 누른 뒤 [OPEN_GAP_MS] 안에는 같은 콜을 또 누르지 않는다 (선우 12-12 '0.3초'): 상세가 뜨는 데 0.1~0.5초 걸리는데
        // 그 사이 0.07초마다 또 눌러 앞 터치가 끊기거나 무시됐다 (12-13 01:02 기록: 7번 눌러 0.5초). 화면은 계속 읽는다(상세가 뜨면 바로 판정).
        if (o != null && detailSeenAt == 0L && now - openedAt < OPENED_MS && now - openPressAt < OPEN_GAP_MS) {
            later(WAIT_POLL_MS)
            return
        }
        if (o != null && detailSeenAt == 0L && now - openedAt < OPENED_MS && missAt != openedAt) {
            // 누른 뒤 콜 앱 창이 바뀌었으면(상세가 뜨는 중) 그 화면을 한 번 더 읽고 판단한다: 상세가 열리는 중에 또 눌러
            // 상세가 겹쳐 뜨거나 막 뜬 상세 화면을 누르지 않게. 일부러 기다리는 시간은 없다 (다음 화면 읽기 0.05초).
            if (Press.windowAt > openedAt && windowReadFor != openedAt) {
                windowReadFor = openedAt
                // 콜카드를 누른 뒤 새로 뜬 창('확인' 뒤 작은 창 등)을 한 번 찍는다 (선우 12-12).
                if (cardOpenedAt == openedAt) Shot.take(service, Shot.FLOW + "콜카드_뒤화면")
                later(WAIT_POLL_MS)
                return
            }
            missAt = openedAt
            // 콜카드는 상세(콜 수락 버튼 화면)가 뜰 때까지 0.3초 간격으로 계속 다시 누른다 (선우 12-12). 막지 않는다.
            // 기록은 처음 안 뜬 때만 화면 글자와 함께, 그 뒤로는 20번마다 (기록이 넘치지 않게).
            if (cardOpenedAt == openedAt) {
                val n = (cardMiss[o.key] ?: 0) + 1
                cardMiss[o.key] = n
                cardTapKey = ""
                if (n == 1) {
                    val dump = missDump(whole)
                    Shot.take(service, "콜카드_상세안뜸")
                    CallLog.addLater(ctx, "콜카드⚠", "콜카드를 눌렀지만 상세가 안 뜸 → 0.3초 뒤 다시 누름", o.describe(), appWhere(o.row?.pkg, whole, "콜카드")) { dump() to "" }
                } else if (n % 20 == 0) {
                    CallLog.add(ctx, "콜카드⚠", "콜카드 상세가 아직 안 뜸 (${n}번 안 뜸) → 계속 누름", o.describe(), appWhere(o.row?.pkg, whole, "콜카드"), "")
                }
            } else if (o.row != null && openedFromPopup.isEmpty() && !openedFromNote &&
                CallReader.list(whole.only(o.row.pkg), Text.words(cfg.refreshText)).any { it.key == o.key }) {
                // 목록 콜: 그 줄이 아직 그대로 보이면 상세가 뜰 때까지 0.3초 간격으로 다시 누른다 (아래 목록 판정에서 다시 누름, 선우 12-12).
                val n = (cardMiss[o.key] ?: 0) + 1
                cardMiss[o.key] = n
                if (n == 1) {
                    val dump = missDump(whole)
                    Shot.take(service, "목록_상세안뜸")
                    CallLog.addLater(ctx, "목록⚠", "목록 콜을 눌렀지만 상세가 안 뜸 → 0.3초 뒤 다시 누름", o.describe(), appWhere(o.row.pkg, whole, "목록")) { dump() to "" }
                } else if (n % 20 == 0) {
                    CallLog.add(ctx, "목록⚠", "목록 콜 상세가 아직 안 뜸 (${n}번 안 뜸) → 계속 누름", o.describe(), appWhere(o.row.pkg, whole, "목록"), "")
                }
            } else {
                // 줄이 사라졌는데 상세도 못 알아봄(다른 화면): 그 콜은 멈출 때까지 다시 안 누른다.
                stuck += o.key
                // 팝업에서 연 콜이면 팝업 쪽 키로도 막는다 (같은 팝업을 다시 '확인'하지 않고 넘기게).
                if (openedFromPopup.isNotEmpty()) stuck += openedFromPopup
                val pkg = o.row?.pkg
                val dump = missDump(whole)
                Shot.take(service, "상세못알아봄")
                CallLog.addLater(ctx, "확인", "눌렀지만 상세 화면을 못 알아봄 → 이 콜은 다시 안 누름 (아래 화면 글자 확인용)", o.describe(), appWhere(pkg, whole, "상세?")) {
                    dump() to ""
                }
            }
        }
        val refreshWords = Text.words(cfg.refreshText)
        // 3-1) 콜카드 (목록 위에 따로 뜨는 콜): 카드를 한 번 눌러 상세 화면을 열고, 상세에서 판정한다
        // (맞으면 수락, 안 맞으면 자동 닫기 시간 뒤 닫기). 상세를 닫은 뒤에도 카드가 남아 있으면 X로 지운다.
        val cardPkgs = judgePkgs
        var cardBox: Box? = null
        for (pkg in cardPkgs.ifEmpty { listOf<String?>(null) }) {
            val app = s.only(pkg)
            val card = CallReader.card(app) ?: continue
            cardBox = card.box
            val c = card.call
            val never = Text.containsAny(c.full, Text.words(cfg.activeNever))
            // 콜카드는 조건과 상관없이 무조건 눌러 상세에서 판정한다 (선우 12-11).
            // 안 누르는 것은 콜 제외 단어('탁송' 등)와, 이 콜카드를 이미 열어 상세에서 판정하고 닫은 경우(다시 열기 반복 막기)뿐.
            // 목록에서 안 잡은 콜·상세를 못 알아본 콜과 글자가 같아도 콜카드는 누른다.
            val done = cardDone.seen(c)
            if (never != null || done) {
                if (card.close != null && cardKey != c.key) {
                    cardKey = c.key
                    tap(card.close)
                    val why = if (never != null) "콜카드: 콜 제외 단어 '$never' → 안 누르고 X로 지움" else "상세에서 안 잡은 콜카드 → X로 지움"
                    CallLog.add(ctx, "콜카드", why, c.describe(), appWhere(pkg, app, "콜카드"), "")
                    later(WAIT_POLL_MS)
                    return
                }
                break
            }
            // 프로 단독배정 콜카드인데 '확인'이 안 보여도 기다리지 않고 카드 몸통을 누른다 (선우 12-11: 콜카드는 무조건 누름).
            // 12/12 03:13 기록: '확인' 없이 몸통만 있는 단독배정 카드를 4분 넘게 기다리기만 함. '확인'이 나중에 보이면 그때 '확인'을 바로 누른다.
            if (card.waitConfirm && confirmWaitKey != c.key) {
                confirmWaitKey = c.key
                CallLog.addLater(ctx, "콜카드", "프로 단독배정 콜카드: '확인' 버튼이 안 보임 → 카드 몸통 누름", c.describe(), appWhere(pkg, app, "콜카드")) { app.dump() to "" }
            }
            // 상세가 뜰 때까지 계속 누른다 (선우 12-12). '확인'이 있으면 '확인', 없으면 카드 가운데.
            cardTapKey = c.key + if (card.waitConfirm) "|몸통" else ""
            val firstPress = startSeq("콜카드", c.key, now)
            cardOpenedAt = now
            seqFor = now
            open(c.row!!, c)
            opened = c
            // 카드 글자로는 미리 잡기로 보지 않는다 (상세에서 다시 판정).
            openedJ = null
            openedFromPopup = ""
            openedFromNote = false
            openedAt = now
            detailSeenAt = 0L
            // 기다리지 않는다 (선우 12-12: 기다리는 것은 새로고침과 닫기 3초뿐). 다음 화면 읽기(0.05초)에서 상세가 안 보이고
            // 카드가 그대로면 0.3초 간격으로 다시 누른다. 상세(콜 수락 버튼)가 보이면 위 1)에서 먼저 처리하므로 상세 화면을 누르지 않는다.
            waitUntil = now
            later(WAIT_POLL_MS)
            // 기록은 처음 누를 때만 (다시 누르는 것은 상세가 뜰 때 '몇 번째 누름'으로 남긴다).
            // 콜카드를 처음 누를 때 화면 (뒤 정보가 '확인' 뒤 창에 가려지기 전, 선우 12-12).
            if (firstPress) Shot.take(service, Shot.FLOW + "콜카드_누름")
            if (firstPress) record(Judgement(Verdict.MAYBE, "콜카드는 눌러서 상세에서 판정"), c, app, "콜카드 → 누름", notify = false, pkg = pkg)
            return
        }
        val cb = cardBox
        if (cb == null) {
            cardKey = ""
            unreadCard(s, judgePkgs, now)
            unreadPopup(s, judgePkgs, now)
        }
        val cands = mutableListOf<Pair<Call, Judgement>>()
        val readList = mutableListOf<Call>()
        // 카카오(시작한 앱)와, 골랐으면 티맵 목록도 본다.
        val listPkgs = judgePkgs
        for (pkg in listPkgs.ifEmpty { listOf<String?>(null) }) {
            val app = s.only(pkg)
            val where = "목록"
            // 콜카드 안 글자는 목록 줄로 보지 않는다.
            val calls = CallReader.list(app, refreshWords).filter { c -> cb == null || c.row?.bounds?.let { cb.overlapsRows(it) } != true }
            val reservedTop = CallReader.reservedTop(app)
            readList += calls
            for (c in calls) {
                // 예약콜은 검토하지 않는다 (기록에만 한 번).
                if (CallReader.reserved(c, reservedTop)) {
                    if (seen.add(c.key)) CallLog.add(ctx, Verdict.SKIP.label, "예약콜 제외", c.describe(), appWhere(pkg, app, where))
                    continue
                }
                val j = Judge.judge(ctx, c, cfg, final = false)
                // 목록에서 처음 본 콜은 한 번씩 기록한다 (안 잡은 이유 확인용).
                if (j.verdict == Verdict.SKIP && seen.add(c.key)) record(j, c, app, where, notify = false, pkg = pkg)
                if (c.row != null && !rejected.seen(c) && c.key !in stuck && j.verdict != Verdict.SKIP) cands += c to j
            }
        }
        if (readList.isNotEmpty()) { lastList = readList; lastListAt = now }
        // 자동 수락 콜 먼저, 그 안에서 콜 우선순위(금액·거리)대로. 맨 앞이 비선호지역이면 선호도착지 콜 먼저.
        val best = Ranking.best(cands, cfg, ctx)
        if (best != null) {
            val (pick, pickJ) = best
            val firstPress = startSeq("목록", pick.key, now)
            seqFor = now
            // 먼저 누르고, 기록은 그다음 (기록이 누르기를 늦추지 않게).
            open(pick.row!!, pick)
            opened = pick
            openedJ = pickJ
            openedFromPopup = ""
            openedFromNote = false
            openedAt = now
            detailSeenAt = 0L
            // 상세가 없고 그 줄이 그대로면 0.3초 간격으로 다시 누른다 (선우 12-12).
            waitUntil = now
            later(WAIT_POLL_MS)
            if (firstPress) record(pickJ, pick, s.only(pick.row.pkg), "목록 → 누름" + Ranking.note(pick, cfg), notify = false)
            return
        }
        // 콜을 누르거나 상세를 닫은 직후에는 새로고침을 누르지 않는다 (미루기만, 기다리는 시간 아님).
        // 새로고침은 화면 자리를 손가락처럼 누르는데, 가로 화면에서 카카오 상세의 '수락'이 바로 그 자리에 뜬다.
        // 12/12 15:09 기록: 테스트 모드인데 상세를 닫고 콜카드를 누른 사이 새로고침 터치가 막 뜬 상세의 '수락'에 맞아 배정됨.
        if (refreshWords.isNotEmpty() && now >= nextRefreshAt && now - lastCallActAt >= REFRESH_GUARD_MS &&
            !(arrivingSince != 0L && now - arrivingSince < CARD_ARRIVE_MS)) {
            refresh(s, refreshWords, cfg)
            nextRefreshAt = now + refreshDelay()
        }
        later(SCAN_MS)
    }

    /**
     * 새로고침은 실제 손가락처럼 화면을 톡 누른다 (앱이 접근성 클릭을 무시할 수 있어서).
     * 콜 앱 설정에 따라 카카오만·티맵만·둘 다 (둘 다면 왼쪽 것을 누르고 0.2초 뒤 오른쪽 것).
     */
    private fun refresh(s: Snapshot, words: List<String>, cfg: Config) {
        val btns = CallApps.pick(s, words, cfg.refreshApps)
        btns.firstOrNull()?.let { tap(it, check = false) }
        // 둘째 앱 새로고침은 0.2초 뒤: 그 사이 콜을 눌렀거나 상세를 닫았으면 누르지 않는다 (상세 '수락' 자리에 맞지 않게).
        val act = lastCallActAt
        btns.drop(1).forEachIndexed { i, b -> handler.postDelayed({ if (running && lastCallActAt == act) tap(b, check = false) }, 200L * (i + 1)) }
        onRefresh(btns.isNotEmpty())
        if (btns.isEmpty()) noteHidden(s)
    }

    /** 새로고침 못 찾음을 마지막으로 기록한 때. */
    private var hiddenNoteAt = 0L
    private var hiddenSig = ""
    private var hiddenLoggedAt = 0L

    /**
     * 찾는 중인데 새로고침 버튼을 못 찾으면 이유를 기록에 남긴다 (선우 12-17, 후보 C): 시스템이 '안 보임'으로 준 글자·좌표, 화면 크기, 앱 창 좌표.
     * 기록만 하고 읽기·누르기는 바꾸지 않는다. 30초에 한 번만.
     */
    private fun noteHidden(s: Snapshot) {
        val now = SystemClock.uptimeMillis()
        if (hiddenNoteAt != 0L && now - hiddenNoteAt < HIDDEN_NOTE_MS) return
        hiddenNoteAt = now
        runCatching {
            val pkgs = s.packages.filter { CallApps.isCallApp(it, s) }
            if (pkgs.isEmpty()) return@runCatching // 콜 앱 화면이 아니면 남기지 않는다
            val keys = listOf("새로고침", "출발지", "도착지", "실제수익", "수락", "확인", "넘기기", "콜 대기", "정렬옵션")
            val hidden = pkgs.flatMap { pkg -> Snapshot.dumpAll(service, pkg).lines().filter { " (안 보임)" in it && keys.any { k -> k in it } } }
            // 같은 모양이 계속이면 5분에 한 번만 (기록이 이것으로 차지 않게).
            val sig = hidden.joinToString("|")
            if (sig == hiddenSig && now - hiddenLoggedAt < 300_000L) return@runCatching
            hiddenSig = sig
            hiddenLoggedAt = now
            val size = Screen.now(service)
            val wins = runCatching {
                service.windows.mapNotNull { w ->
                    val pkg = w.root?.packageName?.toString() ?: return@mapNotNull null
                    if (pkg !in pkgs) return@mapNotNull null
                    val r = android.graphics.Rect().also { w.getBoundsInScreen(it) }
                    "$pkg 창 @${r.left},${r.top},${r.right},${r.bottom}"
                }
            }.getOrDefault(emptyList())
            val why = "찾는 중인데 새로고침 버튼을 못 찾음 · 화면 ${size.x}x${size.y} · 안 보임으로 잡힌 글자 ${hidden.size}줄"
            CallLog.addLater(ctx, "화면", why, "", "화면") {
                ("[앱 창 좌표]\n" + wins.joinToString("\n") + "\n[안 보임 글자 (새로고침·출발지·도착지·실제수익·수락·확인·넘기기 등)]\n" + hidden.joinToString("\n")) to ""
            }
        }
    }

    /** 새로고침 글자가 있는 앱(콜 앱). 카카오와 티맵이 같이 있으면 카카오. */
    private fun refreshPackage(s: Snapshot, words: List<String>): String? =
        if (words.isEmpty()) null else CallApps.mainPackage(s, words)

    /** 시작할 때 다른 창(키보드·다른 앱)을 잡았으면, 새로고침이 보이는 앱으로 바꾼다. */
    private fun fixTarget(s: Snapshot, words: List<String>) {
        // 한 번 콜 앱에서 새로고침을 찾았으면 그 앱으로 고정 (다른 앱 버튼을 누르지 않게).
        if (locked || words.isEmpty()) return
        if (findRefresh(s.only(target), words) != null) { locked = true; target?.let(onCallApp); return }
        val pkg = refreshPackage(s, words) ?: return
        if (pkg == target) return
        CallLog.add(ctx, "대상", "대상 앱 바꿈: ${target ?: "없음"} → $pkg", "", "화면", "")
        target = pkg
        locked = true
        onCallApp(pkg)
    }

    /** 귀가지원콜을 마지막으로 본 때 (기다림 기록을 한 번만 남기게). */
    private var homeSeenAt = 0L
    /** 마지막으로 기록한 귀가지원콜 (같은 콜은 한 번만 기록·캡처). */
    private var homeKey = ""

    /** 귀가지원콜 화면의 '자동 수락' 버튼 ('거절'도 같이 보이고 '수락'만 있는 버튼은 없을 때). */
    private fun homeCallAccept(s: Snapshot): Node? = Flow.homeCallAccept(s)

    /** 상세 화면에서 직접 수락을 기다리는 콜과 그 끝 시각. */
    private var holdKey = ""
    private var holdUntil = 0L
    /** 마지막으로 그 상세 화면을 본 시각 (잠깐 다른 화면이었다 돌아오면 새로 센다). */
    private var holdSeen = 0L
    /** 열어 두기를 시작할 때의 [openedAt] (다른 콜을 열었는지 알아보기용). */
    private var holdFor = 0L
    /** 열어 두기를 시작한 상세의 콜 (다른 콜로 바뀌었는지 금액·도착지로 보기용). */
    private var holdCall: Call? = null
    /** 방금 닫은 상세 (닫히는 동안 아직 보여도 다시 열어 두기·기록하지 않게). 닫은 뒤 기다리지 않고 바로 화면을 다시 읽는다. */
    private var closedKey = ""
    private var closedAt = 0L

    /**
     * 수락은 직접: 처음 보면 기록·알림하고 [ms] 기다린다. 그 안에 수락하지 않으면(배정 화면이 안 뜨면) 닫는다.
     * 안 잡을 콜도 바로 닫지 않고 이렇게 잠깐 보여 준 뒤 닫는다.
     */
    private fun hold(j: Judgement, call: Call, s: Snapshot, close: Node?, now: Long, pkg: String?, ms: Long) {
        // 상세 화면을 계속 보고 있는 동안은 한 번만 센다 (글자를 다시 읽다 조금 달라져도).
        // 그 사이 다른 콜을 새로 열었으면(직접 닫고 바로 다음 콜) 새로 센다: 예전 콜 시간으로 바로 닫지 않게.
        // 사용자가 직접 닫고 1.5초 안에 다른 콜을 직접 열어도(바로콜이 연 것이 아니라 openedAt이 그대로) 다른 콜이면 새로 센다:
        // 예전엔 앞 콜의 남은 시간을 이어받아 3초가 안 돼 닫혔다 (12-12 점검, 선우: 누가 열었든 같게).
        val fresh = holdKey.isEmpty() || now - holdSeen > HOLD_GONE_MS || holdFor != openedAt || otherCall(holdCall, call)
        holdSeen = now
        if (fresh) {
            holdKey = call.key
            holdFor = openedAt
            holdCall = call
            // 바로콜이 연 게 아닌 상세(카카오가 스스로 띄운 단독배정 창, 직접 연 상세)는 뜬 순간 화면을 찍는다 (선우 12-12:
            // 잠깐 떴다 사라져 직접 캡처할 수 없음). 읽기만 하고 누르는 것은 바뀌지 않는다.
            if (!(opened != null && now - openedAt < OPENED_MS && detailSeenAt != 0L)) Shot.take(service, "스스로뜬상세")
            // 상세를 본 순간 '본 콜'로 남긴다: 닫기 전에 다른 앱으로 가거나 직접 닫아도 5분 동안 다시 안 연다.
            markSeen(call, now)
            holdUntil = now + ms
            record(j, call, s, "상세 → 사용자 ${ms / 1000}초 판단 후 닫음", pkg = pkg)
            later(300)
            return
        }
        if (now < holdUntil) {
            later(300)
            return
        }
        holdKey = ""
        if (j.verdict != Verdict.SKIP) CallLog.add(ctx, "닫음", "${ms / 1000}초 동안 수락 안 함 → 닫고 콜 대기", call.describe(), appWhere(pkg, s, "상세"), "")
        closeDetail(call, close, now)
    }

    /** 열어 두던 상세와 다른 콜인지: 금액·운행 시간이 다르거나 도착지가 다르면 (글자를 조금 다르게 읽은 것은 같은 콜로 본다). */
    private fun otherCall(a: Call?, b: Call): Boolean {
        if (a == null) return false
        if (a.price != null && b.price != null && a.price != b.price) return true
        if (a.minutes != null && b.minutes != null && a.minutes != b.minutes) return true
        val da = Text.norm(a.dest)
        val db = Text.norm(b.dest)
        if (da.length < 4 || db.length < 4) return false
        return !CallReader.sameDest(a.dest, b.dest) && !CallReader.sameDest(b.dest, a.dest)
    }

    /** 상세 화면을 닫고 목록으로. 방금 연 콜은 한동안 다시 열지 않는다. */
    /** 상세에서 본 콜(과 그 콜을 연 목록 줄·팝업)을 '본 콜'로 남긴다. */
    private fun markSeen(call: Call, now: Long) {
        rejected.add(call)
        if (now - openedAt < OPENED_MS) {
            opened?.let { rejected.add(it) }
            if (openedFromPopup.isNotEmpty()) rejected.add(openedFromPopup)
            if (cardOpenedAt == openedAt) opened?.let { cardDone.add(it) }
        }
    }

    private fun closeDetail(call: Call, close: Node?, now: Long) {
        rejected.add(call)
        // 콜카드로 연 콜이면 남은 카드는 다시 열지 않고 X로 지운다.
        // (자동 닫기 시간을 20초 넘게 두어도 같게: 시간 창 없이 본다.)
        if (cardOpenedAt == openedAt) opened?.let { cardDone.add(it) }
        // 방금 연 콜(목록 줄·팝업)은 도착지 글자가 달라도 다시 열지 않는다.
        if (now - openedAt < OPENED_MS) {
            opened?.let { rejected.add(it) }
            if (openedFromPopup.isNotEmpty()) rejected.add(openedFromPopup)
            else if (!openedFromNote && opened != null && opened?.row == null) lastPopupRejectAt = now
        }
        closedKey = call.key
        closedAt = now
        lastCallActAt = now
        if (close != null) click(close) else runCatching { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }
        waitUntil = 0L
        later(WAIT_POLL_MS)
    }

    /** 화면에 보이는 '새로고침' 글자 노드 (아이콘의 숨은 이름표·버튼 테두리는 빼고). */
    private fun findRefresh(app: Snapshot, words: List<String>): Node? = words.firstNotNullOfOrNull { w ->
        app.nodes.filter { !it.desc && Text.norm(it.text).contains(Text.norm(w)) }.maxByOrNull { it.bounds.top }
    }

    /** 기록의 '어디서' 앞에 콜 앱 이름: '카카오 · 상세', '티맵 · 목록'. */
    private fun appWhere(pkg: String?, s: Snapshot, where: String): String =
        pkg?.let { "${CallApps.kind(it, s).label} · $where" } ?: where

    /** 새로고침 앱이 '카카오만'일 때 티맵 화면의 콜: 판단 결과만 기록 (안 누름). */
    private fun noteTmap(raw: Snapshot, tmapPkgs: Set<String>, cfg: Config, refreshWords: List<String>) {
        val why = "티맵은 판단 안 함 (새로고침 앱: 카카오만) · 안 누름"
        for (pkg in tmapPkgs) {
            val app = raw.only(pkg)
            val accept = CallReader.tmapAccept(app)
            val calls = if (accept != null) listOf(CallReader.detail(app) to "상세") else CallReader.list(app, refreshWords).map { it to "목록" }
            for ((c, where) in calls) {
                if (c.dest.isBlank() && c.price == null) continue
                // 같은 출발·도착·금액이라도 거리·시간이 다르면 다른 콜로 본다.
                if (!seen.add("tmap:$where:" + c.key + "|" + c.startKm + "|" + c.minutes)) continue
                var j = Judge.judge(ctx, c, cfg, final = where == "상세")
                // 본 흐름과 같게: 상세에서 출발지 거리를 모르면 잡지 않고 직접 판단.
                if (where == "상세" && j.verdict == Verdict.GRAB && c.startKm == null) j = Judgement(Verdict.OPEN, j.reason + " · 출발지 거리를 몰라 직접 판단")
                record(Judgement(Verdict.SKIP, "$why · 판단했다면 ${j.verdict.label}: ${j.reason}"), c, app, where, notify = false, pkg = pkg)
            }
        }
    }

    /** 기록: 화면 글자와 조건 줄은 뒤에서 만든다 (누르기를 늦추지 않게). */
    private fun record(j: Judgement, call: Call, s: Snapshot, where: String, notify: Boolean = true, pkg: String? = call.row?.pkg) {
        val cfg = ConfigStore.get(ctx)
        CallLog.addLater(ctx, j.verdict.label, j.reason, call.describe(), appWhere(pkg, s, where)) {
            s.dump() to runCatching { Judge.details(ctx, call, cfg).joinToString("\n") }.getOrDefault("")
        }
        if (notify) onEvent(j.verdict, "${j.verdict.label}: ${j.reason}")
    }

    /** '누름→상세 0.4초, 수락까지 0.5초' (목록·팝업에서 누른 때부터). */
    /** 상세가 뜰 때까지 누르기 시작 (처음 누름이면 true): 몇 번째 누름에 떴는지 세기 시작한다. */
    private fun startSeq(kind: String, key: String, now: Long): Boolean {
        if (cardSeqKey == key && seqKind == kind) return false
        cardSeqKey = key
        seqKind = kind
        cardSeqAt = now
        cardSeqBase = presses
        cardSeqTok = Press.check.id
        cardSeqN = 0
        Press.check.mark()
        cardMiss.remove(key)
        return true
    }

    private fun timing(acceptAt: Long): String {
        // 콜카드는 처음 누른 때부터 잰다 (여러 번 눌렀으면 그 시간까지 포함).
        val card = seqFor == openedAt && cardSeqN > 0
        val from = if (card) cardSeqAt else openedAt
        if (opened == null || acceptAt - from > OPENED_MS) return "상세에서 바로 수락"
        val c = if (card) "$seqKind ${cardSeqN}번째 누름에 상세, " else ""
        val d = if (detailSeenAt > 0) "누름→상세 ${sec(detailSeenAt - from)}초, " else ""
        return c + d + "수락까지 ${sec(acceptAt - from)}초"
    }

    private fun sec(ms: Long) = "%.2f".format(ms / 1000.0)

    /**
     * 손가락 터치처럼: 버튼 안쪽 가운데 부근 한 점을 잠깐 누른다. 탐지 방지(항상)로 위치·누르는 시간을 조금씩 바꾼다.
     * [check]면 눌렸는지 확인하고 안 눌렸으면 바로 다시 누른다 ([watch]). 새로고침·상단 알림은 확인 안 함.
     */
    private fun tap(n: Node, check: Boolean = true, ok: () -> Boolean = { true }) {
        val viaNode = !gesture(n, n.bounds, jitter = true)
        if (check) watch(n, viaNode, 0, ok)
    }

    /** 버튼에 직접 누르고, 안 되면 손가락 터치. [check]면 눌렸는지 확인 ([watch]). */
    private fun click(n: Node, check: Boolean = true, ok: () -> Boolean = { true }) {
        onTap(n.bounds.centerX().toFloat(), n.bounds.centerY().toFloat())
        val viaNode = nodeClick(n) || !gesture(n, n.bounds, jitter = false)
        if (check) watch(n, viaNode, 0, ok)
    }

    /** 누를 수 있는 버튼(글자 노드면 그 부모)에 직접 누르기. 됐으면 true. */
    private fun nodeClick(n: Node): Boolean =
        runCatching { (clickable(n.info) ?: n.info)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true }.getOrDefault(false)

    /**
     * 손가락 터치를 보낸다. 보냈으면 true. 못 보냈거나(메뉴가 그 자리를 덮음 등) 터치가 취소되면 버튼에 직접 누른다 (그때는 false 또는 나중에 직접).
     */
    private fun gesture(n: Node, b: Box, jitter: Boolean): Boolean {
        // 글자 가운데 기준, 글자 크기의 ±30% 안에서 조금씩 벗어난다.
        val dx = if (jitter) (Random.nextDouble(-0.3, 0.3) * (b.right - b.left)).toFloat() else 0f
        val dy = if (jitter) (Random.nextDouble(-0.3, 0.3) * (b.bottom - b.top)).toFloat() else 0f
        val x = b.centerX() + dx
        val y = b.centerY() + dy
        if (jitter) onTap(x, y)
        if (covered(x, y)) { nodeClick(n); return false }
        val ms = if (jitter) Random.nextLong(60, GESTURE_MS + 1) else 40L
        val path = Path().apply { moveTo(x, y) }
        val sent = runCatching {
            service.dispatchGesture(
                GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build(),
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCancelled(g: GestureDescription?) { nodeClick(n) }
                },
                handler,
            )
        }.getOrDefault(false)
        if (!sent) { nodeClick(n); return false }
        return true
    }

    /** 노드와 그 아래 보이는 글자 전부 ([Snapshot] 읽을 때와 같은 방식). */
    private fun textOf(node: AccessibilityNodeInfo, depth: Int = 0): String {
        if (depth > 20 || !node.isVisibleToUser) return ""
        val shown = node.text?.toString()?.trim().orEmpty()
        val sb = StringBuilder(shown.ifEmpty { node.contentDescription?.toString()?.trim().orEmpty() }.replace(ICON_CHARS, ""))
        for (i in 0 until node.childCount) {
            val c = runCatching { node.getChild(i) }.getOrNull() ?: continue
            val t = textOf(c, depth + 1)
            if (t.isNotEmpty()) sb.append(' ').append(t)
        }
        return sb.toString()
    }

    /** 글자 노드면 누를 수 있는 부모까지 올라간다. */
    private fun clickable(info: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var cur = info
        repeat(5) {
            if (cur == null || cur!!.isClickable) return cur
            cur = cur!!.parent
        }
        return info
    }

    /**
     * 그 버튼이 아직 화면에 그대로 있으면 지금 자리, 없으면 null.
     * [same]이 있으면(콜 줄·콜카드) 그 칸이 아직 같은 콜인지 금액·도착지 글자로만 본다: 남은 시간·거리 같은 글자가 바뀌어도
     * 같은 콜이면 다시 누른다 (선우: 누르기는 절대 약해지면 안 됨). 목록이 바뀌어 같은 칸에 다른 콜이 들어왔을 때만 안 누른다.
     */
    private fun stillThere(n: Node, same: ((String) -> Boolean)? = null): Box? = runCatching {
        val info = n.info ?: return@runCatching null
        if (!info.refresh() || !info.isVisibleToUser) return@runCatching null
        if (same != null && !same(Text.norm(textOf(info)))) return@runCatching null
        val r = android.graphics.Rect().also { info.getBoundsInScreen(it) }
        Box(r.left, r.top, r.right, r.bottom).takeIf { !it.isEmpty }
    }.getOrNull()

    /**
     * 눌렸는지 확인하고 안 눌렸으면 다시 누른다. 예전엔 즉시(선우 12-11)였지만 12-12 선우가 0.3초 간격으로 바꿈 ([RETRY_GAP_MS]).
     * 누른 앱에서 '눌림'(클릭) 알림이나 화면 바뀜 알림이 오면 눌린 것 ([Press]). 일부러 기다리지 않고, 알림이 올 수 있는 가장 짧은 시간
     * (버튼 직접: [CONFIRM_MS], 손가락 터치: 손 떼는 시간 [GESTURE_MS] + [CONFIRM_MS]) 안에 안 오면 그 버튼이 아직 그대로 있을 때
     * 다른 방법(버튼 직접 ↔ 손가락 터치)으로 바로 다시 누른다. 최대 [RETRY_TIMES]번. 버튼이 없어졌거나 [ok]가 false면(이미 상세가 보임 등) 그만.
     */
    private fun watch(n: Node, viaNode: Boolean, tries: Int, ok: () -> Boolean, same: ((String) -> Boolean)? = null, minWait: Long = 0L) {
        val token = Press.check.start(n.pkg)
        // 다시 누르기는 모두 0.3초 간격 (선우 12-12: 너무 빨리 다시 눌러 누름 효과가 대여섯 개씩 겹쳐 보였다).
        val wait = maxOf(RETRY_GAP_MS, minWait, if (viaNode) CONFIRM_MS else GESTURE_MS + CONFIRM_MS)
        handler.postDelayed({ try { retry(n, viaNode, tries, ok, same, token, minWait) } catch (t: Throwable) { CallLog.crash(ctx, "다시 누르기", t) } }, wait)
    }

    /** [watch]가 잡은 시간 뒤: 눌림 답이 없으면 그 버튼이 그대로 있을 때 다른 방법으로 바로 다시 누른다 (예전과 같음). */
    private fun retry(n: Node, viaNode: Boolean, tries: Int, ok: () -> Boolean, same: ((String) -> Boolean)?, token: Int, minWait: Long = 0L) {
        if (!Press.check.missed(token)) return
        Press.check.clear()
        if (tries >= RETRY_TIMES || !ok()) return
        val box = stillThere(n, same) ?: return
        val next = if (viaNode) {
            !gesture(n, box, jitter = false)
        } else {
            nodeClick(n) || !gesture(n, box, jitter = false)
        }
        presses++
        retryAt = SystemClock.uptimeMillis()
        if (minWait > 0) openPressAt = retryAt
        CallLog.add(ctx, "다시", "'${n.all.take(20)}' 누른 뒤 반응 없음 → 0.3초 뒤 다시 누름 (${if (next) "버튼 직접" else "손가락 터치"}, ${tries + 2}번째)", "", "화면", "")
        watch(n, next, tries + 1, ok, same, minWait)
    }

    /**
     * 그 칸이 아직 같은 콜인지 (글자는 [Text.norm]한 것): 처음 누른 칸 글자에 금액이 있었으면 금액과 도착지가 그대로인지.
     * 칸에 금액이 없으면(단독배정 '확인' 버튼 등) 보지 않는다 (null).
     */
    private fun sameCall(n: Node, c: Call): ((String) -> Boolean)? {
        val price = c.price?.let { "%,d".format(it) } ?: return null
        if (!Text.norm(n.all).contains(price)) return null
        val dest = Text.norm(c.dest).removeSuffix("…")
        return { t -> t.contains(price) && (dest.isEmpty() || t.contains(dest)) }
    }

    /** 콜을 연 뒤 아직 상세가 안 보이는지 (다시 누를지). */
    private fun opening(at: Long) = running && detailSeenAt == 0L && waitUntil > 0L && SystemClock.uptimeMillis() - at < WAIT_DETAIL_MS

    /** 콜(목록 줄·콜카드·단독배정 '확인')을 연다: 상세가 안 보이는 동안만 다시 누른다. */
    private fun open(n: Node, call: Call) {
        val at = SystemClock.uptimeMillis()
        lastCallActAt = at
        onTap(n.bounds.centerX().toFloat(), n.bounds.centerY().toFloat())
        presses++
        // 손가락 터치 먼저 (선우 12-12): 기록 10번 중 7번은 버튼 직접 누르기를 카카오·티맵이 무시해 2번째(손가락 터치)에 상세가 떴다.
        // 터치를 못 보내거나 메뉴가 그 자리를 덮으면 gesture가 버튼 직접으로 누른다. 안 눌리면 바로 다른 방법으로 다시 누르는 것은 그대로.
        val viaNode = !gesture(n, n.bounds, jitter = false)
        openPressAt = at
        watch(n, viaNode, 0, { opening(at) }, sameCall(n, call), OPEN_GAP_MS)
    }

    companion object {
        private const val SCAN_MS = 250L
        /** 콜을 누르거나 상세를 닫은 뒤 새로고침을 누르지 않는 시간 (상세가 뜨거나 닫히는 중). */
        private const val REFRESH_GUARD_MS = 1500L
        /** 콜카드가 밀려 들어오는 동안 새로고침을 미루는 최대 시간 (영영 안 들어오는 숨은 글자에 막히지 않게). */
        private const val CARD_ARRIVE_MS = 1500L
        /** '새로고침 못 찾음' 기록은 이 시간(ms)에 한 번만. */
        private const val HIDDEN_NOTE_MS = 30_000L
        /** 콜카드를 못 알아본 화면 기록 간격. */
        private const val UNREAD_CARD_MS = 30_000L
        /** 콜을 누른 뒤 상세 화면을 기다리며 다시 보는 간격. */
        private const val WAIT_POLL_MS = 50L
        /** 닫기를 누른 상세가 닫히는 동안 (그 상세만 무시, 기다리는 시간 아님). */
        private const val CLOSING_MS = 1000L
        /** 화면 바뀜 알림으로 다시 볼 때 최소 간격. */
        private const val POKE_GAP_MS = 50L
        /** 모든 앱 창을 읽는 간격 (그 사이엔 콜 앱 창만). */
        private const val FULL_READ_MS = 1000L
        /** 목록에서 누른 뒤 이 안에 상세가 뜨면 목록 판정으로 바로 수락. */
        private const val FAST_MS = 5000L
        private const val WAIT_DETAIL_MS = 3000L
        private const val PROBE_MS = 500L
        private const val NAV_WORD = "콜 리스트"
        private const val OPENED_MS = 20_000L
        /** 목록 기억: 이보다 오래된 목록 값으로는 상세를 채우지 않는다. */
        private const val LIST_MEMORY_MS = 10_000L
        private const val POPUP_AGAIN_MS = 10_000L
        /** 누른 뒤 '눌림'·화면 바뀜 알림을 기다리는 시간: 접근성 알림은 0.05초씩 묶여 오므로(notificationTimeout 50) 그 두 배. */
        private const val CONFIRM_MS = 100L
        /** 다시 누르기 간격 (선우 12-12: 다시 눌러야 하는 모든 경우 0.3초). 첫 누름은 바로. */
        private const val RETRY_GAP_MS = 300L
        /** 콜 줄·콜카드: 화면 읽기에서 같은 콜을 다시 누를 때도 같은 간격. */
        private const val OPEN_GAP_MS = RETRY_GAP_MS
        /** 손가락 터치를 누르고 있는 가장 긴 시간 (이게 끝나야 앱이 눌림을 받는다). */
        private const val GESTURE_MS = 120L
        /** 안 눌렸을 때 다시 누르는 최대 횟수. */
        private const val RETRY_TIMES = 3
        /** 상세가 이만큼 안 보이면 열어 두기가 끝난 것 (직접 닫음 등). */
        private const val HOLD_GONE_MS = 1500L
        /** 같은 상단 알림을 다시 누르지 않는 시간. */
        private const val NOTE_AGAIN_MS = 30_000L
        /** 같은 콜카드를 다시 누르지 않는 시간 (상세가 안 떴을 때). */

        /** 배정 완료 화면: '밀어서 고객에게 도착알림'. */
        fun assigned(s: Snapshot) = Flow.assigned(s)

        /** 콜 대기 첫 화면: '콜 리스트' 버튼이 보이고 배정 화면은 아님 (운행이 끝나면 이 화면으로 돌아온다). */
        fun waitScreen(s: Snapshot) = !assigned(s) && s.nodes.any { Text.norm(it.text).contains(Text.norm(NAV_WORD)) }

        /** 콜 목록 화면: 새로고침 버튼이 보임. */
        fun listScreen(s: Snapshot, refreshWords: List<String>) =
            refreshWords.isNotEmpty() && refreshWords.any { w -> s.buttonContaining(w) != null || s.nodes.any { Text.norm(it.text) == Text.norm(w) } }

        /** 팝업 구별 표식: 팝업 안 글자 전부. */
        fun popupKey(c: Call) = Text.norm(c.full)
    }
}
