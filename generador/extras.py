"""Rellena el campo vacío alrededor del pueblo: parcelas, olivar, invernaderos, caminos y cortijos."""
import os, pickle, random
import numpy as np
from scipy.spatial import Voronoi
from shapely.geometry import Polygon, LineString, box, Point
from shapely.ops import unary_union
from shapely import affinity

CACHE = '/home/claude/work/extras.pkl'


def _polys(g):
    if g.is_empty:
        return []
    if isinstance(g, Polygon):
        return [g]
    return [p for p in getattr(g, 'geoms', []) if isinstance(p, Polygon)]


def build(W):
    if os.path.exists(CACHE):
        W.update(pickle.load(open(CACHE, 'rb')))
        return
    rnd = random.Random(42)
    area = box(-500, -300, 3100, 3500)
    water = unary_union([W['sea'], W['river']])
    roads = unary_union([r['geom'].buffer(9 if r['cls'] in ('primary', 'secondary', 'motorway') else 6)
                         for r in W['roads']])
    blocked = unary_union([W['residential'].buffer(18), W['green'].buffer(6), water.buffer(10),
                           W['beach'].buffer(6), W['old_region'].buffer(20), roads])
    free = area.difference(blocked)
    pts = np.array([(rnd.uniform(-500, 3100), rnd.uniform(-300, 3500)) for _ in range(900)])
    vor = Voronoi(pts)
    fields, olivar, inver = [], [], []
    for i, reg_i in enumerate(vor.point_region):
        reg = vor.regions[reg_i]
        if -1 in reg or not reg:
            continue
        cell = Polygon([vor.vertices[k] for k in reg])
        if not cell.is_valid:
            continue
        # parcelas algo alargadas: subdividir la celda en 1-3 franjas
        ang = rnd.uniform(0, 180)
        cut = affinity.rotate(cell, -ang, origin=cell.centroid)
        x0, y0, x1, y1 = cut.bounds
        n = rnd.choice((1, 2, 2, 3))
        for k in range(n):
            strip = box(x0 + (x1 - x0) * k / n, y0 - 5, x0 + (x1 - x0) * (k + 1) / n, y1 + 5)
            piece = affinity.rotate(cut.intersection(strip), ang, origin=cell.centroid)
            for p in _polys(piece.intersection(free).buffer(-3.2)):
                if p.area < 900:
                    continue
                r = rnd.random()
                cx, cy = p.centroid.x, p.centroid.y
                if cx < 250 and 1650 < cy < 2700 and r < 0.75:
                    inver.append(p)          # invernaderos al suroeste (Almería)
                elif r < 0.30:
                    olivar.append(p)
                elif r < 0.78:
                    fields.append(p)
    # caminos rurales: bordes de algunas celdas de Voronoi largas
    tracks = []
    for (a, b) in vor.ridge_vertices:
        if a < 0 or b < 0 or rnd.random() > 0.22:
            continue
        seg = LineString([vor.vertices[a], vor.vertices[b]])
        if seg.length < 80:
            continue
        g = seg.intersection(area.difference(unary_union([W['residential'].buffer(10), water, W['beach']])))
        if not g.is_empty and g.length > 60:
            tracks.append(g)
    # cortijos: edificios sueltos en parcelas
    cortijos = []
    for p in rnd.sample(fields + olivar, min(70, len(fields + olivar))):
        c = p.representative_point()
        w, h = rnd.uniform(10, 22), rnd.uniform(8, 14)
        b = affinity.rotate(box(c.x - w / 2, c.y - h / 2, c.x + w / 2, c.y + h / 2), rnd.uniform(0, 90))
        if p.contains(b):
            cortijos.append(b)
            if rnd.random() < 0.5:
                b2 = affinity.translate(b, w * 0.8, 0).intersection(p)
                if not b2.is_empty:
                    cortijos.append(affinity.scale(b2, 0.7, 0.7))
    out = dict(fields=unary_union(fields), olivar=unary_union(olivar), inver=unary_union(inver),
               tracks=tracks, cortijos=cortijos)
    pickle.dump(out, open(CACHE, 'wb'))
    W.update(out)


if __name__ == '__main__':
    W = pickle.load(open('/home/claude/work/world.pkl', 'rb'))
    if os.path.exists(CACHE):
        os.remove(CACHE)
    build(W)
    print(len(W['tracks']), len(W['cortijos']), W['fields'].area, W['olivar'].area, W['inver'].area)
