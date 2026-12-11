# 위치정보요약DB(entrc, cp949) → 동 이름별 칸 분포 (dongs.tsv: 시군구 \t 동 \t 칸=건물수,칸=건물수...)
import sys, collections, math, re
from pyproj import Transformer
LAT0, LON0, DLAT, DLON = 36.0, 126.5, 0.00225, 0.0028
AREAS = ("청주시", "진천군", "음성군", "증평군")
tr = Transformer.from_crs("EPSG:5179", "EPSG:4326", always_xy=True)
src, out = sys.argv[1], sys.argv[2]
rows = []
with open(src, encoding="cp949", errors="replace") as f:
    for line in f:
        p = line.rstrip("\r\n").split("|")
        if len(p) < 18 or not p[4].startswith(AREAS) or not p[16] or not p[17] or p[8] == "1":
            continue
        rows.append(p)
lons, lats = tr.transform([float(p[16]) for p in rows], [float(p[17]) for p in rows])
d = collections.defaultdict(collections.Counter)
seen = set()
for p, lat, lon in zip(rows, lats, lons):
    key = (p[4], p[7], p[9], p[10])  # 건물 하나에 출입구 여러 개 → 한 번만
    if key in seen: continue
    seen.add(key)
    sgg = p[4].replace(" ", "")
    cell = f"{math.floor((lat - LAT0) / DLAT)}:{math.floor((lon - LON0) / DLON)}"
    names = {p[5], p[15]}
    names |= {re.sub(r"제(\d)", r"\1", n) for n in names}  # 행정동 '강서제1동' → '강서1동'도
    for dong in names:
        if dong.endswith(("동", "가")) and "." not in dong:  # '용담.명암.산성동' 같은 묶음 이름은 뺀다
            d[(sgg, dong)][cell] += 1
lines = [f"{s}\t{n}\t" + ",".join(f"{c}={k}" for c, k in cnt.most_common()) for (s, n), cnt in sorted(d.items())]
open(out, "w", encoding="utf-8").write("\n".join(lines) + "\n")
print(len(lines), "dongs")
