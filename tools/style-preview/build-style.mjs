// Genera core-map/src/main/assets/style/nothing-dark.json (T2.2).
// El JSON es el artefacto que carga la app; este script es su fuente: edita aquí y ejecuta
//   node build-style.mjs
// Brief §3 (paleta cerrada), §5 (rutas), §6 (25 capas), §7.3 (marcadores); contrato §2.8 del plan; D-09, D-21, D-22,
// D-45 (marcadores propios, plan-guardados §2.6).
import { writeFileSync, mkdirSync, readdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
export const OUT = resolve(HERE, '../../core-map/src/main/assets/style/nothing-dark.json');
// Los 20 iconos de marcador propio (D-45) = `MarkerIcon.key` = sprites `mk-<key>` y `mk-<key>-inv` (tools/map_assets).
export const MARKER_KEYS = readdirSync(resolve(HERE, '../../iconos/marcadores'))
  .filter((f) => f.endsWith('.svg')).map((f) => f.slice(0, -4)).sort();

// ---- Paleta §3 (ÚNICOS colores permitidos) ----
export const C = {
  negro: '#000000', g09: '#181818', g11: '#1C1C1C', g14: '#232323', g16: '#2A2A2A', g20: '#343434',
  g25: '#404040', g28: '#484848', g36: '#5C5C5C', g48: '#7A7A7A', g57: '#929292', g79: '#C9C9C9',
  g95: '#F3F3F3', blanco: '#FFFFFF', rojo: '#D71921', amarillo: '#FFC700',
};

// ---- Fontstacks (contrato §2.8; glifos SDF de T2.1) ----
const F = {
  reg: ['Noto Sans Regular'], med: ['Noto Sans Medium'], semi: ['Noto Sans SemiBold'],
  it: ['Noto Sans Italic'], medIt: ['Noto Sans Medium Italic'],
};

const r2 = (x) => Math.round(x * 100) / 100;
const zoom = ['zoom'];

/** Ancho en dp a z16 interpolado ±35 % entre z13 y z19 (§6). `lo` añade paradas por debajo de z13. */
function W(w, { lo = [], k = 1 } = {}) {
  const v = (x) => r2(x * k);
  return ['interpolate', ['linear'], zoom, ...lo, 13, v(w * 0.65), 16, v(w), 19, v(w * 1.35)];
}
/** Igual que W pero los ramales (ramp=1) salen al 70 %. */
function WR(w, { lo = [] } = {}) {
  const pair = (x) => ['case', ['==', ['get', 'ramp'], 1], r2(x * 0.7), r2(x)];
  const stops = [];
  for (let i = 0; i < lo.length; i += 2) stops.push(lo[i], pair(lo[i + 1]));
  return ['interpolate', ['linear'], zoom, ...stops, 13, pair(w * 0.65), 16, pair(w), 19, pair(w * 1.35)];
}

const isLine = ['match', ['geometry-type'], ['LineString', 'MultiLineString'], true, false];
const isPoly = ['match', ['geometry-type'], ['Polygon', 'MultiPolygon'], true, false];
const isPoint = ['match', ['geometry-type'], ['Point', 'MultiPoint'], true, false];
const notBrunnel = ['match', ['get', 'brunnel'], ['bridge', 'tunnel'], false, true];
const inClass = (list) => ['match', ['get', 'class'], list, true, false];
const inSub = (list) => ['match', ['get', 'subclass'], list, true, false];
const nameEs = ['coalesce', ['get', 'name:es'], ['get', 'name']];

const layers = [];
/** Añade una capa marcándola con su número de capa de §6 (1–25; 26 = marcadores encima de todo). */
function L(grupo, layer) {
  layer.metadata = { ...(layer.metadata || {}), 'nm:capa': grupo };
  layers.push(layer);
}

// ======================= 1 · fondo =======================
L(1, { id: 'fondo', type: 'background', paint: { 'background-color': C.g14 } });

// ======================= 2 · campo =======================
// Cultivos y herbazal natural (el matorral mediterráneo incluido). Los jardines y parques van a «verde».
const CAMPO_GRASS = ['grass', 'meadow', 'grassland', 'scrub', 'heath', 'fell', 'shrubbery', 'tundra', 'flowerbed'];
L(2, {
  id: 'campo', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover',
  filter: ['any',
    ['all', ['==', ['get', 'class'], 'farmland'], ['!', inSub(['orchard', 'vineyard', 'plant_nursery'])]],
    ['all', ['==', ['get', 'class'], 'grass'], inSub(CAMPO_GRASS)],
    ['==', ['get', 'class'], 'wetland']],
  paint: { 'fill-color': C.g11, 'fill-antialias': false },
});
L(2, {
  id: 'campo-usos', type: 'fill', source: 'openmaptiles', 'source-layer': 'landuse',
  filter: inClass(['farmland', 'farmyard']),
  paint: { 'fill-color': C.g11, 'fill-antialias': false },
});

// ======================= 3 · olivar / huerta =======================
const OLIVAR = ['all', ['==', ['get', 'class'], 'farmland'], inSub(['orchard', 'vineyard', 'plant_nursery', 'allotments'])];
L(3, {
  id: 'olivar', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover', filter: OLIVAR,
  paint: { 'fill-color': C.g11, 'fill-antialias': false },
});
L(3, {
  id: 'olivar-patron', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover', minzoom: 13, filter: OLIVAR,
  paint: { 'fill-pattern': 'pattern-olivar', 'fill-antialias': false },
});

// ======================= 4 · invernaderos =======================
// OpenMapTiles no exporta landuse=greenhouse_horticulture (ni building=greenhouse con clase): el filtro queda
// preparado por si la fuente lo añade; hoy los invernaderos salen como edificios.
const INVER = ['any', ['==', ['get', 'class'], 'greenhouse_horticulture'], ['==', ['get', 'subclass'], 'greenhouse_horticulture']];
L(4, {
  id: 'invernaderos', type: 'fill', source: 'openmaptiles', 'source-layer': 'landuse', filter: INVER,
  paint: { 'fill-color': C.g16, 'fill-antialias': false },
});
L(4, {
  id: 'invernaderos-patron', type: 'fill', source: 'openmaptiles', 'source-layer': 'landuse', minzoom: 13, filter: INVER,
  paint: { 'fill-pattern': 'pattern-inver', 'fill-antialias': false },
});

// ======================= 5 · residencial =======================
L(5, {
  id: 'residencial', type: 'fill', source: 'openmaptiles', 'source-layer': 'landuse',
  filter: inClass(['residential', 'commercial', 'industrial', 'retail', 'garages', 'railway', 'school', 'university',
    'college', 'kindergarten', 'hospital', 'library', 'bus_station', 'military']),
  paint: { 'fill-color': C.g09, 'fill-antialias': false },
});

// ======================= 6 · verde =======================
const VERDE_LC = ['any', ['==', ['get', 'class'], 'wood'],
  ['all', ['==', ['get', 'class'], 'grass'], inSub(['park', 'garden', 'village_green', 'recreation_ground', 'golf_course'])]];
L(6, {
  id: 'verde', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover', filter: VERDE_LC,
  paint: { 'fill-color': C.g20, 'fill-antialias': false },
});
L(6, {
  id: 'verde-usos', type: 'fill', source: 'openmaptiles', 'source-layer': 'landuse', filter: inClass(['cemetery']),
  paint: { 'fill-color': C.g20, 'fill-antialias': false },
});
L(6, {
  id: 'verde-patron', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover', minzoom: 13, filter: VERDE_LC,
  paint: { 'fill-pattern': 'pattern-bosque', 'fill-antialias': false },
});
L(6, {
  id: 'verde-usos-patron', type: 'fill', source: 'openmaptiles', 'source-layer': 'landuse', minzoom: 13,
  filter: inClass(['cemetery']), paint: { 'fill-pattern': 'pattern-bosque', 'fill-antialias': false },
});

// ======================= 7 · playa =======================
L(7, {
  id: 'playa', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover', filter: ['==', ['get', 'class'], 'sand'],
  paint: { 'fill-color': C.g16, 'fill-antialias': false },
});
L(7, {
  id: 'playa-patron', type: 'fill', source: 'openmaptiles', 'source-layer': 'landcover', minzoom: 13,
  filter: ['==', ['get', 'class'], 'sand'], paint: { 'fill-pattern': 'pattern-arena', 'fill-antialias': false },
});

// ======================= 8 · plaza / parking =======================
// Áreas peatonales (transportation polígono) y pistas deportivas; OpenMapTiles no trae polígonos de parking.
const PLAZA_T = ['all', isPoly, inClass(['path', 'pier', 'minor', 'service'])];
const PLAZA_LU = inClass(['pitch', 'stadium', 'playground', 'track', 'parking']);
L(8, {
  id: 'plaza', type: 'fill', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 14, filter: PLAZA_T,
  paint: { 'fill-color': C.g16 },
});
L(8, {
  id: 'plaza-usos', type: 'fill', source: 'openmaptiles', 'source-layer': 'landuse', minzoom: 14, filter: PLAZA_LU,
  paint: { 'fill-color': C.g16 },
});
L(8, {
  id: 'plaza-borde', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 15, filter: PLAZA_T,
  paint: { 'line-color': C.g28, 'line-width': 0.9 },
});
L(8, {
  id: 'plaza-usos-borde', type: 'line', source: 'openmaptiles', 'source-layer': 'landuse', minzoom: 15, filter: PLAZA_LU,
  paint: { 'line-color': C.g28, 'line-width': 0.9 },
});

// ======================= 9 · agua =======================
L(9, {
  id: 'agua', type: 'fill', source: 'openmaptiles', 'source-layer': 'water', filter: ['!=', ['get', 'brunnel'], 'tunnel'],
  paint: { 'fill-color': C.negro },
});

// ======================= 10 · ríos (línea) =======================
L(10, {
  id: 'rios', type: 'line', source: 'openmaptiles', 'source-layer': 'waterway', minzoom: 8,
  filter: ['all', ['!=', ['get', 'brunnel'], 'tunnel'], inClass(['river', 'stream', 'canal', 'drain', 'ditch'])],
  layout: { 'line-cap': 'round', 'line-join': 'round' },
  paint: {
    'line-color': C.negro,
    'line-width': ['interpolate', ['linear'], zoom,
      8, ['match', ['get', 'class'], 'river', 0.6, 0],
      12, ['match', ['get', 'class'], 'river', 1.4, 'canal', 1, 0.5],
      13, ['match', ['get', 'class'], 'river', r2(3 * 0.65), 'canal', r2(2 * 0.65), 'stream', r2(1.5 * 0.65), 0.65],
      16, ['match', ['get', 'class'], 'river', 3, 'canal', 2, 'stream', 1.5, 1],
      19, ['match', ['get', 'class'], 'river', r2(3 * 1.35), 'canal', r2(2 * 1.35), 'stream', r2(1.5 * 1.35), 1.35]],
  },
});

// ======================= 11 · edificios =======================
// OpenMapTiles no trae la clase del edificio (castle/church/townhall): todos van en g14 con contorno g25.
// El contorno es el del propio relleno (`fill-outline-color`, 1 px, desde z15), no una capa `line` aparte: las
// teselas llegan solo hasta z14 y MapLibre Native pinta la tesela entera aunque se vea un trozo, así que a z18–19 en
// ciudad la capa de líneas eran 260–425 mil vértices por fotograma (tirones con mucho zoom; cliente, 27-dic).
L(11, {
  id: 'edificios', type: 'fill', source: 'openmaptiles', 'source-layer': 'building', minzoom: 14,
  paint: { 'fill-color': C.g14, 'fill-antialias': true, 'fill-outline-color': ['step', zoom, C.g14, 15, C.g25] },
});

// ======================= 12 · senderos =======================
const FOOT = ['footway', 'pedestrian', 'steps', 'corridor', 'platform', 'sidewalk', 'crossing'];
const CYCLE = ['any', ['==', ['get', 'subclass'], 'cycleway'], ['==', ['get', 'bicycle'], 'designated']];
const SENDERO = ['all', isLine, ['any',
  ['==', ['get', 'class'], 'track'],
  ['all', ['==', ['get', 'class'], 'path'], ['!', inSub(FOOT)], ['!', CYCLE]]]];
L(12, {
  id: 'senderos-halo', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 14,
  filter: ['all', SENDERO, ['!=', ['get', 'brunnel'], 'tunnel']],
  layout: { 'line-cap': 'round', 'line-join': 'round' },
  paint: { 'line-color': C.g11, 'line-opacity': 0.8, 'line-width': W(2.9) },
});
L(12, {
  id: 'senderos', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 14,
  filter: ['all', SENDERO, ['!=', ['get', 'brunnel'], 'tunnel']],
  layout: { 'line-join': 'round' },
  paint: { 'line-color': C.g48, 'line-width': W(1.1), 'line-dasharray': [2.4, 1.9] },
});
// Ferrocarril: no tiene fila propia en §6; va con los senderos (línea fina discontinua g36).
L(12, {
  id: 'senderos-ferrocarril', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 10,
  filter: ['all', isLine, inClass(['rail', 'transit']), ['!=', ['get', 'brunnel'], 'tunnel']],
  paint: { 'line-color': C.g36, 'line-width': W(1.4, { lo: [10, 0.6] }), 'line-dasharray': [4, 3] },
});

// ======================= 13 · aceras / peatonales =======================
const ACERA = ['all', isLine, ['==', ['get', 'class'], 'path'], inSub(FOOT), ['!', CYCLE]];
L(13, {
  id: 'aceras-halo', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 15,
  filter: ['all', ACERA, ['!=', ['get', 'brunnel'], 'tunnel']],
  layout: { 'line-cap': 'round', 'line-join': 'round' },
  paint: { 'line-color': C.g11, 'line-opacity': 0.8, 'line-width': W(3.0) },
});
L(13, {
  id: 'aceras', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 15,
  filter: ['all', ACERA, ['!=', ['get', 'subclass'], 'steps'], ['!=', ['get', 'brunnel'], 'tunnel']],
  layout: { 'line-join': 'round' },
  paint: { 'line-color': C.g48, 'line-width': W(1.2), 'line-dasharray': [3, 2] },
});
L(13, {
  id: 'aceras-escaleras', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 15,
  filter: ['all', ACERA, ['==', ['get', 'subclass'], 'steps'], ['!=', ['get', 'brunnel'], 'tunnel']],
  paint: { 'line-color': C.g48, 'line-width': W(1.2), 'line-dasharray': [1, 1] },
});

// ======================= 14 · carril bici =======================
const BICI = ['all', isLine, ['==', ['get', 'class'], 'path'], CYCLE, ['!=', ['get', 'brunnel'], 'tunnel']];
L(14, {
  id: 'carril-bici-halo', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 14,
  filter: BICI, layout: { 'line-cap': 'round', 'line-join': 'round' },
  paint: { 'line-color': C.g11, 'line-opacity': 0.8, 'line-width': W(3.1) },
});
L(14, {
  id: 'carril-bici', type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: 14,
  filter: BICI, layout: { 'line-join': 'round' },
  paint: { 'line-color': C.g57, 'line-width': W(1.3), 'line-dasharray': [5, 2.6] },
});

// ======================= 15–18 · calles =======================
// Orden de abajo arriba (mapsvg.ORDER + autovía). fill/w = relleno §6-16; casing/cw = borde §6-15 (ancho total).
const ROADS = [
  { k: 'servicio', cls: ['service'], fill: C.g16, w: 4.2, casing: C.g28, cw: 5.2, minzoom: 14, lo: [] },
  { k: 'menor', cls: ['minor'], fill: C.g20, w: 7.0, casing: C.g28, cw: 8.2, minzoom: 12, lo: [12, 1.2] },
  { k: 'terciaria', cls: ['tertiary'], fill: C.g20, w: 8.5, casing: C.g36, cw: 9.8, minzoom: 10, lo: [10, 0.7, 12, 2.4] },
  { k: 'secundaria', cls: ['secondary'], fill: C.g25, w: 10, casing: C.g36, cw: 11.4, minzoom: 8, lo: [8, 0.6, 10, 1.4, 12, 3.2] },
  { k: 'primaria', cls: ['primary', 'trunk'], fill: C.g25, w: 11, casing: C.g48, cw: 12.5, minzoom: 6, lo: [6, 0.6, 9, 1.4, 12, 3.6] },
  { k: 'autovia', cls: ['motorway'], fill: C.g28, w: 9, casing: C.g57, cw: 10.4, minzoom: 5, lo: [5, 0.7, 9, 1.6, 12, 3.4] },
];
const casingLo = (lo, extra = 0.8) => lo.map((v, i) => (i % 2 ? r2(v + extra) : v));
const roadFilter = (rd, brunnel) => ['all', isLine, inClass(rd.cls),
  brunnel ? ['==', ['get', 'brunnel'], brunnel] : notBrunnel];
const ROUND = { 'line-cap': 'round', 'line-join': 'round' };

for (const rd of ROADS) {
  L(15, {
    id: `calles-casing-${rd.k}`, type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: rd.minzoom,
    filter: roadFilter(rd), layout: ROUND,
    paint: { 'line-color': rd.casing, 'line-width': WR(rd.cw, { lo: casingLo(rd.lo) }) },
  });
}
for (const rd of ROADS) {
  L(16, {
    id: `calles-relleno-${rd.k}`, type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: rd.minzoom,
    filter: roadFilter(rd), layout: ROUND,
    paint: { 'line-color': rd.fill, 'line-width': WR(rd.w, { lo: rd.lo }) },
  });
}
// 17 · puentes: mismo estilo que la clase, casing 1 dp más ancho.
for (const rd of ROADS) {
  L(17, {
    id: `puentes-casing-${rd.k}`, type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: Math.max(rd.minzoom, 12),
    filter: roadFilter(rd, 'bridge'), layout: { 'line-join': 'round' },
    paint: { 'line-color': rd.casing, 'line-width': WR(rd.cw + 1, { lo: casingLo(rd.lo, 1.8) }) },
  });
}
for (const rd of ROADS) {
  L(17, {
    id: `puentes-relleno-${rd.k}`, type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: Math.max(rd.minzoom, 12),
    filter: roadFilter(rd, 'bridge'), layout: ROUND,
    paint: { 'line-color': rd.fill, 'line-width': WR(rd.w, { lo: rd.lo }) },
  });
}
// 18 · túneles: relleno g16 al 60 %, casing discontinuo [3,3] del color de la clase.
for (const rd of ROADS) {
  L(18, {
    id: `tuneles-casing-${rd.k}`, type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: Math.max(rd.minzoom, 13),
    filter: roadFilter(rd, 'tunnel'), layout: { 'line-join': 'round' },
    paint: { 'line-color': rd.casing, 'line-width': WR(rd.cw, { lo: casingLo(rd.lo) }), 'line-dasharray': [3, 3] },
  });
}
for (const rd of ROADS) {
  L(18, {
    id: `tuneles-relleno-${rd.k}`, type: 'line', source: 'openmaptiles', 'source-layer': 'transportation', minzoom: Math.max(rd.minzoom, 13),
    filter: roadFilter(rd, 'tunnel'), layout: ROUND,
    paint: { 'line-color': C.g16, 'line-opacity': 0.6, 'line-width': WR(rd.w, { lo: rd.lo }) },
  });
}

// ======================= 19 · rutas (§5, D-09) =======================
// Fuente GeoJSON `routes`: LineString con {mode: coche|pie|bici, role: main|alt|traveled};
// burbujas = Point con {kind: "bubble", image, anchor}. line-dasharray va en múltiplos del ancho:
// los halos discontinuos escalan el ancho en proporción fija para que el dash coincida con el trazo.
const RW = {
  coche: ['interpolate', ['linear'], zoom, 13, 5, 16, 7.5, 19, 10],
  pie: W(7),
  bici: W(5.2),
};
const scaled = (expr, k) => ['interpolate', ['linear'], zoom, ...expr.slice(3).map((v, i) => (i % 2 ? r2(v * k) : v))];
const plus = (expr, d) => ['interpolate', ['linear'], zoom, ...expr.slice(3).map((v, i) => (i % 2 ? r2(v + d) : v))];
const FADE = { duration: 200, delay: 0 };
const routeFilter = (mode, role) => ['all', isLine, ['==', ['get', 'mode'], mode], ['==', ['get', 'role'], role]];

function routeLayers(mode) {
  const color = (role) => (role === 'main' ? (mode === 'bici' ? C.amarillo : C.rojo) : C.g36);
  const w = RW[mode];
  const spec = {
    coche: { dash: null, halo: plus(w, 3.6), haloDash: null, trav: scaled(w, 0.8), travDash: null },
    // Puntos: §5 pide [0, 1.75] + round. Un guion de longitud 0 exacta hace que maplibre-gl-js 6 dibuje el punto
    // desplazado medio ancho hacia delante (el halo, más ancho, queda descentrado). Con un guion de 0,01 anchos
    // (0,07 dp, invisible) el punto es el mismo círculo y el halo queda concéntrico, igual que en bici.
    pie: { dash: [0.01, 1.74], halo: scaled(w, 10 / 7), haloDash: [0.007, 1.218], trav: scaled(w, 0.8), travDash: [0.0125, 2.175] },
    bici: { dash: [0.85, 2.3], halo: scaled(w, 8.2 / 5.2), haloDash: [r2(0.85 * 5.2 / 8.2), r2(2.3 * 5.2 / 8.2)], trav: scaled(w, 0.8), travDash: [r2(0.85 / 0.8), r2(2.3 / 0.8)] },
  }[mode];
  const line = (id, role, col, width, dash) => {
    const paint = { 'line-color': col, 'line-width': width, 'line-opacity': 1, 'line-opacity-transition': FADE };
    if (dash) paint['line-dasharray'] = dash;
    return { id, type: 'line', source: 'routes', filter: routeFilter(mode, role), layout: ROUND, paint };
  };
  return {
    altHalo: line(`route-${mode}-alt-halo`, 'alt', C.negro, spec.halo, spec.haloDash),
    alt: line(`route-${mode}-alt`, 'alt', color('alt'), w, spec.dash),
    traveled: line(`route-${mode}-traveled`, 'traveled', C.g36, spec.trav, spec.travDash),
    mainHalo: line(`route-${mode}-main-halo`, 'main', C.negro, spec.halo, spec.haloDash),
    main: line(`route-${mode}-main`, 'main', color('main'), w, spec.dash),
  };
}
const MODES = ['coche', 'pie', 'bici'];
const RL = Object.fromEntries(MODES.map((m) => [m, routeLayers(m)]));
for (const part of ['altHalo', 'alt', 'traveled', 'mainHalo', 'main']) {
  for (const m of MODES) {
    L(19, RL[m][part]);
    if (part === 'main' && m === 'pie') {
      // Plan B de D-09: si el driver no pinta círculos con dasharray [0, 1.75] + round, se oculta
      // route-pie-main y se activa esta capa (visibility) con el sprite dot-red cada 12 dp.
      L(19, {
        id: 'route-pie-main-dots', type: 'symbol', source: 'routes', filter: routeFilter('pie', 'main'),
        layout: {
          visibility: 'none', 'symbol-placement': 'line', 'symbol-spacing': 12, 'icon-image': 'dot-red',
          'icon-allow-overlap': true, 'icon-ignore-placement': true, 'icon-rotation-alignment': 'map',
          'icon-size': ['interpolate', ['linear'], zoom, 13, 0.65, 16, 1, 19, 1.35],
        },
        paint: { 'icon-opacity': 1, 'icon-opacity-transition': FADE },
      });
    }
  }
}

// Transporte público en el planificador: cada tramo en vehículo es una LineString {mode: linea, role: main,
// color: '#RRGGBB' de su línea} y sus paradas de subida y bajada, Point {kind: parada, color}. El color llega en
// los datos (es el de la empresa, no de la paleta): sin él, g79. Los tramos a pie del mismo viaje van por
// route-pie-* (puntos). Encima de las rutas normales, que con transporte no se pintan a la vez.
const lineColor = ['coalesce', ['get', 'color'], C.g79];
L(19, {
  id: 'route-linea-main-halo', type: 'line', source: 'routes', filter: routeFilter('linea', 'main'), layout: ROUND,
  paint: { 'line-color': C.negro, 'line-width': plus(RW.coche, 3.6), 'line-opacity': 1, 'line-opacity-transition': FADE },
});
L(19, {
  id: 'route-linea-main', type: 'line', source: 'routes', filter: routeFilter('linea', 'main'), layout: ROUND,
  paint: { 'line-color': lineColor, 'line-width': RW.coche, 'line-opacity': 1, 'line-opacity-transition': FADE },
});
L(19, {
  id: 'route-linea-paradas', type: 'circle', source: 'routes', filter: ['all', isPoint, ['==', ['get', 'kind'], 'parada']],
  paint: {
    'circle-radius': ['interpolate', ['linear'], zoom, 13, 3.5, 16, 5, 19, 6.5],
    'circle-color': C.negro,
    'circle-stroke-color': lineColor,
    'circle-stroke-width': ['interpolate', ['linear'], zoom, 13, 2, 16, 2.5, 19, 3],
  },
});

// ======================= 20 · números de portal =======================
L(20, {
  id: 'portales', type: 'symbol', source: 'openmaptiles', 'source-layer': 'housenumber', minzoom: 17,
  layout: {
    'text-field': ['get', 'housenumber'], 'text-font': F.reg, 'text-size': 8, 'text-allow-overlap': false,
    'text-padding': 2, 'text-max-width': 4,
  },
  paint: { 'text-color': C.g48 },
});

// ======================= 21 · nombres de calle =======================
const STREET_TEXT = {
  'symbol-placement': 'line', 'text-field': ['coalesce', ['get', 'name'], ['get', 'ref']], 'text-font': F.reg,
  'text-size': 10.2, 'text-letter-spacing': 0.02, 'text-max-angle': 30,
  // Por encima de z14 la tesela se amplía (el doble de píxeles por nivel) y con una separación fija los nombres
  // repetidos se doblaban en cada nivel (miles a z18): la separación crece con el zoom.
  'symbol-spacing': ['interpolate', ['linear'], zoom, 15, 280, 17, 420, 19, 640],
  'text-rotation-alignment': 'map', 'text-padding': 4,
};
L(21, {
  id: 'calles-nombres', type: 'symbol', source: 'openmaptiles', 'source-layer': 'transportation_name', minzoom: 15,
  filter: ['all', isLine, inClass(['minor', 'service', 'track', 'path', 'pedestrian', 'raceway'])],
  layout: { ...STREET_TEXT, 'symbol-sort-key': ['match', ['get', 'class'], 'minor', 1, 'service', 2, 3] },
  paint: { 'text-color': C.g57, 'text-halo-color': C.g11, 'text-halo-width': 1.3 },
});
L(21, {
  id: 'calles-nombres-principales', type: 'symbol', source: 'openmaptiles', 'source-layer': 'transportation_name', minzoom: 12,
  filter: ['all', isLine, inClass(['motorway', 'trunk', 'primary', 'secondary', 'tertiary'])],
  layout: { ...STREET_TEXT, 'symbol-sort-key': ['match', ['get', 'class'], ['motorway', 'trunk', 'primary'], 1, 'secondary', 2, 3] },
  paint: {
    'text-color': ['match', ['get', 'class'], ['motorway', 'trunk', 'primary'], C.g79, C.g57],
    'text-halo-color': C.g11, 'text-halo-width': 1.3,
  },
});

// ======================= 22 · POIs =======================
// class/subclass de OpenMapTiles → sprite poi-<categoría> (iconos/poi, PoiCategory en minúsculas). Los negocios
// reutilizan los 17 sprites de siempre (el cliente no quería iconos nuevos para ellos): tiendas → carrito (`mercado`),
// bancos y cajeros → edificio con columnas (`museo`), alojamiento y oficinas → `ayuntamiento`. El transporte público
// sí tiene iconos propios (cliente, 27-dic): metro, tren, tranvía, ferri y teleférico. Un class/subclass sin sprite
// se filtra.
export const POI_ICON = ['match', ['get', 'subclass'],
  // Plazas sueltas y entradas de parking: nunca (hay pueblos con decenas mapeadas una a una; cliente, 8-oct).
  ['parking_space', 'parking_entrance'], '',
  ['viewpoint'], 'mirador',
  ['marketplace', 'mall', 'department_store'], 'mercado',
  ['supermarket', 'convenience', 'greengrocer'], 'super',
  ['beach_resort'], 'playa',
  ['bus_stop', 'bus_station'], 'bus',
  // Transporte público (datos que ya traen las teselas: sin red nueva). El metro llega como railway/subway
  // (railway=station + station=subway); un funicular, como railway/halt. `station` es de dos clases: tren o teleférico.
  // Los accesos (entrance/subway_entrance…) NO van aquí: tienen su capa propia, sin texto (`pois-accesos`).
  ['subway'], 'metro',
  ['station', 'halt'], ['match', ['get', 'class'], 'railway', 'tren', 'aerialway', 'teleferico', ''],
  ['tram_stop'], 'tranvia',
  ['ferry_terminal'], 'ferry',
  ['ruins', 'castle', 'fort'], 'castillo',
  ['post_office', 'telecommunication', 'estate_agent', 'insurance', 'travel_agent', 'lawyer', 'notary', 'accountant',
    'financial'], 'ayuntamiento',
  ['match', ['get', 'class'],
    ['castle', 'sally_port'], 'castillo',
    ['monument', 'museum', 'art_gallery', 'attraction', 'theatre', 'bank', 'atm'], 'museo',
    ['parking', 'bicycle_parking', 'motorcycle_parking'], 'parking',
    ['place_of_worship'], 'iglesia',
    ['town_hall', 'lodging', 'campsite'], 'ayuntamiento',
    ['cafe', 'ice_cream', 'bakery'], 'cafe',
    ['grocery', 'butcher', 'alcohol_shop'], 'super',
    ['shop', 'clothing_store', 'hairdresser', 'laundry', 'car', 'bicycle', 'music', 'cinema', 'escape_game'], 'mercado',
    ['pharmacy'], 'farmacia',
    ['fuel'], 'gasolinera',
    ['bus'], 'bus',
    ['hospital', 'doctors', 'dentist', 'veterinary'], 'salud',
    ['beach'], 'playa',
    ['restaurant', 'fast_food', 'bar', 'beer', 'food_court'], 'restaurante',
    ['school', 'college', 'university', 'kindergarten'], 'colegio',
    ['park', 'zoo', 'aquarium', 'theme_park', 'water_park'], 'parque',
    '']];
// Ajuste «Mostrar negocios en el mapa» (decisión del cliente): con él apagado se ocultan SOLO los negocios (tiendas,
// bares, restaurantes, cafés, bancos, hoteles, farmacias, gasolineras, servicios…); siguen los emblemáticos (iglesias,
// castillos, museos, miradores, monumentos, playas, parques, atracciones…) y la infraestructura pública (ayuntamiento,
// colegios, hospitales, aparcamientos, paradas, correos). El filtro se aplica en caliente desde Kotlin
// (`PoiVisibility` en core-map, que lee estas dos listas: un test comprueba que coinciden). Los guardados del
// usuario van en otra fuente y nunca se filtran.
export const POI_ALWAYS_CLASSES = ['castle', 'sally_port', 'monument', 'museum', 'art_gallery', 'attraction', 'place_of_worship',
  'town_hall', 'park', 'beach', 'zoo', 'aquarium', 'theme_park', 'water_park', 'theatre', 'parking', 'bicycle_parking',
  'motorcycle_parking', 'bus', 'school', 'college', 'university', 'kindergarten', 'hospital',
  'railway', 'ferry_terminal', 'aerialway'];
export const POI_ALWAYS_SUBCLASSES = ['viewpoint', 'ruins', 'castle', 'fort', 'beach_resort', 'bus_stop', 'bus_station',
  'post_office', 'subway_entrance', 'train_station_entrance'];
// Estaciones (metro, tren, ferri): se ven antes que los negocios (capa `pois-estaciones`, z12–14), ganan la colisión
// de etiquetas y llevan el nombre en Medium g79. El tranvía y el teleférico se quedan como un POI más.
const TRANSIT_STATION = ['all', inClass(['railway', 'ferry_terminal']),
  inSub(['subway', 'station', 'halt', 'ferry_terminal'])];
const TRAM_STOP = ['==', ['get', 'subclass'], 'tram_stop'];
const POI_LAYOUT = {
  'icon-image': ['concat', 'poi-', POI_ICON], 'icon-size': 1, 'icon-padding': 2,
  // Los parques (leisure=park) llevan el nombre en cursiva sobre halo g20, como los topónimos de §6-23.
  'text-field': ['get', 'name'],
  'text-font': ['case', TRANSIT_STATION, ['literal', F.med],
    ['match', ['get', 'class'], 'park', ['literal', F.it], ['literal', F.reg]]],
  'text-size': 10, 'text-anchor': 'top', 'text-offset': [0, 0.9],
  'text-max-width': 8, 'text-padding': 2, 'text-optional': true, 'icon-optional': true,
  // MapLibre coloca primero la clave más baja: las estaciones van antes que cualquier negocio.
  'symbol-sort-key': ['case', TRANSIT_STATION, ['-', ['coalesce', ['get', 'rank'], 99], 50],
    ['coalesce', ['get', 'rank'], 99]],
};
const POI_PAINT = {
  'icon-opacity': 1, 'text-color': ['case', TRANSIT_STATION, C.g79, C.g57], 'text-halo-width': 1.2,
  'text-halo-color': ['match', ['get', 'class'], 'park', C.g20, C.g11],
};
// Aparcamiento sin nombre: en los pueblos cada tramo de calle con aparcamiento es uno (decenas de «P» en el centro de
// cliente 8-oct). Los que tienen nombre (parkings de verdad) salen como el resto; los demás, solo desde z17.
const PARKING_SIN_NOMBRE = ['all', inClass(['parking', 'bicycle_parking', 'motorcycle_parking']), ['!', ['has', 'name']]];
// Accesos del metro y de las estaciones (una boca por esquina: 86 solo en Sol): icono pequeño, sin nombre, desde z17.
// Va la primera del grupo para que cualquier otro POI le gane la colisión.
L(22, {
  id: 'pois-accesos', type: 'symbol', source: 'openmaptiles', 'source-layer': 'poi', minzoom: 17,
  filter: ['all', isPoint, ['==', ['get', 'class'], 'entrance'], inSub(['subway_entrance', 'train_station_entrance'])],
  layout: {
    'icon-image': ['match', ['get', 'subclass'], 'subway_entrance', 'poi-metro', 'poi-tren'],
    'icon-size': 0.75, 'icon-padding': 1,
  },
  paint: { 'icon-opacity': 0.85 },
});
L(22, {
  // Los negocios salen desde z14 (con z15 solo se veían al acercarse al barrio); la colisión de MapLibre y `rank` ordenan.
  // Las paradas de tranvía (una cada pocos metros en Lisboa), desde z15.
  id: 'pois', type: 'symbol', source: 'openmaptiles', 'source-layer': 'poi', minzoom: 14,
  filter: ['all', isPoint, ['!=', POI_ICON, ''], ['!', PARKING_SIN_NOMBRE],
    ['any', ['!', TRAM_STOP], ['>=', ['zoom'], 15]]],
  layout: POI_LAYOUT, paint: POI_PAINT,
});
L(22, {
  id: 'pois-parking-sin-nombre', type: 'symbol', source: 'openmaptiles', 'source-layer': 'poi', minzoom: 17,
  filter: ['all', isPoint, ['!=', POI_ICON, ''], PARKING_SIN_NOMBRE], layout: POI_LAYOUT, paint: POI_PAINT,
});
L(22, {
  id: 'pois-destacados', type: 'symbol', source: 'openmaptiles', 'source-layer': 'poi', minzoom: 13, maxzoom: 14,
  filter: ['all', isPoint, ['!=', POI_ICON, ''], ['!', TRANSIT_STATION], ['!', TRAM_STOP],
    ['any', ['<=', ['coalesce', ['get', 'rank'], 99], 5], inClass(['castle', 'monument'])]],
  layout: POI_LAYOUT, paint: POI_PAINT,
});
// Estaciones antes de z14: metro, tren y ferri desde z13; a z12 solo las de tren y ferri más importantes. Encima de
// `pois-destacados` para que ganen la colisión. Desde z14 las pinta `pois`.
L(22, {
  id: 'pois-estaciones', type: 'symbol', source: 'openmaptiles', 'source-layer': 'poi', minzoom: 12, maxzoom: 14,
  filter: ['all', isPoint, TRANSIT_STATION, ['!=', POI_ICON, ''],
    ['any', ['>=', ['zoom'], 13],
      ['all', ['!=', ['get', 'subclass'], 'subway'], ['<=', ['coalesce', ['get', 'rank'], 99], 3]]]],
  layout: POI_LAYOUT, paint: POI_PAINT,
});
// Guardados (fuente `saved`, Point con {id, name, kind: fav|casa|trabajo}): círculo negro r10.5 con borde g25 (MapLibre
// pinta el trazo por fuera del radio: 10 + 1 = borde exterior a 11 dp, como mapsvg) y estrella amarilla de 14 dp, sin
// icono de categoría; Casa y Trabajo con los iconos `casa` y `marcador` de §9.8 en amarillo (plan-guardados §2.6).
L(22, {
  id: 'pois-guardados-disco', type: 'circle', source: 'saved',
  paint: { 'circle-radius': 10, 'circle-color': C.negro, 'circle-stroke-color': C.g25, 'circle-stroke-width': 1 },
});
L(22, {
  id: 'pois-guardados', type: 'symbol', source: 'saved',
  layout: {
    'icon-image': ['match', ['get', 'kind'], 'casa', 'saved-casa', 'trabajo', 'saved-trabajo', 'saved-star'],
    'icon-allow-overlap': true, 'icon-padding': 4,
    'text-field': ['coalesce', ['get', 'name'], ''], 'text-font': F.reg, 'text-size': 10, 'text-anchor': 'top',
    'text-offset': [0, 1.2], 'text-max-width': 8, 'text-optional': true,
  },
  paint: { 'text-color': C.g57, 'text-halo-color': C.g11, 'text-halo-width': 1.2 },
});

// ======================= 23 · topónimos naturales (cursiva) =======================
const ITALIC = { 'text-font': F.it, 'text-size': 11, 'text-max-width': 8, 'text-padding': 4 };
L(23, {
  id: 'toponimos-agua', type: 'symbol', source: 'openmaptiles', 'source-layer': 'water_name', minzoom: 12,
  filter: ['all', isPoint, ['!', inClass(['ocean', 'sea', 'bay', 'strait', 'gulf'])]],
  layout: { ...ITALIC, 'text-field': nameEs },
  paint: { 'text-color': C.g48, 'text-halo-color': C.negro, 'text-halo-width': 1 },
});
L(23, {
  id: 'toponimos-rios', type: 'symbol', source: 'openmaptiles', 'source-layer': 'waterway', minzoom: 13,
  filter: ['all', isLine, inClass(['river', 'canal', 'stream'])],
  layout: { ...ITALIC, 'text-field': nameEs, 'symbol-placement': 'line', 'symbol-spacing': 400, 'text-max-angle': 30 },
  paint: { 'text-color': C.g48, 'text-halo-color': C.g14, 'text-halo-width': 1 },
});
L(23, {
  id: 'toponimos-parques', type: 'symbol', source: 'openmaptiles', 'source-layer': 'park', minzoom: 12,
  filter: isPoint,
  layout: { ...ITALIC, 'text-field': nameEs },
  paint: { 'text-color': C.g57, 'text-halo-color': C.g20, 'text-halo-width': 1.3 },
});
L(23, {
  id: 'toponimos-picos', type: 'symbol', source: 'openmaptiles', 'source-layer': 'mountain_peak', minzoom: 12,
  filter: ['all', isPoint, inClass(['peak', 'volcano', 'hill', 'saddle'])],
  layout: { ...ITALIC, 'text-field': nameEs, 'symbol-sort-key': ['coalesce', ['get', 'rank'], 99] },
  paint: { 'text-color': C.g48, 'text-halo-color': C.g09, 'text-halo-width': 1.3 },
});
L(23, {
  id: 'toponimos-islas', type: 'symbol', source: 'openmaptiles', 'source-layer': 'place', minzoom: 11,
  filter: ['==', ['get', 'class'], 'island'],
  layout: { ...ITALIC, 'text-field': nameEs },
  paint: { 'text-color': C.g48, 'text-halo-color': C.negro, 'text-halo-width': 1 },
});
L(23, {
  id: 'toponimos-mar', type: 'symbol', source: 'openmaptiles', 'source-layer': 'water_name',
  filter: ['all', isPoint, inClass(['ocean', 'sea', 'bay', 'strait', 'gulf'])],
  layout: { ...ITALIC, 'text-size': 12, 'text-letter-spacing': 0.08, 'text-max-width': 10, 'text-field': nameEs },
  paint: { 'text-color': C.g36 },
});

// ======================= 24 · barrios =======================
L(24, {
  id: 'barrios', type: 'symbol', source: 'openmaptiles', 'source-layer': 'place', minzoom: 12, maxzoom: 18,
  filter: inClass(['suburb', 'quarter', 'neighbourhood', 'hamlet', 'isolated_dwelling', 'borough']),
  layout: {
    'text-field': nameEs, 'text-font': F.med, 'text-letter-spacing': 0.03, 'text-max-width': 8, 'text-padding': 6,
    'text-size': ['match', ['get', 'class'], ['suburb', 'borough', 'quarter'], 13, 'isolated_dwelling', 11, 12],
    'symbol-sort-key': ['match', ['get', 'class'], ['suburb', 'borough'], 1, ['quarter', 'neighbourhood'], 2, 'hamlet', 3, 4],
  },
  paint: { 'text-color': C.g48, 'text-halo-color': C.g09, 'text-halo-width': 1.3 },
});

// ======================= 25 · pueblos / ciudades =======================
L(25, {
  id: 'pueblos-regiones', type: 'symbol', source: 'openmaptiles', 'source-layer': 'place', maxzoom: 9,
  filter: inClass(['country', 'state', 'province']),
  layout: {
    'text-field': nameEs, 'text-font': F.med, 'text-letter-spacing': 0.08, 'text-max-width': 8, 'text-transform': 'uppercase',
    'text-size': ['match', ['get', 'class'], 'country', 13, 11],
  },
  paint: { 'text-color': C.g57, 'text-halo-color': C.negro, 'text-halo-width': 1.5 },
});
L(25, {
  id: 'pueblos', type: 'symbol', source: 'openmaptiles', 'source-layer': 'place', minzoom: 5, maxzoom: 16,
  filter: inClass(['city', 'town', 'village']),
  layout: {
    'text-field': nameEs, 'text-font': F.med, 'text-max-width': 8, 'text-padding': 8,
    'text-size': ['interpolate', ['linear'], zoom,
      8, ['match', ['get', 'class'], 'city', 14, 'town', 12, 11],
      13, ['match', ['get', 'class'], 'city', 18, 'town', 16, 14]],
    'symbol-sort-key': ['match', ['get', 'class'], 'city', 1, 'town', 2, 3],
  },
  paint: { 'text-color': C.g79, 'text-halo-color': C.negro, 'text-halo-width': 1.5 },
});

// ======================= marcadores (§7.3, encima de todas las etiquetas) =======================
// Fuente `user-markers` (D-45): Point {id, icon (MarkerIcon.key), label?, selected}. Debajo de los pines de resultado,
// el puck, la flecha y el pin: disco negro r13 con aro g95 1,5 e icono g95 de 16 dp; el seleccionado, invertido (§3.3):
// disco g95 con aro negro e icono negro. Nombre desde z14. Visibles a todos los zooms.
const selected = ['==', ['get', 'selected'], true];
const markerIcon = ['match', ['get', 'icon'], ...MARKER_KEYS.flatMap((k) => [k, k]), 'punto'];
L(26, {
  id: 'user-markers-disc', type: 'circle', source: 'user-markers',
  layout: { 'circle-sort-key': ['case', selected, 1, 0] },
  paint: {
    'circle-radius': 13, 'circle-color': ['case', selected, C.g95, C.negro],
    'circle-stroke-color': ['case', selected, C.negro, C.g95], 'circle-stroke-width': 1.5,
  },
});
L(26, {
  id: 'user-markers', type: 'symbol', source: 'user-markers',
  layout: {
    'icon-image': ['concat', 'mk-', markerIcon, ['case', selected, '-inv', '']],
    'icon-allow-overlap': true, 'icon-ignore-placement': false, 'symbol-sort-key': ['case', selected, 1, 0],
    'text-field': ['step', zoom, '', 14, ['coalesce', ['get', 'label'], '']],
    'text-font': F.med, 'text-size': 10.5, 'text-anchor': 'top', 'text-offset': [0, 1.5],
    'text-max-width': 8, 'text-optional': true,
  },
  paint: { 'text-color': C.g79, 'text-halo-color': C.negro, 'text-halo-width': 1.2 },
});
// Fuente `results`: Point {placeId, category (poi en minúsculas), name}.
L(26, {
  id: 'result-pins-disc', type: 'circle', source: 'results',
  paint: { 'circle-radius': 12, 'circle-color': C.negro, 'circle-stroke-color': C.g36, 'circle-stroke-width': 1 },
});
L(26, {
  id: 'result-pins', type: 'symbol', source: 'results',
  layout: {
    'icon-image': ['concat', 'poi-', ['get', 'category'], '-on'], 'icon-allow-overlap': true, 'icon-padding': 6,
    'text-field': ['coalesce', ['get', 'name'], ''], 'text-font': F.med, 'text-size': 11, 'text-anchor': 'top',
    'text-offset': [0, 1.35], 'text-max-width': 8, 'text-optional': true,
  },
  paint: { 'text-color': C.g95, 'text-halo-color': C.negro, 'text-halo-width': 1.2 },
});
// Fuente `markers`: Point con {kind: puck|nav-arrow|dest|dest-dot|marked}.
//  puck: accuracy_m (m), lat (grados), heading (grados, opcional → sin cono).  nav-arrow: bearing.
const MPP0 = 78271.517; // m/px a z0 en el ecuador con teselas de 512
const accStops = [];
for (let z = 0; z <= 22; z++) {
  accStops.push(z, ['max', 18, ['min', 48,
    ['/', ['*', ['get', 'accuracy_m'], 2 ** z], ['*', MPP0, ['cos', ['*', ['get', 'lat'], Math.PI / 180]]]]]]);
}
const kind = (k) => ['==', ['get', 'kind'], k];
L(26, {
  id: 'puck-accuracy', type: 'circle', source: 'markers', filter: ['all', kind('puck'), ['has', 'accuracy_m'], ['has', 'lat']],
  paint: {
    'circle-radius': ['interpolate', ['exponential', 2], zoom, ...accStops],
    'circle-color': C.blanco, 'circle-opacity': 0.07,
    'circle-stroke-color': C.blanco, 'circle-stroke-opacity': 0.22, 'circle-stroke-width': 1,
    'circle-pitch-alignment': 'map',
  },
});
const MARKER = { 'icon-allow-overlap': true, 'icon-ignore-placement': true };
L(26, {
  id: 'puck-cone', type: 'symbol', source: 'markers', filter: ['all', kind('puck'), ['has', 'heading']],
  layout: {
    ...MARKER, 'icon-image': 'puck-cone', 'icon-rotate': ['get', 'heading'],
    'icon-rotation-alignment': 'map', 'icon-pitch-alignment': 'map',
  },
});
L(26, {
  id: 'puck', type: 'symbol', source: 'markers', filter: kind('puck'),
  layout: { ...MARKER, 'icon-image': 'puck', 'icon-pitch-alignment': 'viewport' },
});
L(26, {
  id: 'nav-arrow', type: 'symbol', source: 'markers', filter: kind('nav-arrow'),
  layout: {
    ...MARKER, 'icon-image': 'arrow-nav', 'icon-rotate': ['coalesce', ['get', 'bearing'], 0],
    'icon-rotation-alignment': 'map', 'icon-pitch-alignment': 'viewport',
  },
});
L(26, {
  id: 'dest-pin', type: 'symbol', source: 'markers', filter: ['match', ['get', 'kind'], ['dest', 'dest-dot', 'marked'], true, false],
  layout: {
    'icon-allow-overlap': true, 'icon-ignore-placement': false, 'icon-padding': 0,
    'icon-image': ['match', ['get', 'kind'], 'dest-dot', 'dest-dot', 'pin-dest'],
    'icon-anchor': ['match', ['get', 'kind'], 'dest-dot', 'center', 'bottom'],
    // pin.svg: la punta está en y=38 de 40 (debajo va la sombra elíptica).
    'icon-offset': ['match', ['get', 'kind'], 'dest-dot', ['literal', [0, 0]], ['literal', [0, 2]]],
    'icon-pitch-alignment': 'viewport',
  },
});
L(26, {
  id: 'route-bubbles', type: 'symbol', source: 'routes', filter: ['all', isPoint, kind('bubble')],
  layout: {
    'icon-image': ['get', 'image'], 'icon-anchor': ['coalesce', ['get', 'anchor'], 'bottom-left'],
    'icon-allow-overlap': true, 'icon-ignore-placement': false, 'icon-padding': 0,
  },
  paint: { 'icon-opacity': 1, 'icon-opacity-transition': FADE },
});

const empty = () => ({ type: 'geojson', data: { type: 'FeatureCollection', features: [] } });

export const style = {
  version: 8,
  name: 'Nothing dark',
  metadata: {
    'nm:fuente': 'tools/style-preview/build-style.mjs (no editar a mano: regenerar)',
    'nm:capas': 'nm:capa = fila de brief §6 (1–25); 26 = marcadores de §7.3 encima de las etiquetas',
    'nm:routes': 'LineString {id, mode: coche|pie|bici|linea, role: main|alt|traveled, color? (linea)}; Point {kind: bubble, image, anchor} | {kind: parada, color}',
    'nm:markers': 'Point {kind: puck (accuracy_m, lat, heading?) | nav-arrow (bearing) | dest | dest-dot | marked}',
    'nm:results': 'Point {placeId, category: poi en minúsculas, name}',
    'nm:saved': 'Point {id, name?, kind: fav|casa|trabajo}',
    'nm:user-markers': 'Point {id, icon: MarkerIcon.key, label?, selected}',
    'nm:poi-siempre-clases': POI_ALWAYS_CLASSES,
    'nm:poi-siempre-subclases': POI_ALWAYS_SUBCLASSES,
  },
  center: [-3.7035, 40.4169],
  zoom: 16,
  sources: {
    openmaptiles: { type: 'vector', url: 'https://tiles.openfreemap.org/planet' },
    routes: empty(),
    markers: empty(),
    results: empty(),
    saved: empty(),
    'user-markers': empty(),
  },
  sprite: 'asset://sprites/nothing',
  glyphs: 'asset://glyphs/{fontstack}/{range}.pbf',
  layers,
};

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  mkdirSync(dirname(OUT), { recursive: true });
  writeFileSync(OUT, JSON.stringify(style, null, 2) + '\n');
  console.log(`${layers.length} capas → ${OUT}`);
}
