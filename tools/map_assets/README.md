# map_assets: glifos SDF y sprite del mapa

Genera, de forma reproducible, lo que `core-map/src/main/assets/style/nothing-dark.json` carga por `asset://`
(D-22, contrato de assets de `docs/plan-esencial.md` §2.8):

| Salida | Contenido |
|---|---|
| `core-map/src/main/assets/glyphs/<fontstack>/<inicio>-<fin>.pbf` | 5 fontstacks × 256 rangos (0-255 … 65280-65535) |
| `core-map/src/main/assets/sprites/nothing{,@2x,@3x}.{json,png}` | 97 imágenes a 1x, 2x y 3x |
| `docs/capturas/mapa/sprite.png` | hoja de comprobación: el sprite a 2x sobre `g14` |

## Regenerar

```sh
pip install fonttools brotli pillow      # Python 3.10+
python tools/map_assets/build_all.py     # o build_glyphs.py / build_sprites.py por separado
```

Hace falta **Node.js ≥ 18** en el PATH (para font-maker). spreet se toma del PATH si es la v0.13.1; si no,
se descarga el binario oficial de GitHub (Windows, Linux x86_64, macOS) en `.cache/bin/` y se comprueba su
SHA-256 (`common.py`). En otras plataformas: `cargo install spreet --version 0.13.1`. Ambos scripts
terminan con error si algo no cumple el contrato, así que un «OK» final equivale a la verificación.

`.cache/` (ignorado por git) guarda los TTF intermedios, los SVG fuente de cada imagen y los binarios.

## Glifos

`build_glyphs.py`: `fuentes/noto-sans-latin-*.woff2` → TTF con fontTools (como `tools/fonts_woff2_to_ttf.py`)
→ PBF SDF con **@maplibre/font-maker**. font-maker no está publicado en npm (`npx @maplibre/font-maker` da
404), así que se usa su build WASM oficial (`sdfglyph.js` + `sdfglyph.wasm` de maplibre.org/font-maker,
licencia BSD-3, vendorizado en `vendor/font-maker/` con SHA-256 `2d5cce9e…7a64` y `de2986e6…e691`) desde
Node con `font_maker.cjs`, el mismo bucle que la web.

| Fontstack (`text-font`) | Fuente |
|---|---|
| `Noto Sans Regular` | noto-sans-latin-400-normal |
| `Noto Sans Medium` | noto-sans-latin-500-normal |
| `Noto Sans SemiBold` | noto-sans-latin-600-normal |
| `Noto Sans Italic` | noto-sans-latin-400-italic |
| `Noto Sans Medium Italic` | noto-sans-latin-500-italic |

- Se escriben los 256 rangos aunque la mayoría estén vacíos (≈30 B): MapLibre Native pide el rango de
  cada carácter de una etiqueta y, si el fichero no existe, esa petición falla. Con todos presentes, un
  carácter sin glifo simplemente no se dibuja.
- Cada fontstack tiene 232 glifos (subconjunto *latin* de fontsource): Latin-1 completo (todo el español:
  áéíóúüñ ¿¡ ºª ·), puntuación general (– — ‘ ’ “ ” …) y €. Rangos con glifos: 0-255, 256-511, 512-767,
  768-1023, 8192-8447, 8448-8703, 8704-8959, 65024-65279, 65280-65535.
- En el estilo, `text-font` debe ser **una sola fuente** (`["Noto Sans Regular"]`): una pila de varias pide
  el directorio `Noto Sans Regular,Otra`, que no existe.

## Sprite

`build_sprites.py` escribe un SVG por imagen en `.cache/sprite_src/` con su tamaño en dp como
`width`/`height`, ejecuta `spreet --ratio 1|2|3 --spacing 2` y comprueba: los 97 nombres del contrato en los
tres JSON, `width`/`height` = dp × ratio, `pixelRatio` = ratio, y que cada píxel es un color de la paleta
§3 (o el antialias entre dos de los que usa esa imagen). Nada fuera de §3.

| Nombre | dp | Origen y uso previsto en el estilo |
|---|---|---|
| `poi-<n>` (22) | 14×14 | `iconos/poi/<n>.svg` en `g57`. Capa 22 de §6. Incluye los 5 de transporte público (metro, tren, tranvia, ferry, teleferico). |
| `poi-<n>-on` (22) | 14×14 | Igual en `g95`: pines de resultados (D-21). |
| `saved-star` | 14×14 | Estrella `amarillo` (`estrella_llena`, solo relleno) del POI guardado (§6 capa 22). El disco negro con borde `g25` es una capa `circle`; como MapLibre pinta `circle-stroke` por fuera del radio y el SVG lo centra, `circle-radius: 10` + `circle-stroke-width: 1` da el mismo disco que la maqueta (borde exterior a 11 dp). |
| `saved-casa`, `saved-trabajo` | 14×14 | Iconos `casa` y `marcador` de `iconos/ui/` (trazo 1,75, §8) en `amarillo`: Casa y Trabajo guardados, sobre el mismo disco que la estrella (`kind` de la fuente `saved`, plan-guardados §2.6). |
| `mk-<key>` (20) | 16×16 | `iconos/marcadores/<key>.svg` (D-45, `MarkerIcon.key`) en `g95`, sobre el disco `negro` r 13 con aro `g95` 1,5 de la capa `circle` `user-markers-disc`. Los atributos de trazo de la raíz del SVG pasan a un `<g>`. |
| `mk-<key>-inv` (20) | 16×16 | Igual en `negro`: marcador seleccionado, invertido (disco `g95` con aro `negro`, §3.3). |
| `dot-red` | 7×7 | Círculo `rojo`: reserva de la ruta a pie con `symbol-placement: line` (§5, D-09). |
| `arrow-nav` | 42×42 | §7.3 (`ui.car_arrow`): triángulo 34 dp blanco, borde negro 2.4, sombra negra 35 % r 21. Centro = posición; `icon-rotate` = rumbo, `icon-rotation-alignment: map`. |
| `pin-dest` | 30×40 | `iconos/pin.svg` tal cual (sombra 55 % incluida). La punta está en (15, 38): `icon-anchor: bottom` + `icon-offset: [0, 2]`. |
| `dest-dot` | 14×14 | Disco negro r 7 + rojo r 4.6 (miniaturas). |
| `puck` | 21×21 | Disco negro r 10.5 + blanco r 7.2. El halo de precisión es la capa `circle` `puck-accuracy` (radio en px), no va en el sprite. |
| `puck-cone` | 80×80 | Cono de 56°, radio 40 dp, radial blanco 55 % → 0. Vértice en el **centro** de la imagen apuntando al norte: `icon-anchor: center`, `icon-rotate` = rumbo, `icon-rotation-alignment: map`. |
| `pattern-bosque` | 26×23 | `DEFS` de `generador/mapsvg.py` sobre `g20`. |
| `pattern-olivar` | 7×7 | `DEFS` sobre `g11`. |
| `pattern-inver` | **17×9** | `DEFS` sobre `g16` (ver abajo). |
| `pattern-arena` | 6×6 | `DEFS` sobre `g16`. |

**Patrones opacos.** En MapLibre `fill-pattern` anula `fill-color`, así que cada patrón lleva horneado el
color de base de su capa en §6 (`bosque`→`g20`, `olivar`→`g11`, `inver`/`arena`→`g16`). La capa puede usar
solo `fill-pattern` (o dos capas `fill`: el resultado es el mismo).

**`pattern-inver` es 17×9 dp, no 4×4.** En `DEFS` son rayas en una baldosa de 4×4 girada 28°
(`patternTransform="rotate(28)"`); `fill-pattern` repite la imagen en ejes de pantalla y no admite giro, y
una baldosa de 4×4 sin girar no puede contener rayas a 28° separadas 4 dp sin costuras (saldrían a 26,6° cada
1,8 dp, el doble de densas). `build_sprites.py` busca la baldosa entera más pequeña donde la familia de
rayas es periódica: 17×9 dp da 27,9° cada 3,98 dp (en DEFS: 28° cada 4 dp), indistinguible del original.

Los tamaños salen del SVG (spreet renderiza a `width × ratio`), así que MapLibre Native (que usa `@2x`
para cualquier densidad > 1) y maplibre-gl-js ven las imágenes al mismo tamaño en dp.
