package com.hanul.autocall

/** 화면에 같이 띄운 콜 앱(카카오·티맵) 구별과 새로고침 버튼 고르기. */
object CallApps {
    enum class Kind(val label: String) { KAKAO("카카오"), TMAP("티맵") }

    /** 앱 이름(패키지)에 kakao·tmap이 있으면 그것, 없으면 화면 글자(티맵: 콜카드·오픈콜)로 본다. */
    fun kind(pkg: String, s: Snapshot): Kind {
        val p = pkg.lowercase()
        if ("kakao" in p) return Kind.KAKAO
        if ("tmap" in p) return Kind.TMAP
        val app = s.only(pkg)
        return if (app.nodes.any { val t = Text.norm(it.text); t.contains("콜카드") || t.contains("오픈콜") || t.contains("티맵") }) Kind.TMAP else Kind.KAKAO
    }

    /** 콜 앱이 아닌 게 분명한 앱 (같이 띄운 채팅·브라우저 등의 '새로고침' 글자를 누르지 않게). */
    private val NOT_CALL = listOf("anthropic", "claude", "chrome", "browser", "launcher", "systemui", "settings",
        "youtube", "naver", "google", "samsung.android", "sec.android", "kakao.talk", "messag")

    /**
     * 콜 앱(카카오·티맵 대리)인지: 앱 이름에 kakao(카카오톡 빼고)·tmap·driver가 있거나,
     * 그 밖의 앱은 화면에 콜 앱 글자('콜 리스트'·'콜카드'·'오픈콜'·'콜 찾기', 팝업 '넘기기'·'콜 수락' 버튼)가 있을 때만.
     */
    fun isCallApp(pkg: String, s: Snapshot): Boolean {
        if (isCallName(pkg)) return true
        val p = pkg.lowercase()
        if (NOT_CALL.any { it in p }) return false
        return s.only(pkg).nodes.any { n -> Text.norm(n.text).let { it.contains("콜리스트") || it.contains("콜카드") || it.contains("오픈콜") || it.contains("콜찾기") || it == "넘기기" || it == "콜수락" || it == "콜수락하기" } }
    }

    /** 앱 이름만으로 대리 콜 앱인지 (kakao(카카오톡 빼고)·tmap·driver). */
    fun isCallName(pkg: String): Boolean {
        val p = pkg.lowercase()
        return "kakao.talk" !in p && ("kakao" in p || "tmap" in p || "driver" in p)
    }

    /** 열어야 하는 앱 이름 (선우 12-19). 폰에 표시되는 이름이 이것과 같은 앱만 연다. */
    const val KAKAO_APP_NAME = "카카오 T 대리 기사용"

    /** 앱 이름 비교용: 띄어쓰기만 없앤다 (부분 일치는 쓰지 않음). */
    fun sameAppName(label: String, wanted: String = KAKAO_APP_NAME): Boolean =
        label.filterNot { it.isWhitespace() } == wanted.filterNot { it.isWhitespace() }

    /** 표시 이름이 정확히 '카카오 T 대리 기사용'인 앱의 실행 인텐트. 없으면 null (다른 앱은 절대 열지 않음). */
    fun kakaoLaunchIntent(pm: android.content.pm.PackageManager): android.content.Intent? {
        val main = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val hit = pm.queryIntentActivities(main, 0).filter { sameAppName(it.loadLabel(pm).toString()) }
        val pkg = hit.map { it.activityInfo.packageName }.distinct().singleOrNull() ?: return null
        return pm.getLaunchIntentForPackage(pkg)?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** 콜 앱마다 화면에 보이는 새로고침 글자 노드 (아이콘의 숨은 이름표는 빼고, 맨 아래 것). 콜 앱이 아닌 앱은 빼고. */
    fun refreshButtons(s: Snapshot, words: List<String>): Map<String, Node> {
        val out = LinkedHashMap<String, Node>()
        for (pkg in s.packages) {
            if (!isCallApp(pkg, s)) continue
            val app = s.only(pkg)
            words.firstNotNullOfOrNull { w ->
                app.nodes.filter { !it.desc && Text.norm(it.text).contains(Text.norm(w)) }.maxByOrNull { it.bounds.top }
            }?.let { out[pkg] = it }
        }
        return out
    }

    /**
     * 설정(카카오만·티맵만·둘 다)에 맞는 새로고침 버튼. 둘 다면 왼쪽부터.
     * 원하는 앱이 안 보이고 새로고침이 있는 앱이 하나뿐이면 그 앱을 누른다 (앱 구별을 잘못했을 때를 대비).
     */
    fun pick(s: Snapshot, words: List<String>, mode: String): List<Node> {
        val all = refreshButtons(s, words)
        if (all.isEmpty()) return emptyList()
        val byKind = all.entries.groupBy({ kind(it.key, s) }, { it.value })
        val want = when (mode) {
            "tmap" -> byKind[Kind.TMAP].orEmpty().take(1)
            "both" -> listOfNotNull(byKind[Kind.KAKAO]?.firstOrNull(), byKind[Kind.TMAP]?.firstOrNull()).sortedBy { it.bounds.left }
            else -> byKind[Kind.KAKAO].orEmpty().take(1)
        }
        return want.ifEmpty { if (all.size == 1) all.values.toList() else emptyList() }
    }

    /** 콜 판단을 할 앱: 새로고침이 보이는 카카오 앱이 먼저. */
    fun mainPackage(s: Snapshot, words: List<String>): String? {
        val all = refreshButtons(s, words)
        return all.keys.firstOrNull { kind(it, s) == Kind.KAKAO } ?: all.keys.firstOrNull()
    }
}
