"""Glifos SDF del mapa: Noto Sans woff2 de fuentes/ -> TTF (fontTools) -> PBF (font-maker WASM en Node).

Salida: core-map/src/main/assets/glyphs/<fontstack>/<inicio>-<fin>.pbf, los 256 rangos de cada fontstack
del contrato de assets (plan-esencial §2.8). Uso: python tools/map_assets/build_glyphs.py
"""
import shutil
import sys

from fontTools.ttLib import TTFont

from common import CACHE, GLYPHS_OUT, HERE, ROOT, run

# Fontstack (nombre EXACTO de §2.8, es el que usa text-font en nothing-dark.json) -> woff2 de fuentes/
FONTSTACKS = {
    'Noto Sans Regular': 'noto-sans-latin-400-normal.woff2',
    'Noto Sans Medium': 'noto-sans-latin-500-normal.woff2',
    'Noto Sans SemiBold': 'noto-sans-latin-600-normal.woff2',
    'Noto Sans Italic': 'noto-sans-latin-400-italic.woff2',
    'Noto Sans Medium Italic': 'noto-sans-latin-500-italic.woff2',
}
REQUIRED_RANGES = ('0-255', '8192-8447')
# Lo que tiene que salir en español (topónimos, calles, «Café», «Cº», «–», «€»...).
SPANISH = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789áéíóúüñÁÉÍÓÚÜÑ¿¡ºª·çÇàèòïÀÈÒÏ.,;:-\'"()/&' \
          '–—‘’“”…€'


def woff2_to_ttf(woff2, ttf):
    f = TTFont(woff2)
    f.flavor = None
    f.save(ttf)


# --- lector mínimo de protobuf para comprobar los PBF (glyphs.proto de MapLibre) ---
def _varint(b, i):
    r = s = 0
    while True:
        c = b[i]
        i += 1
        r |= (c & 0x7F) << s
        s += 7
        if not c & 0x80:
            return r, i


def _fields(b):
    i = 0
    while i < len(b):
        key, i = _varint(b, i)
        f, wt = key >> 3, key & 7
        if wt == 0:
            v, i = _varint(b, i)
        elif wt == 2:
            n, i = _varint(b, i)
            v, i = b[i:i + n], i + n
        elif wt == 5:
            v, i = b[i:i + 4], i + 4
        elif wt == 1:
            v, i = b[i:i + 8], i + 8
        else:
            raise ValueError(f'wire type {wt}')
        yield f, v


def pbf_glyph_ids(path):
    ids = []
    for f, stack in _fields(path.read_bytes()):
        if f != 1:
            continue
        for g, glyph in _fields(stack):
            if g == 3:
                ids += [v for k, v in _fields(glyph) if k == 1]
    return ids


def main():
    node = shutil.which('node')
    if not node:
        sys.exit('Hace falta Node.js (>= 18) en el PATH para ejecutar font-maker.')
    ttf_dir = CACHE / 'ttf'
    ttf_dir.mkdir(parents=True, exist_ok=True)
    if GLYPHS_OUT.exists():
        shutil.rmtree(GLYPHS_OUT)
    for stack, woff2 in FONTSTACKS.items():
        ttf = ttf_dir / woff2.replace('.woff2', '.ttf')
        woff2_to_ttf(ROOT / 'fuentes' / woff2, ttf)
        run([node, HERE / 'font_maker.cjs', GLYPHS_OUT / stack, ttf])
    # Comprobaciones: 256 rangos, los obligatorios con glifos y todo el español presente.
    errors = []
    for stack in FONTSTACKS:
        d = GLYPHS_OUT / stack
        files = list(d.glob('*.pbf'))
        if len(files) != 256:
            errors.append(f'{stack}: {len(files)} rangos (esperados 256)')
        cps = set()
        for f in files:
            cps.update(pbf_glyph_ids(f))
        for r in REQUIRED_RANGES:
            a, b = map(int, r.split('-'))
            n = sum(1 for c in cps if a <= c <= b)
            if not (d / f'{r}.pbf').exists() or n == 0:
                errors.append(f'{stack}: rango {r} ausente o vacío')
        missing = ''.join(c for c in SPANISH if ord(c) not in cps)
        if missing:
            errors.append(f'{stack}: faltan {missing!r}')
        non_empty = sorted({c // 256 * 256 for c in cps})
        print(f'  {stack}: {len(cps)} glifos; rangos con glifos: '
              + ', '.join(f'{s}-{s + 255}' for s in non_empty))
    if errors:
        sys.exit('ERRORES:\n  ' + '\n  '.join(errors))
    print(f'OK glifos -> {GLYPHS_OUT.relative_to(ROOT)}')


if __name__ == '__main__':
    main()
