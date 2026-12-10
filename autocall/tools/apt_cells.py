# 공동주택(아파트)이 있는 250m 칸 목록: 건물정보(build, 공동주택여부=1)와 위치정보요약DB(entrc)를 도로명·건물번호로 이어 좌표를 얻는다.
# 사용: python3 apt_cells.py build_utf8.txt entrc_utf8.txt out.json  (선우 규칙: 아파트가 있는 칸은 모두 기본 칠하기에 넣는다)
import sys, math, json
from pyproj import Transformer
LAT0, LON0, DLAT, DLON = 36.0, 126.5, 0.00225, 0.0028
A = ("청주시", "증평군", "진천군", "음성군")
tr = Transformer.from_crs("EPSG:5179", "EPSG:4326", always_xy=True)
keys = set()
for line in open(sys.argv[1], encoding="utf-8"):
    p = line.rstrip("\r\n").split("|")
    if len(p) > 26 and p[2].startswith(A) and p[26] == "1":
        keys.add((p[8], p[10], p[11], p[12]))
xy = []
for line in open(sys.argv[2], encoding="utf-8"):
    p = line.rstrip("\r\n").split("|")
    if len(p) >= 18 and p[16] and p[4].startswith(A) and (p[6], p[8], p[9], p[10]) in keys:
        xy.append((float(p[16]), float(p[17])))
lons, lats = tr.transform([x for x, _ in xy], [y for _, y in xy])
cells = sorted({f"{math.floor((la - LAT0) / DLAT)}:{math.floor((lo - LON0) / DLON)}" for lo, la in zip(lons, lats)})
json.dump(cells, open(sys.argv[3], "w")); print(len(xy), "entrances,", len(cells), "cells")
