#!/usr/bin/env python3
"""Valida que los SVG de una carpeta de iconos cumplen la rejilla de Nothing Maps (§8, D-45, G.2).

Uso: python tools/check_icons.py iconos/marcadores [iconos/ui ...]

Reglas comprobadas por fichero:
  - `viewBox="0 0 24 24"` (y `width`/`height` = 24 si están presentes).
  - `stroke-width="1.75"` en la raíz (o en cada elemento que lo repita).
  - `stroke-linecap="round"` y `stroke-linejoin="round"` en la raíz.
  - `stroke="currentColor"` en la raíz.
  - Sin rellenos (`fill`) salvo puntos: solo se permite `fill="currentColor"` en un `<circle>`
    con radio <= 2 (dp), y siempre acompañado de `stroke="none"` en ese círculo. Cualquier otro
    `fill` (en `<path>`, `<rect>`, `<ellipse>` o un `<circle>` con radio > 2) es un error.

Sale con código 0 y "OK" si todos los ficheros pasan; si no, lista cada error y sale con código 1.
"""
from __future__ import annotations

import sys
from pathlib import Path
from xml.etree import ElementTree as ET

MAX_DOT_RADIUS = 2.0


def tag(el: ET.Element) -> str:
    return el.tag.split("}")[-1]


def check_file(path: Path) -> list[str]:
    errors: list[str] = []
    try:
        text = path.read_text(encoding="utf-8")
        root = ET.fromstring(text)
    except ET.ParseError as e:
        return [f"XML inválido: {e}"]

    if tag(root) != "svg":
        return ["la raíz no es <svg>"]

    if root.get("viewBox") != "0 0 24 24":
        errors.append(f'viewBox esperado "0 0 24 24", encontrado {root.get("viewBox")!r}')
    for attr in ("width", "height"):
        v = root.get(attr)
        if v is not None and v != "24":
            errors.append(f'{attr} esperado "24", encontrado {v!r}')

    if root.get("stroke") != "currentColor":
        errors.append(f'stroke esperado "currentColor", encontrado {root.get("stroke")!r}')
    if root.get("stroke-width") != "1.75":
        errors.append(f'stroke-width esperado "1.75", encontrado {root.get("stroke-width")!r}')
    if root.get("stroke-linecap") != "round":
        errors.append(f'stroke-linecap esperado "round", encontrado {root.get("stroke-linecap")!r}')
    if root.get("stroke-linejoin") != "round":
        errors.append(f'stroke-linejoin esperado "round", encontrado {root.get("stroke-linejoin")!r}')

    for el in root.iter():
        if el is root:
            continue
        t = tag(el)
        if t not in ("path", "circle", "ellipse", "rect", "g"):
            continue

        fill = el.get("fill")
        stroke_w = el.get("stroke-width")
        if stroke_w is not None and stroke_w != "1.75":
            errors.append(f'<{t}> con stroke-width {stroke_w!r} distinto de "1.75"')

        if fill is None or fill == "none":
            continue

        # Hay un fill explícito: solo se permite en un <circle> "punto" de radio <= 2.
        if t != "circle":
            errors.append(f'<{t}> con fill={fill!r}: solo se permiten rellenos en puntos (<circle> r<=2)')
            continue
        r = el.get("r")
        try:
            r_val = float(r) if r is not None else None
        except ValueError:
            r_val = None
        if r_val is None or r_val > MAX_DOT_RADIUS:
            errors.append(f'<circle fill={fill!r}> con r={r!r}: el radio debe ser <= {MAX_DOT_RADIUS} dp')
        if fill != "currentColor":
            errors.append(f'<circle> punto con fill={fill!r}: debe ser "currentColor"')
        if el.get("stroke") != "none":
            errors.append(f'<circle> punto (fill={fill!r}) debe llevar stroke="none", encontrado {el.get("stroke")!r}')

    return errors


def main(argv: list[str]) -> int:
    dirs = argv[1:] or ["iconos/ui", "iconos/poi"]
    total = 0
    failed = 0
    for d in dirs:
        folder = Path(d)
        if not folder.is_dir():
            print(f"ERROR: {d} no es una carpeta")
            failed += 1
            continue
        for svg in sorted(folder.glob("*.svg")):
            total += 1
            errors = check_file(svg)
            if errors:
                failed += 1
                print(f"FALLO {svg}:")
                for e in errors:
                    print(f"  - {e}")
    if failed:
        print(f"\n{failed}/{total} ficheros con errores")
        return 1
    print(f"OK: {total} ficheros")
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
