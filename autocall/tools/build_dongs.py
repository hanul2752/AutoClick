# 건물DB(build_*) + 위치정보요약DB(entrc_*, 둘 다 cp949) → 동·리 이름별 칸 분포
# dongs.tsv 한 줄: 시군구 \t 동·리 이름 \t 칸=건물수,칸=건물수...
# 사용: python3 build_dongs.py build_chungbuk.txt entrc_chungbuk.txt 출력.tsv
import sys, collections, math, re
from pyproj import Transformer
LAT0, LON0, DLAT, DLON = 36.0, 126.5, 0.00225, 0.0028
AREAS = ("청주시", "진천군", "음성군", "증평군")
tr = Transformer.from_crs("EPSG:5179", "EPSG:4326", always_xy=True)
bld, ent, out = sys.argv[1:4]
rows = []
with open(ent, encoding="cp949", errors="replace") as f:
    for line in f:
        p = line.rstrip("\r\n").split("|")
        if len(p) < 18 or not p[4].startswith(AREAS) or not p[16] or not p[17] or p[8] == "1":
            continue
        rows.append(p)
lons, lats = tr.transform([float(p[16]) for p in rows], [float(p[17]) for p in rows])
d = collections.defaultdict(collections.Counter)
cell_of = {}
for p, lat, lon in zip(rows, lats, lons):
    key = (p[4], p[7], p[9], p[10])  # 건물 하나에 출입구 여러 개 → 한 번만
    if key in cell_of: continue
    cell = f"{math.floor((lat - LAT0) / DLAT)}:{math.floor((lon - LON0) / DLON)}"
    cell_of[key] = cell
    sgg = p[4].replace(" ", "")
    names = {p[5], p[15]}
    names |= {re.sub(r"제(\d)", r"\1", n) for n in names}  # 행정동 '강서제1동' → '강서1동'도
    for dong in names:
        if dong.endswith(("동", "가")) and "." not in dong:  # '용담.명암.산성동' 같은 묶음 이름은 뺀다
            d[(sgg, dong)][cell] += 1
# 리: 건물DB에만 있다 (도로명·건물번호로 위치를 잇는다)
seen = set()
with open(bld, encoding="cp949", errors="replace") as f:
    for line in f:
        p = line.rstrip("\r\n").split("|")
        if len(p) < 13 or not p[2].startswith(AREAS) or not p[4]:
            continue
        key = (p[2], p[9], p[11], p[12])
        if key in seen or key not in cell_of: continue
        seen.add(key)
        d[(p[2].replace(" ", ""), re.sub(r"\(.*?\)", "", p[4]))][cell_of[key]] += 1
lines = [f"{s}\t{n}\t" + ",".join(f"{c}={k}" for c, k in cnt.most_common()) for (s, n), cnt in sorted(d.items())]
open(out, "w", encoding="utf-8").write("\n".join(lines) + "\n")
print(len(lines), "dongs·ris")
