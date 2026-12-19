"""Sprite del mapa (nothing{,@2x,@3x}.{json,png}) con spreet y hoja de comprobación.

1. Escribe un SVG por imagen en .cache/sprite_src/ con el tamaño en dp como width/height (spreet renderiza
   cada SVG a dp × ratio): POIs de iconos/poi/ (g57 y g95 «-on», D-21), estrella de guardado y Casa/Trabajo,
   marcadores propios de iconos/marcadores/ (g95 y negro «-inv», D-45), marcadores de §7.3 y patrones rehechos
   desde DEFS de generador/mapsvg.py.
2. spreet --ratio 1/2/3 -> core-map/src/main/assets/sprites/.
3. Comprueba nombres (contrato §2.8), tamaños = dp × ratio y que solo hay colores de la paleta §3.
4. Hoja docs/capturas/mapa/sprite.png: el sprite a 2x sobre g14.

Uso: python tools/map_assets/build_sprites.py
"""
import ast
import json
import math
import re
import shutil
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from common import CACHE, PALETTE, ROOT, SHEET_OUT, SPRITES_OUT, ensure_spreet, hex_rgb, run

P = PALETTE
SRC = CACHE / 'sprite_src'
RATIOS = (1, 2, 3)
POIS = sorted(p.stem for p in (ROOT / 'iconos' / 'poi').glob('*.svg'))
POI_DP = 14
MARKERS = sorted(p.stem for p in (ROOT / 'iconos' / 'marcadores').glob('*.svg'))   # D-45: los 20 de MarkerIcon
MARKER_DP = 16

# Color de base de cada patrón (brief §6: el fill sobre el que va el patrón). Se hornea en la imagen porque
# en MapLibre `fill-pattern` anula `fill-color`: así la capa funciona con fill-pattern solo o con dos capas.
PATTERN_BASE = {'bosque': P['g20'], 'olivar': P['g11'], 'inver': P['g16'], 'arena': P['g16']}

EXPECTED = ([f'poi-{n}' for n in POIS] + [f'poi-{n}-on' for n in POIS]
            + ['saved-star', 'saved-casa', 'saved-trabajo']
            + [f'mk-{n}' for n in MARKERS] + [f'mk-{n}-inv' for n in MARKERS]
            + ['dot-red', 'arrow-nav', 'pin-dest', 'dest-dot', 'puck', 'puck-cone']
            + [f'pattern-{k}' for k in PATTERN_BASE])

sprites = {}   # nombre -> (w_dp, h_dp, colores que usa)


def svg_inner(path):
    """Contenido del <svg> sin la raíz ni <metadata> (los SVG del repo llevan un manifiesto C2PA)."""
    s = Path(path).read_text(encoding='utf-8')
    s = re.sub(r'<metadata>.*?</metadata>', '', s, flags=re.S)
    return re.search(r'<svg[^>]*>(.*)</svg>', s, flags=re.S).group(1).strip()


def stroked(path, color):
    """Icono de trazo de §8 (atributos de trazo en la raíz del <svg>, `currentColor`) como <g> de un color de §3.
    `svg_inner` quita la raíz; aquí sus atributos de pintura pasan a un <g> para no perderlos."""
    s = re.sub(r'<metadata>.*?</metadata>', '', Path(path).read_text(encoding='utf-8'), flags=re.S)
    root, inner = re.search(r'<svg([^>]*)>(.*)</svg>', s, flags=re.S).groups()
    attrs = dict(re.findall(r'([\w:-]+)="([^"]*)"', root))
    paint = ' '.join(f'{k}="{v}"' for k, v in attrs.items()
                     if k in ('fill', 'stroke', 'stroke-width', 'stroke-linecap', 'stroke-linejoin'))
    return f'<g {paint}>{inner.strip()}</g>'.replace('currentColor', color)


def add(name, w, h, body, colors, view=None):
    view = view or f'0 0 {w} {h}'
    for c in re.findall(r'#[0-9A-Fa-f]{6}\b|#[0-9A-Fa-f]{3}\b', body):
        full = c.upper() if len(c) == 7 else '#' + ''.join(ch * 2 for ch in c[1:]).upper()
        if full not in P.values():
            sys.exit(f'{name}: color {c} fuera de la paleta §3')
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="{view}">'
           f'{body}</svg>\n')
    (SRC / f'{name}.svg').write_text(svg, encoding='utf-8')
    sprites[name] = (w, h, colors)


def mapsvg_defs():
    """Evalúa `C` y `DEFS` de generador/mapsvg.py sin importarlo (el módulo carga el mundo ficticio)."""
    tree = ast.parse((ROOT / 'generador' / 'mapsvg.py').read_text(encoding='utf-8'))
    ns = {}
    for node in tree.body:
        if (isinstance(node, ast.Assign) and isinstance(node.targets[0], ast.Name)
                and node.targets[0].id in ('C', 'DEFS')):
            ns[node.targets[0].id] = eval(compile(ast.Expression(node.value), 'mapsvg.py', 'eval'),
                                          {'dict': dict}, dict(ns))
    for k, v in ns['C'].items():
        if P.get(k, '').upper() != v.upper():
            sys.exit(f'La paleta de mapsvg.py ({k}={v}) no coincide con brief §3')
    return ET.fromstring(ns['DEFS'].replace('<defs>', '<defs xmlns="http://www.w3.org/2000/svg">'))


def fmt(v):
    return f'{v:.4f}'.rstrip('0').rstrip('.')


def periodic_lines(angle_deg, spacing, max_tile=24):
    """Rejilla entera W×H y familia de rectas a·x/W + b·y/H = k que aproxima líneas a `angle_deg` separadas
    `spacing`. Un fill-pattern de MapLibre se repite en ejes de pantalla y no admite patternTransform, así
    que las rayas giradas del SVG solo encajan sin costuras en una baldosa donde la familia sea periódica."""
    best = None
    for W in range(1, max_tile + 1):
        for H in range(1, max_tile + 1):
            for a in range(-8, 9):
                for b in range(1, 9):
                    if a == 0:
                        continue
                    nx, ny = a / W, b / H
                    sp = 1 / math.hypot(nx, ny)
                    dx, dy = (ny, -nx) if ny > 0 else (-ny, nx)
                    ang = math.degrees(math.atan2(dy, dx))
                    cost = abs(ang - angle_deg) + abs(sp - spacing) / 0.2 + W * H / 400
                    if best is None or cost < best[0]:
                        best = (cost, W, H, a, b, ang, sp)
    return best[1:]


def build_patterns():
    ET.register_namespace('', 'http://www.w3.org/2000/svg')
    defs = mapsvg_defs()
    ns = '{http://www.w3.org/2000/svg}'
    for pat in defs.findall(f'{ns}pattern'):
        pid = pat.get('id')
        w, h = float(pat.get('width')), float(pat.get('height'))
        base = PATTERN_BASE[pid]
        kids = [ET.tostring(k, encoding='unicode') for k in pat]
        colors = {base} | {c.upper() for k in kids for c in re.findall(r'#[0-9A-Fa-f]{6}', k)}
        tr = pat.get('patternTransform')
        if not tr:
            add(f'pattern-{pid}', int(w), int(h), f'<rect width="{int(w)}" height="{int(h)}" fill="{base}"/>'
                + ''.join(kids), colors)
            continue
        # «inver»: rayas horizontales (M0 yH4) en baldosa rotada -> baldosa periódica sin rotar.
        angle = float(re.fullmatch(r'rotate\(([-\d.]+)\)', tr).group(1))
        line = pat.find(f'{ns}path')
        y0 = float(re.fullmatch(r'M0 ([\d.]+)H[\d.]+', line.get('d')).group(1))
        W, H, a, b, ang, sp = periodic_lines(angle, h)
        # Rectas a·x/W + b·y/H = k + fase (la fase de la raya dentro de su periodo, como en DEFS).
        phase = y0 / h
        segs = []
        for k in range(-40, 41):
            c = k + phase
            # y = (c - a·x/W)·H/b, trazada de x=-W a 2W y recortada por el viewBox
            x0, x1 = -W, 2 * W
            ya, yb = (c - a * x0 / W) * H / b, (c - a * x1 / W) * H / b
            if max(ya, yb) < -H or min(ya, yb) > 2 * H:
                continue
            segs.append(f'M{fmt(x0)} {fmt(ya)}L{fmt(x1)} {fmt(yb)}')
        body = (f'<rect width="{W}" height="{H}" fill="{base}"/>'
                f'<path d="{"".join(segs)}" fill="none" stroke="{line.get("stroke")}" '
                f'stroke-width="{line.get("stroke-width")}"/>')
        add(f'pattern-{pid}', W, H, body, colors)
        print(f'  pattern-{pid}: rayas a {ang:.2f}° cada {sp:.3f} dp en baldosa {W}×{H} dp '
              f'(DEFS: {angle:g}° cada {h:g} dp)')


def build_icons():
    for n in POIS:
        inner = svg_inner(ROOT / 'iconos' / 'poi' / f'{n}.svg')
        for suffix, col in (('', P['g57']), ('-on', P['g95'])):
            add(f'poi-{n}{suffix}', POI_DP, POI_DP, inner.replace('currentColor', col), {col}, '0 0 24 24')

    # POI guardado (brief §6 capa 22; mapsvg.pois_svg): estrella amarilla de 14 dp, solo relleno, como en
    # mapsvg. El disco negro r 10.5 con borde g25 es la capa `circle` pois-guardados-disco del estilo.
    star = re.search(r'd="([^"]+)"', svg_inner(ROOT / 'iconos' / 'ui' / 'estrella_llena.svg')).group(1)
    add('saved-star', 14, 14, f'<path fill="{P["amarillo"]}" d="{star}"/>', {P['amarillo']}, '0 0 24 24')

    # Casa y Trabajo guardados (plan-guardados §2.6, §9.8): iconos `casa` y `marcador` de la UI en amarillo, 14 dp,
    # sobre el mismo disco negro con borde g25 que la estrella.
    for name, icon in (('saved-casa', 'casa'), ('saved-trabajo', 'marcador')):
        add(name, 14, 14, stroked(ROOT / 'iconos' / 'ui' / f'{icon}.svg', P['amarillo']), {P['amarillo']}, '0 0 24 24')

    # Marcadores propios (D-45): icono de 16 dp en g95 sobre el disco negro (capa `user-markers-disc`) y, para el
    # seleccionado (invertido, §3.3), en negro sobre el disco g95.
    for n in MARKERS:
        src = ROOT / 'iconos' / 'marcadores' / f'{n}.svg'
        for suffix, col in (('', P['g95']), ('-inv', P['negro'])):
            add(f'mk-{n}{suffix}', MARKER_DP, MARKER_DP, stroked(src, col), {col}, '0 0 24 24')

    # Ruta a pie de reserva (brief §5, D-09): círculo 7 dp rojo.
    add('dot-red', 7, 7, f'<circle r="3.5" fill="{P["rojo"]}"/>', {P['rojo']}, '-3.5 -3.5 7 7')

    # Flecha de navegación (§7.3; ui.car_arrow): triángulo 34 dp blanco, borde negro 2.4, sombra r 21 al 35 %.
    s = 34
    tri = (f'M0 {fmt(-s / 2)}L{fmt(s * .4)} {fmt(s * .42)}L0 {fmt(s * .24)}'
           f'L{fmt(-s * .4)} {fmt(s * .42)}Z')
    add('arrow-nav', 42, 42,
        f'<circle r="21" fill="{P["negro"]}" fill-opacity=".35"/>'
        f'<path d="{tri}" fill="{P["blanco"]}" stroke="{P["negro"]}" stroke-width="2.4" stroke-linejoin="round"/>',
        {P['negro'], P['blanco']}, '-21 -21 42 42')

    # Pin de destino (§7.3): iconos/pin.svg tal cual, 30×40 dp; la punta está en (15, 38).
    add('pin-dest', 30, 40, svg_inner(ROOT / 'iconos' / 'pin.svg'),
        {P['negro'], P['rojo'], P['blanco']}, '0 0 30 40')

    # Punto de destino en miniaturas (§7.3): disco negro r 7 + disco rojo r 4.6.
    add('dest-dot', 14, 14, f'<circle r="7" fill="{P["negro"]}"/><circle r="4.6" fill="{P["rojo"]}"/>',
        {P['negro'], P['rojo']}, '-7 -7 14 14')

    # Ubicación (§7.3): disco exterior r 10.5 negro, interior r 7.2 blanco (el halo de precisión es un
    # `circle` layer con el radio en px: no va en el sprite).
    add('puck', 21, 21, f'<circle r="10.5" fill="{P["negro"]}"/><circle r="7.2" fill="{P["blanco"]}"/>',
        {P['negro'], P['blanco']}, '-10.5 -10.5 21 21')

    # Cono de rumbo (§7.3): 56°, radio 40 dp, radial blanco 55 % -> 0. Vértice en el CENTRO de la imagen
    # (80×80) apuntando arriba, para girarlo con icon-rotate e icon-anchor center sobre el puck.
    half = math.radians(28)
    ex, ey = 40 * math.sin(half), -40 * math.cos(half)
    add('puck-cone', 80, 80,
        '<defs><radialGradient id="g" cx="0" cy="0" r="40" gradientUnits="userSpaceOnUse">'
        f'<stop offset="0" stop-color="{P["blanco"]}" stop-opacity=".55"/>'
        f'<stop offset="1" stop-color="{P["blanco"]}" stop-opacity="0"/></radialGradient></defs>'
        f'<path d="M0 0L{fmt(-ex)} {fmt(ey)}A40 40 0 0 1 {fmt(ex)} {fmt(ey)}Z" fill="url(#g)"/>',
        {P['blanco']}, '-40 -40 80 80')


def sprite_path(ratio, ext):
    return SPRITES_OUT / f'nothing{"" if ratio == 1 else f"@{ratio}x"}.{ext}'


def spreet_all():
    exe = ensure_spreet()
    if SPRITES_OUT.exists():
        shutil.rmtree(SPRITES_OUT)
    SPRITES_OUT.mkdir(parents=True)
    tmp = CACHE / 'spreet_out'
    tmp.mkdir(parents=True, exist_ok=True)
    for r in RATIOS:
        stem = tmp / f'r{r}'
        run([exe, '--ratio', r, '--spacing', 2, SRC, stem])
        for ext in ('json', 'png'):
            made = [p for p in tmp.glob(f'r{r}*.{ext}')]
            if len(made) != 1:
                sys.exit(f'spreet no produjo un único r{r}*.{ext}: {made}')
            shutil.move(made[0], sprite_path(r, ext))


def near_blend(px, cols, tol=4):
    """¿px es un color de `cols` o una mezcla de dos de ellos (antialias)?"""
    for i, a in enumerate(cols):
        for b in cols[i:]:
            d = [a[k] - b[k] for k in range(3)]
            dd = sum(x * x for x in d)
            t = 0 if dd == 0 else max(0.0, min(1.0, sum((px[k] - b[k]) * d[k] for k in range(3)) / dd))
            if all(abs(px[k] - (b[k] + t * d[k])) <= tol for k in range(3)):
                return True
    return False


def verify():
    errors = []
    for r in RATIOS:
        index = json.loads(sprite_path(r, 'json').read_text(encoding='utf-8'))
        sheet = Image.open(sprite_path(r, 'png')).convert('RGBA')
        names = set(index)
        if names != set(EXPECTED):
            errors.append(f'@{r}x: faltan {sorted(set(EXPECTED) - names)} sobran {sorted(names - set(EXPECTED))}')
        for n, e in index.items():
            w, h, cols = sprites[n]
            if (e['width'], e['height'], e['pixelRatio']) != (w * r, h * r, r):
                errors.append(f'@{r}x {n}: {e["width"]}×{e["height"]} pr {e["pixelRatio"]} '
                              f'(esperado {w * r}×{h * r} pr {r})')
            crop = sheet.crop((e['x'], e['y'], e['x'] + e['width'], e['y'] + e['height']))
            rgb = [hex_rgb(c) for c in sorted(cols)]
            px = [p for p in crop.getdata() if p[3] >= 64]
            bad = sum(1 for p in set(px) if not near_blend(p, rgb))
            if bad > max(2, len(set(px)) // 100):
                errors.append(f'@{r}x {n}: {bad} colores fuera de {sorted(cols)}')
            if n.startswith('pattern-') and any(p[3] != 255 for p in crop.getdata()):
                errors.append(f'@{r}x {n}: el patrón tiene píxeles transparentes')
    if errors:
        sys.exit('ERRORES:\n  ' + '\n  '.join(errors))
    print(f'OK sprite: {len(EXPECTED)} imágenes × {len(RATIOS)} ratios -> {SPRITES_OUT.relative_to(ROOT)}')


def font(size, weight='400-normal'):
    ttf = CACHE / 'ttf' / f'noto-sans-latin-{weight}.ttf'
    if not ttf.exists():
        from build_glyphs import woff2_to_ttf
        ttf.parent.mkdir(parents=True, exist_ok=True)
        woff2_to_ttf(ROOT / 'fuentes' / f'noto-sans-latin-{weight}.woff2', ttf)
    return ImageFont.truetype(str(ttf), size)


def contact_sheet():
    """Hoja de comprobación a 2x sobre g14: cada imagen con su caja en dp, nombre y tamaño; patrones en
    mosaico (para ver que no hay costuras); composiciones de §7.3; y el atlas @2x tal cual."""
    r = 2
    index = json.loads(sprite_path(r, 'json').read_text(encoding='utf-8'))
    atlas = Image.open(sprite_path(r, 'png')).convert('RGBA')
    img = lambda n: atlas.crop((index[n]['x'], index[n]['y'], index[n]['x'] + index[n]['width'],
                                index[n]['y'] + index[n]['height']))
    W, pad, cell_w = 1080, 36, 168
    f_title, f_name, f_dim = font(34, '500-normal'), font(19), font(17)
    cols = (W - 2 * pad) // cell_w
    icons = [n for n in EXPECTED if not n.startswith('pattern-')]
    rows = [icons[i:i + cols] for i in range(0, len(icons), cols)]
    row_img_h = [max(72, max(index[n]['height'] for n in row) + 16) for row in rows]
    sw = 236                                     # lado de cada muestra de patrón
    H = (pad + 60 + sum(h + 64 for h in row_img_h) + 10 + 36 + sw + 70 + 40 + 200 + 30 + 40 + 160 + 30 + 40
         + atlas.height + pad)
    sheet = Image.new('RGBA', (W, H), hex_rgb(P['g14']) + (255,))
    d = ImageDraw.Draw(sheet)
    y = pad
    d.text((pad, y), f'Sprite nothing@2x · {len(EXPECTED)} imágenes · tamaño = dp × 2',
           font=f_title, fill=P['g95'])
    y += 60
    for row, rh in zip(rows, row_img_h):
        for i, n in enumerate(row):
            cx = pad + i * cell_w
            im = img(n)
            bx, by = cx + (cell_w - im.width) // 2, y + (rh - im.height) // 2
            d.rectangle((bx - 1, by - 1, bx + im.width, by + im.height), outline=P['g28'])
            sheet.alpha_composite(im, (bx, by))
            w_dp, h_dp, _ = sprites[n]
            for text, fnt, col, dy in ((n, f_name, P['g79'], rh + 4), (f'{w_dp}×{h_dp} dp', f_dim, P['g57'], rh + 30)):
                tw = d.textlength(text, font=fnt)
                d.text((cx + (cell_w - tw) / 2, y + dy), text, font=fnt, fill=col)
        y += rh + 64
    y += 10
    d.text((pad, y), 'Patrones en mosaico (base horneada, sin costuras)', font=f_name, fill=P['g79'])
    y += 36
    for i, k in enumerate(PATTERN_BASE):
        n = f'pattern-{k}'
        tile = img(n)
        sw_img = Image.new('RGBA', (sw, sw))
        for ty in range(0, sw, tile.height):
            for tx in range(0, sw, tile.width):
                sw_img.alpha_composite(tile, (tx, ty))
        x = pad + i * (sw + 18)
        sheet.alpha_composite(sw_img, (x, y))
        w_dp, h_dp, _ = sprites[n]
        d.text((x, y + sw + 6), f'{n} · {w_dp}×{h_dp} dp', font=f_dim, fill=P['g57'])
    y += sw + 70
    d.text((pad, y), 'Composición §7.3 (anclas previstas en el estilo)', font=f_name, fill=P['g79'])
    y += 40
    # Fondo tipo mapa para las composiciones
    d.rectangle((pad, y, W - pad, y + 200), fill=P['g09'])
    cy = y + 100
    # puck + cono (heading 30°) + halo de precisión 26 dp (circle layer: aquí solo como referencia)
    cxp = pad + 130
    acc = 26 * r
    halo = Image.new('RGBA', (2 * acc + 2, 2 * acc + 2))
    ImageDraw.Draw(halo).ellipse((0, 0, 2 * acc, 2 * acc), fill=(255, 255, 255, 18), outline=(255, 255, 255, 56))
    sheet.alpha_composite(halo, (cxp - acc, cy - acc))
    cone = img('puck-cone').rotate(-30, resample=Image.BICUBIC)
    sheet.alpha_composite(cone, (cxp - cone.width // 2, cy - cone.height // 2))
    pk = img('puck')
    sheet.alpha_composite(pk, (cxp - pk.width // 2, cy - pk.height // 2))
    # flecha de navegación girada 20°
    cxa = pad + 380
    ar = img('arrow-nav').rotate(-20, resample=Image.BICUBIC, expand=True)
    sheet.alpha_composite(ar, (cxa - ar.width // 2, cy - ar.height // 2))
    # pin: icon-anchor bottom + icon-offset [0, 2] -> la punta (15, 38) cae en el punto
    cxn = pad + 600
    pn = img('pin-dest')
    sheet.alpha_composite(pn, (cxn - pn.width // 2, cy - 38 * r))
    d.line((cxn - 14, cy, cxn + 14, cy), fill=P['g57'])
    d.line((cxn, cy - 4, cxn, cy + 14), fill=P['g57'])
    # POI guardado y POI normal con nombre
    cxs = pad + 800
    # disco del POI guardado (en el estilo es un circle layer: radio 10 + borde 1 por fuera = mapsvg)
    d.ellipse((cxs - 11 * r, cy - 11 * r, cxs + 11 * r, cy + 11 * r), fill=P['g25'])
    d.ellipse((cxs - 10 * r, cy - 10 * r, cxs + 10 * r, cy + 10 * r), fill=P['negro'])
    st = img('saved-star')
    sheet.alpha_composite(st, (cxs - st.width // 2, cy - st.height // 2))
    po = img('poi-castillo')
    sheet.alpha_composite(po, (cxs + 120 - po.width // 2, cy - po.height // 2))
    lbl = 'Castillo'
    fl = font(20)
    d.text((cxs + 120 - d.textlength(lbl, font=fl) / 2, cy + 18), lbl, font=fl, fill=P['g57'])
    y += 200 + 30
    d.text((pad, y), 'Marcadores propios (D-45: normal y seleccionado) y guardados (estrella, Casa, Trabajo)',
           font=f_name, fill=P['g79'])
    y += 40
    d.rectangle((pad, y, W - pad, y + 160), fill=P['g09'])
    cy = y + 70

    def disc(cx, radius, stroke_w, fill, stroke):
        ro = (radius + stroke_w / 2) * r
        ri = (radius - stroke_w / 2) * r
        d.ellipse((cx - ro, cy - ro, cx + ro, cy + ro), fill=stroke)
        d.ellipse((cx - ri, cy - ri, cx + ri, cy + ri), fill=fill)

    for i, (n, sel) in enumerate((('mk-punto', False), ('mk-corazon', False), ('mk-cumbre', True))):
        cx = pad + 90 + i * 130
        disc(cx, 13, 1.5, P['g95'] if sel else P['negro'], P['negro'] if sel else P['g95'])
        ic = img(n + ('-inv' if sel else ''))
        sheet.alpha_composite(ic, (cx - ic.width // 2, cy - ic.height // 2))
        lbl = ('Punto', 'Corazón', 'Cumbre (sel.)')[i]
        fl = font(20, '500-normal')
        d.text((cx - d.textlength(lbl, font=fl) / 2, cy + 32), lbl, font=fl, fill=P['g79'])
    for i, n in enumerate(('saved-star', 'saved-casa', 'saved-trabajo')):
        cx = pad + 560 + i * 130
        d.ellipse((cx - 11 * r, cy - 11 * r, cx + 11 * r, cy + 11 * r), fill=P['g25'])
        d.ellipse((cx - 10 * r, cy - 10 * r, cx + 10 * r, cy + 10 * r), fill=P['negro'])
        ic = img(n)
        sheet.alpha_composite(ic, (cx - ic.width // 2, cy - ic.height // 2))
    y += 160 + 30
    d.text((pad, y), f'Atlas nothing@2x.png ({atlas.width}×{atlas.height} px)', font=f_name, fill=P['g79'])
    y += 40
    sheet.alpha_composite(atlas, (pad, y))
    SHEET_OUT.parent.mkdir(parents=True, exist_ok=True)
    sheet.convert('RGB').save(SHEET_OUT, optimize=True)
    print(f'OK hoja -> {SHEET_OUT.relative_to(ROOT)} ({W}×{H})')


def main():
    if SRC.exists():
        shutil.rmtree(SRC)
    SRC.mkdir(parents=True)
    build_icons()
    build_patterns()
    missing = set(EXPECTED) - set(sprites)
    if missing:
        sys.exit(f'Faltan fuentes para {sorted(missing)}')
    spreet_all()
    verify()
    contact_sheet()


if __name__ == '__main__':
    main()
