package com.hanul.autocall

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/** 화면 위치(픽셀). */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun centerX() = (left + right) / 2
    fun centerY() = (top + bottom) / 2
    fun height() = bottom - top
    val isEmpty get() = right <= left || bottom <= top
    fun contains(o: Box) = !isEmpty && left <= o.left && top <= o.top && right >= o.right && bottom >= o.bottom
    /** 위아래로 겹치는지 (가로는 안 봄). */
    fun overlapsRows(o: Box) = top < o.bottom && bottom > o.top
}

/** 아이콘 글꼴 글자(♥ 등)·깨진 글자는 지운다. */
internal val ICON_CHARS = Regex("[\\uE000-\\uF8FF\\uFFFD\\u2665\\u2764\\uFE0F]")

/** 화면의 노드 하나. text는 자기 글자, all은 자기와 아래 노드 글자 전부. info는 누를 때 쓴다(검사에서는 null). */
class Node(
    val pkg: String,
    val info: AccessibilityNodeInfo?,
    val text: String,
    val all: String,
    val bounds: Box,
    val clickable: Boolean,
    /** 몇 번째 창인지 (대화상자·팝업은 따로 창으로 뜨는 경우가 많다). */
    val window: Int = 0,
    /** 글자가 화면에 보이는 글자가 아니라 숨은 이름표(아이콘 설명)인지. */
    val desc: Boolean = false,
)

/** 지금 화면 한 장: 앱 창들의 노드. */
class Snapshot(val nodes: List<Node>, val packages: Set<String>, val arriving: Boolean = false) {
    /** 한 앱의 노드만. */
    fun only(pkg: String?): Snapshot = if (pkg == null) this else Snapshot(nodes.filter { it.pkg == pkg }, setOf(pkg))

    /** 글자가 정확히 같은 누를 수 있는 노드(버튼). 같은 게 여럿이면 아래쪽. */
    fun button(vararg words: String): Node? {
        val ws = words.map { Text.norm(it) }
        return nodes.filter { it.clickable && Text.norm(it.all) in ws }.maxByOrNull { it.bounds.top }
            ?: nodes.filter { !it.clickable && Text.norm(it.text) in ws }.maxByOrNull { it.bounds.top }
    }

    /** [n]과 같은 창의 노드만. 그 창 글자가 너무 적으면(같은 창에 다 있는 경우) 그대로. */
    fun sameWindow(n: Node?): Snapshot {
        if (n == null) return this
        val mine = nodes.filter { it.window == n.window }
        return if (mine.count { it.text.isNotEmpty() } >= 4 && mine.size < nodes.size) Snapshot(mine, packages) else this
    }

    /** 글자를 포함하는 누를 수 있는 노드(짧은 것). */
    fun buttonContaining(word: String): Node? {
        val w = Text.norm(word)
        if (w.isEmpty()) return null
        return nodes.filter { it.clickable && it.all.length <= 20 && Text.norm(it.all).contains(w) }.minByOrNull { it.all.length }
    }

    /** 기록용: 노드마다 한 줄 '글자 @왼,위,오른,아래' (누를 수 있으면 [누름], 묶음이면 ⟨묶음⟩ 안 글자). */
    fun dump(): String = nodes.joinToString("\n") { n ->
        val b = n.bounds
        val text = if (n.text.isNotEmpty()) n.text else "⟨묶음⟩ " + n.all
        (if (n.clickable) "[누름] " else "") + text.replace('\n', ' ') + " @${b.left},${b.top},${b.right},${b.bottom} #${n.window}"
    }

    companion object {
        /** 바로콜 자신·키보드·상태바를 뺀 창들을 읽는다. [onlyPackage]가 있으면 그 앱 창만. */
        fun read(service: AccessibilityService, onlyPackage: String? = null): Snapshot =
            read(service, onlyPackage?.let { setOf(it) })

        /** [only]에 든 앱 창만 읽는다 (null이면 전부). 콜 앱만 읽으면 다른 앱 글자를 훑는 시간이 준다. */
        fun read(service: AccessibilityService, only: Set<String>?): Snapshot {
            val out = mutableListOf<Node>()
            val pkgs = mutableSetOf<String>()
            for ((w, root) in ScreenText.roots(service).withIndex()) {
                val pkg = root.packageName?.toString() ?: continue
                if (only != null && pkg !in only) continue
                pkgs += pkg
                walk(pkg, root, out, w)
            }
            // 화면 폭은 지금 실제 폭으로 ([Screen.size]는 회전·폴드 펼침 직후 잠깐 예전 폭을 줄 수 있어, 그 사이
            // 넓어진 화면 오른쪽 글자(가로 화면의 콜카드·수락 버튼)를 '화면 밖'으로 버릴 수 있었다).
            val width = runCatching { Screen.now(service).x }.getOrDefault(0)
            return Snapshot(onScreen(out, width), pkgs, arriving(out, width))
        }

        /**
         * 콜카드가 옆에서 밀려 들어오는 중인지: 화면 밖에 카드 글자 '출발'·'도착'이 둘 다 있다 (선우 3번).
         * 이때는 아직 카드를 누를 수 없으니(화면 안에 들어와야 누름) 새로고침 터치만 잠깐 미룬다 ([Engine] CARD_ARRIVE_MS).
         */
        fun arriving(nodes: List<Node>, width: Int): Boolean {
            if (width <= 0) return false
            val off = nodes.filter { !it.desc && it.bounds.centerX() !in 0 until width }.map { Text.norm(it.text) }
            return "출발" in off && "도착" in off
        }

        /**
         * 화면 밖(가로 가운데가 화면 밖인) 글자는 뺀다. 카카오 콜카드가 옆에서 밀려 들어오는 중이면
         * 카드 글자가 화면 오른쪽 밖(x 1137~2256, 화면 폭 1080)에 잡히는데, 그때 누르면 상세가 안 뜬다 (12-11 22:41 기록).
         * 다 들어와 화면 안에 보일 때 누른다. [width]를 모르면(0) 그대로.
         */
        fun onScreen(nodes: List<Node>, width: Int): List<Node> =
            if (width <= 0) nodes else nodes.filter { it.bounds.centerX() in 0 until width }

        /**
         * 기록용: 그 앱 창의 글자 전부를 화면에 안 보이는(스크롤 밖) 것까지 한 줄씩 (안 보이면 '(안 보임)').
         * 판단·누르기에는 안 쓴다. 접은 폴드의 단독배정 창처럼 도착지가 스크롤 아래로 숨은 화면을 보기 위한 것.
         */
        fun dumpAll(service: AccessibilityService, pkg: String): String {
            val sb = StringBuilder()
            var lines = 0
            fun go(n: AccessibilityNodeInfo, depth: Int) {
                if (depth > 40 || lines >= 600) return
                val t = Text.space((n.text ?: n.contentDescription)?.toString().orEmpty()).replace('\n', ' ').trim()
                if (t.isNotEmpty()) {
                    val r = Rect().also { n.getBoundsInScreen(it) }
                    sb.append(if (n.isClickable) "[누름] " else "").append(t)
                        .append(" @${r.left},${r.top},${r.right},${r.bottom}")
                        .append(if (n.isVisibleToUser) "" else " (안 보임)").append(if (n.isScrollable) " (스크롤)" else "").append('\n')
                    lines++
                } else if (n.isScrollable) {
                    sb.append("⟨스크롤 칸⟩\n")
                }
                for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let { go(it, depth + 1) }
            }
            for (root in ScreenText.roots(service)) if (root.packageName?.toString() == pkg) go(root, 0)
            return sb.toString()
        }

        private fun walk(pkg: String, node: AccessibilityNodeInfo, out: MutableList<Node>, w: Int): String {
            if (!node.isVisibleToUser) return ""
            val shown = Text.space(node.text?.toString().orEmpty()).trim()
            val own = Text.space(shown.ifEmpty { node.contentDescription?.toString().orEmpty() })
                .replace('\n', ' ').replace(ICON_CHARS, "").trim()
            val sb = StringBuilder(own)
            for (i in 0 until node.childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                val t = walk(pkg, child, out, w)
                if (t.isNotEmpty()) sb.append(' ').append(t)
            }
            val all = sb.toString().trim()
            if (own.isNotEmpty() || (node.isClickable && all.isNotEmpty())) {
                val r = Rect()
                node.getBoundsInScreen(r)
                val b = Box(r.left, r.top, r.right, r.bottom)
                if (!b.isEmpty) out += Node(pkg, node, own, all, b, node.isClickable, w, desc = shown.isEmpty())
            }
            return all
        }
    }
}

/** 화면에서 읽은 콜 하나. 모르는 값은 null. */
class Call(
    val startKm: Double?,
    val minutes: Int?,
    val price: Int?,
    val start: String,
    val dest: String,
    /** 콜에 보이는 글자 전부 (제휴·경유 등 찾기용). */
    val full: String,
    /** 목록에서 누를 줄. */
    val row: Node? = null,
) {
    /**
     * 같은 콜인지 알아보는 표식: 출발지·도착지·금액·운행 시간(분)이 모두 같아야 같은 콜 (선우 12-12, 운행 시간 추가).
     * 출발지 거리는 내가 움직이면 바뀌어서 안 본다.
     */
    val key: String get() = Text.norm("$start|$dest|${price ?: ""}|${minutes ?: ""}")

    /** 금액을 뺀 표식 (본 콜 기억용: 금액은 따로 비교해 오르면 다시 연다). */
    val baseKey: String get() = Text.norm("$start|$dest|${minutes ?: ""}")

    /** 상세 화면에서 못 읽은 출발지 거리를 목록·팝업에서 읽은 값으로 채운다. */
    fun withStartKm(km: Double) = Call(km, minutes, price, start, dest, full, row)

    fun describe(): String {
        val parts = mutableListOf<String>()
        parts += "출발 ${startKm?.let { Text.km(it) + "km" } ?: "?"}"
        parts += "운행 ${minutes?.let { "${it}분" } ?: "?"}"
        parts += price?.let { "%,d원".format(it) } ?: "금액 ?"
        return parts.joinToString(" · ") + "\n도착: " + dest.ifEmpty { "?" }
    }
}

/** 콜 화면 읽기. 목록·상세·팝업 화면 모양에 맞춰 읽는다. */
object CallReader {
    /**
     * 상세의 수락 버튼 (선우 12-12: 이름은 바뀔 수 있으니 '수락'으로 끝나는 버튼이면 수락 버튼).
     * 예: 카카오 '수락', 프로 단독배정 '단독배정 수락'. '수락'만 있는 버튼이 있으면 그것(예전과 같음, 아래쪽).
     * 그 밖에는 '수락'으로 끝나는 짧은 버튼이 화면에 하나뿐일 때만 — 티맵 목록 줄마다 있는 '콜수락'은 여럿이라 아님.
     * '자동 수락'(귀가지원콜)은 따로 본다.
     */
    fun acceptButton(s: Snapshot): Node? {
        // 티맵은 글자만 있는 '수락'(나의 장점·운행 현황 화면의 수락 횟수 칸)을 버튼으로 보지 않는다 (12-18 기록: 상세로 오인).
        // 티맵 상세 수락은 아래 tmapAccept('콜 수락하기')가 본다. 카카오는 예전 그대로.
        val tmapPkgs = s.packages.filter { CallApps.kind(it, s) == CallApps.Kind.TMAP }.toSet()
        val cand = if (tmapPkgs.isEmpty()) s else Snapshot(s.nodes.filter { it.clickable || it.pkg !in tmapPkgs }, s.packages)
        cand.button("수락")?.let { return it }
        // 티맵 '콜수락'은 여기서 빼고 tmapAccept(하나뿐일 때만)로 본다: 카카오 상세와 티맵 목록이 함께 보여도 카카오 버튼을 고르게.
        // 티맵 부스터 콜 상세의 '(15) 부스터 콜 수락'은 카운트다운 숫자가 붙어 조금 길다 (선우 6번).
        fun ok(t: String) = Text.norm(t).let { (it.length in 3..10 || (it.contains("부스터") && it.length in 3..16)) && it.endsWith("수락") && !it.contains("자동") && it != "콜수락" }
        s.nodes.filter { it.clickable && ok(it.all) }.distinctBy { it.bounds }.singleOrNull()?.let { return it }
        return s.nodes.filter { !it.clickable && ok(it.text) }.distinctBy { it.bounds }.singleOrNull()
    }

    /** 거리: '1.2km' 또는 '850m'·'1,200m' (m는 km로 바꿔 쓴다). '11,2km'처럼 쉼표 뒤 1~2자리 + km는 쉼표 소수점. */
    private val KM = Regex("""((?<![\d,])\d+,\d{1,2}(?=\s*km(?![a-z]))|\d{1,3}(?:,\d{3})+|\d+(?:\.\d+)?)\s*(km|m)(?![a-z])""", RegexOption.IGNORE_CASE)
    private val DECIMAL_COMMA = Regex("""\d+,\d{1,2}""")
    private val PRICE = Regex("""(?<![\d.])(\d{1,3}(?:,\d{3})+)(?![\d,])""")
    /** 운행 시간: '24분', '1시간 20분', '1시간' (시간은 분으로 바꿔 계산). */
    private const val HM = """(?:(\d+)\s*시간\s*)?(?:(\d+)\s*분)?"""
    private val RIDE_MIN = Regex(HM + """\s*운행""")
    private val PIPE_MIN = Regex("""\|\s*(?:약\s*)?""" + HM + """(?!\s*후)""")
    /** '16분'·'1시간 5분'처럼 시간만 따로 있는 글자 (도보 시간은 제외). */
    private val ALONE_MIN = Regex("""^\s*(?:약\s*)?""" + HM + """\s*$""")

    /** 시간·분 묶음을 분으로 (둘 다 없으면 null). */
    private fun hm(m: MatchResult): Int? {
        val h = m.groupValues[1].toIntOrNull()
        val mi = m.groupValues[2].toIntOrNull()
        if (h == null && mi == null) return null
        return (h ?: 0) * 60 + (mi ?: 0)
    }

    private fun Regex.minutesIn(t: String): Int? = findAll(t).firstNotNullOfOrNull { hm(it) }
    /** 주소처럼 보이는 글자: 시·군·구 뒤에 이어지는 글자, 또는 동·읍·면·리로 끝나는 낱말, 또는 ○○로/길 번지. */
    private val ADDRESS = Regex("""[가-힣]+(시|군|구)\s*[가-힣]|[가-힣0-9]+(동|읍|면|리)(?![가-힣])|[가-힣0-9]+(로|길)\s*\d""")

    private fun isInfo(t: String) = KM.containsMatchIn(t) || PRICE.containsMatchIn(t) || t.contains('|') || t.contains("운행")

    /** 목록(잘린 도착지 포함)과 상세의 도착지가 같은 곳인지. */
    fun sameDest(listDest: String, detailDest: String): Boolean {
        val a = Text.norm(listDest).removeSuffix("…")
        val b = Text.norm(detailDest)
        if (a.length < 4 || b.isEmpty()) return false
        return b.contains(a) || a.contains(b)
    }

    fun isAddress(t: String) = !isInfo(t) && ADDRESS.containsMatchIn(t)

    fun km(t: String): Double? {
        val m = KM.find(t) ?: return null
        val num = m.groupValues[1]
        val v = (if (DECIMAL_COMMA.matches(num)) num.replace(",", ".") else num.replace(",", "")).toDoubleOrNull() ?: return null
        return if (m.groupValues[2].equals("m", ignoreCase = true)) v / 1000.0 else v
    }

    fun price(texts: List<String>): Int? =
        texts.flatMap { t -> PRICE.findAll(t).mapNotNull { it.groupValues[1].replace(",", "").toIntOrNull() }.toList() }.maxOrNull()

    fun minutes(texts: List<String>): Int? {
        texts.firstNotNullOfOrNull { RIDE_MIN.minutesIn(it) }?.let { return it }
        texts.firstNotNullOfOrNull { PIPE_MIN.minutesIn(it) }?.let { return it }
        return texts.filter { !it.contains("도보") }.firstNotNullOfOrNull { ALONE_MIN.minutesIn(it) }
    }

    /** '도보 1.1km'처럼 출발지까지 거리를 알려 주는 글자의 km. */
    private fun walkKm(texts: List<String>) = texts.firstOrNull { it.contains("도보") && KM.containsMatchIn(it) }?.let { km(it) }

    /**
     * 상세 화면('수락'이 있는 화면): '출발'·'도착' 이름표 오른쪽 글자를 읽는다.
     * 뒤에 깔린 목록 글자가 섞이지 않게 금액·제휴 등은 출발 이름표부터 수락 버튼 위까지만 본다.
     */
    fun detail(whole: Snapshot): Call {
        // 상세가 대화상자(따로 창)로 뜨면 그 창 글자만 본다.
        val s = whole.sameWindow(acceptButton(whole) ?: tmapAccept(whole))
        val texts = s.nodes.filter { it.text.isNotEmpty() }
        val startLabel = texts.filter { it.text == "출발" }.maxByOrNull { it.bounds.top }
        val destLabel = texts.filter { it.text == "도착" }.maxByOrNull { it.bounds.top }
        fun rightOf(l: Node?): String {
            if (l == null) return ""
            val cy = l.bounds.centerY()
            val h = l.bounds.height().coerceAtLeast(20)
            return texts.filter {
                it !== l && it.bounds.left >= l.bounds.right - 4 && kotlin.math.abs(it.bounds.centerY() - cy) < h * 1.2 &&
                    it.text != "♥" && !isInfo(it.text)
            }
                // 주소와 건물 이름이 두 칸(두 줄)으로 나뉘어 있으면 위→아래, 왼→오 순서로 이어 붙인다
                // ('충북 청주시 흥덕구 오송읍' + '오송역서한이다음노블리스아파트'). 한 칸만 고르면 건물 이름이 뽑혀 지역을 놓친다.
                .sortedWith(compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left })
                .map { it.text }.distinct().joinToString(" ")
        }
        val order = compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left }
        val all = texts.sortedWith(order).map { it.text }
        // 수락 버튼 위까지만 본다 ('수락', 티맵 '콜 수락하기' 모두).
        val acceptTop = (acceptButton(s) ?: tmapAccept(s))?.bounds?.top ?: Int.MAX_VALUE
        val sectionTop = (startLabel ?: destLabel)?.bounds?.top
        val section = if (sectionTop == null) all
        else texts.filter { it.bounds.top >= sectionTop - 4 && it.bounds.top < acceptTop }.sortedWith(order).map { it.text }
        var dest = rightOf(destLabel)
        if (dest.isEmpty()) dest = confirmDest(texts)
        if (dest.isEmpty()) dest = texts.filter { isAddress(it.text) }.maxByOrNull { it.bounds.top }?.text.orEmpty()
        return Call(
            startKm = walkKm(all) ?: section.firstNotNullOfOrNull { km(it) } ?: all.firstNotNullOfOrNull { km(it) },
            minutes = minutes(section) ?: minutes(all),
            price = price(section) ?: price(all),
            start = rightOf(startLabel),
            dest = dest,
            full = section.joinToString(" "),
        )
    }

    /**
     * 티맵 상세의 '콜수락' 버튼. 화면에 하나뿐일 때만 (목록 줄마다 콜수락이 있으면 상세가 아니다).
     */
    fun tmapAccept(s: Snapshot): Node? {
        // 버튼 이름: '콜수락' 또는 '콜 수락하기' (2.8.1 선우 화면).
        val ws = setOf(Text.norm("콜수락"), Text.norm("콜수락하기"))
        val btns = s.nodes.filter { it.clickable && Text.norm(it.all) in ws }
        val list = btns.ifEmpty { s.nodes.filter { !it.clickable && Text.norm(it.text) in ws } }
        return list.singleOrNull()
    }

    /**
     * 팝업('넘기기 / 확인'): 위에서 아래로 출발 → 도착 순서. 가장 아래 주소가 도착지.
     * '도보 ○km' 줄부터 확인 버튼까지만 본다(뒤에 깔린 목록 제외).
     */
    fun popup(whole: Snapshot): Call {
        val s = whole.sameWindow(Flow.okButton(whole))
        val ok = Flow.okButton(s)
        val all0 = s.nodes.filter { it.text.isNotEmpty() }.sortedWith(compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left })
        val walk0 = all0.lastOrNull { it.text.contains("도보") && KM.containsMatchIn(it.text) }
        // 도보 줄이 없어도 확인 아래에 주소와 금액이 있고 위에는 없으면 버튼이 위에 있는 팝업으로 본다.
        val onTop = ok != null && (if (walk0 != null) ok.bounds.bottom <= walk0.bounds.top else
            all0.any { it.bounds.top >= ok.bounds.bottom && isAddress(it.text) } && all0.any { it.bounds.top >= ok.bounds.bottom && PRICE.containsMatchIn(it.text) } &&
                all0.none { it.bounds.bottom <= ok.bounds.top && isAddress(it.text) })
        var texts = if (ok != null && onTop) {
            // 버튼(넘기기·확인)이 위에 있는 팝업 (12-12 22:04 기록): 버튼 아래가 콜 내용.
            // 예전엔 '확인' 위쪽만 봐서 아무것도 못 읽었고, 그러면 같은 팝업인지도 몰라 상세에서 안 잡은 뒤 10초 동안 모든 팝업을 넘겼다.
            all0.filter { it.bounds.top >= ok.bounds.bottom }
        } else {
            val bottom = ok?.bounds?.bottom ?: Int.MAX_VALUE
            all0.filter { it.bounds.top < bottom }.let { t ->
                val walk = t.lastOrNull { it.text.contains("도보") && KM.containsMatchIn(it.text) }
                if (walk != null) t.filter { it.bounds.top >= walk.bounds.top } else t
            }
        }
        texts = texts.filter { it.text != "넘기기" && it.text != "확인" && Text.norm(it.text) != "단독배정확인" }
        val all = texts.map { it.text }
        val addr = texts.filter { isAddress(it.text) }
        val destNode = addr.lastOrNull()
        val start = if (addr.size >= 2) addr.first().text else ""
        val dest = destNode?.let { d ->
            // 주소 다음 줄(건물 이름)까지 붙인다.
            val i = texts.indexOf(d)
            val next = texts.getOrNull(i + 1)?.text?.takeIf { !isInfo(it) && it != "넘기기" && it != "확인" && Text.norm(it) !in BADGES }
            listOfNotNull(d.text, next).joinToString(" ")
        }.orEmpty()
        return Call(walkKm(all) ?: all.firstNotNullOfOrNull { km(it) }, minutes(all), price(all), start, dest, all.joinToString(" "))
    }

    /**
     * 카카오 '도착지를 확인해주세요!' 창의 도착지: 제목 아래부터 운행 줄 전까지 이어 붙인다
     * ('충북 청주 청원구 오창읍' + '오창모아미래도와이드시티아파트'). 한 줄만 고르면 건물 이름만 남아 지역을 놓친다.
     */
    private fun confirmDest(texts: List<Node>): String {
        val title = texts.firstOrNull { Text.norm(it.text).contains("도착지를확인") } ?: return ""
        val below = texts.filter { it.bounds.top >= title.bounds.bottom }.sortedWith(compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left })
        return below.takeWhile { !isInfo(it.text) && !it.clickable && it.text != "닫기" }.map { it.text }.distinct().joinToString(" ")
    }

    /**
     * 상세와 같은 콜을 최근 읽은 목록에서 찾는다: 도착지가 같고, 운행 시간·금액은 양쪽에 다 있으면 같아야 함. 하나뿐일 때만.
     * 카카오가 스스로 띄우는 단독배정 창('도착지를 확인해주세요!', '콜 대기중')에는 금액·출발지 거리가 없어
     * 조건이 맞아도 자동 수락을 못 했다 (12-12 22:58·23:00·23:02 기록). 뒤 목록에 같은 콜이 있으면 그 값으로 채운다.
     */
    fun match(detail: Call, list: List<Call>): Call? {
        if (Text.norm(detail.dest).length < 4) return null
        return list.filter { c ->
            (sameDest(c.dest, detail.dest) || sameDest(detail.dest, c.dest)) &&
                (c.minutes == null || detail.minutes == null || c.minutes == detail.minutes) &&
                (c.price == null || detail.price == null || c.price == detail.price)
        }.distinctBy { it.key }.singleOrNull()
    }

    /** 주소 다음 줄이어도 건물 이름이 아닌 표시 글자. */
    private val BADGES = setOf("추천가", "추천", "실제수익", "제휴", "경유", "콜밭도착")

    /**
     * 상세에 없는 값(금액·운행 시간·출발지 거리·출발지)을 콜을 연 화면(목록·팝업·콜카드)에서 읽은 값으로 채운다.
     * 카카오 '도착지를 확인해주세요!' 상세에는 금액이 없어 늘 '금액을 못 읽음 → 직접 판단'이 되어 자동 수락을 못 했다 (12-12 22:04 기록).
     * 도착지가 같을 때만 (Engine이 확인). 상세에 있는 값은 그대로 둔다.
     */
    fun fill(detail: Call, from: Call): Call = Call(
        detail.startKm ?: from.startKm,
        detail.minutes ?: from.minutes,
        detail.price ?: from.price,
        detail.start.ifEmpty { from.start },
        detail.dest,
        detail.full,
        detail.row,
    )

    /** 팝업의 콜 제외 단어: 팝업에서 읽은 글자([popup]의 full, 뒤에 깔린 목록 제외)에서만 찾는다. */
    fun popupNever(c: Call, cfg: Config): String? = Text.containsAny(c.full, Text.words(cfg.activeNever))

    /** 콜카드: 콜 리스트 위쪽에 따로 뜨는 카드 (가깝거나 우선배차 콜). [close]는 카드를 지우는 X 버튼 (못 찾으면 null). */
    /** [waitConfirm]: '프로 단독배정' 콜카드인데 '확인' 버튼이 아직 안 보임 (카드를 눌러도 상세가 안 뜬다 · 선우 12-11). */
    class Card(val call: Call, val box: Box, val close: Node?, val waitConfirm: Boolean = false)

    /**
     * 콜카드 읽기: '출발'·'도착'·'요금' 이름표가 위에서 아래로 같은 열에 있는 카드.
     * 출발 줄에서 출발지와 거리, 도착 줄에서 도착지, 카드 안에서 운행 시간, 요금 줄에서 금액을 읽는다.
     * 상세 화면('수락' 버튼이 있는 화면)은 따로 본다.
     */
    fun card(s: Snapshot): Card? {
        val texts = s.nodes.filter { it.text.isNotEmpty() && !it.desc }
        val st = texts.filter { it.text == "출발" }
        val de = texts.filter { it.text == "도착" }
        // 금액 이름표: 일반 콜카드는 '요금', 프로 단독배정 콜카드는 '실제 수익' (12-11 22:41 기록).
        val pr = texts.filter { priceLabel(it.text) }
        for (a in st) {
            val b = de.filter { it.bounds.top > a.bounds.top && kotlin.math.abs(it.bounds.left - a.bounds.left) < 40 }.minByOrNull { it.bounds.top } ?: continue
            val c = pr.filter { it.bounds.top > b.bounds.top && kotlin.math.abs(it.bounds.left - a.bounds.left) < 40 }.minByOrNull { it.bounds.top } ?: continue
            // 카드 범위: 출발 줄 위부터 요금 줄 아래(배지 한 줄)까지, 가로는 화면 끝까지.
            // 줄 높이는 '출발' 이름표로 ('실제 수익'은 두 줄이라 높아서 카드 아래 목록까지 들어온다).
            val h = a.bounds.height().coerceAtLeast(20)
            val top = a.bounds.top - h
            val bottom = c.bounds.bottom + h * 2
            val inCard = texts.filter { it.bounds.top >= top && it.bounds.bottom <= bottom }
            fun row(l: Node, below: Int) = inCard.filter { it !== l && it.bounds.left >= l.bounds.right - 4 && it.bounds.top >= l.bounds.top - h / 2 && it.bounds.top < below }
                .sortedWith(compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left }).map { it.text }
            val startRow = row(a, b.bounds.top - 4)
            val destRow = row(b, c.bounds.top - 4)
            val priceRow = row(c, bottom)
            // 출발지와 거리가 한 칸에 붙어 있으면('오창읍 560m') 거리를 떼고 출발지로 쓴다.
            val start = startRow.firstOrNull { !isInfo(it) } ?: startRow.firstOrNull()?.let { KM.replace(it, "").trim() }.orEmpty()
            val dest = destRow.firstOrNull { !isInfo(it) && !it.contains("전화") }.orEmpty()
            val all = inCard.sortedWith(compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left }).map { it.text }
            val km = startRow.firstNotNullOfOrNull { km(it) }
            // 금액을 못 읽어도 콜카드로 본다: 콜카드는 무조건 눌러 상세에서 판정한다 (선우 12-11).
            val price = price(priceRow)
            val box = Box(0, top, Int.MAX_VALUE, bottom)
            // X 버튼: 카드 위쪽 오른편의 작은 누를 수 있는 칸 (글자 없음·'닫기'·'X').
            val close = s.nodes.filter { n ->
                n.clickable && n.bounds.top >= top && n.bounds.bottom <= b.bounds.bottom + h && n.bounds.left > a.bounds.right + 200 &&
                    (n.bounds.right - n.bounds.left) < 250 && Text.norm(n.all).let { it.isEmpty() || it == "닫기" || it == "x" || it == "X" || it == "✕" }
            }.maxByOrNull { it.bounds.right }
            // '확인' 버튼이 있는 콜카드는 그 버튼을, 없으면 카드 아무 곳(카드 칸)을 누른다.
            // '확인' 글자가 누를 수 있는 칸이 아니거나 '확인(15)'처럼 남은 시간이 붙어도 찾는다 (누를 때는 누를 수 있는 위 칸으로).
            val ok = s.nodes.filter { isConfirm(it) && it.bounds.top >= top && it.bounds.top <= bottom + h * 5 }
                .sortedWith(compareBy<Node> { if (it.clickable) 0 else 1 }.thenBy { it.bounds.top }).firstOrNull()
            val row = ok ?: s.nodes.filter { it.clickable && it.bounds.contains(b.bounds) && it.bounds.contains(c.bounds) }
                .minByOrNull { (it.bounds.right - it.bounds.left).toLong() * it.bounds.height() }
                // 누를 수 있는 카드 칸을 못 찾으면 카드 글자 범위의 가운데를 누른다 (선우 12-12: 확인 없으면 카드 가운데).
                ?: Node(b.pkg, b.info, b.text, b.text, Box(a.bounds.left, a.bounds.top, inCard.maxOf { it.bounds.right }, c.bounds.bottom), true, b.window)
            // 프로 단독배정 콜카드는 '확인'을 눌러야 상세가 뜬다. '확인'이 안 보이면 누르지 않고 기다린다.
            val waitConfirm = ok == null && all.any { Text.norm(it).contains("단독배정") }
            return Card(Call(km, minutes(all), price, start, dest, all.joinToString(" "), row), box, close, waitConfirm)
        }
        return null
    }

    private val PRICE_LABELS = setOf("요금", "실제수익")

    /** 콜카드 금액 이름표: '요금'·'실제 수익', 그 밖에 '예상 요금'·'수익'처럼 짧게 '요금'·'수익'으로 끝나는 것. */
    private fun priceLabel(text: String): Boolean {
        val n = Text.norm(text)
        return n in PRICE_LABELS || (n.length <= 6 && (n.endsWith("요금") || n.endsWith("수익")))
    }

    /** 단독배정 '확인' 버튼: 글자가 '확인'이거나 '확인' 뒤에 숫자·괄호(남은 시간)만 붙은 것. */
    private val CONFIRM = Regex("""^확인[\s()\d초]*$""")
    private fun isConfirm(n: Node): Boolean =
        CONFIRM.matches(Text.norm(n.text.ifEmpty { if (n.clickable) n.all else "" }))

    /** '예약콜 리스트' 제목 아래쪽 경계 (없으면 null). 이 아래 줄은 예약콜. */
    fun reservedTop(s: Snapshot): Int? =
        s.nodes.filter { !it.desc && Text.norm(it.text).startsWith(Text.norm("예약콜")) }.minByOrNull { it.bounds.top }?.bounds?.bottom

    private val RESERVED_BADGE = Regex("""\d+\s*(시간|분)\s*후""")

    /** 예약콜인지: '예약콜 리스트' 제목 아래 줄이거나 'N시간 후' 표시가 있는 콜. */
    fun reserved(c: Call, top: Int?): Boolean =
        (top != null && (c.row?.bounds?.top ?: -1) >= top) || RESERVED_BADGE.containsMatchIn(c.full)

    /** 목록: 누를 수 있는 줄마다 콜 하나. 거리와 금액이 함께 있는 줄만. */
    fun list(s: Snapshot, refreshWords: List<String>): List<Call> {
        val texts = s.nodes.filter { it.text.isNotEmpty() }
        val rows = s.nodes.filter { n ->
            n.clickable && KM.containsMatchIn(n.all) && PRICE.containsMatchIn(n.all) &&
                refreshWords.none { w -> n.all.contains(w) }
        }
        // 줄 안에 줄이 있으면 가장 작은(안쪽) 것만.
        val inner = rows.filter { r -> rows.none { o -> o !== r && r.bounds.contains(o.bounds) && o.bounds != r.bounds } }
        return inner.map { row ->
            val inRow = texts.filter { row.bounds.contains(it.bounds) }
                .sortedWith(compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left })
            val strs = inRow.map { it.text }
            val addr = inRow.filter { isAddress(it.text) }
            // 목록은 왼쪽 열이 출발, 가운데 열이 도착.
            val destNode = addr.maxByOrNull { it.bounds.left }
            val startNode = addr.filter { it !== destNode }.minByOrNull { it.bounds.left }
            Call(
                startKm = strs.firstNotNullOfOrNull { km(it) },
                minutes = minutes(strs),
                price = price(strs),
                start = startNode?.text.orEmpty(),
                dest = destNode?.text.orEmpty(),
                full = strs.joinToString(" "),
                row = row,
            )
        }.sortedBy { it.row?.bounds?.top ?: 0 }
    }
}

/** 판정 결과. MAYBE는 목록에서 '열어 봐야 알 수 있음'. */
enum class Verdict(val label: String) { GRAB("잡기"), OPEN("사용자 판단"), SKIP("안 잡음"), MAYBE("열어서 확인") }

/** 열기만 할 때 상세를 열어 두는 시간은 모두 자동 닫기 시간 (선우: 일괄 같게). */
class Judgement(val verdict: Verdict, val reason: String)

/** 규칙으로 콜을 판정한다. final=true는 상세 화면(최종 결정), false는 목록·팝업(1차 거르기). */
object Judge {
    /** 지역 글자 중 도착지에 맞는 것 (이름이 같은 지역은 시·군·구까지 확인). 고정 금액 지역·선호도착지용. */
    fun place(dest: String, words: List<String>, area: String = ""): String? =
        words.firstOrNull { w -> has(dest, w) && Regions.sameArea(dest, w, area) }

    /**
     * 지역 글자가 도착지에 있는지. '흥덕구 봉명동'처럼 여러 낱말이면 낱말마다 따로 찾는다
     * (도착지는 '흥덕구 덕암로103번길 28 봉명동'처럼 사이에 도로명이 끼는 일이 많다).
     */
    private fun has(dest: String, w: String): Boolean {
        val parts = w.trim().split(SPACES).filter { it.isNotEmpty() }
        if (parts.size <= 1) return Text.containsAny(dest, listOf(w)) != null
        return parts.all { Text.containsAny(dest, listOf(it)) != null }
    }

    private val SPACES = Regex("\\s+")
    private val ROAD_NO = Regex("""([가-힣0-9]+(?:로|길))\s*(\d+)""")
    private val DONG_WORD = Regex("""[가-힣0-9.]+(동|읍|면|리|가)(?![가-힣])""")

    /** 도착지에 동·읍·면 이름이 없으면 도로명+번호나 건물 이름으로 주소표에서 동을 찾아 붙인다. */
    fun withDong(context: android.content.Context?, dest: String): String {
        if (context == null || dest.isBlank() || DONG_WORD.containsMatchIn(dest)) return dest
        val found = ROAD_NO.find(dest)?.let { m -> AddressBook.dong(context, dest, m.groupValues[1], m.groupValues[2].toInt()) }
            ?: AddressBook.dongByName(context, dest)
        return if (found == null) dest else "$dest $found"
    }

    private val RURAL_WORD = Regex("""[가-힣0-9]+(읍|면|리)(?![가-힣])""")

    /**
     * 도착지가 군·읍·면(그 아래 리 포함) 지역이면 그 이름, 아니면 null.
     * 읍은 글자로, 면·리는 충청 지역 자료에 있는 이름만 ('냉면' 같은 가게 이름은 빼려고). 그 밖에는 지역 나무에서 군·읍.
     */
    /** 동 이름 (예: 복대동, 가경1동). 아파트 '102동'은 아님. */
    private val ESCAPE_DONG = Regex("(?<![가-힣0-9])[가-힣]{1,6}[0-9]?동(?![가-힣])")

    /** 도착지의 동 이름 (없으면 null). */
    fun dong(context: android.content.Context?, dest: String): String? =
        if (dest.isBlank()) null else ESCAPE_DONG.find(withDong(context, dest))?.value

    fun rural(context: android.content.Context?, dest: String): String? {
        if (dest.isBlank()) return null
        val d = withDong(context, dest)
        for (m in RURAL_WORD.findAll(d)) {
            val w = m.value
            if (w.endsWith("읍") && w.length >= 2) return w
            if (Regions.named(w).isNotEmpty()) return w
        }
        val at = Korea.locate(context, d)
        if (at.size == 1) generateSequence(at[0]) { it.parent }.firstOrNull { it.name.endsWith("군") || it.name.endsWith("읍") }?.let { return it.name }
        return null
    }

    /**
     * 시외 할증: 켜져 있고 출발지나 도착지가 군·읍·면(리 포함)이면 (그 지역, 운행 1분당 [Config.RURAL_FARE]원 × 운행 분).
     * 양방향(선우): 둘 다 군·읍·면이어도 한 번만 더한다.
     */
    /** 시외 콜이면 그 군·읍·면 이름: 출발·도착 중 하나라도 군·읍·면·리 (시외 할증과 같은 조건). */
    fun farPlace(context: android.content.Context?, c: Call, cfg: Config? = null): String? =
        (if (c.dest.isBlank() || (cfg != null && city(context, c.dest, cfg))) null else rural(context, c.dest))
            ?: (if (c.start.isBlank() || (cfg != null && city(context, c.start, cfg))) null else rural(context, c.start))

    /**
     * 시내로 보기 (선우 12-12): 넣은 지역명이 든 곳이 칠한 칸에 정확히 맞으면(번지·건물 이름) 시내 동처럼 본다.
     * '남이면 가마리'처럼 동·리 이름만 나오면 아님.
     */
    fun city(context: android.content.Context?, at: String, cfg: Config): Boolean {
        if (cfg.city.isBlank() || at.isBlank()) return false
        val w = Text.words(cfg.city)
        if (w.isEmpty()) return false
        val hit = place(at, w) != null || withDong(context, at).let { it != at && place(it, w) != null }
        return hit && CellBook.exact(context, at, cfg.cells)
    }

    fun ruralFare(context: android.content.Context?, c: Call, cfg: Config): Pair<String, Int>? {
        if (!cfg.ruralFareOn || c.minutes == null) return null
        val r = farPlace(context, c, cfg) ?: return null
        return r to c.minutes * cfg.ruralFare
    }

    /** 금액이 기본요금(최소 금액) 이하면 그 설명, 아니면 null. 이런 콜은 수락은 직접 (선우). */
    fun lowPrice(c: Call, cfg: Config): String? =
        if (c.price != null && cfg.basePrice > 0 && c.price <= cfg.basePrice) "기본요금 %,d원 이하".format(cfg.basePrice) else null

    /** 도착지가 든 비선호지역과 그 설정 금액 (여럿이면 가장 큰 금액). */
    fun dislike(context: android.content.Context?, dest: String, cfg: Config): FixedArea? =
        // 시내로 보기에 맞은 곳은 비선호지역으로 안 봄 (선우).
        if (city(context, dest, cfg)) null else cfg.dislikes.filter { it.enabled && it.price > 0 }.filter { d ->
            val w = Text.words(d.places)
            // 써서 넣은 지역명(예: 오창읍, 청원구)은 글자로, 예전 체크 목록 이름은 지역 표로 맞춘다.
            place(dest, w) != null || Korea.match(context, dest, w) != null ||
                withDong(context, dest).let { it != dest && place(it, w) != null }
        }.maxByOrNull { it.price }

    private fun later(final: Boolean, why: String) =
        if (final) Judgement(Verdict.OPEN, "$why → 직접 판단") else Judgement(Verdict.MAYBE, why)

    /**
     * 판정에 쓰는 자료(지역 나무·지도 칸·주소표, 약 6MB)를 미리 읽는다. 바로콜이 켜질 때 뒤에서 한 번.
     * 안 하면 첫 콜 판정 때 화면 일(메인 스레드)에서 읽느라 그 콜 누르기가 1~2초 늦을 수 있다 (12-11 점검).
     */
    fun warm(context: android.content.Context) {
        Regions.roots(context)
        Korea.roots(context)
        CellBook.warm(CellBook.table(context))
        AddressBook.warm(context)
        // 지역 찾기 색인도 한 번 만들어 둔다.
        Korea.locate(context, "청주시 흥덕구 복대동")
        Korea.match(context, "청주시 흥덕구 복대동", listOf("세종특별자치시"))
    }

    fun judge(context: android.content.Context?, c: Call, cfg: Config, final: Boolean): Judgement {
        val j = judgeAll(context, c, cfg, final)
        // 오픈콜·제휴콜 수동 수락 (선우 12-12): 판정은 똑같이 하고, 잡을 콜이어도 수락은 누르지 않고 열어 둔다(자동 닫기 시간 뒤 닫음).
        // 귀환모드로 잡는 콜도 같다. 수락을 누르는 길은 GRAB 하나뿐이라 여기서 바꾸면 모든 길에 적용된다.
        val m = manual(c, cfg) ?: return j
        return if (j.verdict == Verdict.GRAB) Judgement(Verdict.OPEN, "${j.reason} · $m 수동 수락 → 사용자 ${cfg.closeSec}초 판단") else j
    }

    private fun judgeAll(context: android.content.Context?, c: Call, cfg: Config, final: Boolean): Judgement {
        if (context != null) { Regions.roots(context); Korea.roots(context) }
        // 콜 제외 단어('탁송' 등)는 귀환모드보다 먼저 (선우: 어떤 콜이든 무조건 제외).
        Text.containsAny(c.full, Text.words(cfg.activeNever))?.let { return Judgement(Verdict.SKIP, "콜 제외 단어 '$it'") }
        // 선호도착지는 '선호도착지 거리'까지 (선우).
        val pref = Ranking.preferred(c, cfg)
        val maxKm = cfg.maxKmFor(pref)
        if (c.startKm != null && c.startKm > maxKm) {
            return Judgement(Verdict.SKIP, "출발지 ${Text.km(c.startKm)}km (${if (maxKm > cfg.maxStartKm) "선호도착지 " else ""}${Text.km(maxKm)}km 초과)")
        }
        // 고정 금액 지역: 최대 출발지 거리만 보고, 금액 이상이면 무조건 수락.
        fixed(c, cfg, context)?.let { (a, ok) -> if (ok) return Judgement(Verdict.GRAB, "귀환모드 '${a.name}' %,d원 이상".format(a.price)) }
        if (c.dest.isBlank()) return later(final, "도착지를 못 읽음")
        // 지도 칸: 칠한 칸이 있는 시·군에서는 칠한 칸(가는 곳)만.
        val cell = CellBook.judge(context, c.dest, cfg.cells)
        // 안 칠한 곳은 수동 수락 (선우): 금액 조건이 맞아도 사용자 3초 판단. 단 비선호지역이고 설정 금액 이상이면 자동 수락.
        // 지도에 칠한 칸이 하나도 없으면(지도 안 씀) 예전처럼 지도와 상관없이 판정.
        var unpainted = false
        when (cell) {
            "", CellBook.TOWN -> {}
            null -> unpainted = cfg.cells.isNotEmpty()
            "?" -> if (final) unpainted = true else return Judgement(Verdict.MAYBE, "지도 칸을 모름")
            else -> unpainted = true
        }
        if (c.price == null) return later(final, "금액을 못 읽음")
        val base = cfg.needPrice(c.minutes) ?: return later(final, "운행 시간을 못 읽음")
        // 기준 금액(기준표, 운행 시간별). 비선호지역이면 설정 금액이 더 크면 그 금액.
        // 시외 할증: 군·읍·면으로 가면 운행 1분당 100원 더함 (스위치).
        // 오픈콜·제휴콜 '적용' 체크 (선우 12-19): 꺼져 있으면 그 콜은 구간 할인·할증, 시외 할증, 인접동 규칙 없이 기준표로만 판정한다.
        val plain = plainCall(c, cfg)
        val far = if (plain) null else ruralFare(context, c, cfg)
        val calc = base + (far?.second ?: 0)
        val dis = dislike(context, c.dest, cfg)
        // 구간 할인·할증 (선우 12-18): 운행 시간이 정한 구간이면 기준 금액에서 할인은 빼고 할증은 더한다 (기본요금 밑으로는 안 내려감).
        // 비선호지역은 따로 판단 (선우): 구간 조정을 하지 않는다. 시외 할증이 붙는 콜(출발·도착 중 하나라도 군·읍·면·리)도 하지 않는다 (선우 12-11, 할증 스위치와 상관없이).
        // 선호도착지 콜도 구간 조정을 하지 않는다: 할인 요금과 구간 할인·할증이 겹치지 않게 (선우 12-19).
        val adj = if (plain || dis != null || farPlace(context, c, cfg) != null || pref) 0 else cfg.bandAdjust(c.minutes)
        val lim0 = if (adj != 0) maxOf(calc + adj, cfg.basePrice) else calc
        // 선호도착지 할인 요금 (선우 12-18): 선호도착지 콜은 기준 금액보다 정한 금액만큼 싸도 통과. 비선호지역 설정 금액은 그대로.
        val prefOff = if (cfg.preferDiscount > 0 && Ranking.preferred(c, cfg)) cfg.preferDiscount else 0
        val lim = lim0 - prefOff
        val need = maxOf(lim, dis?.price ?: 0)
        val plus = far?.let { (r, v) -> " 시외 할증 '$r' +%,d원".format(v) } ?: ""
        val bandName = if (adj > 0) "구간 할증" else "구간 할인"
        val downText = (if (adj != 0) " ($bandName %,d원)".format(lim0) else "") + (if (prefOff > 0) " (선호도착지 할인 −%,d원)".format(prefOff) else "")
        // 선호도착지 금액 (선우): 계산 금액보다 낮아도 이 금액 이상이면 수락.
        if (c.price < lim) {
            val why = "운행 ${c.minutes}분$plus → %,d원$downText 미만".format(calc)
            // 인접동 규칙 (선우 22번): 칠한 곳 + 내 위치 근처면 계산 금액보다 낮아도 정한 금액 이상이면 수락. 비선호지역·안 칠한 곳은 쓰지 않음.
            if (cell == "" && dis == null && !plain) nearGrab(context, c, cfg, final)?.let { return it }
            // 선호도착지 열기(스위치): 출발지 거리는 맞고 금액만 모자라면 상세를 사용자 3초 판단 (선우).
            if (cfg.preferOpen && Ranking.preferred(c, cfg)) return Judgement(Verdict.OPEN, "$why · 선호도착지 → 사용자 ${cfg.closeSec}초 판단")
            return Judgement(Verdict.SKIP, why)
        }
        // 비선호지역: 계산 금액은 넘지만 설정 금액(예: 2만원) 미만이면 수락하지 않고 상세를 열어 둔다 (선우).
        if (dis != null && c.price < dis.price) {
            val why = "운행 ${c.minutes}분$plus %,d원$downText 이상 · 비선호 '${dis.name}' %,d원 미만".format(calc, dis.price)
            return if (final || !(c.dest.endsWith("…") || c.dest.endsWith("...")))
                Judgement(Verdict.OPEN, "$why → 사용자 ${cfg.closeSec}초 판단")
            else Judgement(Verdict.MAYBE, "도착지가 잘림")
        }
        // 목록에서 도착지가 잘렸으면 도착지 일부가 가려졌을 수 있어 열어서 본다.
        if (!final && (c.dest.endsWith("…") || c.dest.endsWith("..."))) return Judgement(Verdict.MAYBE, "도착지가 잘림")
        val label = (if (c.price < calc) "운행 ${c.minutes}분$plus %,d원 · 구간 할인 %,d원 이상".format(calc, need)
            else "운행 ${c.minutes}분$plus %,d원 이상".format(need)) +
            (dis?.takeIf { it.price > lim }?.let { " (비선호 '${it.name}' 설정 금액)" } ?: "")
        // 기본요금(최소 금액, 예: 12,000원) 이하 콜은 조건이 맞아도 수락은 직접 (선우).
        lowPrice(c, cfg)?.let { return Judgement(Verdict.OPEN, "$label · $it → 사용자 ${cfg.closeSec}초 판단") }
        // 안 칠한 곳: 비선호지역(설정 금액 이상, 위에서 확인됨)이 아니면 수락은 직접.
        if (unpainted && dis == null) return Judgement(Verdict.OPEN, "$label · 칠하지 않은 곳 → 사용자 ${cfg.closeSec}초 판단")
        // 읍·면까지만 나온 도착지 (선우): 목록이면 상세를 열어 상세 주소로 보고, 상세도 읍·면까지만이면 사용자 3초 판단.
        if (cell == CellBook.TOWN) return if (final) Judgement(Verdict.OPEN, "$label · 읍·면까지만 나옴 → 사용자 ${cfg.closeSec}초 판단")
            else Judgement(Verdict.MAYBE, "$label · 읍·면까지만 나옴 → 상세 주소로 확인")
        val open = openWord(c)
        return if (open != null) Judgement(Verdict.OPEN, "$label + '$open' → 수락은 직접") else Judgement(Verdict.GRAB, label)
    }

    /** 인접동 규칙으로 잡는 콜이면 그 판정, 아니면 null (금액이 정한 금액 미만이거나 근처가 아님). */
    private fun nearGrab(context: android.content.Context?, c: Call, cfg: Config, final: Boolean): Judgement? {
        if (!cfg.nearOn || cfg.nearPrice <= 0 || c.price == null || c.price < cfg.nearPrice) return null
        // 동 지역에서만 (선우): 출발·도착 중 군·읍·면·리가 있는 콜(시외 할증 대상)은 쓰지 않는다.
        if (farPlace(context, c, cfg) != null) return null
        val why = Near.reason(context, c.start, c.dest, cfg) ?: return null
        val label = "인접동 규칙: $why · %,d원 이상".format(cfg.nearPrice)
        if (!final && (c.dest.endsWith("…") || c.dest.endsWith("..."))) return Judgement(Verdict.MAYBE, "도착지가 잘림")
        lowPrice(c, cfg)?.let { return Judgement(Verdict.OPEN, "$label · $it → ${cfg.closeSec}초 열어 두고 수락은 직접") }
        val open = openWord(c)
        return if (open != null) Judgement(Verdict.OPEN, "$label + '$open' → 수락은 직접") else Judgement(Verdict.GRAB, label)
    }

    /**
     * 판정 확인용: 조건마다 어떻게 봤는지 한 줄씩 (앞에서 걸려도 끝까지 다 본다).
     * ✓ 통과, ✗ 걸림, · 해당 없음/참고.
     */
    fun details(context: android.content.Context?, c: Call, cfg: Config): List<String> {
        val out = mutableListOf<String>()
        fun won(v: Int) = "%,d원".format(v)
        out += "읽음: 출발 ${c.startKm?.let { Text.km(it) + "km" } ?: "?"} · 운행 ${c.minutes?.let { "${it}분" } ?: "?"} · 금액 ${c.price?.let { won(it) } ?: "?"}"
        out += "도착지 글자: ${c.dest.ifBlank { "(못 읽음)" }}"
        manual(c, cfg)?.let { out += "· $it 수동 수락 → 조건이 맞아도 사용자 ${cfg.closeSec}초 판단" }
        val never = Text.containsAny(c.full, Text.words(cfg.activeNever))
        out += if (never != null) "✗ 콜 제외 단어 '$never' 있음" else "✓ 콜 제외 단어 없음"
        out += when {
            c.startKm == null -> "· 출발지 거리 못 읽음"
            c.startKm > cfg.maxKmFor(Ranking.preferred(c, cfg)) -> "✗ 출발지 ${Text.km(c.startKm)}km > 최대 ${Text.km(cfg.maxKmFor(Ranking.preferred(c, cfg)))}km"
            c.startKm > cfg.maxStartKm -> "✓ 출발지 ${Text.km(c.startKm)}km ≤ 선호도착지 ${Text.km(cfg.maxKmFor(true))}km (+${Text.km(cfg.preferKm)}km)"
            else -> "✓ 출발지 ${Text.km(c.startKm)}km ≤ 최대 ${Text.km(cfg.maxStartKm)}km"
        }
        fixed(c, cfg, context)?.let { (a, ok) ->
            out += if (ok) "✓ 귀환모드 '${a.name}': ${won(c.price!!)} ≥ ${won(a.price)} → 무조건 수락"
            else "✗ 귀환모드 '${a.name}': 금액 ${c.price?.let { won(it) } ?: "?"} < ${won(a.price)} → 일반 판단"
        }
        // 도착지 지역 (시·군·구·읍)
        if (c.dest.isNotBlank()) {
            val at = Korea.locate(context, c.dest)
            out += when {
                at.isEmpty() -> "· 도착지 지역을 몰라 운행 시간으로만 판단"
                at.size == 1 -> "· 도착지 지역: ${at[0].fullName}"
                else -> "· 도착지 지역 후보: " + at.joinToString(", ") { it.fullName }
            }
            if (cfg.cells.isNotEmpty()) CellBook.dongNote(context, c.dest, cfg.cells)?.let { out += "· $it" }
            if (cfg.cells.isNotEmpty()) out += when (CellBook.judge(context, c.dest, cfg.cells)) {
                null -> "· 지도 칸: 칠한 칸이 없는 지역 → 칠하지 않은 곳 (조건이 맞아도 사용자 ${cfg.closeSec}초 판단, 비선호지역 설정 금액 이상이면 자동)"
                "" -> "✓ 지도 칸: 칠한 칸(가는 곳)"
                "?" -> "· 지도 칸을 모름 → 칠하지 않은 곳처럼 (조건이 맞아도 사용자 ${cfg.closeSec}초 판단)"
                CellBook.TOWN -> "· 지도 칸: 읍·면까지만 나옴 → 조건이 맞으면 사용자 ${cfg.closeSec}초 판단"
                else -> "· 지도 칸: 칠하지 않은 칸 → 조건이 맞아도 사용자 ${cfg.closeSec}초 판단 (비선호지역 설정 금액 이상이면 자동)"
            }
        }
        val dis = if (c.dest.isBlank()) null else dislike(context, c.dest, cfg)
        if (dis != null) out += "· 비선호지역 '${dis.name}' 설정 금액 ${won(dis.price)}: 이 금액 이상만 수락 (계산 금액은 넘고 이 금액 미만이면 사용자 ${cfg.closeSec}초 판단)"
        val base = cfg.needPrice(c.minutes)
        if (base != null) out += "· 기준표 운행 ${c.minutes}분: ${won(base)}"
        val far = ruralFare(context, c, cfg)
        if (far != null) out += "· 시외 할증 '${far.first}': 운행 ${c.minutes}분 × ${cfg.ruralFare}원 = +${won(far.second)}"
        val calc = base?.plus(far?.second ?: 0)
        if (c.dest.isNotBlank() && city(context, c.dest, cfg)) out += "✓ 시내로 보기: 칠한 칸이라 시내처럼 (비선호·군·읍·면 대기·시외 할증 없음)"
        val farDest = farPlace(context, c, cfg)
        val rawAdj = cfg.bandAdjust(c.minutes)
        val adj = if (dis != null || farDest != null) 0 else rawAdj
        if (calc != null && farDest != null && rawAdj != 0) out += "· 구간 할인·할증: 시외 '$farDest' 콜이라 안 함"
        val lim = if (calc == null) null else if (adj != 0) maxOf(calc + adj, cfg.basePrice) else calc
        if (calc != null && lim != null && adj != 0) out += "· ${if (adj > 0) "구간 할증" else "구간 할인"} 운행 ${c.minutes}분 ${if (adj > 0) "+" else "-"}${won(Math.abs(adj))}: 계산 ${won(calc)} → ${won(lim)} 이상"
        val need = lim?.let { maxOf(it, dis?.price ?: 0) }
        out += when {
            need == null -> "· 운행 시간 못 읽음 → 금액 계산 못 함"
            c.price == null -> "· 운행 ${c.minutes}분 → ${won(need)} 이상 필요 (금액 못 읽음)"
            c.price >= need -> "✓ 운행 ${c.minutes}분 → ${won(need)} 이상"
            dis != null && c.price >= lim!! -> "· 운행 ${c.minutes}분 계산 금액은 넘음, 비선호 ${won(dis.price)} 미만 → 사용자 ${cfg.closeSec}초 판단"
            else -> "✗ 운행 ${c.minutes}분 → ${won(need)} 미만"
        }
        if (cfg.nearOn && cfg.nearPrice > 0 && c.dest.isNotBlank()) {
            val why = Near.reason(context, c.start, c.dest, cfg)
            out += when {
                farPlace(context, c, cfg) != null -> "· 인접동 규칙: 출발이나 도착에 군·읍·면·리가 있어 안 씀 (동 지역에서만)"
                why == null -> "· 인접동 규칙: 도착지가 출발지 동과 맞닿은 동이 아님 (또는 출발지·도착지 동을 모름)"
                else -> "· 인접동 규칙: $why → 칠한 곳이면 ${won(cfg.nearPrice)} 이상 수락"
            }
        }
        lowPrice(c, cfg)?.let { out += "· $it → 조건이 맞아도 사용자 ${cfg.closeSec}초 판단" }
        // 수동 수락이 켜져 있으면 위 '제휴콜 수동 수락' 줄이 이미 있음. 꺼져 있을 때만 일반 콜처럼 자동 수락임을 적는다.
        if (affiliate(c) && !cfg.manualAffiliate) out += "· 제휴콜: 수동 수락 꺼짐 → 일반 콜과 같게 자동 수락"
        openWord(c)?.let { out += "· '$it' → 조건이 맞아도 사용자 ${cfg.closeSec}초 판단" }
        return out
    }

    private val METRO_SUFFIX = Regex("(특별자치시|특별시|광역시)$")

    /** 전국 지역 목록(시도·시군구·구·읍)으로: 이름이 지역 하나로 정해지는 글자만 쓰고, 도착지가 그 지역 안이면 true. */
    private fun inKorea(context: android.content.Context?, dest: String, words: List<String>): Boolean {
        val tokens = words.mapNotNull { w -> Korea.named(context, w).singleOrNull()?.token }
        return tokens.isNotEmpty() && Korea.match(context, dest, tokens) != null
    }

    /** 도착지가 가리키는 지역(동·읍·면·리 등)의 윗단계 중에 [words]의 지역이 있는지. 어느 지역인지 못 정하면 false. */
    private fun inTree(context: android.content.Context?, dest: String, words: List<String>): Boolean {
        val roots = (if (context != null) Regions.roots(context) else Regions.loaded()) ?: return false
        // 지역으로 읽히는 글자가 하나도 없으면(혁신도시 등) 도착지 지역을 찾을 필요 없다. 글자→지역은 기억해 둔다.
        val regions = words.mapNotNull { Regions.findCached(roots, it) }
        if (regions.isEmpty()) return false
        val r = Regions.place(context, dest) ?: return false
        val chain = generateSequence(r) { it.parent }.toList()
        return regions.any { it in chain }
    }

    /**
     * 고정 금액 지역에 드는 콜이면 (그 지역, 금액 이상이라 수락하는지). 안 들면 null.
     * 제휴·경유와 상관없이 금액만 본다. 금액이 모자라면 일반 판단으로 넘어간다.
     */
    fun fixed(c: Call, cfg: Config, context: android.content.Context? = null): Pair<FixedArea, Boolean>? {
        if (c.dest.isBlank() || !cfg.returnOn) return null // 기본 설정의 귀환모드 사용이 꺼지면 귀환모드 안 씀 (상세 설정 체크와는 따로)
        val on = cfg.fixedAreas.filter { it.enabled && it.price > 0 }
        if (on.isEmpty()) return null
        // 지역 이름 하나로 그 안의 모든 구·동·읍·면·리가 잡힌다 (선우): 글자가 도착지에 있으면 그대로 맞고,
        // 도착지에 윗단계(시·구)가 안 보이면 지역 목록에서 도착지의 동·읍·면·리를 찾아 그 윗단계들과 비교한다.
        // 도착지가 어느 지역인지 못 정하면(같은 이름이 여러 곳) 글자 비교만 쓴다.
        // '대전광역시'·'세종특별자치시'처럼 쓴 이름은 '대전시'로 보고, '청주'·'대전'처럼 시·군 글자 없이 쓴 이름도 같게 맞는다.
        fun words(a: FixedArea) = Text.words(a.places).map { it.replace(METRO_SUFFIX, "시") }
        // 전국 어디든 같게 (선우 12-19): '대전시'·'대전광역시'·'청주'처럼 쓴 이름은 전국 지역 목록으로 찾아, 도착지가 그 안(구·동·읍·면·리)이면 맞는다.
        // 귀환모드는 콜수락지역 지도와 별개라서 칠한 칸은 보지 않는다.
        fun hit(a: FixedArea, d: String) = place(d, words(a)) != null || inTree(context, d, words(a)) || inKorea(context, d, words(a))
        val a = on.firstOrNull { hit(it, c.dest) }
            ?: withDong(context, c.dest).takeIf { it != c.dest }?.let { d -> on.firstOrNull { hit(it, d) } }
            ?: return null
        return a to (c.price != null && c.price >= a.price)
    }

    /**
     * 상세 판정이 '출발지 거리 초과' SKIP일 때 3초 보여 주지 않고 바로 닫을지 (선우 12-19).
     * 바로콜이 방금 눌러 연 상세([fresh])이고, 연 콜([src])에서 출발지 거리를 못 읽어 상세 거리로 처음 알게 된 경우만.
     * 사용자가 직접 연 상세([src]가 없거나 [fresh]가 아님)는 거리 초과여도 기존대로 3초 보여 준다.
     */
    fun closeAtOnce(src: Call?, detail: Call, j: Judgement, fresh: Boolean): Boolean =
        fresh && src != null && src.startKm == null && detail.startKm != null &&
            j.verdict == Verdict.SKIP && j.reason.startsWith("출발지 ")

    /**
     * 목록에서 '잡기'로 본 콜을 상세에서 빨리 확인한다 (같은 판정을 다시 하지 않게).
     * 목록에 없던 글자만 본다: 콜 제외 단어, 제휴·경유, 오픈콜·제휴콜 수동 수락.
     * 제휴·경유가 목록과 다르면 처음부터 다시 판정한다. null이면 그대로 수락.
     */
    fun quick(context: android.content.Context?, list: Call, detail: Call, cfg: Config): Judgement? {
        Text.containsAny(detail.full, Text.words(cfg.activeNever))?.let { return Judgement(Verdict.SKIP, "콜 제외 단어 '$it'") }
        if (affiliate(detail) != affiliate(list) || via(detail) != via(list)) {
            val withKm = if (detail.startKm == null && list.startKm != null) detail.withStartKm(list.startKm) else detail
            return judge(context, withKm, cfg, final = true).takeIf { it.verdict != Verdict.GRAB }
        }
        // 목록엔 없던 '오픈콜'·'제휴'가 상세에서 보이면 수동 수락 (목록 판정은 잡기였음).
        manual(detail, cfg)?.let { return Judgement(Verdict.OPEN, "$it 수동 수락 → 사용자 ${cfg.closeSec}초 판단") }
        if (fixed(list, cfg, context)?.second == true) return null
        openWord(detail)?.let { return Judgement(Verdict.OPEN, "'$it' → 수락은 직접") }
        return null
    }

    /** 오픈콜·제휴콜이고 그 '적용' 체크가 꺼져 있으면 true: 구간 할인·할증, 시외 할증, 인접동 규칙을 쓰지 않는다. */
    fun plainCall(c: Call, cfg: Config): Boolean {
        if (cfg.openApply && cfg.affiliateApply) return false
        return (!cfg.openApply && Text.norm(c.full).contains("오픈콜")) || (!cfg.affiliateApply && affiliate(c))
    }

    /** 수동 수락으로 고른 콜 종류 (오픈콜·제휴콜): 열어서 판정만 하고 수락은 직접. 아니면 null. */
    fun manual(c: Call, cfg: Config): String? {
        val t = Text.norm(c.full)
        return when {
            cfg.manualOpen && t.contains("오픈콜") -> "오픈콜"
            cfg.manualAffiliate && affiliate(c) -> "제휴콜"
            else -> null
        }
    }

    /** 제휴콜: '제휴' 글자, 또는 '도착지를 확인해주세요!' 창 (선우 12-12: 이 문구가 뜨면 제휴콜). */
    fun affiliate(c: Call) = AFFILIATE.containsMatchIn(c.full) || Text.norm(c.full).contains("도착지를확인해주세요")

    /**
     * '제휴'·'제휴콜' 글자. 다른 한글에 붙은 글자(예: 법인 이름 안의 '제휴')는 제휴콜이 아니다 (선우 18번: 법인콜을 제휴로 오인).
     * 콜 종류 구분은 의미 없고, 제휴·오픈콜 글자가 없으면 모두 일반 콜로 본다.
     */
    private val AFFILIATE = Regex("(?<![가-힣])제휴(?:콜)?(?![가-힣])")
    fun via(c: Call) = Text.norm(c.full).contains("경유")

    /** 조건이 맞아도 수락하지 않고 열기만 할 이유: 제휴+경유 콜. */
    fun openWord(c: Call): String? = if (affiliate(c) && via(c)) "제휴+경유" else null
}

/**
 * 목록에서 맞는 콜이 여럿이면 무엇부터 열지: 자동 수락 콜 먼저, 그 안에서 잡는 순서(금액 높은 순·출발지 가까운 순)로 1등을 고른다.
 * 1등이 비선호지역 도착이고 선호도착지 콜이 있으면 선호도착지 콜 (선우, 12-11).
 */
object Ranking {
    fun preferred(c: Call, cfg: Config) = Judge.place(c.dest, Text.words(cfg.preferred)) != null

    /** 잡는 순서 항목: 칸 글자 → 화면 이름. */
    val KEYS = linkedMapOf("price" to "금액 높은 순", "near" to "출발지 가까운 순")

    /** 설정의 순서 글자를 항목 목록으로 (빠진 항목은 뒤에 붙임, 모르는 항목은 버림). */
    fun order(cfg: Config): List<String> {
        val got = cfg.order.split(',').map { it.trim() }.filter { it in KEYS }.distinct()
        return got + KEYS.keys.filter { it !in got }
    }

    fun label(cfg: Config) = order(cfg).joinToString(" → ") { KEYS.getValue(it) }

    fun best(cands: List<Pair<Call, Judgement>>, cfg: Config, context: android.content.Context? = null): Pair<Call, Judgement>? {
        // 자동 수락 조건에 맞는 콜이 열어 두기 콜보다 먼저 (금액이 낮아도, 선우 12-11).
        fun tier(p: Pair<Call, Judgement>) = if (p.second.verdict == Verdict.GRAB) 0 else 1
        var cmp: Comparator<Pair<Call, Judgement>> = compareBy { tier(it) }
        for (k in order(cfg)) {
            cmp = when (k) {
                "price" -> cmp.thenByDescending { it.first.price ?: 0 }
                else -> cmp.thenBy { it.first.startKm ?: Double.MAX_VALUE }
            }
        }
        val sorted = cands.sortedWith(cmp)
        // 선우(12-11): 선호도착지도 콜 우선순위(금액 등)대로 고른다 — 더 비싼 일반 콜이면 일반 콜.
        // 단, 맨 앞이 비선호지역 도착 콜이고 선호도착지 콜이 있으면 선호도착지 콜.
        val top = sorted.firstOrNull() ?: return null
        val topDislike = top.first.dest.isNotBlank() && Judge.dislike(context, top.first.dest, cfg) != null
        return if (topDislike) sorted.firstOrNull { tier(it) == tier(top) && preferred(it.first, cfg) } ?: top else top
    }

    fun note(c: Call, cfg: Config) = if (preferred(c, cfg)) " (선호도착지)" else ""
}

/** 콜 앱의 운행 버튼: 누른 버튼 글자로 '운행 시작'/'운행 완료'를 가린다. */
enum class TripButton {
    START, DONE, ACCEPT;

    companion object {
        private val ACCEPT_WORDS = setOf("수락", "콜수락", "콜수락하기", "수락하기", "단독배정수락")

        fun of(words: List<String>): TripButton? {
            // 짧은 글자(버튼 이름)만: 긴 안내문 속 '운행 시작'은 버튼이 아님.
            val n = words.map { Text.norm(it) }.filter { it.length <= 10 }
            return when {
                n.any { it.contains("운행완료") } -> DONE
                n.any { it.contains("운행시작") } -> START
                // 콜 수락 버튼 (카카오 '수락', 티맵 '콜 수락하기' 등). '자동수락' 같은 설정 글자는 아님.
                // 버튼 하나만 누른 것일 때만 (글자가 많은 콜 줄·카드를 누른 건 수락이 아님).
                n.any { it in ACCEPT_WORDS || (it.endsWith("수락") && !it.contains("자동")) } && words.map { Text.norm(it) }.filter { it.isNotEmpty() }.toSet().size <= 2 -> ACCEPT
                else -> null
            }
        }
    }
}
