"""Pinta el pueblo ficticio con el estilo de la referencia (OSM Carto invertido en grises)."""
import math, pickle, re
from shapely.geometry import box, Point, LineString, Polygon, MultiPolygon
from shapely import affinity
from shapely.ops import linemerge, unary_union, substring
import icons

WORLD = pickle.load(open('/home/claude/work/world.pkl', 'rb'))
import extras
extras.build(WORLD)

# ---- paleta (solo grises de la rampa + acentos) ----
C = dict(negro='#000000', g09='#181818', g11='#1C1C1C', g14='#232323', g16='#2A2A2A', g20='#343434',
         g25='#404040', g28='#484848', g36='#5C5C5C', g48='#7A7A7A', g57='#929292', g79='#C9C9C9',
         g95='#F3F3F3', blanco='#FFFFFF', rojo='#D71921', amarillo='#FFC700')

ROAD = {
    'motorway': dict(fill=C['g28'], w=9.0, case=C['g57'], cw=1.4),
    'primary': dict(fill=C['g25'], w=11.0, case=C['g48'], cw=1.5),
    'secondary': dict(fill=C['g25'], w=10.0, case=C['g36'], cw=1.4),
    'tertiary': dict(fill=C['g20'], w=8.5, case=C['g36'], cw=1.3),
    'residential': dict(fill=C['g20'], w=7.0, case=C['g28'], cw=1.2),
    'living': dict(fill=C['g16'], w=4.8, case=C['g28'], cw=1.1),
    'service': dict(fill=C['g16'], w=4.2, case=C['g28'], cw=1.0),
}
PATHS = {
    'path': dict(color=C['g48'], w=1.1, dash='2.4 1.9'),
    'footway': dict(color=C['g48'], w=1.2, dash='3 2'),
    'cycleway': dict(color=C['g57'], w=1.3, dash='5 2.6'),
}
ORDER = ['service', 'living', 'residential', 'tertiary', 'secondary', 'primary']


def polys(g):
    if g.is_empty:
        return []
    if isinstance(g, Polygon):
        return [g]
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


def dpoly(g):
    out = []
    for p in polys(g):
        for ring in [p.exterior] + list(p.interiors):
            out.append('M' + ' '.join(f'{x:.1f} {y:.1f}' for x, y in ring.coords) + 'Z')
    return ''.join(out)


def dline(g):
    return ''.join('M' + ' '.join(f'{x:.1f} {y:.1f}' for x, y in l.coords) for l in lines(g))


class View:
    def __init__(self, center, s, rot=0.0, W=412, H=920, origin=None, pad=80):
        self.cx, self.cy = center
        self.s, self.rot, self.W, self.H = s, rot, W, H
        self.ox, self.oy = origin if origin else (W / 2, H / 2)
        r = math.radians(rot)
        c, sn = math.cos(r), math.sin(r)
        a, b, d, e = s * c, -s * sn, s * sn, s * c
        self.m = [a, b, d, e, self.ox - a * self.cx - b * self.cy, self.oy - d * self.cx - e * self.cy]
        self.clip = box(-pad, -pad, W + pad, H + pad)
        self.vis = box(0, 0, W, H)

    def g(self, geom):
        t = affinity.affine_transform(geom, self.m)
        return t if self.clip.contains(t) else t.intersection(self.clip)

    def p(self, x, y):
        a, b, d, e, xo, yo = self.m
        return (a * x + b * y + xo, d * x + e * y + yo)


DEFS = f'''<defs>
<pattern id="bosque" width="26" height="23" patternUnits="userSpaceOnUse">
 <g fill="none" stroke="{C['g25']}" stroke-width=".85" stroke-linecap="round" stroke-linejoin="round">
  <path d="M5 9.5 8 3.5 11 9.5ZM8 9.5V12"/>
  <circle cx="20" cy="15.2" r="2.6"/><path d="M20 17.8V20.6"/>
 </g></pattern>
<pattern id="olivar" width="7" height="7" patternUnits="userSpaceOnUse">
 <circle cx="3.5" cy="3.5" r="1.05" fill="{C['g25']}"/></pattern>
<pattern id="inver" width="4" height="4" patternUnits="userSpaceOnUse" patternTransform="rotate(28)">
 <path d="M0 2H4" stroke="{C['g20']}" stroke-width=".7"/></pattern>
<pattern id="arena" width="6" height="6" patternUnits="userSpaceOnUse">
 <circle cx="1.5" cy="1.5" r=".65" fill="{C['g25']}"/><circle cx="4.5" cy="4.5" r=".65" fill="{C['g25']}"/></pattern>
</defs>'''

LBL = "font-family:'Noto Sans';"
STAR_D = re.search(r'd="([^"]+)"', icons.UI['estrella_llena']).group(1)


class Labels:
    def __init__(self, avoid=()):
        self.shapes = list(avoid)
        self.out = []

    def free(self, shp):
        return not any(shp.intersects(o) for o in self.shapes)

    def take(self, shp):
        self.shapes.append(shp)


def text_w(txt, fs):
    return 0.53 * fs * len(txt) + 4


def halo(fill=C['g11']):
    return f'stroke="{fill}" stroke-width="2.6" stroke-linejoin="round" paint-order="stroke"'


def render(view, routes=(), markers='', avoid=(), street_labels=True, poi_labels=True, house_numbers=None,
           hide_pois=(), place_labels=True, dim_map=0.0, label_scale=1.0, extra_top=''):
    s = view.s
    W, H = view.W, view.H
    out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}">', DEFS]
    out.append(f'<rect width="{W}" height="{H}" fill="{C["g14"]}"/>')
    out.append(f'<path d="{dpoly(view.g(WORLD["fields"]))}" fill="{C["g11"]}"/>')
    ol = dpoly(view.g(WORLD['olivar']))
    out.append(f'<path d="{ol}" fill="{C["g11"]}"/><path d="{ol}" fill="url(#olivar)"/>')
    iv = dpoly(view.g(WORLD['inver']))
    out.append(f'<path d="{iv}" fill="{C["g16"]}"/><path d="{iv}" fill="url(#inver)"/>')
    td = ''.join(dline(view.g(t)) for t in WORLD['tracks'])
    if td:
        out.append(f'<path d="{td}" fill="none" stroke="{C["g28"]}" stroke-width="{max(0.8, min(1.3, s * 1.4)):.2f}" stroke-dasharray="4 2.5"/>')
    out.append(f'<path d="{dpoly(view.g(WORLD["residential"]))}" fill="{C["g09"]}"/>')
    gr = view.g(WORLD['green'])
    out.append(f'<path d="{dpoly(gr)}" fill="{C["g20"]}"/><path d="{dpoly(gr)}" fill="url(#bosque)"/>')
    be = view.g(WORLD['beach'])
    out.append(f'<path d="{dpoly(be)}" fill="{C["g16"]}"/><path d="{dpoly(be)}" fill="url(#arena)"/>')
    for k in ('plaza', 'parking'):
        out.append(f'<path d="{dpoly(view.g(WORLD[k]))}" fill="{C["g16"]}" stroke="{C["g28"]}" stroke-width=".9"/>')
    wat = view.g(unary_union([WORLD['sea'], WORLD['river']]))
    out.append(f'<path d="{dpoly(wat)}" fill="{C["negro"]}"/>')
    # edificios
    if s >= 0.3:
        bl = [view.g(b) for b in WORLD['buildings'] + WORLD['cortijos']]
        d = ''.join(dpoly(b) for b in bl if not b.is_empty)
        stroke = f' stroke="{C["g25"]}" stroke-width="{0.75 if s >= 0.7 else 0.5}"' if s >= 0.45 else ''
        out.append(f'<path d="{d}" fill="{C["g14"]}"{stroke}/>')
        out.append(f'<path d="{dpoly(view.g(WORLD["castle"]))}" fill="{C["g20"]}" stroke="{C["g36"]}" stroke-width="1"/>')
    # caminos (debajo de calles)
    for cls, st in PATHS.items():
        geoms = [view.g(r['geom']) for r in WORLD['roads'] if r['cls'] == cls]
        d = ''.join(dline(g) for g in geoms if not g.is_empty)
        if not d:
            continue
        w = st['w'] * max(0.8, min(1.4, s ** 0.5))
        out.append(f'<path d="{d}" fill="none" stroke="{C["g11"]}" stroke-width="{w + 1.8:.2f}" stroke-linecap="round" opacity=".8"/>')
        out.append(f'<path d="{d}" fill="none" stroke="{st["color"]}" stroke-width="{w:.2f}" stroke-dasharray="{st["dash"]}"/>')
    # calles: bordes y rellenos
    geo = {cls: ''.join(dline(view.g(r['geom'])) for r in WORLD['roads'] if r['cls'] == cls) for cls in ORDER}
    k = s ** 0.8
    for cls in ORDER:
        if geo[cls]:
            st = ROAD[cls]
            out.append(f'<path d="{geo[cls]}" fill="none" stroke="{st["case"]}" stroke-width="{st["w"] * k + st["cw"]:.2f}" stroke-linecap="round" stroke-linejoin="round"/>')
    for cls in ORDER:
        if geo[cls]:
            st = ROAD[cls]
            out.append(f'<path d="{geo[cls]}" fill="none" stroke="{st["fill"]}" stroke-width="{st["w"] * k:.2f}" stroke-linecap="round" stroke-linejoin="round"/>')
    mw = ''.join(dline(view.g(r['geom'])) for r in WORLD['roads'] if r['cls'] == 'motorway')
    if mw:
        st = ROAD['motorway']
        out.append(f'<path d="{mw}" fill="none" stroke="{st["case"]}" stroke-width="{st["w"] * k + st["cw"]:.2f}" stroke-linecap="round"/>')
        out.append(f'<path d="{mw}" fill="none" stroke="{st["fill"]}" stroke-width="{st["w"] * k:.2f}" stroke-linecap="round"/>')
    # rutas
    for r in routes:
        out.append(route_svg(view, **r))
    # etiquetas
    L = Labels(avoid)
    lab = []
    if house_numbers or (house_numbers is None and s >= 1.35):
        lab.append(numbers_svg(view, L))
    if street_labels:
        lab.append(streets_svg(view, L, label_scale))
    if poi_labels is not False:
        lab.append(pois_svg(view, L, hide_pois, poi_labels, label_scale))
    if place_labels:
        lab.append(places_svg(view, L, label_scale))
    out.append(markers)
    out.insert(len(out) - 1, ''.join(lab))
    if dim_map:
        out.append(f'<rect width="{W}" height="{H}" fill="#000" opacity="{dim_map}"/>')
    out.append(extra_top)
    out.append('</svg>')
    return ''.join(out)


def fit(bounds, area, W=412, H=920, pad=22, smax=2.4, rot=0.0):
    """Encaja un rectángulo del mundo (minx, miny, maxx, maxy) en un área de pantalla (x0, y0, x1, y1)."""
    minx, miny, maxx, maxy = bounds
    x0, y0, x1, y1 = area
    s = min((x1 - x0 - 2 * pad) / max(maxx - minx, 1), (y1 - y0 - 2 * pad) / max(maxy - miny, 1), smax)
    return View(((minx + maxx) / 2, (miny + maxy) / 2), s, rot, W, H, origin=((x0 + x1) / 2, (y0 + y1) / 2))


def route_line(nodes):
    return LineString(nodes)


def route_svg(view, line, mode, alt=False, traveled=None, width=None):
    s = view.s
    g = view.g(line)
    d = dline(g)
    if not d:
        return ''
    k = max(0.85, min(1.35, s ** 0.5))
    col = C['g36'] if alt else (C['amarillo'] if mode == 'bici' else C['rojo'])
    out = []
    if mode == 'coche':
        w = (width or 7.5) * k
        out.append(f'<path d="{d}" fill="none" stroke="#000" stroke-width="{w + 3.6:.2f}" stroke-linecap="round" stroke-linejoin="round"/>')
        out.append(f'<path d="{d}" fill="none" stroke="{col}" stroke-width="{w:.2f}" stroke-linecap="round" stroke-linejoin="round"/>')
    elif mode == 'pie':
        w = (width or 7.0) * k
        gap = w * 1.75
        out.append(f'<path d="{d}" fill="none" stroke="#000" stroke-width="{w + 3:.2f}" stroke-dasharray="0 {gap:.2f}" stroke-linecap="round"/>')
        out.append(f'<path d="{d}" fill="none" stroke="{col}" stroke-width="{w:.2f}" stroke-dasharray="0 {gap:.2f}" stroke-linecap="round"/>')
    elif mode == 'bici':
        w = (width or 5.2) * k
        on, off = w * 0.85, w * 2.3
        out.append(f'<path d="{d}" fill="none" stroke="#000" stroke-width="{w + 3:.2f}" stroke-dasharray="{on:.2f} {off:.2f}" stroke-linecap="round"/>')
        out.append(f'<path d="{d}" fill="none" stroke="{col}" stroke-width="{w:.2f}" stroke-dasharray="{on:.2f} {off:.2f}" stroke-linecap="round"/>')
    if traveled is not None:
        tg = view.g(traveled)
        td = dline(tg)
        if td:
            w = (width or (7.5 if mode == 'coche' else 6)) * k
            if mode == 'coche':
                out.insert(0, f'<path d="{td}" fill="none" stroke="#000" stroke-width="{w + 3.6:.2f}" stroke-linecap="round" stroke-linejoin="round"/>'
                              f'<path d="{td}" fill="none" stroke="{C["g36"]}" stroke-width="{w:.2f}" stroke-linecap="round" stroke-linejoin="round"/>')
            else:
                gap = w * 1.85
                out.insert(0, f'<path d="{td}" fill="none" stroke="{C["g36"]}" stroke-width="{w * .8:.2f}" stroke-dasharray="0 {gap:.2f}" stroke-linecap="round"/>')
    return ''.join(out)


def streets_svg(view, L, scale=1.0):
    s = view.s
    fs = 10.2 * scale
    allowed = {'primary', 'secondary', 'tertiary'} if s < 0.75 else {'primary', 'secondary', 'tertiary', 'residential', 'living', 'service', 'cycleway'}
    if s < 0.4:
        allowed = {'primary'}
    by = {}
    rank = dict(primary=6, secondary=5, tertiary=4, residential=3, living=2, service=2, cycleway=1)
    for r in WORLD['roads']:
        if r['cls'] in allowed and r['name'] and not r['name'].startswith('Puente') and r['name'] != 'Pasarela del Río':
            g = view.g(r['geom'])
            for l in lines(g):
                by.setdefault(r['name'], [0, []])
                by[r['name']][0] = max(by[r['name']][0], rank[r['cls']])
                by[r['name']][1].append(l)
    items = []
    for name, (rk, ls) in by.items():
        m = linemerge(ls)
        for l in lines(m):
            if l.length > 40:
                items.append((rk, l.length, name, l))
    items.sort(key=lambda t: (-t[0], -t[1]))
    out = []
    n = 0
    for rk, ln, name, l in items:
        tw = text_w(name, fs)
        if ln < tw + 24:
            continue
        for frac in (0.5, 0.32, 0.68, 0.2, 0.8):
            c = frac * ln
            a, b = c - tw / 2 - 2, c + tw / 2 + 2
            if a < 4 or b > ln - 4:
                continue
            sub = substring(l, a, b)
            if sub.is_empty or sub.length < tw:
                continue
            p0, p1 = sub.coords[0], sub.coords[-1]
            chord = math.hypot(p1[0] - p0[0], p1[1] - p0[1])
            if chord < 0.9 * sub.length:
                continue
            if p1[0] < p0[0]:
                sub = LineString(list(sub.coords)[::-1])
            shp = sub.buffer(fs * 0.75)
            if not L.free(shp) or not view.vis.buffer(-6).contains(shp):
                continue
            L.take(shp.buffer(8))
            pid = f'sl{abs(hash((name, round(a))))}'
            col = C['g79'] if rk >= 6 else C['g57']
            out.append(f'<path id="{pid}" d="{dline(sub)}" fill="none"/>'
                       f'<text style="{LBL}font-size:{fs:.1f}px" fill="{col}" {halo(C["g11"])} dy="{fs * 0.35:.1f}">'
                       f'<textPath href="#{pid}" startOffset="50%" text-anchor="middle">{name}</textPath></text>')
            n += 1
            break
    return ''.join(out)


def pois_svg(view, L, hide, which, scale):
    s = view.s
    out = []
    fs = 10 * scale
    for p in WORLD['pois']:
        if p['kind'] in hide or (p.get('name') in hide):
            continue
        if which not in (True, None) and p['name'] not in which and p['kind'] not in which:
            continue
        if s < 0.5 and not p.get('big'):
            continue
        x, y = view.p(*p['pos'])
        if not (8 < x < view.W - 8 and 8 < y < view.H - 8):
            continue
        ic = Point(x, y).buffer(9)
        if not L.free(ic):
            continue
        L.take(ic)
        col = C['g57']
        if p.get('saved'):
            out.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="10.5" fill="#000" stroke="{C["g25"]}" stroke-width="1"/>'
                       f'<g transform="translate({x - 7:.1f},{y - 7:.1f}) scale(.5833)" style="color:{C["amarillo"]}">'
                       f'<path fill="currentColor" d="{STAR_D}"/></g>')
        else:
            out.append(icons.poi_g(p['kind'], x, y, 14 * scale, col))
        if p.get('name') and s >= 0.6:
            name = p['name']
            tw = text_w(name, fs)
            rect = box(x - tw / 2, y + 9, x + tw / 2, y + 9 + fs * 1.3)
            if L.free(rect) and view.vis.buffer(-4).contains(rect):
                L.take(rect)
                out.append(f'<text x="{x:.1f}" y="{y + 9 + fs:.1f}" text-anchor="middle" style="{LBL}font-size:{fs:.1f}px" fill="{col}" {halo()}>{name}</text>')
    return ''.join(out)


def places_svg(view, L, scale):
    out = []
    s = view.s
    for pl in WORLD['places']:
        x, y = view.p(*pl['pos'])
        fs = pl['size'] * scale
        tw = text_w(pl['name'], fs) * 1.1
        rect = box(x - tw / 2, y - fs, x + tw / 2, y + fs * 0.4)
        if not view.vis.buffer(-6).contains(rect) or not L.free(rect):
            continue
        L.take(rect)
        style = 'font-style:italic;' if pl.get('italic') else 'font-weight:500;letter-spacing:.03em;'
        out.append(f'<text x="{x:.1f}" y="{y:.1f}" text-anchor="middle" style="{LBL}{style}font-size:{fs:.1f}px" fill="{C["g48"]}" {halo(C["g09"])}>{pl["name"]}</text>')
    for gn in WORLD['green_names']:
        x, y = view.p(*gn['pos'])
        fs = 11 * scale
        tw = text_w(gn['name'], fs)
        rect = box(x - tw / 2, y - fs, x + tw / 2, y + fs * 0.4)
        if view.vis.buffer(-6).contains(rect) and L.free(rect):
            L.take(rect)
            out.append(f'<text x="{x:.1f}" y="{y:.1f}" text-anchor="middle" style="{LBL}font-style:italic;font-size:{fs:.1f}px" fill="{C["g57"]}" {halo(C["g20"])}>{gn["name"]}</text>')
    # río
    wn = WORLD['water_names'][0]
    g = view.g(wn['line'])
    fs = 11 * scale
    for l in lines(g):
        tw = text_w(wn['name'], fs)
        if l.length > tw + 60:
            for frac in (0.5, 0.3, 0.7):
                c = l.length * frac
                sub = substring(l, c - tw / 2, c + tw / 2)
                if sub.coords[-1][0] < sub.coords[0][0]:
                    sub = LineString(list(sub.coords)[::-1])
                shp = sub.buffer(fs * 0.7)
                if L.free(shp) and view.vis.buffer(-6).contains(shp):
                    L.take(shp)
                    out.append(f'<path id="rio{int(c)}" d="{dline(sub)}" fill="none"/><text style="{LBL}font-style:italic;font-size:{fs:.1f}px" fill="{C["g48"]}" dy="{fs * .35:.1f}"><textPath href="#rio{int(c)}" startOffset="50%" text-anchor="middle">{wn["name"]}</textPath></text>')
                    break
            break
    x, y = view.p(*WORLD['water_names'][1]['pos'])
    if 40 < x < view.W - 40 and 40 < y < view.H - 40:
        out.append(f'<text x="{x:.1f}" y="{y:.1f}" text-anchor="middle" style="{LBL}font-style:italic;font-size:{12 * scale:.1f}px;letter-spacing:.08em" fill="{C["g36"]}">Mar Mediterráneo</text>')
    return ''.join(out)


def numbers_svg(view, L):
    out = []
    fs = 8
    for r in WORLD['roads']:
        if r['cls'] not in ('residential', 'tertiary'):
            continue
        g = view.g(r['geom'])
        for l in lines(g):
            if l.length < 60:
                continue
            t, n = 30 + (hash(r['name'] or '') % 40), 1
            while t < l.length - 20:
                p = l.interpolate(t)
                q = l.interpolate(t + 1)
                dx, dy = q.x - p.x, q.y - p.y
                ln = math.hypot(dx, dy) or 1
                nx_, ny_ = -dy / ln, dx / ln
                for side, num in ((1, n), (-1, n + 1)):
                    off = 15 * view.s ** 0.6
                    x, y = p.x + nx_ * off * side, p.y + ny_ * off * side
                    rect = box(x - 7, y - 5, x + 7, y + 4)
                    if L.free(rect) and 10 < x < view.W - 10 and 10 < y < view.H - 10:
                        L.take(rect)
                        out.append(f'<text x="{x:.1f}" y="{y + 3:.1f}" text-anchor="middle" style="{LBL}font-size:{fs}px" fill="{C["g48"]}">{num}</text>')
                t += 105
                n += 6
    return ''.join(out)
