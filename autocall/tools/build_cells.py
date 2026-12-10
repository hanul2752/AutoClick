# 위치정보요약DB(entrc, UTF-8) → 바로콜 지도 칸 자료 (cells.tsv, cellnames.tsv)
import sys, collections, math
from pyproj import Transformer
LAT0, LON0, DLAT, DLON = 36.0, 126.5, 0.00225, 0.0028
AREAS = ("청주시", "진천군", "음성군", "증평군")
tr = Transformer.from_crs("EPSG:5179", "EPSG:4326", always_xy=True)
src, out_dir = sys.argv[1], sys.argv[2]
road_cells = collections.defaultdict(collections.Counter)   # (sgg, road, num) -> cells
name_cells = collections.defaultdict(collections.Counter)   # (sgg, name) -> cells
name_places = collections.defaultdict(set)
rows = []
with open(src, encoding="utf-8") as f:
    for line in f:
        p = line.rstrip("\r\n").split("|")
        if len(p) < 18 or not p[4].startswith(AREAS) or not p[16] or not p[17]:
            continue
        if p[8] == "1":  # 지하
            continue
        rows.append(p)
xs = [float(p[16]) for p in rows]; ys = [float(p[17]) for p in rows]
lons, lats = tr.transform(xs, ys)
for p, lat, lon in zip(rows, lats, lons):
    sgg = p[4].replace(" ", "")
    cell = f"{math.floor((lat - LAT0) / DLAT)}:{math.floor((lon - LON0) / DLON)}"
    road_cells[(sgg, p[7], int(p[9]))][cell] += 1
    nm = p[11].replace(" ", "")
    if len(nm) >= 3 and not nm.isdigit():
        name_cells[(sgg, nm)][cell] += 1
        name_places[nm].add(cell)
# 도로: 건물번호 순서대로, 이웃 번호가 같은 칸이면 범위로 묶는다
by_road = collections.defaultdict(list)
for (sgg, road, num), c in road_cells.items():
    by_road[(sgg, road)].append((num, c.most_common(1)[0][0]))
lines = []
for (sgg, road), lst in sorted(by_road.items()):
    lst.sort()
    s = e = lst[0][0]; cell = lst[0][1]
    for num, c in lst[1:]:
        if c == cell:
            e = num
        else:
            lines.append(f"{sgg}\t{road}\t{s}\t{e}\t{cell}"); s = e = num; cell = c
    lines.append(f"{sgg}\t{road}\t{s}\t{e}\t{cell}")
open(f"{out_dir}/cells.tsv", "w", encoding="utf-8").write("\n".join(lines) + "\n")
# 건물 이름: 여러 곳(250m 칸 20개 넘게)에 흩어진 흔한 이름은 뺀다
nl = []
for (sgg, nm), c in sorted(name_cells.items()):
    if len(name_places[nm]) > 20:
        continue
    nl.append(f"{sgg}\t{nm}\t{c.most_common(1)[0][0]}")
open(f"{out_dir}/cellnames.tsv", "w", encoding="utf-8").write("\n".join(nl) + "\n")
print(len(rows), "entrances,", len(road_cells), "addresses,", len(lines), "road ranges,", len(nl), "names")
