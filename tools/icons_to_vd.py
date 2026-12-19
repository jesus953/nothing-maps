#!/usr/bin/env python3
"""Convierte los SVG de iconos/ a VectorDrawable XML para :core-ui (T0.3, D-20).

Uso: python tools/icons_to_vd.py

Entrada:
  iconos/ui/*.svg         (41) -> core-ui/src/main/res/drawable/ic_ui_<nombre>.xml
  iconos/poi/*.svg        (17) -> core-ui/src/main/res/drawable/ic_poi_<nombre>.xml
  iconos/marcadores/*.svg (20) -> core-ui/src/main/res/drawable/ic_mk_<key>.xml (D-45, G.2)
  iconos/pin.svg          (1)  -> core-ui/src/main/res/drawable/ic_pin.xml

Los iconos de UI y POI se tiñen en blanco (#FFFFFF) para poder aplicarles tint
en la app. El pin conserva sus colores originales (no se tiñe: se dibuja tal
cual sobre el mapa). Los trazos usan stroke-width 1.75, strokeLineCap/LineJoin
"round". El viewport de UI/POI es 24x24; el pin conserva su proporción nativa
(30x40) escalado a 24x32dp.
"""
from __future__ import annotations

import re
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
ICONOS = ROOT / "iconos"
DRAWABLE = ROOT / "core-ui" / "src" / "main" / "res" / "drawable"

WHITE = "#FFFFFF"
STROKE_WIDTH = "1.75"


def strip_metadata(text: str) -> str:
    return re.sub(r"<metadata>.*?</metadata>", "", text, flags=re.S)


def circle_path(cx: float, cy: float, r: float) -> str:
    return (
        f"M{cx - r},{cy} "
        f"A{r},{r} 0 1,0 {cx + r},{cy} "
        f"A{r},{r} 0 1,0 {cx - r},{cy} Z"
    )


def ellipse_path(cx: float, cy: float, rx: float, ry: float) -> str:
    return (
        f"M{cx - rx},{cy} "
        f"A{rx},{ry} 0 1,0 {cx + rx},{cy} "
        f"A{rx},{ry} 0 1,0 {cx - rx},{cy} Z"
    )


def rect_path(x: float, y: float, w: float, h: float) -> str:
    return f"M{x},{y}H{x + w}V{y + h}H{x}Z"


def tag_name(el: ET.Element) -> str:
    return el.tag.split("}")[-1]


def num(el: ET.Element, name: str, default: float = 0.0) -> float:
    v = el.get(name)
    return float(v) if v is not None else default


def resolve_color(value: str | None, default: str | None, tint_white: bool) -> str | None:
    """Resuelve un color de SVG (fill/stroke) a color de VectorDrawable, o None si es 'none'."""
    v = value if value is not None else default
    if v is None or v == "none":
        return None
    if tint_white:
        return WHITE
    if v == "currentColor":
        return WHITE
    if v == "#000":
        return "#000000"
    return v.upper() if v.startswith("#") else v


def element_paths(svg_text: str, tint_white: bool) -> list[dict]:
    """Devuelve una lista de {pathData, fillColor, fillAlpha, fillType, strokeColor, strokeWidth}."""
    svg_text = strip_metadata(svg_text)
    root = ET.fromstring(svg_text)
    root_fill = root.get("fill")
    root_stroke = root.get("stroke")
    root_stroke_width = root.get("stroke-width", STROKE_WIDTH)

    out: list[dict] = []
    for el in root.iter():
        tag = tag_name(el)
        if tag == "path":
            d = el.get("d")
            if not d:
                continue
        elif tag == "circle":
            d = circle_path(num(el, "cx"), num(el, "cy"), num(el, "r"))
        elif tag == "ellipse":
            d = ellipse_path(num(el, "cx"), num(el, "cy"), num(el, "rx"), num(el, "ry"))
        elif tag == "rect":
            d = rect_path(num(el, "x"), num(el, "y"), num(el, "width"), num(el, "height"))
        else:
            continue

        fill = resolve_color(el.get("fill"), root_fill, tint_white)
        stroke = resolve_color(el.get("stroke"), root_stroke, tint_white)
        stroke_width = el.get("stroke-width", root_stroke_width)
        opacity = el.get("opacity")
        fill_rule = el.get("fill-rule")

        entry = {"pathData": d}
        if fill is not None:
            entry["fillColor"] = fill
            if opacity is not None:
                entry["fillAlpha"] = opacity
            if fill_rule == "evenodd":
                entry["fillType"] = "evenOdd"
        if stroke is not None:
            entry["strokeColor"] = stroke
            entry["strokeWidth"] = STROKE_WIDTH if tint_white else stroke_width
            entry["strokeLineCap"] = "round"
            entry["strokeLineJoin"] = "round"
        out.append(entry)
    return out


def build_vector_xml(paths: list[dict], width: int, height: int, vw: float, vh: float) -> str:
    lines = [
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        f'    android:width="{width}dp"',
        f'    android:height="{height}dp"',
        f'    android:viewportWidth="{vw:g}"',
        f'    android:viewportHeight="{vh:g}">',
    ]
    for p in paths:
        attrs = [f'android:pathData="{p["pathData"]}"']
        if "fillColor" in p:
            attrs.append(f'android:fillColor="{p["fillColor"]}"')
        if "fillAlpha" in p:
            attrs.append(f'android:fillAlpha="{p["fillAlpha"]}"')
        if "fillType" in p:
            attrs.append(f'android:fillType="{p["fillType"]}"')
        if "strokeColor" in p:
            attrs.append(f'android:strokeColor="{p["strokeColor"]}"')
            attrs.append(f'android:strokeWidth="{p["strokeWidth"]}"')
            attrs.append(f'android:strokeLineCap="{p["strokeLineCap"]}"')
            attrs.append(f'android:strokeLineJoin="{p["strokeLineJoin"]}"')
        lines.append("    <path")
        for a in attrs:
            lines.append(f'        {a}')
        lines[-1] = lines[-1] + " />"
    lines.append("</vector>\n")
    return "\n".join(lines)


def convert_dir(src_dir: Path, prefix: str, tint_white: bool) -> list[str]:
    names = []
    for svg_file in sorted(src_dir.glob("*.svg")):
        name = svg_file.stem
        paths = element_paths(svg_file.read_text(encoding="utf-8"), tint_white)
        xml = build_vector_xml(paths, width=24, height=24, vw=24, vh=24)
        out_name = f"ic_{prefix}_{name}.xml"
        (DRAWABLE / out_name).write_text(xml, encoding="utf-8")
        names.append(name)
    return names


def convert_pin() -> None:
    svg_file = ICONOS / "pin.svg"
    paths = element_paths(svg_file.read_text(encoding="utf-8"), tint_white=False)
    xml = build_vector_xml(paths, width=24, height=32, vw=30, vh=40)
    (DRAWABLE / "ic_pin.xml").write_text(xml, encoding="utf-8")


def main() -> None:
    DRAWABLE.mkdir(parents=True, exist_ok=True)
    ui_names = convert_dir(ICONOS / "ui", "ui", tint_white=True)
    poi_names = convert_dir(ICONOS / "poi", "poi", tint_white=True)
    mk_names = convert_dir(ICONOS / "marcadores", "mk", tint_white=True)
    convert_pin()
    total = len(ui_names) + len(poi_names) + len(mk_names) + 1
    print(f"UI: {len(ui_names)}  POI: {len(poi_names)}  marcadores: {len(mk_names)}  pin: 1  total: {total}")


if __name__ == "__main__":
    main()
