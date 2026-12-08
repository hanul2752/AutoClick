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
}

/** 아이콘 글꼴 글자(♥ 등)·깨진 글자는 지운다. */
private val ICON_CHARS = Regex("[\\uE000-\\uF8FF\\uFFFD\\u2665\\u2764\\uFE0F]")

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
class Snapshot(val nodes: List<Node>, val packages: Set<String>) {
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
            return Snapshot(out, pkgs)
        }

        private fun walk(pkg: String, node: AccessibilityNodeInfo, out: MutableList<Node>, w: Int): String {
            if (!node.isVisibleToUser) return ""
            val shown = node.text?.toString()?.trim().orEmpty()
            val own = shown.ifEmpty { node.contentDescription?.toString()?.trim().orEmpty() }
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
    /** 같은 콜인지 알아보는 표식. */
    val key: String get() = Text.norm("$start|$dest|${price ?: ""}")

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
    /** 거리: '1.2km' 또는 '850m'·'1,200m' (m는 km로 바꿔 쓴다). */
    private val KM = Regex("""(\d{1,3}(?:,\d{3})+|\d+(?:\.\d+)?)\s*(km|m)(?![a-z])""", RegexOption.IGNORE_CASE)
    private val PRICE = Regex("""(?<![\d.])(\d{1,3}(?:,\d{3})+)(?![\d,])""")
    private val RIDE_MIN = Regex("""(\d+)\s*분\s*운행""")
    private val PIPE_MIN = Regex("""\|\s*(?:약\s*)?(\d+)\s*분""")
    /** '16분'처럼 분만 따로 있는 글자 (도보 시간은 제외). */
    private val ALONE_MIN = Regex("""^\s*(?:약\s*)?(\d+)\s*분\s*$""")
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
        val v = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        return if (m.groupValues[2].equals("m", ignoreCase = true)) v / 1000.0 else v
    }

    fun price(texts: List<String>): Int? =
        texts.flatMap { t -> PRICE.findAll(t).mapNotNull { it.groupValues[1].replace(",", "").toIntOrNull() }.toList() }.maxOrNull()

    fun minutes(texts: List<String>): Int? {
        texts.firstNotNullOfOrNull { RIDE_MIN.find(it) }?.let { return it.groupValues[1].toIntOrNull() }
        texts.firstNotNullOfOrNull { PIPE_MIN.find(it) }?.let { return it.groupValues[1].toIntOrNull() }
        return texts.filter { !it.contains("도보") }.firstNotNullOfOrNull { ALONE_MIN.find(it) }?.groupValues?.get(1)?.toIntOrNull()
    }

    /** '도보 1.1km'처럼 출발지까지 거리를 알려 주는 글자의 km. */
    private fun walkKm(texts: List<String>) = texts.firstOrNull { it.contains("도보") && KM.containsMatchIn(it) }?.let { km(it) }

    /**
     * 상세 화면('수락'이 있는 화면): '출발'·'도착' 이름표 오른쪽 글자를 읽는다.
     * 뒤에 깔린 목록 글자가 섞이지 않게 금액·제휴 등은 출발 이름표부터 수락 버튼 위까지만 본다.
     */
    fun detail(whole: Snapshot): Call {
        // 상세가 대화상자(따로 창)로 뜨면 그 창 글자만 본다.
        val s = whole.sameWindow(whole.button("수락") ?: tmapAccept(whole))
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
            }.maxByOrNull { it.text.length }?.text.orEmpty()
        }
        val order = compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left }
        val all = texts.sortedWith(order).map { it.text }
        val acceptTop = s.button("수락")?.bounds?.top ?: Int.MAX_VALUE
        val sectionTop = (startLabel ?: destLabel)?.bounds?.top
        val section = if (sectionTop == null) all
        else texts.filter { it.bounds.top >= sectionTop - 4 && it.bounds.top < acceptTop }.sortedWith(order).map { it.text }
        var dest = rightOf(destLabel)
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
     * 팝업('넘기기 / 확인'): 위에서 아래로 출발 → 도착 순서. 가장 아래 주소가 도착지.
     * '도보 ○km' 줄부터 확인 버튼까지만 본다(뒤에 깔린 목록 제외).
     */
    /**
     * 티맵 상세의 '콜수락' 버튼. 화면에 하나뿐일 때만 (목록 줄마다 콜수락이 있으면 상세가 아니다).
     */
    fun tmapAccept(s: Snapshot): Node? {
        val w = Text.norm("콜수락")
        val btns = s.nodes.filter { it.clickable && Text.norm(it.all) == w }
        val list = btns.ifEmpty { s.nodes.filter { !it.clickable && Text.norm(it.text) == w } }
        return list.singleOrNull()
    }

    fun popup(whole: Snapshot): Call {
        val s = whole.sameWindow(whole.button("확인"))
        val ok = s.button("확인")
        val bottom = ok?.bounds?.bottom ?: Int.MAX_VALUE
        var texts = s.nodes.filter { it.text.isNotEmpty() && it.bounds.top < bottom }
            .sortedWith(compareBy<Node> { it.bounds.top }.thenBy { it.bounds.left })
        val walk = texts.lastOrNull { it.text.contains("도보") && KM.containsMatchIn(it.text) }
        if (walk != null) texts = texts.filter { it.bounds.top >= walk.bounds.top }
        val all = texts.map { it.text }
        val addr = texts.filter { isAddress(it.text) }
        val destNode = addr.lastOrNull()
        val start = if (addr.size >= 2) addr.first().text else ""
        val dest = destNode?.let { d ->
            // 주소 다음 줄(건물 이름)까지 붙인다.
            val i = texts.indexOf(d)
            val next = texts.getOrNull(i + 1)?.text?.takeIf { !isInfo(it) && it != "넘기기" && it != "확인" }
            listOfNotNull(d.text, next).joinToString(" ")
        }.orEmpty()
        return Call(walkKm(all) ?: all.firstNotNullOfOrNull { km(it) }, minutes(all), price(all), start, dest, all.joinToString(" "))
    }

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
enum class Verdict(val label: String) { GRAB("잡기"), OPEN("열기만"), SKIP("안 잡음"), MAYBE("열어서 확인") }

class Judgement(val verdict: Verdict, val reason: String)

/** 규칙으로 콜을 판정한다. final=true는 상세 화면(최종 결정), false는 목록·팝업(1차 거르기). */
object Judge {
    private val DONG = Regex("""[가-힣0-9.]+(동|읍|면|리|가)(?![가-힣])""")
    private val ROAD = Regex("""([가-힣0-9]+(?:로|길))\s*(\d+)""")
    private val RI = Regex("""[가-힣0-9]+리(?![가-힣])""")
    /** 앱에 지역 자료가 있는 시·군·구 (충북·충남·세종). 이것 말고 다른 시·군·구가 보이면 콜 선택 지역 밖. */
    private val HOME = listOf("청주시", "상당구", "서원구", "흥덕구", "청원구", "진천군", "음성군", "증평군",
        "충주시", "제천시", "보은군", "옥천군", "영동군", "괴산군", "단양군", "세종시",
        "천안시", "동남구", "서북구", "공주시", "보령시", "아산시", "서산시", "논산시", "계룡시", "당진시",
        "금산군", "부여군", "서천군", "청양군", "홍성군", "예산군", "태안군")
    private val OTHER_AREA = Regex("""[가-힣]{1,4}(시|군|구)(?![가-힣])|^(서울|부산|대구|인천|광주|대전|울산|세종|경기|강원|충남|전북|전남|경북|경남|제주)""")

    /** 지역 글자 중 도착지에 맞는 것 (이름이 같은 지역은 시·군·구까지 확인). 쌍: (글자, 규칙의 기준 지역). */
    fun place(dest: String, words: List<Pair<String, String>>): String? =
        words.firstOrNull { (w, area) -> Text.containsAny(dest, listOf(w)) != null && Regions.sameArea(dest, w, area) }?.first

    fun place(dest: String, words: List<String>, area: String = ""): String? = place(dest, words.map { it to area })

    private fun areaWords(cfg: Config) = cfg.rules.filter { it.enabled }.flatMap { r -> Text.words(r.places).map { it to r.area } }

    fun judge(context: android.content.Context?, c: Call, cfg: Config, final: Boolean): Judgement {
        if (context != null) Regions.roots(context)
        excluded(c, cfg)?.let { return Judgement(Verdict.SKIP, "$it 제외") }
        if (c.startKm != null && c.startKm > cfg.maxStartKm) {
            return Judgement(Verdict.SKIP, "출발지 ${Text.km(c.startKm)}km (${Text.km(cfg.maxStartKm)}km 초과)")
        }
        // 고정 금액 지역: 최대 출발지 거리만 보고, 금액 이상이면 무조건 수락.
        fixed(c, cfg)?.let { (a, ok) -> if (ok) return Judgement(Verdict.GRAB, "고정 금액 지역 '${a.name}' %,d원 이상".format(a.price)) }
        Text.containsAny(c.full, Text.words(cfg.never))?.let { return Judgement(Verdict.SKIP, "'$it' 콜") }
        if (c.dest.isBlank()) {
            return if (final) Judgement(Verdict.OPEN, "도착지를 못 읽음 → 직접 판단") else Judgement(Verdict.MAYBE, "도착지를 못 읽음")
        }
        val cut = !final && (c.dest.endsWith("…") || c.dest.endsWith("..."))
        // 제휴 콜은 일반 콜과 같게 보되, 추가 금액을 켜면 필요한 금액에 더한다.
        // 업단가는 모든 콜(고정 금액 지역 빼고)에 더하고, 제휴 추가 금액은 제휴 콜에만 더한다.
        val aff = if (affiliate(c) && cfg.affiliateOn) cfg.affiliateExtra else 0
        val up = cfg.upFor(c.minutes)
        val extra = aff + up
        val plus = (if (up > 0) " + 업단가 %,d원".format(up) else "") + (if (aff > 0) " + 제휴 %,d원".format(aff) else "")
        // 내 위치 금액표: 금액을 정한 도착지면 그 금액으로만 판단 (콜 선택 지역과 상관없이).
        val spot = cfg.spot()
        // 1동·2동으로 나눈 동이면 어느 쪽인지 (주소표로).
        val piece by lazy { Splits.piece(context, c.dest, ROAD.find(c.dest)?.groupValues?.get(1), ROAD.find(c.dest)?.groupValues?.get(2)?.toIntOrNull()) }
        fun priced(found: String?): Judgement? {
            val s = spot ?: return null
            val text = if (found == null) c.dest else "${c.dest} $found"
            val (key, p) = s.find(text, if (Splits.of(text) != null) piece else null) ?: return null
            if (c.price == null) {
                return if (final) Judgement(Verdict.OPEN, "금액을 못 읽음 → 직접 판단") else Judgement(Verdict.MAYBE, "금액을 못 읽음")
            }
            if (c.price < p + extra) return Judgement(Verdict.SKIP, "${s.name}에서 $key %,d원$plus → %,d원 미만".format(p, p + extra))
            val label = "${s.name}에서 $key %,d원$plus 이상".format(p)
            val open = openWord(c, cfg)
            return if (open != null) Judgement(Verdict.OPEN, "$label + '$open' → 수락은 직접") else Judgement(Verdict.GRAB, label)
        }
        priced(null)?.let { return it }
        // 콜 선택 지역: 체크한 곳으로 가는 콜만 잡는다.
        val areaPairs = areaWords(cfg)
        val areas = areaPairs.map { it.first }
        if (areas.isEmpty() && spot == null) return Judgement(Verdict.SKIP, "콜 선택 지역이 없음")
        var hit = place(c.dest, areaPairs)
        if (hit == null && cut) return Judgement(Verdict.MAYBE, "도착지가 잘림")
        // 동이 없어도 청주·진천·음성·증평이 아닌 시군구가 보이면 밖이다.
        if (hit == null && Text.containsAny(c.dest, HOME) == null && OTHER_AREA.containsMatchIn(c.dest.trim())) {
            return Judgement(Verdict.SKIP, "콜 선택 지역 밖")
        }
        if (hit == null && !hasDong(c.dest)) {
            // 동 이름이 없으면 주소표(도로명+건물번호, 건물 이름)로 동을 찾는다.
            val found = if (context == null) null else
                ROAD.find(c.dest)?.let { m -> AddressBook.dong(context, c.dest, m.groupValues[1], m.groupValues[2].toInt()) }
                    ?: AddressBook.dongByName(context, c.dest)
            if (found == null) {
                return if (final) Judgement(Verdict.OPEN, "동을 몰라(도로명·건물 이름) → 직접 판단") else Judgement(Verdict.MAYBE, "동을 모름")
            }
            priced(found)?.let { return it }
            hit = place("${c.dest} $found", areaPairs)
        }
        // 읍·면 안의 몇몇 리만 골랐는데 도착지에 리 이름이 없으면 주소표로 리를 찾고, 못 찾으면 직접 판단.
        if (hit == null) {
            val parents = (areas + spot?.prices?.keys.orEmpty()).map { it.trim().split(Regex("\\s+")) }.filter { it.size == 3 }.map { "${it[0]} ${it[1]}" }.distinct()
            if (Text.containsAny(c.dest, parents) != null && !RI.containsMatchIn(c.dest)) {
                val found = if (context == null) null else
                    ROAD.find(c.dest)?.let { m -> AddressBook.dong(context, c.dest, m.groupValues[1], m.groupValues[2].toInt()) }
                        ?: AddressBook.dongByName(context, c.dest)
                if (found != null) priced(found)?.let { return it }
                hit = found?.let { place("${c.dest} $it", areaPairs) }
                if (hit == null && found?.let { RI.containsMatchIn(it) } != true) {
                    return if (final) Judgement(Verdict.OPEN, "리를 몰라 → 직접 판단") else Judgement(Verdict.MAYBE, "리를 모름")
                }
            }
        }
        if (hit == null) return Judgement(Verdict.SKIP, "콜 선택 지역 밖")
        // 금액: 운행 시간별 최소 금액.
        if (c.price == null) {
            return if (final) Judgement(Verdict.OPEN, "금액을 못 읽음 → 직접 판단") else Judgement(Verdict.MAYBE, "금액을 못 읽음")
        }
        val need = cfg.needPrice(c.minutes)?.plus(extra)
        val label = when {
            need == null -> return if (final) Judgement(Verdict.OPEN, "운행 시간을 못 읽음 → 직접 판단") else Judgement(Verdict.MAYBE, "운행 시간을 못 읽음")
            c.price < need -> return Judgement(Verdict.SKIP, "운행 ${c.minutes}분$plus → %,d원 미만".format(need))
            short(c, cfg) -> return Judgement(Verdict.SKIP, "단거리(운행 ${c.minutes}분) 출발지 ${Text.km(c.startKm!!)}km (${Text.km(cfg.baseMaxKm)}km 초과)")
            else -> "운행 ${c.minutes}분$plus %,d원 이상".format(need)
        }
        val open = openWord(c, cfg)
        return if (open != null) Judgement(Verdict.OPEN, "$label + '$open' → 수락은 직접") else Judgement(Verdict.GRAB, label)
    }

    /**
     * 판정 확인용: 조건마다 어떻게 봤는지 한 줄씩 (앞에서 걸려도 끝까지 다 본다).
     * ✓ 통과, ✗ 걸림, · 해당 없음/참고.
     */
    fun details(context: android.content.Context?, c: Call, cfg: Config): List<String> {
        val out = mutableListOf<String>()
        fun won(v: Int) = "%,d원".format(v)
        // 읽은 값
        out += "읽음: 출발 ${c.startKm?.let { Text.km(it) + "km" } ?: "?"} · 운행 ${c.minutes?.let { "${it}분" } ?: "?"} · 금액 ${c.price?.let { won(it) } ?: "?"}"
        out += "도착지 글자: ${c.dest.ifBlank { "(못 읽음)" }}"
        excluded(c, cfg)?.let { out += "✗ 콜 앱 설정: $it 제외" }
        // 안 잡을 글자
        val never = Text.containsAny(c.full, Text.words(cfg.never))
        out += if (never != null) "✗ 항상 안 잡을 글자 '$never' 있음" else "✓ 항상 안 잡을 글자 없음"
        // 출발지 거리
        out += when {
            c.startKm == null -> "· 출발지 거리 못 읽음"
            c.startKm > cfg.maxStartKm -> "✗ 출발지 ${Text.km(c.startKm)}km > 최대 ${Text.km(cfg.maxStartKm)}km"
            else -> "✓ 출발지 ${Text.km(c.startKm)}km ≤ 최대 ${Text.km(cfg.maxStartKm)}km"
        }
        // 고정 금액 지역 (대표지역 외에서는 안 봄)
        if (!cfg.fixedOutside && cfg.spot() == null && cfg.fixedAreas.any { it.enabled }) out += "· 고정 금액 지역: 대표지역 외라 안 봄"
        fixed(c, cfg)?.let { (a, ok) ->
            out += if (ok) "✓ 고정 금액 지역 '${a.name}': ${won(c.price!!)} ≥ ${won(a.price)} → 무조건 수락"
            else "✗ 고정 금액 지역 '${a.name}': 금액 ${c.price?.let { won(it) } ?: "?"} < ${won(a.price)} → 일반 판단"
        }
        // 업단가, 그리고 제휴 콜이고 추가 금액을 켰으면 그 금액을 필요한 금액에 더해서 보여 준다.
        val upNow = cfg.upFor(c.minutes)
        val ex = (if (affiliate(c) && cfg.affiliateOn) cfg.affiliateExtra else 0) + upNow
        if (upNow > 0) out += "· 업단가 ${c.minutes?.let { "${cfg.upStep(it)}단계(운행 ${it}분)" } ?: "(운행 시간 모름 → 가장 큰 단계)"} ${won(upNow)}: 필요한 금액에 더함"
        // 동 찾기 (도착지에 동이 없을 때 주소표)
        var found: String? = null
        if (c.dest.isNotBlank() && !hasDong(c.dest)) {
            found = if (context == null) null else
                ROAD.find(c.dest)?.let { m -> AddressBook.dong(context, c.dest, m.groupValues[1], m.groupValues[2].toInt()) }
                    ?: AddressBook.dongByName(context, c.dest)
            out += if (found != null) "· 동 이름 없음 → 주소표로 '$found'" else "· 동 이름 없음, 주소표에서도 못 찾음"
        }
        val dest = if (found == null) c.dest else "${c.dest} $found"
        // 내 위치 금액표
        val spot = cfg.spot()
        if (spot == null) out += "· 내 위치: 대표지역 외 (금액표 안 씀)"
        else {
            val pc = if (Splits.of(dest) != null) Splits.piece(context, c.dest, ROAD.find(c.dest)?.groupValues?.get(1), ROAD.find(c.dest)?.groupValues?.get(2)?.toIntOrNull()) else null
            Splits.of(dest)?.let { out += if (pc != null) "· 1동·2동: '$pc'" else "· 1동·2동을 몰라 두 금액 중 높은 금액" }
            val hitP = spot.find(dest, pc)?.let { it.first to it.second + ex }
            out += when {
                hitP == null -> "· ${spot.name} 금액표: 이 도착지 금액 없음"
                c.price == null -> "· ${spot.name} 금액표: ${hitP.first} ${won(hitP.second)} (금액 못 읽음)"
                c.price >= hitP.second -> "✓ ${spot.name} 금액표: ${hitP.first} ${won(hitP.second)} 이상"
                else -> "✗ ${spot.name} 금액표: ${hitP.first} ${won(hitP.second)} 미만"
            }
        }
        // 콜 선택 지역
        val rules = cfg.rules.filter { it.enabled }
        val ruleHit = rules.firstNotNullOfOrNull { r -> place(dest, Text.words(r.places), r.area)?.let { Triple(cfg.rules.indexOf(r) + 1, r.name, it) } }
        out += if (ruleHit != null) "✓ 콜 선택 지역: ${ruleHit.first}번 ${ruleHit.second} ('${ruleHit.third}')"
        else if (Text.containsAny(dest, HOME) == null && OTHER_AREA.containsMatchIn(c.dest.trim())) "✗ 콜 선택 지역 밖 (다른 시·군)"
        else "✗ 콜 선택 지역에 없음"
        // 운행 시간 금액
        val need = cfg.needPrice(c.minutes)?.plus(ex)
        out += when {
            need == null -> "· 운행 시간 못 읽음 → 시간별 금액 못 봄"
            c.price == null -> "· 운행 ${c.minutes}분 → ${won(need)} 이상 필요 (금액 못 읽음)"
            c.price >= need -> "✓ 운행 ${c.minutes}분 → ${won(need)} 이상"
            else -> "✗ 운행 ${c.minutes}분 → ${won(need)} 미만"
        }
        // 단거리
        if (cfg.baseMaxKm > 0) out += when {
            c.minutes == null || c.minutes > cfg.baseMinutes -> "· 단거리(${Text.km(cfg.baseMinutes)}분 이하) 아님"
            c.startKm == null -> "· 단거리지만 출발지 거리 못 읽음"
            c.startKm > cfg.baseMaxKm -> "✗ 단거리: 출발지 ${Text.km(c.startKm)}km > ${Text.km(cfg.baseMaxKm)}km"
            else -> "✓ 단거리: 출발지 ${Text.km(c.startKm)}km ≤ ${Text.km(cfg.baseMaxKm)}km"
        }
        // 제휴
        if (affiliate(c)) out += "· 제휴 콜: 일반 콜과 같게" + (if (cfg.affiliateOn) ", 필요한 금액에 ${won(cfg.affiliateExtra)} 더함" else " (추가 금액 꺼짐)")
        // 열기만
        openWord(c, cfg)?.let { out += "· '$it' → 조건이 맞아도 열기만 (5초 뒤 닫음)" }
        return out
    }

    /**
     * 고정 금액 지역에 드는 콜이면 (그 지역, 금액 이상이라 수락하는지). 안 들면 null.
     * '대표지역 외에서도 적용'을 끄고 대표지역 외에 있으면 늘 null. 제휴+경유·경유 콜은 설정에서 켰을 때만 고정 금액 지역으로 본다. 금액이 모자라면 일반 판단으로 넘어간다.
     */
    fun fixed(c: Call, cfg: Config): Pair<FixedArea, Boolean>? {
        if (c.dest.isBlank()) return null
        // 스위치를 끄면 대표지역 외에서는 고정 금액 지역을 안 쓰고 거리·운행 시간·콜 선택 지역으로만 판단한다.
        if (!cfg.fixedOutside && cfg.spot() == null) return null
        val a = cfg.fixedAreas.firstOrNull { it.enabled && it.price > 0 && place(c.dest, Text.words(it.places)) != null } ?: return null
        if (via(c) && !(if (affiliate(c)) cfg.fixedAffVia else cfg.fixedVia)) return null
        return a to (c.price != null && c.price >= a.price)
    }

    /**
     * 목록에서 '잡기'로 본 콜을 상세에서 빨리 확인한다 (같은 판정을 다시 하지 않게).
     * 목록에 없던 글자만 본다: 콜 앱 제외, 안 잡을 글자, 제휴·경유, 열기만 할 글자.
     * 제휴·경유가 목록과 다르면(금액 기준이 달라짐) 처음부터 다시 판정한다. null이면 그대로 수락.
     */
    fun quick(context: android.content.Context?, list: Call, detail: Call, cfg: Config): Judgement? {
        excluded(detail, cfg)?.let { return Judgement(Verdict.SKIP, "$it 제외") }
        Text.containsAny(detail.full, Text.words(cfg.never))?.let { return Judgement(Verdict.SKIP, "'$it' 콜") }
        if (affiliate(detail) != affiliate(list) || via(detail) != via(list)) {
            val withKm = if (detail.startKm == null && list.startKm != null) detail.withStartKm(list.startKm) else detail
            return judge(context, withKm, cfg, final = true).takeIf { it.verdict != Verdict.GRAB }
        }
        if (fixed(list, cfg)?.second == true) return null
        openWord(detail, cfg)?.let { return Judgement(Verdict.OPEN, "'$it' → 수락은 직접") }
        return null
    }

    /** 콜 앱 설정에서 제외한 콜 종류 (티맵콜·오픈콜·제휴콜). 아니면 null. */
    fun excluded(c: Call, cfg: Config): String? {
        val t = Text.norm(c.full)
        return when {
            cfg.excludeTmap && t.contains("티맵콜") -> "티맵콜"
            cfg.excludeOpen && t.contains("오픈콜") -> "오픈콜"
            cfg.excludeAffiliate && affiliate(c) -> "제휴콜"
            else -> null
        }
    }

    fun affiliate(c: Call) = Text.norm(c.full).contains("제휴")
    fun via(c: Call) = Text.norm(c.full).contains("경유")

    /** 조건이 맞아도 수락하지 않고 열기만 할 이유: 제휴+경유 콜, 또는 '열기만 할 글자'. */
    fun openWord(c: Call, cfg: Config): String? =
        if (affiliate(c) && via(c)) "제휴+경유" else Text.containsAny(c.full, Text.words(cfg.openOnly))

    /** 단거리 콜인데 출발지가 [Config.baseMaxKm]보다 먼지. */
    private fun short(c: Call, cfg: Config) =
        cfg.baseMaxKm > 0 && c.minutes != null && c.minutes <= cfg.baseMinutes && c.startKm != null && c.startKm > cfg.baseMaxKm

    /** 시·군·구 다음에 동·읍·면·리 이름이 있는지. */
    fun hasDong(dest: String): Boolean {
        val afterGu = dest.replace(Regex("""^.*?[가-힣]+구(?![가-힣])"""), "")
        return DONG.containsMatchIn(afterGu) || DONG.containsMatchIn(dest.replace(Regex("""[가-힣]+(시|군)"""), ""))
    }
}

/**
 * 목록에서 맞는 콜이 여럿이면 무엇부터 열지: 잡는 순서(금액 높은 순·출발지 가까운 순)로 1등을 고르고,
 * 1등보다 조금 싸거나(금액 범위) 조금 멀어도(거리 범위) 우선 선택 선호도착지 콜이 있으면 그 콜을 먼저.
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

    /** 선호도착지 콜 [p]가 1등 [top]과 비교해 범위 안인지 (금액·거리를 모르면 아님). */
    fun withinMargin(p: Call, top: Call, cfg: Config): Boolean {
        val priceOk = p.price != null && top.price != null && p.price >= top.price - cfg.prefPriceMargin
        val kmOk = p.startKm != null && top.startKm != null && p.startKm <= top.startKm + cfg.prefKmMargin + 1e-9
        return priceOk && kmOk
    }

    fun best(cands: List<Pair<Call, Judgement>>, cfg: Config): Pair<Call, Judgement>? {
        var cmp: Comparator<Pair<Call, Judgement>> = Comparator { _, _ -> 0 }
        for (k in order(cfg)) {
            cmp = when (k) {
                "price" -> cmp.thenByDescending { it.first.price ?: 0 }
                else -> cmp.thenBy { it.first.startKm ?: Double.MAX_VALUE }
            }
        }
        val sorted = cands.sortedWith(cmp)
        val top = sorted.firstOrNull() ?: return null
        if (preferred(top.first, cfg)) return top
        return sorted.firstOrNull { preferred(it.first, cfg) && withinMargin(it.first, top.first, cfg) } ?: top
    }

    fun note(c: Call, cfg: Config) = if (preferred(c, cfg)) " (우선 선택 선호도착지)" else ""
}
