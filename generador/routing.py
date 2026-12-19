"""Rutas reales sobre el grafo del pueblo ficticio: coche, a pie y bici."""
import math, pickle, random
import networkx as nx
from shapely.geometry import LineString, Point
from shapely.strtree import STRtree

import mapsvg

W = mapsvg.WORLD
G = W['graph']
HOME = (1515, 1262)
SAVED_HOME = (1830, 1080)
HILL = (520, 600)


def elevation(x, y):
    d2 = (x - HILL[0]) ** 2 + ((y - HILL[1]) * 1.15) ** 2
    town = 14 - 10 * max(0.0, min(1.0, (x - 900) / 1300))
    return max(1.0, town + 104 * math.exp(-d2 / (2 * 290 ** 2)))


# ---------------------------------------------------------------- nombres para el casco antiguo
OLD_NAMES = ['Calle Real', 'Calle Alta', 'Calle del Horno', 'Cuesta de la Iglesia', 'Calle Mayor',
             'Callejón del Agua', 'Calle Estrella', 'Calle Tercia', 'Calle Álamo', 'Calle Cantarranas',
             'Calle Aljibe', 'Calle Almez', 'Calle Hornillo', 'Calle Morería', 'Calle Castillo',
             'Calle Postigo', 'Calle Verónica', 'Calle Rosario', 'Calle Santa Ana', 'Calle Arco',
             'Calle Fuente', 'Calle Parras', 'Calle Cerrillo', 'Calle San Roque', 'Calle Tahona',
             'Calle Muralla', 'Calle Arrieros', 'Calle Chorrillo', 'Calle Pósito', 'Calle Silencio']


def _bearing(p, q):
    return math.degrees(math.atan2(q[1] - p[1], q[0] - p[0]))


def _name_old_town():
    segs = [r for r in W['roads'] if r['cls'] == 'living' and not r['name']]
    ends = {}
    for i, r in enumerate(segs):
        c = list(r['geom'].coords)
        for e, (p, q) in (('a', (c[0], c[1])), ('b', (c[-1], c[-2]))):
            k = (round(p[0]), round(p[1]))
            ends.setdefault(k, []).append((i, e, _bearing(p, q)))
    rnd = random.Random(7)
    names = OLD_NAMES[:]
    rnd.shuffle(names)
    assigned = {}
    order = sorted(range(len(segs)), key=lambda i: -segs[i]['geom'].length)
    ni = 0
    for i in order:
        if i in assigned:
            continue
        name = names[ni % len(names)]
        ni += 1
        chain = [i]
        assigned[i] = name
        # extender por ambos extremos buscando continuidad recta
        for start_end in ('a', 'b'):
            cur, e = i, start_end
            while True:
                c = list(segs[cur]['geom'].coords)
                p, q = (c[0], c[1]) if e == 'a' else (c[-1], c[-2])
                k = (round(p[0]), round(p[1]))
                out_b = _bearing(q, p)  # dirección saliendo por este extremo
                best, bd = None, 32
                for j, ej, bj in ends.get(k, []):
                    if j in assigned:
                        continue
                    dev = abs((bj - out_b + 180) % 360 - 180)
                    if dev < bd:
                        best, bd = (j, ej), dev
                if not best:
                    break
                j, ej = best
                assigned[j] = name
                chain.append(j)
                cur, e = j, ('b' if ej == 'a' else 'a')
    for i, r in enumerate(segs):
        r['name'] = assigned[i]
    # propagar a las aristas del grafo
    tree = STRtree([r['geom'] for r in segs])
    for a, b, d in G.edges(data=True):
        if d['cls'] == 'living' and not d['name']:
            mid = d['geom'].interpolate(0.5, normalized=True)
            for idx in tree.query(mid.buffer(0.5)):
                if segs[idx]['geom'].distance(mid) < 0.5:
                    d['name'] = segs[idx]['name']
                    break


_name_old_town()


def _patch_network():
    """El sendero del castillo quedó aislado al generar el pueblo: se une a la red."""
    for a, b in (((705.0, 1040.0), (697.9, 1053.5)), ((556.0, 600.0), (566.0, 596.0))):
        if a in G and b in G and not G.has_edge(a, b):
            g = LineString([a, b])
            G.add_edge(a, b, geom=g, cls='path', name='Sendero del Castillo', length=g.length)
            W['roads'].append(dict(geom=g, cls='path', name='Sendero del Castillo', bridge=False))


_patch_network()

# ---------------------------------------------------------------- pesos por modo
CAR_KMH = dict(primary=50, secondary=45, tertiary=40, residential=30, living=18, service=15)
WALK_F = dict(primary=1.2, secondary=1.2, tertiary=1.08, footway=0.82, path=0.86, living=0.9, cycleway=1.3)
BIKE_F = dict(cycleway=0.5, primary=1.45, secondary=1.3, tertiary=1.0, living=1.15, service=1.2, path=1.7)
WALK_KMH, BIKE_KMH = 4.8, 15.5


def _w(mode):
    def f(a, b, d):
        c, L = d['cls'], d['length']
        if mode == 'coche':
            return L / (CAR_KMH[c] / 3.6) if c in CAR_KMH else None
        if mode == 'pie':
            return L * WALK_F.get(c, 1.0)
        if c == 'footway':
            return None
        climb = abs(elevation(*b) - elevation(*a))
        return L * BIKE_F.get(c, 1.0) + 9 * climb
    return f


MAIN = max(nx.connected_components(G), key=len)


def nearest_node(pt, mode):
    best, bd = None, 1e18
    for n in MAIN:
        if mode == 'coche' and not any(G[n][m]['cls'] in CAR_KMH for m in G[n]):
            continue
        if mode == 'bici' and all(G[n][m]['cls'] == 'footway' for m in G[n]):
            continue
        d = (n[0] - pt[0]) ** 2 + (n[1] - pt[1]) ** 2
        if d < bd:
            best, bd = n, d
    return best


def _oriented(a, b):
    g = G[a][b]['geom']
    c = list(g.coords)
    if (c[0][0] - a[0]) ** 2 + (c[0][1] - a[1]) ** 2 > (c[-1][0] - a[0]) ** 2 + (c[-1][1] - a[1]) ** 2:
        c = c[::-1]
    return c


class Route:
    def __init__(self, mode, orig, dest, via=None, avoid_edges=(), extra_w=None):
        self.mode, self.orig, self.dest = mode, orig, dest
        w = _w(mode)
        if avoid_edges or extra_w:
            base = w
            av = set(avoid_edges)

            def w(a, b, d):
                v = base(a, b, d)
                if v is None:
                    return None
                if (a, b) in av or (b, a) in av:
                    v *= 1.9
                return v
        s, t = nearest_node(orig, mode), nearest_node(dest, mode)
        pts = [s] + ([nearest_node(v, mode) for v in via] if via else []) + [t]
        nodes = [s]
        for p, q in zip(pts, pts[1:]):
            nodes += nx.shortest_path(G, p, q, weight=w)[1:]
        self.nodes = nodes
        coords = [tuple(orig)]
        self.edges = []
        for a, b in zip(nodes, nodes[1:]):
            c = _oriented(a, b)
            self.edges.append((a, b, G[a][b], c))
            coords += c if coords[-1] != c[0] else c[1:]
        coords.append(tuple(dest))
        self.line = LineString(coords)
        self.length = self.line.length
        self.seconds = self._time()

    def _time(self):
        t = 0
        for a, b, d, c in self.edges:
            if self.mode == 'coche':
                t += d['length'] / (CAR_KMH.get(d['cls'], 20) / 3.6) + 4
            elif self.mode == 'pie':
                dz = elevation(*b) - elevation(*a)
                t += d['length'] / (WALK_KMH / 3.6) + max(0.0, dz) * 6
            else:
                dz = elevation(*b) - elevation(*a)
                slope = dz / max(d['length'], 1)
                v = BIKE_KMH * (1 - 3.2 * slope) if slope > 0 else BIKE_KMH * min(1.35, 1 - 1.5 * slope)
                t += d['length'] / (max(6.0, v) / 3.6)
        return t

    def minutes(self):
        return max(1, round(self.seconds / 60))

    def km(self):
        return self.length / 1000

    def profile(self, step=12):
        L = self.line.length
        out, t = [], 0.0
        while t <= L:
            p = self.line.interpolate(t)
            out.append((t, elevation(p.x, p.y)))
            t += step
        return out

    def climb(self):
        pr = self.profile()
        up = sum(max(0, b[1] - a[1]) for a, b in zip(pr, pr[1:]))
        down = sum(max(0, a[1] - b[1]) for a, b in zip(pr, pr[1:]))
        return up, down

    def composition(self):
        comp = {}
        for a, b, d, c in self.edges:
            comp[d['cls']] = comp.get(d['cls'], 0) + d['length']
        return comp

    def maneuvers(self):
        """Lista de pasos: (tipo, texto, calle, distancia_m, punto)."""
        legs = []
        for a, b, d, c in self.edges:
            name = d['name'] or {'footway': 'Camino peatonal', 'path': 'Sendero', 'cycleway': 'Carril bici',
                                 'service': 'Camino de servicio'}.get(d['cls'], 'Calle sin nombre')
            if legs and legs[-1]['name'] == name:
                legs[-1]['coords'] += c[1:]
                legs[-1]['len'] += d['length']
            else:
                legs.append(dict(name=name, coords=list(c), len=d['length'], cls=d['cls']))
        steps = []
        for i, lg in enumerate(legs):
            if i == 0:
                steps.append(dict(kind='recto', verb=f'Sal por {lg["name"]}', name=lg['name'], dist=lg['len'],
                                  pt=lg['coords'][0]))
                continue
            prev = legs[i - 1]['coords']
            b0 = _bearing(prev[-2], prev[-1])
            c = lg['coords']
            j = 1
            while j < len(c) - 1 and math.hypot(c[j][0] - c[0][0], c[j][1] - c[0][1]) < 12:
                j += 1
            b1 = _bearing(c[0], c[j])
            turn = (b1 - b0 + 180) % 360 - 180  # + = derecha (y hacia abajo)
            a = abs(turn)
            side = 'derecha' if turn > 0 else 'izquierda'
            if a < 22:
                kind, verb = 'recto', f'Continúa recto por {lg["name"]}'
            elif a < 55:
                kind, verb = f'leve_{side}', f'Gira ligeramente a la {side} hacia {lg["name"]}'
            elif a < 150:
                kind, verb = side, f'Gira a la {side} por {lg["name"]}'
            else:
                kind, verb = 'cambio_sentido', f'Cambia de sentido en {lg["name"]}'
            if lg['cls'] in ('path', 'footway') and kind != 'recto':
                verb = f'Gira a la {side} y toma el {lg["name"]}' if lg['name'].startswith('Sendero') else verb
            steps.append(dict(kind=kind, verb=verb, name=lg['name'], dist=lg['len'], pt=c[0]))
        steps.append(dict(kind='llegada', verb='Has llegado', name='', dist=0, pt=self.line.coords[-1]))
        return steps


def fmt_dist(m):
    if m < 950:
        return f'{int(round(m / 10.0) * 10)} m'
    return f'{m / 1000:.1f} km'.replace('.', ',')
