import json, sys, collections, math
d = json.load(open("/tmp/ent/dense.json")); S = {tuple(map(int, k.split(":"))): v for k, v in d["score"].items()}
T, MINC = int(sys.argv[1]), int(sys.argv[2])
nb = lambda r, c: [(r+i, c+j) for i in (-1,0,1) for j in (-1,0,1)]
sm = {k: sum(S.get(x, 0) for x in nb(*k)) for k in set(x for k in S for x in nb(*k))}
sel = {k for k, v in sm.items() if v >= T and S.get(k, 0) > 0}
# 작은 덩어리 빼기
seen, keep = set(), set()
for k in sel:
    if k in seen: continue
    comp, st = [], [k]; seen.add(k)
    while st:
        x = st.pop(); comp.append(x)
        for y in nb(*x):
            if y in sel and y not in seen: seen.add(y); st.append(y)
    if len(comp) >= MINC: keep |= set(comp)
# 혁신도시(진천 덕산·음성 맹동): 고층 아파트라 출입구가 적어 따로 낮은 기준
LAT0, LON0, DLAT, DLON = 36.0, 126.5, 0.00225, 0.0028
for (r, c), v in S.items():
    lat, lon = LAT0 + r * DLAT, LON0 + c * DLON
    if 36.885 < lat < 36.925 and 127.515 < lon < 127.565 and v >= 20: keep.add((r, c))
# 도시 안 산업단지(선우 요청): 청주 일반산업단지·테크노폴리스(외북·향정·송정·화계·문암동). 공장은 출입구가 적어 범위로 칠한다.
from matplotlib.path import Path
IND = [(36.637,127.417),(36.637,127.454),(36.660,127.454),(36.672,127.463),(36.681,127.459),(36.682,127.443),(36.669,127.440),
       (36.662,127.437),(36.666,127.432),(36.667,127.420),(36.655,127.418),(36.645,127.415)]
ind = Path([(lo, la) for la, lo in IND])
for r in range(math.floor((36.63-LAT0)/DLAT), math.floor((36.69-LAT0)/DLAT)+1):
    for c in range(math.floor((127.41-LON0)/DLON), math.floor((127.47-LON0)/DLON)+1):
        if ind.contains_point((LON0+(c+.5)*DLON, LAT0+(r+.5)*DLAT)): keep.add((r, c))
# 구멍 메우기
for _ in range(2):
    add = {k for k in set(x for k in keep for x in nb(*k)) if k not in keep and sum(1 for x in nb(*k) if x in keep) >= 6}
    keep |= add
# 한 칸(약 250m) 바깥: 칠한 칸 바로 옆이고 건물이 있으면 칠한다 (선우: 도시를 살짝 벗어나도 건물이 보이면).
B = {tuple(map(int, k.split(":"))): v for k, v in d.get("bld", {}).items()}
keep |= {k for k in set(x for k in keep for x in nb(*k)) if k not in keep and B.get(k, 0) >= 1}
# 넓힌 뒤 남은 구멍(사방이 칠한 칸)도 메운다
keep |= {k for k in set(x for k in keep for x in nb(*k)) if k not in keep and sum(1 for x in nb(*k) if x in keep) >= 7}
json.dump([f"{r}:{c}" for r, c in sorted(keep)], open(sys.argv[3], "w")); print(len(keep))
