"""Icono de la app a partir del diseño del cliente (iconos/app/fuente-icono.png, 1254×1254, fondo negro).

Genera:
- iconos/app/nothing-maps-icono.png      1024×1024, cuadrado redondeado con FONDO TRANSPARENTE (con su borde)
- iconos/app/nothing-maps-icono-512.png  512×512 (Play Store / usos externos)
- app/src/main/res/mipmap-*/ic_launcher_foreground.png   capa delantera del icono adaptativo (108 dp)
- app/src/main/res/mipmap-*/ic_launcher_monochrome.png   capa monocroma (iconos temáticos, Android 13+)
- docs/capturas/icono/preview.png        cómo queda con máscara circular y squircle

Icono adaptativo: el lanzador recorta el icono con su propia forma y solo es visible el círculo central de 72 dp
del lienzo de 108 dp. Por eso el cuadrado del diseño (sin su borde fino) ocupa 72 dp centrados y el fondo de la
capa trasera es el mismo casi-negro del diseño: en máscara circular se ve el diseño entero sin cortes.

Uso: python tools/app_icon/build_icon.py
"""
import os
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SRC = os.path.join(ROOT, "iconos", "app", "fuente-icono.png")
DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
BORDER_PX = 3          # grosor del filete gris del diseño (se quita en el icono adaptativo)
THRESHOLD = 12         # suma RGB por encima de la cual empieza el cuadrado (el exterior es negro puro)


def detect_square(rgb):
    """Bordes y radio de esquina del cuadrado redondeado del diseño."""
    s = rgb.astype(np.int32).sum(axis=2)
    h, w = s.shape
    row, col = s[h // 2], s[:, w // 2]
    left = int(np.argmax(row > THRESHOLD)); right = int(w - 1 - np.argmax(row[::-1] > THRESHOLD))
    top = int(np.argmax(col > THRESHOLD)); bottom = int(h - 1 - np.argmax(col[::-1] > THRESHOLD))
    k = next(i for i in range(min(w, h)) if s[top + i, left + i] > THRESHOLD)
    radius = k / (1 - 1 / np.sqrt(2))       # el arco corta la diagonal a r·(1−1/√2) de la esquina
    return left, top, right, bottom, radius


def rounded_rect_alpha(w, h, left, top, right, bottom, radius, inset=0.0):
    """Cobertura antialiasada (0..1) de un rectángulo redondeado, por SDF en el centro de cada píxel."""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float64) + 0.5
    cx, cy = (left + right + 1) / 2.0, (top + bottom + 1) / 2.0
    hx, hy = (right - left + 1) / 2.0 - inset, (bottom - top + 1) / 2.0 - inset
    r = max(radius - inset, 0.0)
    qx, qy = np.abs(xx - cx) - (hx - r), np.abs(yy - cy) - (hy - r)
    outside = np.hypot(np.maximum(qx, 0), np.maximum(qy, 0))
    inside = np.minimum(np.maximum(qx, qy), 0)
    d = outside + inside - r
    return np.clip(0.5 - d, 0.0, 1.0)


def to_rgba(rgb, alpha):
    return Image.fromarray(np.dstack([rgb, (alpha * 255).round().astype(np.uint8)]), "RGBA")


def monochrome(rgb, alpha):
    """Silueta blanca de la ruta, el anillo de salida y el pin (sin las calles), para iconos temáticos."""
    f = rgb.astype(np.float64)
    r, g, b = f[..., 0], f[..., 1], f[..., 2]
    white = np.clip((np.minimum(np.minimum(r, g), b) - 110) / 90.0, 0, 1)      # puntos y anillo blancos
    red = np.clip((r - g - 90) / 60.0, 0, 1) * np.clip((r - 120) / 60.0, 0, 1)  # pin rojo
    a = np.maximum(white, red) * alpha
    out = np.full(rgb.shape, 255, np.uint8)                                   # RGB blanco también en lo transparente
    return Image.fromarray(np.dstack([out, (a * 255).round().astype(np.uint8)]), "RGBA")


def fit_in_canvas(square_img, canvas_px, square_px):
    canvas = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    scaled = square_img.resize((square_px, square_px), Image.LANCZOS)
    off = (canvas_px - square_px) // 2
    canvas.alpha_composite(scaled, (off, off))
    return canvas


def main():
    rgb = np.array(Image.open(SRC).convert("RGB"))
    h, w, _ = rgb.shape
    left, top, right, bottom, radius = detect_square(rgb)
    side = max(right - left + 1, bottom - top + 1)
    print(f"cuadrado x={left}..{right} y={top}..{bottom} lado≈{side}px radio≈{radius:.1f}px")
    crop = (left, top, left + side, top + side)

    # 1) Icono con fondo transparente (con su borde) — lo que pidió el cliente.
    full = to_rgba(rgb, rounded_rect_alpha(w, h, left, top, right, bottom, radius)).crop(crop)
    out_dir = os.path.join(ROOT, "iconos", "app")
    full.resize((1024, 1024), Image.LANCZOS).save(os.path.join(out_dir, "nothing-maps-icono.png"))
    full.resize((512, 512), Image.LANCZOS).save(os.path.join(out_dir, "nothing-maps-icono-512.png"))

    # 2) Icono adaptativo: interior sin el filete, 72 dp centrados en 108 dp.
    inner_alpha = rounded_rect_alpha(w, h, left, top, right, bottom, radius, inset=BORDER_PX)
    inner = to_rgba(rgb, inner_alpha).crop(crop)
    mono = monochrome(rgb, inner_alpha).crop(crop)
    bg = rgb[top + side // 2 - 40:top + side // 2 + 40, left + BORDER_PX + 20:left + BORDER_PX + 60].reshape(-1, 3)
    bg_hex = "#%02X%02X%02X" % tuple(int(v) for v in np.median(bg, axis=0))
    for name, dens in DENSITIES.items():
        canvas_px, square_px = round(108 * dens), round(72 * dens)
        d = os.path.join(ROOT, "app", "src", "main", "res", f"mipmap-{name}")
        os.makedirs(d, exist_ok=True)
        fit_in_canvas(inner, canvas_px, square_px).save(os.path.join(d, "ic_launcher_foreground.png"))
        fit_in_canvas(mono, canvas_px, square_px).save(os.path.join(d, "ic_launcher_monochrome.png"))
    print("color de fondo de la capa trasera:", bg_hex)

    # 3) Vista previa con máscara circular y squircle (sobre fondo de pantalla gris claro y oscuro).
    fg = fit_in_canvas(inner, 432, 288)
    tiles = []
    for mask_kind in ("circulo", "squircle"):
        layer = Image.new("RGBA", (432, 432), bg_hex)
        layer.alpha_composite(fg)
        m = Image.new("L", (432, 432), 0)
        md = ImageDraw.Draw(m)
        if mask_kind == "circulo":
            md.ellipse((72, 72, 360, 360), fill=255)
        else:
            md.rounded_rectangle((72, 72, 360, 360), radius=96, fill=255)
        layer.putalpha(m)
        tiles.append(layer.crop((56, 56, 376, 376)))
    sheet = Image.new("RGBA", (320 * 3 + 40, 320 * 2 + 30), "#9A9A9A")
    dark = Image.new("RGBA", (320 * 3 + 40, 320 + 15), "#101010")
    sheet.alpha_composite(dark, (0, 320 + 15))
    for row in range(2):
        y = 5 + row * 335
        sheet.alpha_composite(tiles[0], (10, y)); sheet.alpha_composite(tiles[1], (330, y))
        sheet.alpha_composite(full.resize((288, 288), Image.LANCZOS), (650 + 16, y + 16))
    prev_dir = os.path.join(ROOT, "docs", "capturas", "icono"); os.makedirs(prev_dir, exist_ok=True)
    sheet.save(os.path.join(prev_dir, "preview.png"))
    with open(os.path.join(ROOT, "tools", "app_icon", "background_color.txt"), "w") as fh:
        fh.write(bg_hex + "\n")


if __name__ == "__main__":
    main()
