import json, sys, collections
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
# 구멍 메우기
for _ in range(2):
    add = {k for k in set(x for k in keep for x in nb(*k)) if k not in keep and sum(1 for x in nb(*k) if x in keep) >= 6}
    keep |= add
json.dump([f"{r}:{c}" for r, c in sorted(keep)], open(sys.argv[3], "w")); print(len(keep))
