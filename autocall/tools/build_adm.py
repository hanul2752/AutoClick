# 행정동 경계(vuski/admdongkor, 통계청 SGIS 공공누리 1유형) → 충북·충남·세종만 단순화해 autocall/src/main/assets/adm.json
# 리 경계는 build_li.py 가 adm.json 뒤에 덧붙인다 (이 스크립트는 동 경계만 새로 만든다: 돌리면 리가 빠지므로 build_li.py 를 이어서 돌릴 것)
import json, sys, math
src, out = sys.argv[1], sys.argv[2]
TOL = 0.00006
def dp(pts, tol):
    if len(pts) < 3: return pts
    keep = [False]*len(pts); keep[0]=keep[-1]=True; st=[(0,len(pts)-1)]
    while st:
        a,b = st.pop(); (x1,y1),(x2,y2)=pts[a],pts[b]; dx,dy=x2-x1,y2-y1; L=math.hypot(dx,dy); m=-1; mi=-1
        for i in range(a+1,b):
            x,y=pts[i]
            d = math.hypot(x-x1,y-y1) if L==0 else abs(dy*(x-x1)-dx*(y-y1))/L
            if d>m: m,mi=d,i
        if m>tol: keep[mi]=True; st+= [(a,mi),(mi,b)]
    return [p for p,k in zip(pts,keep) if k]
d = json.load(open(src))
res = []
for f in d['features']:
    p = f['properties']
    if p['sidonm'] not in ('충청북도','충청남도','세종특별자치시'): continue
    g = f['geometry']; polys = g['coordinates'] if g['type']=='MultiPolygon' else [g['coordinates']]
    rings = []
    for poly in polys:
        r = dp([(x,y) for x,y in poly[0]], TOL)   # 바깥 고리만
        if len(r) >= 4: rings.append([[round(x,5),round(y,5)] for x,y in r])
    nm = p['adm_nm'].split(' ')
    if p['adm_nm']=='충청북도 음성군 대소면': nm[-1]='대소읍'  # 2026-03-25 승격
    res.append({"s": ' '.join(nm[1:-1]) if len(nm)>2 else '', "n": nm[-1], "p": rings})
json.dump(res, open(out,'w'), ensure_ascii=False, separators=(',',':'))
print(len(res))
