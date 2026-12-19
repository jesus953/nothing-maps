"""Genera las maquetas de Nothing Maps (HTML -> PNG 1080x2412)."""
import math, os, sys
from shapely.geometry import box, LineString, Point
from shapely.ops import substring

import mapsvg as M
import routing as R
import icons
import ui
from ui import C, I, P
from render import render

OUT = '/home/claude/work/scr'
PNG = f'{OUT}/png'
os.makedirs(PNG, exist_ok=True)
JOBS = []
CAS = (524, 562)      # Castillo del Cerro
PARK = (660, 628)     # aparcamiento del castillo
NOW = (10, 24)        # hora de la barra de estado


def hhmm(extra_min):
    t = NOW[0] * 60 + NOW[1] + extra_min
    return f'{(t // 60) % 24:02d}:{t % 60:02d}'


def save(name, body):
    path = f'{OUT}/{name}.html'
    open(path, 'w').write(ui.page(body, name))
    JOBS.append((path, f'{PNG}/{name}.png', 412, 920, ui.DSF))


def mapdiv(svg, z=0, extra=''):
    return f'<div class="a" style="left:0;top:0;z-index:{z};{extra}">{svg}</div>'


def lab(txt, color=None, size=11, extra=''):
    col = f'color:{color};' if color else ''
    return f'<span class="lab" style="{col}font-size:{size}px;{extra}">{txt}</span>'


def mono(txt, size=13, color=C['g95'], extra=''):
    return f'<span class="mono" style="font-size:{size}px;color:{color};text-transform:uppercase;{extra}">{txt}</span>'


def km(m):
    return R.fmt_dist(m)


def merged_steps(route, min_leg=25):
    """Une tramos diminutos (artefactos del casco antiguo) al paso anterior."""
    st = route.maneuvers()
    out = []
    for s in st:
        if out and 0 < s['dist'] < min_leg and s['kind'] != 'llegada':
            out[-1]['dist'] += s['dist']
            continue
        out.append(dict(s))
    return out


# rutas base (mismo origen y destino para comparar modos)
RT = {
    'coche': R.Route('coche', R.HOME, PARK),
    'pie': R.Route('pie', R.HOME, CAS),
    'bici': R.Route('bici', R.HOME, CAS),
}
RT_ALT = {
    'coche': R.Route('coche', R.HOME, PARK, avoid_edges=[(a, b) for a, b, d, c in RT['coche'].edges]),
    'pie': R.Route('pie', R.HOME, CAS, avoid_edges=[(a, b) for a, b, d, c in RT['pie'].edges[2:-3]]),
    'bici': R.Route('bici', R.HOME, CAS, avoid_edges=[(a, b) for a, b, d, c in RT['bici'].edges[3:-2]]),
}
TIMES = {m: f'{RT[m].minutes()} min' for m in RT}


# ============================================================ 01 INICIO
def s01():
    cx, cy = 206, 420
    v = M.View(R.HOME, 1.05, origin=(cx, cy))
    avoid = [box(0, 0, 412, 152), box(0, 668, 412, 920), box(344, 150, 412, 214), box(336, 540, 412, 668)]
    svg = M.render(v, markers=ui.puck(cx, cy, heading=32, acc=30), avoid=avoid)
    b = [mapdiv(svg), '<div class="topfade"></div>', ui.statusbar('10:24')]
    # buscador
    b.append(f'<div class="a row card shadow" style="left:16px;right:16px;top:44px;height:54px;border-radius:27px;'
             f'padding:0 7px 0 18px;gap:13px;z-index:30">{I("buscar", 22, C["g79"])}'
             f'<div style="flex:1;font-size:16px;color:{C["g57"]}">Buscar aquí</div>{I("mic", 22, C["g79"])}'
             f'<div class="circ" style="width:40px;height:40px;background:{C["g20"]}">{I("usuario", 20, C["g95"])}</div></div>')
    chips = [(I('casa', 17, C['g95']), 'Casa', '7 MIN'), (P('cafe', 16, C['g79']), 'Cafeterías', None),
             (P('gasolinera', 16, C['g79']), 'Gasolineras', None), (P('farmacia', 15, C['g79']), 'Farmacias', None),
             (P('parking', 16, C['g79']), 'Aparcar', None)]
    ch = ''.join(f'<div class="pill">{ic}<span>{t}</span>'
                 + (f'<span class="mono" style="font-size:11px;color:{C["g57"]}">{x}</span>' if x else '') + '</div>'
                 for ic, t, x in chips)
    b.append(f'<div class="a row" style="left:16px;top:108px;width:396px;gap:8px;overflow:hidden;z-index:30">{ch}</div>')
    b.append(ui.fab('capas', 158))
    b.append(ui.fab('ubicar', 548))
    b.append(ui.fab('ruta', 606, size=56, bg=C['rojo'], color='#fff', border=C['rojo'], isize=26, radius=18))
    # hoja inferior con accesos rápidos
    def quick(icon, name, t, sub, star=False, mode='pie'):
        ic = (f'<svg width="20" height="20" viewBox="0 0 24 24" style="color:{C["amarillo"]}">{icons.UI["estrella_llena"]}</svg>'
              if star else I(icon, 20, C['g95']))
        return (f'<div class="col" style="flex:none;width:168px;height:100px;border-radius:16px;background:#000;'
                f'border:1px solid {C["g16"]};padding:12px 14px;justify-content:space-between">'
                f'<div class="row" style="justify-content:space-between">{ic}{I(mode, 17, C["g57"])}</div>'
                f'<div class="row" style="align-items:baseline;gap:6px"><span style="font-size:30px;font-weight:600;letter-spacing:-.02em;line-height:1">{t}</span>'
                f'<span style="font-size:13px;color:{C["g57"]}">min</span></div>'
                f'<div class="row" style="justify-content:space-between"><span style="font-size:14px;font-weight:500">{name}</span>'
                f'{lab(sub, C["g57"], 10)}</div></div>')
    b.append(f'<div class="sheet sheetshadow" style="top:668px;bottom:78px;z-index:20"><div class="handle"></div>'
             f'<div class="row" style="padding:11px 20px 0;justify-content:space-between">{lab("Accesos rápidos")}{lab("Editar", C["g48"])}</div>'
             f'<div class="row" style="gap:10px;padding:11px 16px 0;overflow:hidden">'
             f'{quick("casa", "Casa", 7, "0,6 KM")}{quick("", "Café Plaza", 13, "1,1 KM", star=True)}'
             f'{quick("bandera", "Playa", 11, "2,4 KM", mode="bici")}</div></div>')
    b.append(ui.navbar(0))
    b.append(ui.gesture())
    save('01_inicio', ''.join(b))


# ============================================================ 02 BUSCAR
def s02():
    b = [ui.statusbar('10:24', bg='#000')]
    b.append(f'<div class="a row card" style="left:16px;right:16px;top:44px;height:54px;border-radius:27px;padding:0 14px 0 14px;gap:12px">'
             f'{I("atras", 22, C["g95"])}<div class="row" style="flex:1;font-size:17px">Cas'
             f'<span style="display:inline-block;width:2px;height:22px;background:{C["rojo"]};margin-left:2px"></span></div>'
             f'{I("cerrar", 20, C["g57"])}</div>')
    rows = [('poi', 'castillo', 'tillo del Cerro', 'Monumento · Cerro Alto', '1,2 KM'),
            ('star', None, 'a', 'Calle Murcia, 14 · Guardado', '0,6 KM'),
            ('poi', 'restaurante', 'a Paco', 'Restaurante · Abierto hasta las 23:30', '0,3 KM'),
            ('ui', 'marcador', 'co antiguo', 'Barrio · Villamar', '0,7 KM'),
            ('ui', 'ruta', 'tillo, Cuesta del', 'Calle · Casco antiguo', '1,0 KM')]
    out = ['<div class="a col" style="left:0;right:0;top:112px">']
    for i, (k, ic, rest, sub, d) in enumerate(rows):
        if k == 'poi':
            icon = P(ic, 19, C['g79'])
        elif k == 'star':
            icon = f'<svg width="19" height="19" viewBox="0 0 24 24" style="color:{C["amarillo"]}">{icons.UI["estrella_llena"]}</svg>'
        else:
            icon = I(ic, 19, C['g79'])
        title = f'<span style="color:{C["g95"]};font-weight:600">Cas</span><span style="color:{C["g79"]}">{rest}</span>'
        if i == 4:
            title = f'<span style="color:{C["g79"]}">Cuesta del </span><span style="color:{C["g95"]};font-weight:600">Cas</span><span style="color:{C["g79"]}">tillo</span>'
        out.append(f'<div class="row" style="height:64px;padding:0 20px 0 16px;gap:16px">'
                   f'<div class="circ" style="width:40px;height:40px;background:{C["g11"]};flex:none">{icon}</div>'
                   f'<div class="col" style="flex:1;gap:3px"><div style="font-size:16px">{title}</div>'
                   f'<div class="t4">{sub}</div></div>{mono(d, 11.5, C["g57"])}</div>')
        if i < len(rows) - 1:
            out.append('<div class="sep" style="margin-left:72px;margin-right:20px;background:#2A2A2A"></div>')
    out.append('</div>')
    b.append(''.join(out))
    b.append(f'<div class="a" style="left:20px;top:458px">{lab("Recientes")}</div>')
    rec = [('reloj', 'Playa del Faro', 'Playa · Barrio del Puerto', None),
           ('reloj', 'Estación de autobuses', 'Avenida del Mar', None),
           ('ruta', 'Casa – Mercado de Abastos', 'Ruta a pie · ayer', 'pie')]
    out = ['<div class="a col" style="left:0;right:0;top:478px">']
    for ic, t, sub, md in rec:
        right = ui.line_sample(md, 40, 10) if md else I('mas', 18, C['g48'])
        out.append(f'<div class="row" style="height:56px;padding:0 20px 0 16px;gap:16px">'
                   f'<div class="circ" style="width:40px;height:40px;flex:none">{I(ic, 20, C["g57"])}</div>'
                   f'<div class="col" style="flex:1;gap:2px"><div style="font-size:15px">{t}</div><div class="t4">{sub}</div></div>{right}</div>')
    out.append('</div>')
    b.append(''.join(out))
    b.append(f'<div class="a" style="left:20px;top:662px">{lab("Categorías")}</div>')
    cats = [('restaurante', 'Comer'), ('cafe', 'Cafés'), ('gasolinera', 'Gasolina'), ('farmacia', 'Farmacias'),
            ('parking', 'Aparcar'), ('super', 'Súper'), ('salud', 'Salud'), ('playa', 'Playas')]
    g = ''.join(f'<div class="col" style="align-items:center;gap:7px;width:84px">'
                f'<div class="circ" style="width:54px;height:54px;background:{C["g11"]};border:1px solid {C["g16"]}">{P(k, 22, C["g95"])}</div>'
                f'<span style="font-size:12.5px;color:{C["g79"]}">{t}</span></div>' for k, t in cats)
    b.append(f'<div class="a" style="left:16px;right:16px;top:688px;display:grid;grid-template-columns:repeat(4,1fr);row-gap:14px;justify-items:center">{g}</div>')
    b.append(ui.gesture())
    save('02_buscar', ''.join(b))


# ============================================================ 03 FICHA DE LUGAR (homenaje directo a la referencia)
def s03():
    b = [ui.statusbar('10:24', bg='#000')]
    b.append(f'<div class="a row" style="left:16px;right:16px;top:40px;height:48px;justify-content:space-between">'
             f'<div class="circ" style="width:42px;height:42px;background:{C["g11"]}">{I("atras", 21, C["g95"])}</div>'
             f'<div class="row" style="gap:8px">'
             + ''.join(f'<div class="circ" style="width:42px;height:42px;background:{C["g11"]}">{I(n, 20, C["g95"])}</div>'
                       for n in ('compartir', 'estrella', 'mas')) + '</div></div>')
    mw, mh = 380, 262
    v = M.View(CAS, 1.45, W=mw, H=mh, origin=(190, 104))
    svg = M.render(v, hide_pois=('castillo',), markers=ui.pin(190, 104, 34),
                   avoid=[box(40, 108, 340, 196)], label_scale=0.95)
    card = [f'<div class="a card" style="left:16px;right:16px;top:98px;overflow:hidden">',
            f'<div style="position:relative;height:{mh}px;overflow:hidden">{svg}'
            f'<div class="a col" style="left:0;right:0;top:128px;align-items:center;gap:6px;text-shadow:0 1px 10px #000,0 0 3px #000">'
            f'<div style="font-size:24px;font-weight:500;color:#fff;letter-spacing:-.01em">Castillo del Cerro</div>'
            f'<div class="mono" style="font-size:11px;color:{C["g79"]};letter-spacing:.06em">CUESTA DEL CASTILLO, S/N · VILLAMAR</div></div></div>']
    star = f'<svg width="13" height="13" viewBox="0 0 24 24" style="color:{C["amarillo"]};margin-left:6px">{icons.UI["estrella_llena"]}</svg>'
    rowst = 'height:58px;padding:0 20px;justify-content:space-between'
    card.append(f'<div class="row" style="{rowst}"><span class="row">{mono("4,6", 14)}{star}</span>{mono("1.284 RES.", 14)}'
                f'{mono("ABIERTO", 14)}{mono("1,2 KM", 14)}</div><div class="sep" style="margin:0 20px"></div>')
    md = ''.join(f'<span class="row" style="gap:7px">{I(m, 18, C["g79"])}{mono(TIMES[m].upper(), 14)}</span>'
                 for m in ('coche', 'pie', 'bici'))
    card.append(f'<div class="row" style="{rowst}">{md}</div><div class="sep" style="margin:0 20px"></div>')
    card.append(f'<div class="row" style="{rowst}">{mono("SIGLO XIII", 14)}'
                f'<span class="row" style="gap:6px"><span class="chipx">MONUMENTO</span><span class="chipx">MIRADOR</span></span></div></div>')
    b.append(''.join(card))
    b.append(f'<div class="a row" style="left:16px;top:554px;width:396px;gap:8px;overflow:hidden">'
             f'<div class="btn rojo" style="height:46px">{I("ruta", 20, "#fff")}Cómo llegar</div>'
             f'<div class="btn sec" style="height:46px">{I("navegar", 18, C["g95"])}Iniciar</div>'
             f'<div class="btn sec" style="height:46px">{I("estrella", 19, C["g95"])}Guardar</div>'
             f'<div class="btn sec" style="height:46px">{I("compartir", 19, C["g95"])}Compartir</div></div>')
    info = [('reloj', f'<span>Abierto</span><span style="color:{C["g57"]}"> · Cierra a las 20:00</span>'),
            ('marcador', 'Cuesta del Castillo, s/n, Villamar'),
            ('monte', f'<span>Altitud 104 m</span><span style="color:{C["g57"]}"> · Mirador a 150 m</span>'),
            ('coche', f'<span>Aparcamiento gratuito</span><span style="color:{C["g57"]}"> · 40 plazas</span>')]
    rows = []
    for i, (ic, t) in enumerate(info):
        rows.append(f'<div class="row" style="height:54px;gap:16px;padding:0 18px">{I(ic, 20, C["g57"])}<div style="font-size:15px">{t}</div></div>')
        if i < len(info) - 1:
            rows.append('<div class="sep" style="margin-left:54px;margin-right:18px"></div>')
    b.append(f'<div class="a card" style="left:16px;right:16px;top:618px">{"".join(rows)}</div>')
    b.append(ui.gesture())
    save('03_lugar', ''.join(b))


SCREENS = {'01': s01, '02': s02, '03': s03}


# ============================================================ helpers de ruta
def route_markers(view, line, dest, bubbles=(), heading=None, acc=26):
    x0, y0 = view.p(*R.HOME)
    dx, dy = view.p(*dest)
    out = [ui.puck(x0, y0, heading=heading, acc=acc), ui.pin(dx, dy, 30)]
    for (frac, text, sel, icon, anchor) in bubbles:
        p = line.interpolate(frac, normalized=True)
        bx, by = view.p(p.x, p.y)
        out.append(ui.bubble(bx, by, text, sel=sel, icon=icon, anchor=anchor))
    return ''.join(out)


def route_sheet(top, mode, rt, alt=None, extra=''):
    m = rt.minutes()
    up, down = rt.climb()
    meta = {'coche': f'{km(rt.length)} · Llegada {hhmm(m)} · Tráfico fluido',
            'pie': f'{km(rt.length)} · Llegada {hhmm(m)} · +{int(up)} m de subida',
            'bici': f'{km(rt.length)} · Llegada {hhmm(m)} · +{int(up)} m de subida'}[mode]
    b = [f'<div class="sheet sheetshadow" style="top:{top}px;bottom:0;z-index:20"><div class="handle"></div>',
         f'<div class="row" style="padding:12px 20px 0;justify-content:space-between;align-items:flex-end">'
         f'<div class="row" style="align-items:baseline;gap:8px"><span class="dotxl" style="font-size:56px">{m}</span>'
         f'<span style="font-size:17px;color:{C["g57"]}">min</span></div>'
         f'<div class="row" style="gap:8px;margin-bottom:8px">{ui.line_sample(mode, 48, 10)}{lab({"coche": "Coche", "pie": "A pie", "bici": "Bici"}[mode], C["g79"], 11)}</div></div>',
         f'<div style="padding:4px 20px 0;font-size:14px;color:{C["g57"]}">{meta}</div>']
    if alt is not None:
        b.append(f'<div class="row" style="margin:14px 20px 0;height:48px;border-radius:14px;border:1px solid {C["g20"]};padding:0 14px;gap:12px">'
                 f'{ui.line_sample(mode, 34, 10, alt=True)}<div style="flex:1;font-size:14px;color:{C["g79"]}">Alternativa · {alt.minutes()} min · {km(alt.length)}</div>'
                 f'{lab("Elegir", C["g57"], 11)}</div>')
    b.append(extra)
    b.append(f'<div class="row" style="position:absolute;left:16px;right:16px;bottom:30px;gap:10px">'
             f'<div class="btn rojo" style="flex:1">{I("navegar", 20, "#fff")}Iniciar</div>'
             f'<div class="btn sec" style="width:120px">{I("pasos", 20, C["g95"])}Pasos</div></div>')
    b.append('</div>')
    return ''.join(b)


# ============================================================ 04 MODOS (coche seleccionado)
def s04():
    rt, alt = RT['coche'], RT_ALT['coche']
    bounds = rt.line.union(alt.line).bounds
    v = M.fit(bounds, (0, 236, 412, 640), pad=36, smax=1.3)
    routes = [dict(line=alt.line, mode='coche', alt=True), dict(line=rt.line, mode='coche')]
    mk = route_markers(v, rt.line, PARK, bubbles=[(0.45, f'{rt.minutes()} min', True, 'coche', 'br'),
                                                   (0.55, f'{alt.minutes()} min', False, None, 'tr')])
    svg = M.render(v, routes=routes, markers=mk, avoid=[box(0, 0, 412, 236), box(0, 640, 412, 920)],
                   label_scale=0.95, hide_pois=('parking',))
    b = [mapdiv(svg), ui.statusbar('10:24', bg='#000'), '<div class="a" style="left:0;right:0;top:34px;height:210px;background:#000"></div>',
         ui.od_card(44), ui.mode_tabs('coche', TIMES, 160)]
    b.append(ui.fab('ubicar', 578, size=44, isize=20))
    b.append(route_sheet(646, 'coche', rt, alt))
    b.append(ui.gesture())
    save('04_modos_coche', ''.join(b))


# ============================================================ 05 A PIE
def s05():
    rt = RT['pie']
    v = M.fit(rt.line.bounds, (0, 236, 412, 556), pad=30, smax=1.3)
    mk = route_markers(v, rt.line, CAS, bubbles=[(0.62, f'{rt.minutes()} min', True, 'pie', 'br')])
    svg = M.render(v, routes=[dict(line=rt.line, mode='pie')], markers=mk,
                   avoid=[box(0, 0, 412, 236), box(0, 546, 412, 920)], label_scale=0.95, hide_pois=('castillo',))
    st = merged_steps(rt)
    steps = ''.join(f'<div class="row" style="height:44px;gap:14px">{I(s["kind"] if s["kind"] in icons.UI else "recto", 20, C["g79"])}'
                    f'<div style="flex:1;font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">{s["verb"]}</div>'
                    f'{mono(km(s["dist"]), 12, C["g57"])}</div>' for s in st[:2])
    extra = (f'<div style="margin:12px 20px 0">{lab("Primeros pasos")}</div><div style="padding:4px 20px 0">{steps}</div>'
             f'<div class="row" style="padding:6px 20px 0;gap:8px"><span class="tago">{I("monte", 13, C["g79"])}Sendero 490 m</span>'
             f'<span class="tago">{I("escaleras", 13, C["g79"])}Escaleras</span><span class="tago">Sombra parcial</span></div>')
    b = [mapdiv(svg), ui.statusbar('10:24', bg='#000'), '<div class="a" style="left:0;right:0;top:34px;height:210px;background:#000"></div>',
         ui.od_card(44), ui.mode_tabs('pie', TIMES, 160), route_sheet(548, 'pie', rt, extra=extra), ui.gesture()]
    save('05_modos_pie', ''.join(b))


# ============================================================ 06 BICI (perfil de altimetría en matriz de puntos)
def s06():
    rt = RT['bici']
    v = M.fit(rt.line.bounds, (0, 236, 412, 556), pad=30, smax=1.3)
    mk = route_markers(v, rt.line, CAS, bubbles=[(0.5, f'{rt.minutes()} min', True, 'bici', 'br')])
    svg = M.render(v, routes=[dict(line=rt.line, mode='bici')], markers=mk,
                   avoid=[box(0, 0, 412, 236), box(0, 546, 412, 920)], label_scale=0.95, hide_pois=('castillo', 'parking'))
    prof = [e for t, e in rt.profile(step=10)]
    up, down = rt.climb()
    grade = max((b - a) / 10 for a, b in zip(prof, prof[1:])) * 100
    extra = (f'<div class="row" style="margin:14px 20px 0;justify-content:space-between">{lab("Altimetría")}'
             f'{lab(f"{int(min(prof))} – {int(max(prof))} M", C["g57"])}</div>'
             f'<div style="padding:8px 18px 0">{ui.dotbar(prof, cols=47, rows=7, w=376, h=64, upto=None)}</div>'
             f'<div class="row" style="padding:10px 20px 0;justify-content:space-between">'
             + ''.join(f'<div class="col" style="gap:2px"><span class="mono" style="font-size:16px">{val}</span>{lab(k, C["g57"], 10)}</div>'
                       for val, k in ((f'+{int(up)}', 'Subida'), (f'-{int(down)}', 'Bajada'), (f'{grade:.0f}%', 'Máx. pendiente'), ('1,2 km', 'Carril bici')))
             + '</div>')
    b = [mapdiv(svg), ui.statusbar('10:24', bg='#000'), '<div class="a" style="left:0;right:0;top:34px;height:210px;background:#000"></div>',
         ui.od_card(44), ui.mode_tabs('bici', TIMES, 160), route_sheet(548, 'bici', rt, extra=extra), ui.gesture()]
    save('06_modos_bici', ''.join(b))


# ============================================================ navegación (vista girada, rumbo arriba)
def nav_view(rt, frac, s, origin=(206, 640)):
    L = rt.line.length
    t = frac * L
    p = rt.line.interpolate(t)
    q = rt.line.interpolate(min(L, t + 14))
    ang = math.degrees(math.atan2(q.y - p.y, q.x - p.x))
    rot = -90 - ang
    v = M.View((p.x, p.y), s, rot=rot, origin=origin)
    return v, (p.x, p.y), substring(rt.line, 0, t), substring(rt.line, t, L)


def nav_top(step, nxt, dist_m, mode):
    kind = step['kind'] if step['kind'] in icons.DOT else 'recto'
    nk = nxt['kind'] if nxt and nxt['kind'] in icons.UI else 'recto'
    then = (f'<div class="row" style="height:40px;padding:0 20px;gap:10px;border-top:1px solid {C["g20"]}">'
            f'{lab("Luego", C["g57"])}{I(nk, 18, C["g79"])}<span style="font-size:14px;color:{C["g79"]}">{nxt["name"]}</span></div>') if nxt else ''
    return (f'<div class="a card shadow" style="left:12px;right:12px;top:42px;border-radius:24px;background:#000;border:1px solid {C["g16"]};overflow:hidden;z-index:40">'
            f'<div class="row" style="padding:16px 20px 12px;gap:18px">{ui.glyph(kind, 68)}'
            f'<div class="col" style="flex:1;gap:4px"><span class="dotxl" style="font-size:52px">{km(dist_m)}</span>'
            f'<span style="font-size:17px;font-weight:500;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">{step["name"]}</span></div></div>{then}</div>')


def nav_bottom(rt, done_frac, mode, glyph_on=False):
    rem_min = max(1, round(rt.seconds * (1 - done_frac) / 60))
    rem_km = km(rt.length * (1 - done_frac))
    return (f'<div class="sheet sheetshadow" style="top:786px;bottom:0;z-index:20;border-radius:24px 24px 0 0">'
            f'<div class="row" style="padding:16px 16px 0 20px;justify-content:space-between">'
            f'<div class="circ" style="width:44px;height:44px;background:{C["g20"]}">{I("cerrar", 20, C["g95"])}</div>'
            f'<div class="col" style="align-items:center"><div class="row" style="align-items:baseline;gap:6px"><span class="dotxl" style="font-size:36px">{hhmm(rem_min)}</span>'
            f'{lab("llegada", C["g57"], 10)}</div><div class="row" style="gap:10px;margin-top:2px">{mono(f"{rem_min} MIN", 12, C["g79"])}<span style="color:{C["g36"]}">·</span>{mono(rem_km, 12, C["g79"])}</div></div>'
            f'<div class="row" style="gap:8px"><div class="circ" style="width:44px;height:44px;background:{C["rojo"] if glyph_on else C["g20"]}">{I("glyph", 20, "#fff" if glyph_on else C["g95"])}</div>'
            f'<div class="circ" style="width:44px;height:44px;background:{C["g20"]}">{I("altavoz", 20, C["g95"])}</div></div></div></div>')


def s07():
    rt = RT['coche']
    frac = 0.42
    v, pos, trav, rest = nav_view(rt, frac, 1.9)
    svg = M.render(v, routes=[dict(line=rest, mode='coche', traveled=trav)], hide_pois=('parking',),
                   markers=ui.car_arrow(206, 640, 38) + ui.pin(*v.p(*PARK), 30), avoid=[box(0, 0, 412, 200), box(0, 780, 412, 920)],
                   label_scale=1.05)
    st = merged_steps(rt)
    # paso actual: el primero cuyo punto está por delante
    done = frac * rt.line.length
    acc, cur, nxt = 0, None, None
    for i, s in enumerate(st):
        if acc + s['dist'] > done:
            cur, nxt = st[i + 1] if i + 1 < len(st) else s, (st[i + 2] if i + 2 < len(st) else None)
            dist = acc + s['dist'] - done
            break
        acc += s['dist']
    b = [mapdiv(svg), ui.statusbar('10:25'), nav_top(cur, nxt, dist, 'coche')]
    b.append(f'<div class="a" style="left:16px;top:{ 205 if nxt else 165}px;z-index:30"><div class="row" style="gap:8px">'
             f'<div class="pill" style="height:32px;font-size:12.5px">{I("aviso", 15, C["amarillo"])}Obras en Ronda Norte</div></div></div>')
    b.append(ui.fab('brujula', 420, size=44, isize=20))
    b.append(ui.fab('mas_zoom', 472, size=44, isize=20))
    b.append(ui.fab('menos_zoom', 524, size=44, isize=20))
    # velocidad
    b.append(f'<div class="a col circ" style="left:16px;top:690px;width:64px;height:64px;background:#000;border:2px solid {C["g28"]};z-index:30;justify-content:center">'
             f'<span style="font-size:22px;font-weight:600;line-height:1">38</span>{lab("km/h", C["g57"], 9)}</div>')
    b.append(nav_bottom(rt, frac, 'coche'))
    b.append(ui.gesture())
    save('07_nav_coche', ''.join(b))


def s08():
    rt = RT['pie']
    frac = 0.36
    v, pos, trav, rest = nav_view(rt, frac, 2.2, origin=(206, 600))
    svg = M.render(v, routes=[dict(line=rest, mode='pie', traveled=trav)],
                   markers=ui.puck(206, 600, heading=0, acc=22) + ui.pin(*v.p(*CAS), 30),
                   avoid=[box(0, 0, 412, 210), box(0, 780, 412, 920)], label_scale=1.05, house_numbers=True)
    st = merged_steps(rt)
    done = frac * rt.line.length
    acc = 0
    for i, s in enumerate(st):
        if acc + s['dist'] > done:
            cur, nxt = st[i + 1], (st[i + 2] if i + 2 < len(st) else None)
            dist = acc + s['dist'] - done
            break
        acc += s['dist']
    b = [mapdiv(svg), ui.statusbar('10:29'), nav_top(cur, nxt, dist, 'pie')]
    b.append(ui.fab('brujula', 420, size=44, isize=20))
    b.append(f'<div class="a" style="left:16px;top:690px;z-index:30"><div class="pill" style="height:34px;font-size:13px">'
             f'{I("pie", 16, C["g95"])}Casco antiguo · empedrado</div></div>')
    b.append(nav_bottom(rt, frac, 'pie', glyph_on=True))
    b.append(ui.gesture())
    save('08_nav_pie', ''.join(b))


# ============================================================ 09 PASOS
def s09():
    rt = RT['pie']
    st = merged_steps(rt, min_leg=35)
    b = [ui.statusbar('10:24', bg='#000')]
    b.append(f'<div class="a row" style="left:16px;right:16px;top:44px;height:44px;gap:14px">'
             f'<div class="circ" style="width:42px;height:42px;background:{C["g11"]}">{I("atras", 21, C["g95"])}</div>'
             f'<div class="col" style="flex:1"><div class="t2">Castillo del Cerro</div><div class="t4">Desde tu ubicación · a pie</div></div>'
             f'{ui.line_sample("pie", 44, 10)}</div>')
    b.append(f'<div class="a row card" style="left:16px;right:16px;top:104px;height:64px;padding:0 20px;justify-content:space-between">'
             f'<div class="row" style="align-items:baseline;gap:6px"><span style="font-size:20px;font-weight:600">{rt.minutes()}</span>{lab("min", C["g57"])}</div>'
             f'<div class="row" style="align-items:baseline;gap:6px"><span style="font-size:20px;font-weight:600">{km(rt.length).replace(" km", "")}</span>{lab("km", C["g57"])}</div>'
             f'<div class="row" style="align-items:baseline;gap:6px"><span style="font-size:20px;font-weight:600">+{int(rt.climb()[0])}</span>{lab("m", C["g57"])}</div>'
             f'<div class="row" style="align-items:baseline;gap:6px"><span style="font-size:20px;font-weight:600">{hhmm(rt.minutes())}</span>{lab("llegada", C["g57"])}</div></div>')
    rows = []
    y = 184
    for i, s in enumerate(st[:11]):
        kind = s['kind'] if s['kind'] in icons.UI else 'recto'
        icon = I('bandera', 20, C['rojo']) if s['kind'] == 'llegada' else I(kind, 20, C['g95'])
        line = '' if s['kind'] == 'llegada' else f'<div class="a" style="left:35px;top:44px;width:2px;height:28px;background-image:radial-gradient(circle,{C["g36"]} 1.2px,transparent 1.4px);background-size:2px 6px"></div>'
        dist = '' if s['kind'] == 'llegada' else mono(km(s['dist']), 12, C['g57'])
        txt = s['verb'] if s['kind'] != 'llegada' else 'Has llegado · Castillo del Cerro'
        rows.append(f'<div class="a row" style="left:16px;right:16px;top:{y}px;height:44px;gap:14px">'
                    f'<div class="circ" style="width:40px;height:40px;background:{C["g11"]};flex:none;position:relative">{icon}</div>{line}'
                    f'<div style="flex:1;font-size:14.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis">{txt}</div>{dist}</div>')
        y += 52
    b += rows
    b.append('<div class="botfade" style="position:absolute;left:0;right:0;bottom:0;height:150px;background:linear-gradient(#0000,#000 60%)"></div>')
    b.append(f'<div class="a row" style="left:16px;right:16px;bottom:34px;gap:10px;z-index:30"><div class="btn rojo" style="flex:1">{I("navegar", 20, "#fff")}Iniciar</div>'
             f'<div class="btn sec" style="width:56px;padding:0">{I("compartir", 20, C["g95"])}</div></div>')
    b.append(ui.gesture())
    save('09_pasos', ''.join(b))


# ============================================================ 10 GUARDADOS
def s10():
    b = [ui.statusbar('10:24', bg='#000')]
    b.append(f'<div class="a row" style="left:20px;right:16px;top:48px;justify-content:space-between"><div class="t1">Guardados</div>'
             f'<div class="circ" style="width:42px;height:42px;background:{C["g11"]}">{I("mas", 20, C["g95"])}</div></div>')
    lists = [('estrella_llena', 'Favoritos', '4'), ('bandera', 'Quiero ir', '7'), ('ruta', 'Rutas', '3'), ('marcador', 'Etiquetas', '2')]
    pills = ''.join((f'<div class="pill{" on" if i == 0 else ""}">' + (
        f'<svg width="16" height="16" viewBox="0 0 24 24" style="color:{"#000" if i == 0 else C["amarillo"]}">{icons.UI["estrella_llena"]}</svg>'
        if ic == 'estrella_llena' else I(ic, 16, C['g95'])) + f'{t}<span class="mono" style="font-size:11px;opacity:.6">{n}</span></div>')
        for i, (ic, t, n) in enumerate(lists))
    b.append(f'<div class="a row" style="left:16px;top:108px;width:396px;gap:8px;overflow:hidden">{pills}</div>')
    items = [((1830, 1080), 'Casa', 'Calle Murcia, 14', 'casa', '7 MIN'), ((846, 1262), 'Café Plaza', 'Plaza Mayor · Casco antiguo', 'cafe', '13 MIN'),
             ((2150, 1480), 'Playa del Faro', 'Barrio del Puerto', 'playa', '11 MIN'), ((452, 520), 'Mirador', 'Cerro Alto', 'mirador', '32 MIN')]
    y = 166
    for pos, t, sub, k, mins in items:
        v = M.View(pos, 0.9, W=92, H=92, origin=(46, 46), pad=20)
        svg = M.render(v, street_labels=False, poi_labels=False, place_labels=False, markers=ui.dest_dot(46, 46))
        icon = I('casa', 18, C['g95']) if k == 'casa' else P(k, 18, C['g95'])
        b.append(f'<div class="a row card" style="left:16px;right:16px;top:{y}px;height:112px;overflow:hidden;gap:16px;padding-right:16px">'
                 f'<div style="width:112px;height:112px;overflow:hidden;flex:none;position:relative"><div class="a" style="left:10px;top:10px">{svg}</div></div>'
                 f'<div class="col" style="flex:1;gap:5px"><div class="row" style="gap:8px">{icon}<span class="t2">{t}</span></div><div class="t4">{sub}</div>'
                 f'<div class="row" style="gap:6px;margin-top:4px"><span class="tago">{I("pie", 12, C["g79"])}{mins}</span>'
                 f'<span class="tago"><svg width="11" height="11" viewBox="0 0 24 24" style="color:{C["amarillo"]}">{icons.UI["estrella_llena"]}</svg>FAV</span></div></div>'
                 f'{I("ruta", 22, C["rojo"])}</div>')
        y += 124
    b.append(f'<div class="a" style="left:20px;top:{y + 8}px">{lab("Rutas guardadas")}</div>')
    y += 30
    for t, sub, mode in (('Vuelta al río', '6,4 km · 28 min · +40 m', 'bici'), ('Paseo del faro', '3,1 km · 42 min', 'pie'), ('Casa – trabajo', '12 km · 18 min', 'coche')):
        b.append(f'<div class="a row" style="left:16px;right:16px;top:{y}px;height:54px;gap:14px;padding:0 4px">'
                 f'<div class="circ" style="width:40px;height:40px;background:{C["g11"]}">{I(mode, 19, C["g95"])}</div>'
                 f'<div class="col" style="flex:1;gap:2px"><span style="font-size:15px">{t}</span><span class="t4">{sub}</span></div>{ui.line_sample(mode, 44, 10)}</div>')
        y += 58
    b.append(ui.navbar(2))
    b.append(ui.gesture())
    save('10_guardados', ''.join(b))


# ============================================================ 11 AJUSTES / CAPAS (incluye guiado por Glyph)
def s11():
    b = [ui.statusbar('10:24', bg='#000')]
    b.append(f'<div class="a row" style="left:16px;right:16px;top:44px;gap:14px"><div class="circ" style="width:42px;height:42px;background:{C["g11"]}">{I("atras", 21, C["g95"])}</div><div class="t1">Ajustes</div></div>')

    def group(top, title, rows):
        out = [f'<div class="a" style="left:20px;top:{top}px">{lab(title)}</div>', f'<div class="a card" style="left:16px;right:16px;top:{top + 22}px">']
        for i, (ic, t, sub, ctrl) in enumerate(rows):
            out.append(f'<div class="row" style="height:{64 if sub else 54}px;padding:0 16px 0 18px;gap:16px">{I(ic, 20, C["g79"])}'
                       f'<div class="col" style="flex:1;gap:2px"><span style="font-size:15px">{t}</span>' + (f'<span class="t4">{sub}</span>' if sub else '') + f'</div>{ctrl}</div>')
            if i < len(rows) - 1:
                out.append('<div class="sep" style="margin-left:54px"></div>')
        out.append('</div>')
        return ''.join(out)
    seg = (f'<div class="row" style="height:30px;border-radius:8px;background:#000;border:1px solid {C["g28"]};overflow:hidden">'
           f'<span class="mono" style="font-size:11px;padding:0 10px;height:100%;display:flex;align-items:center;background:{C["g95"]};color:#000">KM</span>'
           f'<span class="mono" style="font-size:11px;padding:0 10px;color:{C["g57"]}">MI</span></div>')
    b.append(group(110, 'Mapa', [('capas', 'Estilo del mapa', 'Nothing · oscuro', mono('NOTHING', 11, C['g57'])),
                                  ('mapa', 'Mapas sin conexión', 'Madrid · 412 MB', I('mas', 18, C['g48'])),
                                  ('marcador', 'Números de portal', None, ui.toggle(True))]))
    b.append(group(348, 'Navegación', [('ruta', 'Guiado por Glyph', 'Gira el móvil boca abajo: las luces indican el giro', ui.toggle(True)),
                                        ('altavoz', 'Indicaciones por voz', 'Español (España)', ui.toggle(True)),
                                        ('coche', 'Evitar autovías', None, ui.toggle(False)),
                                        ('bici', 'Preferir carril bici', None, ui.toggle(True)),
                                        ('brujula', 'Unidades', None, seg)]))
    b.append(group(686, 'Cuenta', [('usuario', 'Usuario', 'Sincronización activada', I('mas', 18, C['g48'])),
                                    ('reloj', 'Historial de rutas', '31 rutas', I('mas', 18, C['g48']))]))
    b.append(ui.gesture())
    save('11_ajustes', ''.join(b))


SCREENS.update({'04': s04, '05': s05, '06': s06, '07': s07, '08': s08, '09': s09, '10': s10, '11': s11})


if __name__ == '__main__':
    sel = sys.argv[1:] or sorted(SCREENS)
    for k in sel:
        SCREENS[k]()
    render(JOBS)
    print('ok', [j[1] for j in JOBS])
