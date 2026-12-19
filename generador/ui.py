"""Kit de interfaz Nothing Maps: CSS base + componentes HTML/SVG. Unidades: dp (1 css px = 1 dp)."""
import math
import icons

W, H = 412, 920

C = dict(negro='#000000', g09='#181818', g11='#1C1C1C', g14='#232323', g16='#2A2A2A', g20='#343434',
         g25='#404040', g28='#484848', g36='#5C5C5C', g48='#7A7A7A', g57='#929292', g79='#C9C9C9',
         g95='#F3F3F3', blanco='#FFFFFF', rojo='#D71921', amarillo='#FFC700')

FONTS = '''
@font-face{font-family:'Space Grotesk';src:url(../fonts/space-grotesk-latin-400-normal.woff2);font-weight:400}
@font-face{font-family:'Space Grotesk';src:url(../fonts/space-grotesk-latin-500-normal.woff2);font-weight:500}
@font-face{font-family:'Space Grotesk';src:url(../fonts/space-grotesk-latin-600-normal.woff2);font-weight:600}
@font-face{font-family:'Space Grotesk';src:url(../fonts/space-grotesk-latin-700-normal.woff2);font-weight:700}
@font-face{font-family:'Space Mono';src:url(../fonts/space-mono-latin-400-normal.woff2);font-weight:400}
@font-face{font-family:'Space Mono';src:url(../fonts/space-mono-latin-700-normal.woff2);font-weight:700}
@font-face{font-family:'Doto';src:url(../fonts/doto-latin-full-normal.woff2) format("woff2");font-weight:100 900}
@font-face{font-family:'Noto Sans';src:url(../fonts/noto-sans-latin-400-normal.woff2);font-weight:400}
@font-face{font-family:'Noto Sans';src:url(../fonts/noto-sans-latin-500-normal.woff2);font-weight:500}
@font-face{font-family:'Noto Sans';src:url(../fonts/noto-sans-latin-600-normal.woff2);font-weight:600}
@font-face{font-family:'Noto Sans';src:url(../fonts/noto-sans-latin-400-italic.woff2);font-weight:400;font-style:italic}
'''

CSS = FONTS + '''
:root{--negro:#000;--g09:#181818;--g11:#1C1C1C;--g14:#232323;--g16:#2A2A2A;--g20:#343434;--g25:#404040;
--g28:#484848;--g36:#5C5C5C;--g48:#7A7A7A;--g57:#929292;--g79:#C9C9C9;--g95:#F3F3F3;--blanco:#FFF;
--rojo:#D71921;--amarillo:#FFC700}
*{box-sizing:border-box;margin:0;padding:0}
html,body{background:#000;overflow:hidden}
body{color:var(--g95);font-family:'Space Grotesk',sans-serif;-webkit-font-smoothing:antialiased}
.screen{position:relative;width:412px;height:920px;overflow:hidden;background:#000}
.a{position:absolute}
.row{display:flex;align-items:center}
.col{display:flex;flex-direction:column}
.mono{font-family:'Space Mono',monospace;letter-spacing:.01em}
.dot{font-family:'Doto';font-variation-settings:'wght' 800,'ROND' 100;line-height:1;letter-spacing:.02em}
.lab{font-family:'Space Mono',monospace;font-size:11px;letter-spacing:.09em;text-transform:uppercase;color:var(--g57)}
.card{background:var(--g11);border-radius:20px}
.sep{height:1px;background:var(--g28)}
.t1{font-size:22px;font-weight:500;letter-spacing:-.01em}
.t2{font-size:17px;font-weight:500}
.t3{font-size:15px;font-weight:400}
.t4{font-size:13px;font-weight:400;color:var(--g57)}
.chipx{height:22px;padding:0 8px;border-radius:6px;background:var(--g57);color:#000;font-family:'Space Mono';
 font-size:11.5px;display:inline-flex;align-items:center;letter-spacing:.02em}
.pill{height:36px;padding:0 14px;border-radius:18px;background:var(--g11);border:1px solid var(--g20);
 display:inline-flex;align-items:center;gap:7px;font-size:14px;color:var(--g95);white-space:nowrap}
.pill.on{background:var(--g95);color:#000;border-color:var(--g95)}
.btn{height:48px;border-radius:24px;display:inline-flex;align-items:center;justify-content:center;gap:8px;
 font-weight:500;font-size:15px;padding:0 20px;white-space:nowrap}
.btn.rojo{background:var(--rojo);color:#fff}
.btn.sec{background:var(--g11);color:var(--g95);border:1px solid var(--g28)}
.btn.claro{background:var(--g95);color:#000}
.fab{width:48px;height:48px;border-radius:16px;background:var(--g11);display:flex;align-items:center;
 justify-content:center;border:1px solid var(--g20)}
.circ{border-radius:50%;display:flex;align-items:center;justify-content:center}
.sb{position:absolute;top:0;left:0;right:0;height:34px;display:flex;align-items:center;justify-content:space-between;
 padding:2px 18px 0 22px;font-size:13.5px;font-weight:500;z-index:50;color:var(--g95)}
.gest{position:absolute;bottom:9px;left:152px;width:108px;height:4px;border-radius:2px;background:var(--g95);z-index:60}
.sheet{position:absolute;left:0;right:0;background:var(--g11);border-radius:24px 24px 0 0}
.handle{width:36px;height:4px;border-radius:2px;background:var(--g28);margin:10px auto 0}
.shadow{box-shadow:0 6px 24px rgba(0,0,0,.55)}
'''


def page(body, title='Nothing Maps'):
    return (f'<!doctype html><html lang="es"><head><meta charset="utf-8"><title>{title}</title>'
            f'<style>{CSS}</style></head><body><div class="screen">{body}</div></body></html>')


def I(name, size=24, color=None, sw=1.75):
    return icons.ui(name, size, color or 'currentColor', sw)


def P(name, size=18, color=C['g57']):
    return icons.poi(name, size, color)


# ------------------------------------------------------------------ barras del sistema
def statusbar(time='10:24', bg=None):
    sig = ''.join(f'<rect x="{i * 4}" y="{10 - (i + 1) * 2.4:.1f}" width="2.6" height="{(i + 1) * 2.4:.1f}" rx=".6" fill="#F3F3F3"/>' for i in range(4))
    wifi = ('<svg width="16" height="12" viewBox="0 0 16 12"><path d="M8 11.2 5.6 8.4A3.6 3.6 0 0 1 10.4 8.4Z" fill="#F3F3F3"/>'
            '<path d="M2.6 5.6A7.6 7.6 0 0 1 13.4 5.6M.4 3.1A10.9 10.9 0 0 1 15.6 3.1" stroke="#F3F3F3" stroke-width="1.5" fill="none" stroke-linecap="round"/></svg>')
    bat = ('<svg width="26" height="12" viewBox="0 0 26 12"><rect x=".6" y=".6" width="21.8" height="10.8" rx="3.4" fill="none" stroke="#F3F3F3" stroke-width="1.2"/>'
           '<rect x="2.4" y="2.4" width="14" height="7.2" rx="1.8" fill="#F3F3F3"/><rect x="23.4" y="4" width="1.8" height="4" rx=".9" fill="#F3F3F3"/></svg>')
    style = f'background:{bg};' if bg else 'background:linear-gradient(#000c,#0000);'
    return (f'<div class="sb" style="{style}"><span>{time}</span><span class="row" style="gap:7px">'
            f'<svg width="15" height="10" viewBox="0 0 15 10">{sig}</svg>{wifi}{bat}'
            f'<span class="mono" style="font-size:11px;margin-left:-3px">76</span></span></div>')


def gesture():
    return '<div class="gest"></div>'


# ------------------------------------------------------------------ marcadores del mapa (SVG)
def puck(x, y, heading=None, acc=26, scale=1.0):
    """Ubicación actual: punto blanco con anillo negro, halo de precisión y cono de rumbo."""
    out = [f'<g transform="translate({x:.1f},{y:.1f}) scale({scale})">']
    out.append(f'<circle r="{acc}" fill="#FFFFFF" fill-opacity=".07" stroke="#FFFFFF" stroke-opacity=".22" stroke-width="1"/>')
    if heading is not None:
        out.append('<defs><radialGradient id="cone" cx="0" cy="0" r="40" gradientUnits="userSpaceOnUse">'
                   '<stop offset="0" stop-color="#FFF" stop-opacity=".55"/><stop offset="1" stop-color="#FFF" stop-opacity="0"/></radialGradient></defs>'
                   f'<path transform="rotate({heading})" d="M0 0 L-17 -36 A40 40 0 0 1 17 -36 Z" fill="url(#cone)"/>')
    out.append('<circle r="10.5" fill="#000"/><circle r="7.2" fill="#FFFFFF"/></g>')
    return ''.join(out)


def pin(x, y, w=30, color=C['rojo']):
    """Pin de destino (réplica del de la referencia)."""
    h = w * 40 / 30
    return (f'<g transform="translate({x - w / 2:.1f},{y - h * 0.965:.1f}) scale({w / 30:.3f})">'
            f'<ellipse cx="15" cy="38.6" rx="5.2" ry="1.4" fill="#000" opacity=".6"/>'
            f'<path d="M15 38C15 38 3 24.6 3 15A12 12 0 0 1 27 15C27 24.6 15 38 15 38Z" fill="{color}"/>'
            f'<circle cx="15" cy="14.6" r="4.6" fill="#FFFFFF"/></g>')


def dest_dot(x, y, color=C['rojo']):
    return f'<circle cx="{x:.1f}" cy="{y:.1f}" r="7" fill="#000"/><circle cx="{x:.1f}" cy="{y:.1f}" r="4.6" fill="{color}"/>'


def bubble(x, y, text, sel=True, icon=None, anchor='bl', color=C['rojo'], fg='#FFFFFF'):
    """Burbuja de tiempo sobre la ruta."""
    tw = 7.6 * len(text) + (20 if icon else 0) + 18
    h = 28
    bx = x - (tw if 'r' in anchor else 0) - (-6 if 'l' in anchor else 6)
    by = y - h - 8 if 'b' in anchor else y + 8
    fill = color if sel else C['g11']
    stroke = '#000' if sel else C['g36']
    txt = fg if sel else C['g79']
    out = [f'<g><rect x="{bx:.1f}" y="{by:.1f}" width="{tw:.1f}" height="{h}" rx="9" fill="{fill}" stroke="{stroke}" stroke-width="1.2"/>']
    tx = bx + 9
    if icon:
        out.append(f'<g transform="translate({tx:.1f},{by + 6:.1f}) scale(.667)" fill="none" stroke="{txt}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="color:{txt}">{icons.UI[icon]}</g>')
        tx += 20
    out.append(f'<text x="{tx:.1f}" y="{by + 18.6:.1f}" style="font-family:\'Space Grotesk\';font-weight:600;font-size:13px" fill="{txt}">{text}</text></g>')
    return ''.join(out)


def car_arrow(x, y, size=34, rot=0):
    return (f'<g transform="translate({x:.1f},{y:.1f}) rotate({rot})">'
            f'<circle r="{size * 0.62:.1f}" fill="#000" opacity=".35"/>'
            f'<path d="M0 {-size / 2:.1f} L{size * 0.4:.1f} {size * 0.42:.1f} L0 {size * 0.24:.1f} L{-size * 0.4:.1f} {size * 0.42:.1f}Z" '
            f'fill="#FFFFFF" stroke="#000" stroke-width="2.4" stroke-linejoin="round"/></g>')


# ------------------------------------------------------------------ muestras de estilo de ruta (para UI)
def line_sample(mode, w=40, h=10, alt=False):
    col = C['g36'] if alt else (C['amarillo'] if mode == 'bici' else C['rojo'])
    y = h / 2
    if mode == 'coche':
        body = f'<path d="M3 {y}H{w - 3}" stroke="{col}" stroke-width="5" stroke-linecap="round"/>'
    elif mode == 'pie':
        body = f'<path d="M3.5 {y}H{w - 3}" stroke="{col}" stroke-width="5" stroke-dasharray="0 8.6" stroke-linecap="round"/>'
    else:
        body = f'<path d="M3 {y}H{w - 3}" stroke="{col}" stroke-width="4.2" stroke-dasharray="3.4 7.2" stroke-linecap="round"/>'
    return f'<svg width="{w}" height="{h}" viewBox="0 0 {w} {h}">{body}</svg>'


# ------------------------------------------------------------------ piezas de interfaz
def dotmatrix(name, size=64, color=C['g95'], dim=C['g20']):
    return icons.dots(name, size, color, dim)


def toggle(on=True):
    if on:
        return ('<div style="width:44px;height:26px;border-radius:13px;background:#D71921;position:relative">'
                '<div style="position:absolute;right:3px;top:3px;width:20px;height:20px;border-radius:10px;background:#fff"></div></div>')
    return ('<div style="width:44px;height:26px;border-radius:13px;background:#343434;position:relative">'
            '<div style="position:absolute;left:3px;top:3px;width:20px;height:20px;border-radius:10px;background:#7A7A7A"></div></div>')


def navbar(active=0):
    items = [('mapa', 'Explorar'), ('ruta', 'Rutas'), ('estrella', 'Guardados'), ('usuario', 'Tú')]
    out = ['<div class="a row" style="left:0;right:0;bottom:0;height:78px;background:#000;border-top:1px solid #1C1C1C;'
           'justify-content:space-around;padding:0 10px 18px">']
    for i, (ic, lab) in enumerate(items):
        col = C['g95'] if i == active else C['g48']
        dot = f'<div style="width:4px;height:4px;border-radius:2px;background:{C["rojo"] if i == active else "transparent"};margin-bottom:5px"></div>'
        out.append(f'<div class="col" style="align-items:center;width:80px;color:{col}">{dot}{I(ic, 23, col)}'
                   f'<div class="mono" style="font-size:10.5px;letter-spacing:.06em;text-transform:uppercase;margin-top:4px">{lab}</div></div>')
    out.append('</div>')
    return ''.join(out)


def mode_tabs(sel, times, top=0):
    """Selector de modo con la muestra de línea de cada modo."""
    items = [('coche', 'coche'), ('pie', 'pie'), ('bici', 'bici')]
    out = [f'<div class="a row" style="left:16px;right:16px;top:{top}px;gap:8px">']
    for mode, ic in items:
        on = mode == sel
        bg = C['g95'] if on else C['g11']
        fg = '#000' if on else C['g95']
        bd = C['g95'] if on else C['g20']
        out.append(f'<div class="col" style="flex:1;height:58px;border-radius:16px;background:{bg};border:1px solid {bd};'
                   f'align-items:center;justify-content:center;gap:5px;color:{fg}">'
                   f'<div class="row" style="gap:6px">{I(ic, 20, fg)}<span style="font-size:15px;font-weight:600">{times[mode]}</span></div>'
                   f'<div style="opacity:{1 if on else .9};{"background:#000;border-radius:5px;padding:1px 3px" if on else ""}">{line_sample(mode, 44, 10)}</div></div>')
    out.append('</div>')
    return ''.join(out)


def od_card(top, dest='Castillo del Cerro', orig='Tu ubicación'):
    return (f'<div class="a card shadow" style="left:16px;right:16px;top:{top}px;height:104px;padding:0 12px 0 16px">'
            f'<div class="row" style="height:52px;gap:14px"><div class="circ" style="width:18px;height:18px;background:#000;border:0">'
            f'<div style="width:10px;height:10px;border-radius:5px;background:#fff"></div></div>'
            f'<div class="t3" style="flex:1">{orig}</div>{I("mas", 20, C["g57"])}</div>'
            f'<div class="a" style="left:24px;top:40px;width:2px;height:26px;background-image:radial-gradient(circle,#7A7A7A 1.2px,transparent 1.4px);background-size:2px 6px"></div>'
            f'<div class="sep" style="margin-left:32px;margin-right:44px"></div>'
            f'<div class="row" style="height:51px;gap:14px"><svg width="18" height="22" viewBox="0 0 30 40">'
            f'<path d="M15 38C15 38 3 24.6 3 15A12 12 0 0 1 27 15C27 24.6 15 38 15 38Z" fill="#D71921"/><circle cx="15" cy="14.6" r="4.6" fill="#fff"/></svg>'
            f'<div class="t3" style="flex:1">{dest}</div>{I("intercambiar", 20, C["g57"])}</div></div>')


# ------------------------------------------------------------------ añadidos (sesión 2)
DSF = 1080 / 412
CSS += '''
.card{border-radius:18px}
.tago{display:inline-flex;align-items:center;gap:5px;height:22px;padding:0 8px;border-radius:6px;border:1px solid var(--g28);
 color:var(--g79);font-family:'Space Mono';font-size:11px;letter-spacing:.03em;text-transform:uppercase;white-space:nowrap}
.dotxl{font-family:'Doto';font-variation-settings:'wght' 900,'ROND' 100;line-height:.86;letter-spacing:.01em}
.ib{width:44px;height:44px;border-radius:50%;display:flex;align-items:center;justify-content:center;flex:none}
.topfade{position:absolute;left:0;right:0;top:0;height:130px;background:linear-gradient(#000000f0,#00000090 50%,#0000);z-index:4}
.sheetshadow{box-shadow:0 -8px 30px #000c}
'''


def at(x, y, inner, z=30, anchor='c'):
    tr = {'c': 'translate(-50%,-50%)', 'b': 'translate(-50%,-100%)', 't': 'translate(-50%,0)', 'tl': 'none'}[anchor]
    return f'<div class="a" style="left:{x:.1f}px;top:{y:.1f}px;transform:{tr};z-index:{z}">{inner}</div>'


def fab(name, top, right=16, size=48, bg=None, color=None, border=None, isize=22, radius=16):
    bg = bg or C['g11']
    color = color or C['g95']
    border = border or C['g20']
    return (f'<div class="a fab shadow" style="right:{right}px;top:{top}px;width:{size}px;height:{size}px;background:{bg};'
            f'border-color:{border};border-radius:{radius}px;z-index:30">{I(name, isize, color)}</div>')


def dotbar(values, cols=48, rows=8, w=376, h=76, color=C['g79'], dim=C['g20'], upto=None, up_color=C['amarillo'],
           marker=None):
    """Perfil (altimetría) como matriz de puntos estilo Glyph. upto = columnas ya recorridas/destacadas."""
    n = cols
    cw = w / n
    rh = h / rows
    r = min(cw, rh) * 0.34
    vmin, vmax = min(values), max(values)
    out = [f'<svg width="{w}" height="{h}" viewBox="0 0 {w} {h}">']
    for i in range(n):
        v = values[min(len(values) - 1, int((i + .5) * len(values) / n))]
        k = 1 + round((v - vmin) / max(vmax - vmin, 1e-6) * (rows - 1))
        for j in range(rows):
            filled = j < k
            cx = (i + .5) * cw
            cy = h - (j + .5) * rh
            if filled:
                col = color
                if upto is not None and i <= upto:
                    col = up_color
                if marker is not None and i == marker:
                    col = '#FFFFFF'
                out.append(f'<circle cx="{cx:.1f}" cy="{cy:.1f}" r="{r:.2f}" fill="{col}"/>')
            else:
                out.append(f'<circle cx="{cx:.1f}" cy="{cy:.1f}" r="{r * .5:.2f}" fill="{dim}"/>')
    out.append('</svg>')
    return ''.join(out)


def svg_layer(content, w=412, h=920, z=25):
    return (f'<svg class="a" style="left:0;top:0;z-index:{z};overflow:visible" width="{w}" height="{h}" '
            f'viewBox="0 0 {w} {h}">{content}</svg>')


def glyph(name, size=56, color=C['g95'], dim=C['g25']):
    return icons.dots(name, size, color, dim)
