package com.hanul.autocall

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * 실제 화면 기록 다시 돌려 보기 (회귀 검사).
 *
 * `src/test/resources/screens/` 의 파일 하나 = 예전에 콜을 놓쳤거나 잘못 본 실제 화면 한 장.
 * 지금 코드([Flow.step], Engine과 같은 순서)로 그 화면을 다시 읽어, 적어 둔 '기대'와 다르면 실패한다.
 * 그래서 다음에 무엇을 고치다 예전 문제가 다시 생기면 배포 전에 CI(빌드)가 멈춘다.
 *
 * 새 화면 넣는 법 (README.md 참고): 바로콜 '기록 보내기'의 [화면 글자] 부분을 붙여 넣고 '기대' 줄 없이 돌리면,
 * 지금 코드가 읽은 값을 '기대' 줄로 찍어 준다. 맞는지 확인하고(틀렸으면 고칠 버그) 파일 머리에 붙인다.
 */
class ReplayTest {
    private val dir = File("src/test/resources/screens")

    private class Case(val file: String, val desc: String, val head: Map<String, String>, val expect: List<Pair<String, String>>, val dump: String)

    private fun load(f: File): Case {
        val lines = f.readLines()
        val cut = lines.indexOf("---").let { if (it < 0) error("${f.name}: '---' 줄(머리와 화면 글자 사이)이 없음") else it }
        val head = linkedMapOf<String, String>()
        val expect = mutableListOf<Pair<String, String>>()
        val desc = StringBuilder()
        for (l in lines.take(cut)) {
            when {
                l.startsWith("#") -> desc.append(l.removePrefix("#").trim()).append(' ')
                l.startsWith("기대 ") -> l.removePrefix("기대 ").split(":", limit = 2).let { expect += it[0].trim() to it.getOrElse(1) { "" }.trim() }
                ":" in l -> l.split(":", limit = 2).let { head[it[0].trim()] = it[1].trim() }
            }
        }
        return Case(f.name, desc.toString().trim(), head, expect, lines.drop(cut + 1).joinToString("\n"))
    }

    private fun pkg(app: String?) = when (app) {
        "tmap", "티맵" -> "com.tmap.driver"
        else -> "com.kakao.wheel.driver"
    }

    /** 화면 한 장을 지금 코드로 읽은 값 (기대 줄과 같은 이름). */
    private fun actual(c: Case): Map<String, String> {
        val p = pkg(c.head["앱"])
        var s = DumpTest.parse(c.dump, p)
        c.head["화면폭"]?.toIntOrNull()?.let { w -> s = Snapshot(Snapshot.onScreen(s.nodes, w), s.packages) }
        val st = Flow.step(s, p, listOf(p), listOf("새로고침"))
        val out = linkedMapOf("화면" to st.kind.label)
        st.press?.let { out["누름"] = it.all.ifEmpty { it.text }.take(40) }
        st.close?.let { out["닫기"] = it.all.ifEmpty { it.text } }
        st.call?.let { call ->
            out["출발"] = call.start
            out["도착"] = call.dest
            out["금액"] = call.price?.toString() ?: "?"
            out["운행"] = call.minutes?.toString() ?: "?"
            out["거리"] = call.startKm?.let { Text.km(it) } ?: "?"
        }
        if (st.kind == Flow.Kind.LIST) out["목록 수"] = st.calls.size.toString()
        return out
    }

    /** 기대와 같은지: 누름은 앞부분만 맞으면 된다 (긴 묶음 글자). 나머지는 띄어쓰기 무시하고 같아야 한다. */
    private fun same(key: String, want: String, got: String?): Boolean {
        if (got == null) return want == "없음"
        val w = Text.norm(want)
        val g = Text.norm(got)
        return if (key == "누름") g.startsWith(w) else g == w
    }

    @Test fun replayAll() {
        val files = dir.listFiles { f -> f.name.endsWith(".txt") }.orEmpty().sortedBy { it.name }
        assertTrue("화면 기록 파일이 없음: ${dir.absolutePath}", files.isNotEmpty())
        val problems = mutableListOf<String>()
        for (f in files) {
            val c = load(f)
            val got = actual(c)
            if (c.expect.isEmpty()) {
                problems += "${c.file}: '기대' 줄이 없음. 지금 코드가 읽은 값 (맞는지 보고 붙여 넣기):\n" +
                    got.entries.joinToString("\n") { "기대 ${it.key}: ${it.value}" }
                continue
            }
            val bad = c.expect.filter { (k, v) -> !same(k, v, got[k]) }
            if (bad.isNotEmpty()) {
                problems += "${c.file} — ${c.desc}\n" + bad.joinToString("\n") { (k, v) -> "  $k: 기대 '$v' ↔ 지금 '${got[k] ?: "없음"}'" }
            }
        }
        if (problems.isNotEmpty()) fail("예전에 문제 났던 실제 화면을 지금 코드가 다르게 읽습니다 (${problems.size}개):\n\n" + problems.joinToString("\n\n"))
    }
}
