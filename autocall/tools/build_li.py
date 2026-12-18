# 리 경계(juso.go.kr '구역의 도형' TL_SCCO_LI, EPSG:5179) → 충북·충남·세종만 단순화해 adm.json 뒤에 r:1 로 덧붙임 (다시 돌려도 같은 결과)
# 쓰는 법: python3 -I build_li.py <adm.json> <TL_SCCO_LI 폴더 1> [폴더 2 ...]  (각 폴더에 TL_SCCO_LI.*, TL_SCCO_SIG.*, TL_SCCO_EMD.* 필요)
import json, sys, math, os
import shapefile
from pyproj import Transformer
TOL = 0.00015   # 약 15m. 6m(동 경계와 같은 값)로 하면 리 경계만 9MB라 늘림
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
tr = Transformer.from_crs(5179, 4326, always_xy=True)
adm_path = sys.argv[1]
adm = [a for a in json.load(open(adm_path)) if not a.get('r')]
out = []
for d in sys.argv[2:]:
    sig = {r[0]: r[2].replace(' ', '') for r in shapefile.Reader(os.path.join(d,'TL_SCCO_SIG'), encoding='cp949').iterRecords()}
    emd = {r[0]: r[2] for r in shapefile.Reader(os.path.join(d,'TL_SCCO_EMD'), encoding='cp949').iterRecords()}
    rd = shapefile.Reader(os.path.join(d,'TL_SCCO_LI'), encoding='cp949')
    for sh, rec in zip(rd.iterShapes(), rd.iterRecords()):
        cd, nm = rec[0], rec[2]
        s = sig[cd[:5]]
        if s.startswith('세종'): s = '세종시'
        pts = sh.points; parts = list(sh.parts)+[len(pts)]
        rings = []
        for i in range(len(parts)-1):
            ring = pts[parts[i]:parts[i+1]]
            area = sum(ring[k][0]*ring[k+1][1]-ring[k+1][0]*ring[k][1] for k in range(len(ring)-1))
            if area >= 0: continue   # 시계방향(음수)만 바깥 고리, 구멍은 뺀다
            ll = [tr.transform(x,y) for x,y in ring]
            r = dp(ll, TOL)
            if len(r) >= 4: rings.append([[round(x,5),round(y,5)] for x,y in r])
        if rings: out.append({"s": s, "n": nm, "u": emd.get(cd[:8], ''), "p": rings, "r": 1})
json.dump(adm+out, open(adm_path,'w'), ensure_ascii=False, separators=(',',':'))
print(len(adm), len(out))
