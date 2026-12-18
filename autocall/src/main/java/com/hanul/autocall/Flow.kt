package com.hanul.autocall

/**
 * 화면 한 장을 보고 바로콜이 무엇을 할지 (어떤 화면인지, 무엇을 누를지).
 * [Engine.loop]와 같은 순서·같은 함수로 본다: 배정 → 귀가지원콜 → 상세 → 팝업 → 콜카드 → 목록.
 *
 * 실제 화면 기록을 다시 돌려 보는 검사(ReplayTest)가 이것을 쓴다. 예전에 콜을 놓친 화면을
 * 검사로 쌓아 두면, 다음에 고칠 때 그 화면을 다시 못 알아보게 되는 일을 배포 전에 CI가 잡는다.
 * 그래서 Engine이 화면을 알아보는 방법을 바꿀 때는 여기도 같이 바꾼다 (Engine도 여기 함수를 쓴다).
 */
object Flow {
    enum class Kind(val label: String) {
        ASSIGNED("배정"), HOME("귀가지원콜"), DETAIL("상세"), POPUP("팝업"), CARD("콜카드"), LIST("목록"), NONE("없음")
    }

    /**
     * [press]: 누를 것 (상세면 수락, 팝업이면 확인, 콜카드면 확인·카드, 목록이면 맨 위 콜 줄).
     * [close]: 상세의 닫기·거절, 팝업의 넘기기. [calls]: 목록에서 읽은 콜 (예약콜 뺌).
     */
    class Step(val kind: Kind, val press: Node? = null, val close: Node? = null, val call: Call? = null, val calls: List<Call> = emptyList())

    /** 배정 완료 화면: '밀어서 고객에게 도착알림'. */
    fun assigned(s: Snapshot) = s.nodes.any { Text.norm(it.text).contains("도착알림") }

    /**
     * 귀가지원콜 화면 알아보기: 자동 수락 버튼 ('거절'도 같이 보이고 '수락'만 있는 버튼은 없을 때). 이 버튼은 누르지 않는다.
     * 카카오 버튼 글자는 '자동 수락' 또는 숫자가 줄어드는 '5 초 뒤 자동수락' (12-12 23:56 기록: 이 글자를 못 알아봐
     * 콜카드로 보고 카드 몸통을 60번 넘게 누름 → 5초 뒤 카카오가 스스로 수락).
     */
    fun homeCallAccept(s: Snapshot): Node? {
        val b = s.button("자동 수락") ?: homeButton(s) ?: return null
        if (CallReader.acceptButton(s) != null) return null
        return b.takeIf { s.only(b.pkg).button("거절") != null }
    }

    private val HOME_AUTO = Regex("""^(\d+초뒤)?자동수락$""")

    /** '5 초 뒤 자동수락'처럼 남은 초가 붙은 버튼 (누를 수 있는 묶음 먼저, 없으면 글자). */
    private fun homeButton(s: Snapshot): Node? =
        s.nodes.filter { it.clickable && HOME_AUTO.matches(Text.norm(it.all)) }.maxByOrNull { it.bounds.top }
            ?: s.nodes.filter { !it.clickable && HOME_AUTO.matches(Text.norm(it.text)) }.maxByOrNull { it.bounds.top }

    /** 상세의 수락 버튼 (카카오 '수락'·'단독배정 수락', 티맵 '콜 수락하기'). 귀가지원콜 '자동수락'은 아님. */
    fun accept(s: Snapshot): Node? = CallReader.acceptButton(s) ?: CallReader.tmapAccept(s)

    /**
     * 상세의 닫기 버튼: 티맵은 그 앱의 '거절'·'닫기', 카카오는 '닫기'.
     * 카카오 프로 단독배정 상세(제휴콜 등)는 '닫기'가 없고 '넘기기'·'단독배정 수락'만 있다: '넘기기'로 닫는다.
     * (12-18 19:29 기록: 닫기가 없어 뒤로 가기만 보냈는데 창이 안 닫혀 시간이 끝날 때까지 4초마다 다시 3초 판단함)
     */
    fun close(s: Snapshot, accept: Node?, tmap: Boolean): Node? =
        if (tmap) s.only(accept?.pkg).let { if (booster(accept)) it.button("닫기") else it.button("거절") ?: it.button("닫기") } else s.button("닫기") ?: s.button("넘기기")

    /**
     * 티맵 부스터 콜 상세: 수락 버튼이 '부스터 콜 수락' (앞에 카운트다운 숫자가 붙을 수 있음, 선우 12-17 6번).
     * 부스터 콜은 '거절'이 진짜 거절이라 절대 누르지 않는다. '닫기'가 없으면 뒤로 가기로 닫는다 (Engine.closeDetail).
     * 일반 티맵 상세('거절'·'닫기')는 예전 그대로.
     */
    fun booster(accept: Node?): Boolean = accept != null && Text.norm(accept.all).contains("부스터")

    /** 팝업(넘기기·확인)의 두 버튼. 둘 다 보여야 팝업. */
    fun popupButtons(s: Snapshot): Pair<Node, Node>? {
        val ok = okButton(s) ?: return null
        val pass = s.button("넘기기") ?: return null
        return ok to pass
    }

    /** 팝업 확인 버튼: '확인', 또는 카카오 프로 단독배정 팝업의 '단독배정 확인' (12-17 21:40 기록: 못 알아봐 안 눌렀음). */
    fun okButton(s: Snapshot): Node? = s.button("확인", "단독배정 확인")

    /**
     * 화면 한 장에서 할 일. [target]은 대상 앱(배정 화면을 보는 앱), [pkgs]는 콜카드·목록을 볼 앱들
     * (비우면 화면 전체를 한 앱으로 본다). 티맵 판단 여부·본 콜 기억처럼 화면 밖 상태는 보지 않는다.
     */
    fun step(s: Snapshot, target: String?, pkgs: List<String>, refreshWords: List<String>): Step {
        if (assigned(s.only(target))) return Step(Kind.ASSIGNED)
        // 귀가지원콜: 알아보기만 하고 아무것도 안 누름 (선우 12-12).
        if (homeCallAccept(s) != null) return Step(Kind.HOME, call = CallReader.detail(s))
        val accept = accept(s)
        if (accept != null) {
            val tmap = CallApps.kind(accept.pkg, s) == CallApps.Kind.TMAP
            val call = CallReader.detail(if (tmap) s.only(accept.pkg) else s)
            return Step(Kind.DETAIL, accept, close(s, accept, tmap), call)
        }
        popupButtons(s)?.let { (ok, pass) -> return Step(Kind.POPUP, ok, pass, CallReader.popup(s)) }
        val apps = pkgs.ifEmpty { listOf<String?>(null) }
        var cardBox: Box? = null
        for (pkg in apps) {
            val card = CallReader.card(s.only(pkg)) ?: continue
            cardBox = card.box
            return Step(Kind.CARD, card.call.row, card.close, card.call)
        }
        val calls = apps.flatMap { pkg ->
            val app = s.only(pkg)
            val top = CallReader.reservedTop(app)
            CallReader.list(app, refreshWords)
                .filter { c -> cardBox == null || c.row?.bounds?.let { cardBox.overlapsRows(it) } != true }
                .filter { !CallReader.reserved(it, top) }
        }
        return if (calls.isEmpty()) Step(Kind.NONE) else Step(Kind.LIST, calls.first().row, null, calls.first(), calls)
    }
}
