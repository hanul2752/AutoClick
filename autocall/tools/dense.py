import sys, collections, math, json
from pyproj import Transformer
LAT0, LON0, DLAT, DLON = 36.0, 126.5, 0.00225, 0.0028
tr = Transformer.from_crs("EPSG:5179", "EPSG:4326", always_xy=True)
KEEP = ("주택", "근린생활시설", "업무시설", "유통시설", "숙박시설", "교육및복지시설", "의료시설", "문화/관광/레저시설")
def scope(p):
    s, e = p[4], p[5]
    return s.startswith("청주시") or s == "증평군" or ((s == "진천군" and e == "덕산읍") or (s == "음성군" and e == "맹동면")) and 1001800 <= float(p[16]) <= 1005600 and 1876600 <= float(p[17]) <= 1880400
rows = []
allpts = []
with open(sys.argv[1], encoding="utf-8") as f:
    for line in f:
        p = line.rstrip("\r\n").split("|")
        if len(p) < 18 or not p[16]: continue
        if not (p[4].startswith(("청주시", "증평군", "진천군", "음성군"))): continue
        rows.append(p)
lons, lats = tr.transform([float(p[16]) for p in rows], [float(p[17]) for p in rows])
score = collections.Counter(); apt = collections.Counter(); bld = collections.Counter()
pts = []
for p, lat, lon in zip(rows, lats, lons):
    pts.append((lon, lat))
    if not scope(p): continue
    bld[(math.floor((lat - LAT0) / DLAT), math.floor((lon - LON0) / DLON))] += 1  # 건물 아무거나 (칠한 곳 한 칸 바깥 넓히기용)
    uses = p[13].split(",")
    if not any(u in KEEP for u in uses): continue
    c = (math.floor((lat - LAT0) / DLAT), math.floor((lon - LON0) / DLON))
    w = 1
    if "주택" in uses and (p[11] != "" or p[14] == "1"): w = 15; apt[c] += 1
    if p[4] in ('진천군', '음성군'): w *= 3  # 혁신도시는 고층 아파트라 출입구 수가 적다
    score[c] += w
json.dump({"score": {f"{k[0]}:{k[1]}": v for k, v in score.items()}, "apt": {f"{k[0]}:{k[1]}": v for k, v in apt.items()}, "bld": {f"{k[0]}:{k[1]}": v for k, v in bld.items()}, "pts": pts[::3]}, open("/tmp/ent/dense.json", "w"))
vals = sorted(score.values(), reverse=True)
for t in (20, 40, 60, 80, 120): print(t, sum(1 for v in vals if v >= t))
