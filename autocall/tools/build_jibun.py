# 건물DB(build_*, cp949) + 위치정보요약DB(entrc_*, cp949) → 지번 → 칸 (jibun.tsv)
# 한 줄: 시군구 \t 동·리 이름 \t 지번 본번 시작 \t 끝 \t 칸 (같은 칸인 이웃 본번을 묶음, 산 번지는 뺌, '화산리(華山)'의 한자는 뗌)
# 사용: python3 build_jibun.py build_chungbuk.txt entrc_chungbuk.txt 출력.tsv
import sys, collections, math, re
from pyproj import Transformer
LAT0, LON0, DLAT, DLON = 36.0, 126.5, 0.00225, 0.0028
AREAS = ("청주시", "진천군", "음성군", "증평군")
tr = Transformer.from_crs("EPSG:5179", "EPSG:4326", always_xy=True)
bld, ent, out = sys.argv[1:4]
pts = {}
rows = []
with open(ent, encoding="cp949", errors="replace") as f:
    for line in f:
        p = line.rstrip("\r\n").split("|")
        if len(p) < 18 or not p[4].startswith(AREAS) or not p[16] or not p[17] or p[8] == "1":
            continue
        rows.append(p)
lons, lats = tr.transform([float(p[16]) for p in rows], [float(p[17]) for p in rows])
for p, lat, lon in zip(rows, lats, lons):
    pts.setdefault((p[4], p[7], p[9], p[10]), f"{math.floor((lat - LAT0) / DLAT)}:{math.floor((lon - LON0) / DLON)}")
lots = collections.defaultdict(collections.Counter)  # (sgg, 동·리, 본번) -> 칸
with open(bld, encoding="cp949", errors="replace") as f:
    for line in f:
        p = line.rstrip("\r\n").split("|")
        if len(p) < 13 or not p[2].startswith(AREAS) or p[5] == "1" or not p[6].isdigit():
            continue
        cell = pts.get((p[2], p[9], p[11], p[12]))
        if cell:
            lots[(p[2].replace(" ", ""), re.sub(r"\(.*?\)", "", p[4] or p[3]), int(p[6]))][cell] += 1
by = collections.defaultdict(list)
for (sgg, place, num), c in lots.items():
    by[(sgg, place)].append((num, c.most_common(1)[0][0]))
lines = []
for (sgg, place), lst in sorted(by.items()):
    lst.sort()
    s = e = lst[0][0]; cell = lst[0][1]
    for num, c in lst[1:]:
        if c == cell:
            e = num
        else:
            lines.append(f"{sgg}\t{place}\t{s}\t{e}\t{cell}"); s = e = num; cell = c
    lines.append(f"{sgg}\t{place}\t{s}\t{e}\t{cell}")
open(out, "w", encoding="utf-8").write("\n".join(lines) + "\n")
print(len(lots), "lots,", len(lines), "ranges")
