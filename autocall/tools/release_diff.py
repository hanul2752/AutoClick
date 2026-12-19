#!/usr/bin/env python3
"""배포 전 점검: 직전 배포본(태그 autocall-v*)과 지금 코드를 비교해 PR 설명에 붙일 요약을 만든다.

사용: python3 autocall/tools/release_diff.py [직전 기준(태그/커밋, 기본: 가장 높은 autocall-v 태그)] [비교 대상(기본 HEAD)]
출력: 마크다운 (바뀐 파일, 바뀐 숫자·치수·색·기본값 줄, 기준값 시험 변경 여부). 코드는 바꾸지 않는다.
얕은 복제(shallow)라 태그가 없으면 `git fetch --depth=1 origin tag <태그>`로 받아 온다.
"""
import re
import subprocess
import sys

MOD = "autocall/"
SRC = MOD + "src/main/"
GUARD = MOD + "src/test/java/com/hanul/autocall/InvariantsTest.kt"
# 바뀌면 사용자가 바로 눈치채는 곳 (플로팅 메뉴·마크·색·저장 방식·판정 시간/요금).
WATCH = {
    "Controller.kt": "플로팅 메뉴(크기·위치·색)", "StateIcon.kt": "마크 모양", "Ui.kt": "색·공통 모양·저장값(Prefs)",
    "Engine.kt": "판정·누르기 시간", "Rules.kt": "설정 기본값·저장 형식", "FareTable.kt": "요금 기준표",
}
# 숫자·치수·색·기본값이 든 줄만 골라 보여 준다.
INTERESTING = re.compile(
    r"0x[0-9A-Fa-f]{6,8}|\bdp\(|\bsdp\(|const val|\bvar \w+\s*(:\s*\w+)?\s*=|\bval \w+\s*=\s*[-\d]|\d+(\.\d+)?f\b|\d+L\b|getInt\(|getBoolean\(|getString\(|\.put\(\"|elevation|radius|Radius|strokeWidth|LayoutParams")


def git(*a, check=True):
    r = subprocess.run(["git", *a], capture_output=True, text=True)
    if check and r.returncode:
        sys.exit(f"git {' '.join(a)} 실패: {r.stderr.strip()}")
    return r.stdout


def latest_tag():
    tags = [t for t in git("tag", "--list", "autocall-v*").split() if re.fullmatch(r"autocall-v\d+\.\d+\.\d+", t)]
    if not tags:
        r = git("ls-remote", "--tags", "origin", "refs/tags/autocall-v*", check=False)
        tags = [x.split("refs/tags/")[1] for x in r.splitlines() if re.search(r"autocall-v\d+\.\d+\.\d+$", x)]
    if not tags:
        sys.exit("직전 배포 태그(autocall-v*)를 못 찾음. 기준을 직접 넣어 주세요.")
    return max(tags, key=lambda t: tuple(map(int, t.split("-v")[1].split("."))))


def ensure(ref):
    if subprocess.run(["git", "rev-parse", "--verify", "-q", ref + "^{commit}"], capture_output=True).returncode == 0:
        return
    git("fetch", "--depth=1", "origin", "tag", ref, check=False)
    git("rev-parse", "--verify", ref + "^{commit}")


def version(ref):
    t = git("show", f"{ref}:{MOD}build.gradle.kts", check=False)
    m = re.search(r'versionName\s*=\s*"([^"]+)"', t)
    c = re.search(r"versionCode\s*=\s*(\d+)", t)
    return (m.group(1) if m else "?", c.group(1) if c else "?")


def main():
    base = sys.argv[1] if len(sys.argv) > 1 else latest_tag()
    head = sys.argv[2] if len(sys.argv) > 2 else "HEAD"
    ensure(base)
    bv, hv = version(base), version(head)
    names = git("diff", "--numstat", base, head, "--", MOD).splitlines()
    files = []
    for line in names:
        a, d, p = line.split("\t", 2)
        files.append((p, a, d))
    out = [f"## 배포 전 변경 점검: `{base}` → `{head}`", "", f"- 버전: {bv[0]} (code {bv[1]}) → {hv[0]} (code {hv[1]})"]
    if hv[1].isdigit() and bv[1].isdigit() and int(hv[1]) <= int(bv[1]):
        out.append(f"- ⚠ versionCode가 올라가지 않았습니다 ({bv[1]} → {hv[1]}): 설치가 안 됩니다.")
    out += ["", "### 바뀐 파일", "", "| 파일 | + | − | 비고 |", "|---|---|---|---|"]
    for p, a, d in files:
        note = WATCH.get(p.rsplit("/", 1)[-1], "") if p.startswith(SRC) else ""
        out.append(f"| `{p[len(MOD):]}` | {a} | {d} | {note} |")
    if not files:
        out.append("| (바뀐 파일 없음) | | | |")
    out += ["", "### 바뀐 숫자·치수·색·기본값 줄 (main 코드)", ""]
    shown = 0
    for p, _, _ in files:
        if not (p.startswith(SRC) and p.endswith(".kt")):
            continue
        diff = git("diff", "-U0", base, head, "--", p)
        minus, plus, rows = [], [], []
        for l in diff.splitlines():
            if l.startswith("---") or l.startswith("+++"):
                continue
            if l[:1] == "-" and INTERESTING.search(l):
                minus.append(l[1:].strip())
            elif l[:1] == "+" and INTERESTING.search(l):
                plus.append(l[1:].strip())
        if minus or plus:
            shown += 1
            out.append(f"**`{p[len(MOD):]}`**")
            out.append("```diff")
            out += [f"- {x}" for x in minus[:60]] + [f"+ {x}" for x in plus[:60]]
            if len(minus) > 60 or len(plus) > 60:
                out.append("... (60줄까지만 표시)")
            out += ["```", ""]
    if not shown:
        out += ["(없음)", ""]
    watched = [p for p, _, _ in files if p.startswith(SRC) and p.rsplit("/", 1)[-1] in WATCH]
    guard_changed = any(p == GUARD for p, _, _ in files)
    out += ["### 기준값 시험", ""]
    if guard_changed:
        out.append("- `InvariantsTest.kt`가 바뀌었습니다: 기준값을 의도해서 바꾼 것인지 위 diff와 대조하세요 (아래 PR 설명에 '기준값 변경' 이유를 적을 것).")
    elif watched:
        out.append("- 기준값 시험은 안 바뀌었습니다. 시험이 통과하면 고정된 값은 그대로입니다. CI의 `testReleaseUnitTest` 결과를 확인하세요.")
    else:
        out.append("- 감시 대상 파일(플로팅·마크·색·판정·설정·요금표)은 바뀌지 않았습니다.")
    out += ["", "### 요청 범위 확인용", "", "- [ ] 위 '바뀐 파일'이 모두 이번 요청과 관련 있다",
            "- [ ] 위 '바뀐 줄'에 요청하지 않은 크기·위치·색·기본값 변경이 없다", ""]
    print("\n".join(out))


if __name__ == "__main__":
    main()
