"""Pueblo costero ficticio para las maquetas. Unidades = metros. Eje y hacia abajo."""
import math, random, pickle
import numpy as np
from shapely.geometry import LineString, Polygon, Point, MultiLineString, MultiPolygon, box
from shapely.ops import unary_union, polygonize, substring, linemerge
from shapely import affinity
from scipy.spatial import Voronoi
import networkx as nx

R = random.Random(11)


def catmull(pts, n=10, closed=False):
    pts = [np.array(p, float) for p in pts]
    P = ([pts[-1]] + pts + [pts[0], pts[1]]) if closed else ([pts[0]] + pts + [pts[-1]])
    out = []
    for i in range(1, len(P) - 2):
        p0, p1, p2, p3 = P[i - 1], P[i], P[i + 1], P[i + 2]
        for t in np.linspace(0, 1, n, endpoint=False):
            t2, t3 = t * t, t * t * t
            out.append(0.5 * ((2 * p1) + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2
                              + (-p0 + 3 * p1 - 3 * p2 + p3) * t3))
    if not closed:
        out.append(P[-2])
    return [(float(p[0]), float(p[1])) for p in out]


def blob(cx, cy, rx, ry, jitter=0.18, n=14, seed=0):
    rr = random.Random(seed)
    pts = []
    for i in range(n):
        a = 2 * math.pi * i / n
        k = 1 + rr.uniform(-jitter, jitter)
        pts.append((cx + math.cos(a) * rx * k, cy + math.sin(a) * ry * k))
    return Polygon(catmull(pts, 8, closed=True))


def polys(g):
    if g.is_empty:
        return []
    if isinstance(g, Polygon):
        return [g]
    if isinstance(g, MultiPolygon):
        return list(g.geoms)
    return [p for p in getattr(g, 'geoms', []) if isinstance(p, Polygon)]


def lines(g):
    if g.is_empty:
        return []
    if isinstance(g, LineString):
        return [g]
    out = []
    for p in getattr(g, 'geoms', []):
        out += lines(p)
    return out


# ---------------------------------------------------------------- costa y agua
coast = LineString(catmull([(2700, 760), (2440, 1060), (2300, 1380), (2210, 1700), (2060, 2020),
                            (1930, 2330), (1800, 2650), (1700, 2980), (1650, 3400)], 10))
sea = Polygon(list(coast.coords) + [(3400, 3400), (3400, 700)])
river_line = LineString(catmull([(-80, 1500), (240, 1470), (560, 1540), (860, 1690), (1160, 1820),
                                 (1460, 1990), (1720, 2160), (1940, 2250), (2120, 2290)], 10))
river = river_line.buffer(15, cap_style=2).difference(box(-200, -200, 3400, 3400).difference(box(-200, -200, 3400, 3400)))
water = unary_union([sea, river])
land_clip = box(-400, -400, 3200, 3600).difference(water)

beach = coast.buffer(46, cap_style=2).difference(sea)
beach = beach.difference(river.buffer(4))

# ---------------------------------------------------------------- relieve (para el perfil de bici)
HILL = (520, 600)


def elevation(x, y):
    d2 = (x - HILL[0]) ** 2 + ((y - HILL[1]) * 1.15) ** 2
    town = 14 - 10 * max(0.0, min(1.0, (x - 900) / 1300))
    return max(1.0, town + 104 * math.exp(-d2 / (2 * 290 ** 2)))


# ---------------------------------------------------------------- viario
roads = []  # dicts: geom, cls, name, bridge


def add(coords, cls, name=None, smooth=0, bridge=False):
    pts = catmull(coords, smooth) if smooth else coords
    roads.append(dict(geom=LineString(pts), cls=cls, name=name, bridge=bridge))


# Autovía (doble calzada) y enlace
aut = LineString(catmull([(-300, 300), (500, 215), (1250, 250), (1950, 330), (2700, 520)], 12))
for off in (-8, 8):
    g = aut.offset_curve(off)
    roads.append(dict(geom=g, cls='motorway', name='Autovía', bridge=False))
add([(1540, 318), (1560, 360), (1575, 430), (1560, 520)], 'secondary', 'Enlace Norte', smooth=6)

# Casco antiguo (Voronoi)
OLD_C = (820, 1235)
old_region = blob(OLD_C[0], OLD_C[1], 285, 215, jitter=0.10, n=12, seed=3)
seeds = []
while len(seeds) < 70:
    x = R.uniform(OLD_C[0] - 330, OLD_C[0] + 330)
    y = R.uniform(OLD_C[1] - 260, OLD_C[1] + 260)
    if old_region.buffer(40).contains(Point(x, y)) and all((x - a) ** 2 + (y - b) ** 2 > 44 ** 2 for a, b in seeds):
        seeds.append((x, y))
PLAZA_C = (835, 1215)
seeds.append(PLAZA_C)
vor = Voronoi(np.array(seeds))
old_edges = []
for (a, b) in vor.ridge_vertices:
    if a < 0 or b < 0:
        continue
    seg = LineString([vor.vertices[a], vor.vertices[b]]).intersection(old_region)
    for s in lines(seg):
        if s.length > 6:
            old_edges.append(s)
plaza_cell = None
reg = vor.regions[vor.point_region[len(seeds) - 1]]
if -1 not in reg:
    plaza_cell = Polygon([vor.vertices[i] for i in reg]).intersection(old_region).buffer(-3)
for s in old_edges:
    roads.append(dict(geom=s, cls='living', name=None, bridge=False))
roads.append(dict(geom=LineString(old_region.exterior.coords), cls='tertiary', name='Ronda del Casco', bridge=False))

# Ensanche: cuadrícula girada
def grid(origin, ang, bw, bh, cols, rows, clip, names_v, names_h, prefix):
    ox, oy = origin
    out = []
    ca, sa = math.cos(math.radians(ang)), math.sin(math.radians(ang))
    def T(x, y):
        return (ox + x * ca - y * sa, oy + x * sa + y * ca)
    for i in range(cols + 1):
        g = LineString([T(i * bw, -4), T(i * bw, rows * bh + 4)]).intersection(clip)
        for s in lines(g):
            out.append(dict(geom=s, cls='residential', name=names_v[i % len(names_v)], key=f'{prefix}v{i}'))
    for j in range(rows + 1):
        g = LineString([T(-4, j * bh), T(cols * bw + 4, j * bh)]).intersection(clip)
        for s in lines(g):
            out.append(dict(geom=s, cls='residential', name=names_h[j % len(names_h)], key=f'{prefix}h{j}'))
    hull = Polygon([T(0, 0), T(cols * bw, 0), T(cols * bw, rows * bh), T(0, rows * bh)])
    return out, hull

ens_mask = blob(1640, 1230, 560, 470, jitter=0.08, n=12, seed=5).difference(old_region.buffer(20))
ens_clip = ens_mask.intersection(land_clip).difference(river.buffer(22))
NV = ['Calle Granada', 'Calle Sevilla', 'Calle Córdoba', 'Calle Jaén', 'Calle Málaga', 'Calle Cádiz',
      'Calle Huelva', 'Calle Murcia', 'Calle Almería', 'Calle Levante', 'Calle Poniente', 'Calle Marinos']
NH = ['Calle del Sol', 'Calle Luna', 'Calle Jazmín', 'Calle Almendro', 'Calle Olivo', 'Calle Rosales',
      'Calle Palmeras', 'Calle Limonero', 'Calle Buenavista', 'Calle Nueva', 'Calle Ancha', 'Calle Horno']
ens_roads, ens_hull = grid((1090, 760), -11, 96, 72, 13, 13, ens_clip, NV, NH, 'e')
for r in ens_roads:
    r['bridge'] = False
    roads.append(r)

south_mask = blob(1230, 2240, 470, 330, jitter=0.1, n=12, seed=9)
south_clip = south_mask.intersection(land_clip).difference(river.buffer(22))
NV2 = ['Calle Pescadores', 'Calle Faro', 'Calle Arena', 'Calle Coral', 'Calle Gaviota', 'Calle Brisa',
       'Calle Salinas', 'Calle Velero', 'Calle Ancla', 'Calle Timón']
NH2 = ['Calle Sirena', 'Calle Delfín', 'Calle Marea', 'Calle Espuma', 'Calle Duna', 'Calle Concha',
       'Calle Estrella', 'Calle Perla']
south_roads, south_hull = grid((790, 1880), 9, 92, 76, 11, 8, south_clip, NV2, NH2, 's')
for r in south_roads:
    r['bridge'] = False
    roads.append(r)

# Ejes principales
add([(1040, 1215), (1330, 1300), (1660, 1395), (1990, 1490), (2230, 1560)], 'primary', 'Avenida del Mar')
add([(1480, 520), (1450, 900), (1405, 1300), (1370, 1700), (1335, 2100), (1300, 2500)], 'primary',
    'Avenida de Andalucía', bridge=True)
add([(1560, 520), (1400, 560), (1150, 640), (960, 760), (880, 880), (860, 990), (880, 1030)], 'secondary',
    'Ronda Norte', smooth=5)
add([(1560, 520), (1760, 560), (1990, 640), (2200, 760), (2330, 900)], 'secondary', 'Ronda Norte', smooth=5)
add([(880, 1030), (955, 990), (975, 925), (905, 870), (780, 872), (690, 845), (648, 790), (700, 735),
     (756, 690), (715, 648), (650, 640)], 'tertiary', 'Carretera del Cerro', smooth=7)
add([(650, 640), (600, 618), (566, 596)], 'service', 'Camino del Castillo', smooth=4)
pm = coast.offset_curve(-70)
if sea.contains(pm.interpolate(0.5, normalized=True)):
    pm = coast.offset_curve(70)
pm = pm.intersection(box(-400, 700, 3200, 3000)).difference(river.buffer(1))
for s in lines(pm):
    roads.append(dict(geom=s, cls='tertiary', name='Paseo Marítimo', bridge=False))
pm2 = coast.offset_curve(-40) if not sea.contains(coast.offset_curve(-40).interpolate(0.5, normalized=True)) else coast.offset_curve(40)
for s in lines(pm2.intersection(box(-400, 800, 3200, 3000)).difference(river.buffer(1))):
    roads.append(dict(geom=s, cls='footway', name='Paseo peatonal', bridge=False))
# puentes del paseo y del casco sobre el río
add([(1905, 2150), (1955, 2330)], 'tertiary', 'Puente del Paseo', bridge=True)
add([(905, 1540), (880, 1760)], 'residential', 'Puente Viejo', bridge=True)
add([(1120, 1640), (1095, 1905)], 'footway', 'Pasarela del Río', bridge=True)

# Urbanización oeste (calles curvas)
add([(560, 1060), (470, 1110), (380, 1190), (330, 1300), (360, 1390)], 'residential', 'Calle Mirador', smooth=6)
add([(620, 1300), (520, 1320), (430, 1300), (380, 1190)], 'residential', 'Calle Pinar', smooth=6)
add([(560, 1060), (620, 1150), (620, 1300)], 'residential', 'Calle Cerezo', smooth=6)
add([(620, 1300), (560, 1400), (500, 1440)], 'residential', 'Calle Encina', smooth=6)

# Caminos y carril bici
add([(705, 1040), (672, 975), (628, 915), (598, 850), (584, 770), (560, 700), (548, 640), (556, 600)],
    'path', 'Sendero del Castillo', smooth=6)
add([(470, 470), (430, 540), (455, 620), (520, 690), (584, 770)], 'path', 'Sendero de la Muralla', smooth=6)
add([(556, 600), (500, 560), (470, 470)], 'path', None, smooth=4)
bike = river_line.offset_curve(-26)
if bike.interpolate(0.5, normalized=True).y > river_line.interpolate(0.5, normalized=True).y:
    bike = river_line.offset_curve(26)
bike = bike.intersection(box(250, 0, 1900, 3000))
for s in lines(bike):
    roads.append(dict(geom=s, cls='cycleway', name='Carril bici del Río', bridge=False))
add([(560, 1440), (430, 1450), (300, 1428), (262, 1402)], 'cycleway', 'Carril bici del Río', smooth=5)

# Parque de la Rambla (sur del río)
park = Polygon([(930, 1765), (1350, 1885), (1320, 2010), (1180, 1990), (960, 1905), (900, 1830)]).buffer(8)
for pts in ([(935, 1800), (1030, 1860), (1150, 1905), (1330, 1950)],
            [(1030, 1860), (1060, 1940)], [(1150, 1905), (1175, 1985)]):
    add(pts, 'footway', None, smooth=5)

# recorte: nada sobre el mar; nada cruza el río salvo puentes
clean = []
for r in roads:
    g = r['geom'].intersection(land_clip.buffer(0.5)) if not r['bridge'] else r['geom'].difference(sea)
    if r['cls'] == 'motorway':
        g = r['geom']
    for s in lines(g):
        if s.length > 4:
            clean.append(dict(r, geom=s))
roads = clean

# ---------------------------------------------------------------- red navegable
CLASS_RANK = dict(motorway=7, primary=6, secondary=5, tertiary=4, residential=3, living=2, service=2,
                  cycleway=1, footway=1, path=1)
all_lines = [r['geom'] for r in roads if r['cls'] != 'motorway']
noded = unary_union(all_lines)
segs = lines(noded)

from shapely.strtree import STRtree
src = [r for r in roads if r['cls'] != 'motorway']
tree = STRtree([r['geom'] for r in src])

G = nx.Graph()
def key(p):
    return (round(p[0], 1), round(p[1], 1))

for s in segs:
    mid = s.interpolate(0.5, normalized=True)
    idx = tree.query(mid.buffer(0.3))
    best = None
    for i in idx:
        r = src[i]
        if r['geom'].distance(mid) < 0.3:
            if best is None or CLASS_RANK[r['cls']] > CLASS_RANK[best['cls']]:
                best = r
    if best is None:
        continue
    a, b = key(s.coords[0]), key(s.coords[-1])
    if a == b:
        continue
    G.add_edge(a, b, geom=s, cls=best['cls'], name=best['name'], length=s.length)

# ---------------------------------------------------------------- manzanas y edificios
town_mask = unary_union([old_region.buffer(4), ens_mask, south_mask]).difference(water)
green = unary_union([blob(520, 610, 430, 370, jitter=0.16, n=14, seed=21), park]).difference(water)
green = green.difference(old_region.buffer(10)).difference(ens_mask.buffer(8))
faces = list(polygonize(unary_union([r['geom'] for r in roads if r['cls'] not in ('motorway',)])))
plaza = plaza_cell if plaza_cell is not None else Point(PLAZA_C).buffer(30)

HALF = dict(primary=8, secondary=7, tertiary=6.5, residential=6, living=4, service=4, cycleway=2.5,
            footway=2.5, path=2)
buildings = []


def lots(poly, dmin, dmax, wmin, wmax, rr):
    P = poly.simplify(0.8)
    if P.area < 60:
        return []
    d = rr.uniform(dmin, dmax)
    core = P.buffer(-d)
    ring = P.difference(core) if not core.is_empty and core.area > 30 else P
    cuts = []
    ext = list(P.exterior.coords)
    for (x0, y0), (x1, y1) in zip(ext[:-1], ext[1:]):
        L = math.hypot(x1 - x0, y1 - y0)
        if L < 4:
            continue
        ux, uy = (x1 - x0) / L, (y1 - y0) / L
        nx_, ny_ = -uy, ux
        t = rr.uniform(wmin, wmax)
        while t < L - 3:
            px, py = x0 + ux * t, y0 + uy * t
            cuts.append(LineString([(px - nx_ * (d + 4), py - ny_ * (d + 4)), (px + nx_ * (d + 4), py + ny_ * (d + 4))]))
            t += rr.uniform(wmin, wmax)
    pieces = polygonize(unary_union([ring.boundary] + cuts))
    out = []
    for pc in pieces:
        if ring.contains(pc.representative_point()) and pc.area > 18:
            q = pc.buffer(-0.45, join_style=2)
            if not q.is_empty:
                out += polys(q)
    return out


rr = random.Random(5)
for f in faces:
    if f.area < 250 or f.area > 60000:
        continue
    c = f.representative_point()
    if not town_mask.contains(c) or green.contains(c) or plaza.contains(c) or water.contains(c):
        continue
    inold = old_region.contains(c)
    inner = f.buffer(-(4.2 if inold else 6.5), join_style=2)
    for p in polys(inner):
        if inold:
            buildings += lots(p, 9, 14, 7, 13, rr)
        else:
            buildings += lots(p, 12, 17, 9, 17, rr)

# casas sueltas en la urbanización oeste y bajo el cerro
for r in roads:
    if r['name'] in ('Calle Mirador', 'Calle Pinar', 'Calle Cerezo', 'Calle Encina'):
        g = r['geom']
        t = 8
        while t < g.length - 8:
            p = g.interpolate(t)
            q = g.interpolate(min(g.length, t + 1))
            ang = math.degrees(math.atan2(q.y - p.y, q.x - p.x))
            for side in (-1, 1):
                off = side * rr.uniform(17, 22)
                nx_, ny_ = -(q.y - p.y), (q.x - p.x)
                n = math.hypot(nx_, ny_) or 1
                cx, cy = p.x + nx_ / n * off, p.y + ny_ / n * off
                w, h = rr.uniform(10, 15), rr.uniform(8, 12)
                hs = affinity.rotate(box(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), ang + rr.uniform(-6, 6))
                buildings.append(hs)
            t += rr.uniform(22, 30)

# castillo
castle = unary_union([box(498, 548, 548, 578), box(494, 544, 506, 556), box(540, 544, 552, 556),
                      box(494, 570, 506, 582), box(540, 570, 552, 582)])
castle = affinity.rotate(castle, -14, origin=(522, 563))
buildings = [b for b in buildings if not b.intersects(castle.buffer(6))]
parking = affinity.rotate(box(636, 612, 682, 646), 8)

# no edificios sobre calles
road_buf = unary_union([r['geom'].buffer(HALF.get(r['cls'], 3)) for r in roads if r['cls'] not in ('motorway',)])
buildings = [b for b in buildings if b.intersection(road_buf).area < 0.25 * b.area and not b.intersects(water)]

residential = unary_union([old_region, ens_mask.intersection(ens_hull.buffer(30)),
                           south_mask.intersection(south_hull.buffer(30))]).difference(water).difference(green)

# ---------------------------------------------------------------- POIs y lugares
pois = [
    dict(pos=(524, 562), kind='castillo', name='Castillo del Cerro', big=True),
    dict(pos=(660, 628), kind='parking', name=None),
    dict(pos=(452, 520), kind='mirador', name='Mirador'),
    dict(pos=(862, 1196), kind='iglesia', name='Iglesia de la Encarnación'),
    dict(pos=(800, 1248), kind='ayuntamiento', name='Ayuntamiento'),
    dict(pos=(716, 1180), kind='museo', name='Museo Municipal'),
    dict(pos=(846, 1262), kind='cafe', name='Café Plaza', saved=True),
    dict(pos=(1560, 1368), kind='mercado', name='Mercado de Abastos'),
    dict(pos=(1296, 1190), kind='farmacia', name='Farmacia Centro'),
    dict(pos=(1180, 700), kind='gasolinera', name='Gasolinera'),
    dict(pos=(1745, 1150), kind='bus', name='Estación de autobuses'),
    dict(pos=(1880, 1300), kind='salud', name='Centro de Salud'),
    dict(pos=(2150, 1480), kind='playa', name='Playa del Faro'),
    dict(pos=(1520, 1520), kind='restaurante', name='Casa Paco'),
    dict(pos=(1215, 1450), kind='super', name='Supermercado'),
    dict(pos=(1100, 1905), kind='parque', name=None),
    dict(pos=(1640, 1030), kind='colegio', name='Colegio San José'),
    dict(pos=(1430, 2240), kind='cafe', name='Chiringuito La Ola'),
]
places = [
    dict(pos=(760, 1140), name='Casco antiguo', size=13),
    dict(pos=(1700, 1250), name='El Ensanche', size=13),
    dict(pos=(1180, 2250), name='Barrio del Puerto', size=13),
    dict(pos=(430, 740), name='Cerro Alto', size=12, italic=True),
]
water_names = [dict(line=river_line, name='Río Chico'), dict(pos=(2520, 1500), name='Mar Mediterráneo')]
green_names = [dict(pos=(1120, 1860), name='Parque de la Rambla')]

HOME = (1515, 1262)       # ubicación actual en las pantallas de inicio
SAVED_HOME = (1830, 1080) # "Casa" guardada

world = dict(sea=sea, river=river, river_line=river_line, beach=beach, green=green, park=park, plaza=plaza,
             residential=residential, buildings=buildings, roads=roads, graph=G, pois=pois, places=places,
             water_names=water_names, green_names=green_names, castle=castle, parking=parking, coast=coast,
             old_region=old_region)

if __name__ == '__main__':
    with open('/home/claude/work/world.pkl', 'wb') as fh:
        pickle.dump(world, fh)
    print('roads', len(roads), 'segments', G.number_of_edges(), 'nodes', G.number_of_nodes(),
          'buildings', len(buildings), 'faces', len(faces))
