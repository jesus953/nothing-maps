// Valida core-map/src/main/assets/style/nothing-dark.json (T2.2).
//   node check.mjs      → 0 errores = OK (código de salida 1 si hay errores)
// 1) especificación MapLibre (@maplibre/maplibre-gl-style-spec)   2) colores ⊂ paleta §3
// 3) ids y orden de capas (§6 + contrato §2.8)   4) contrato de assets (sprite, glifos, fuentes, fontstacks)
// 5) si T2.1 ya entregó sprites/glifos en assets/, que existan todas las imágenes y fontstacks usados.
import { readFileSync, existsSync, readdirSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import * as spec from '@maplibre/maplibre-gl-style-spec';

const HERE = dirname(fileURLToPath(import.meta.url));
const ASSETS = resolve(HERE, '../../core-map/src/main/assets');
const STYLE = resolve(ASSETS, 'style/nothing-dark.json');
const errors = [], warnings = [];
const err = (m) => errors.push(m), warn = (m) => warnings.push(m);

const PALETTE = {
  negro: '#000000', g09: '#181818', g11: '#1C1C1C', g14: '#232323', g16: '#2A2A2A', g20: '#343434',
  g25: '#404040', g28: '#484848', g36: '#5C5C5C', g48: '#7A7A7A', g57: '#929292', g79: '#C9C9C9',
  g95: '#F3F3F3', blanco: '#FFFFFF', rojo: '#D71921', amarillo: '#FFC700',
};
const FONTSTACKS = ['Noto Sans Regular', 'Noto Sans Medium', 'Noto Sans SemiBold', 'Noto Sans Italic', 'Noto Sans Medium Italic'];
const POI = ['ayuntamiento', 'bus', 'cafe', 'castillo', 'colegio', 'farmacia', 'ferry', 'gasolinera', 'iglesia', 'mercado',
  'metro', 'mirador', 'museo', 'parking', 'parque', 'playa', 'restaurante', 'salud', 'super', 'teleferico', 'tranvia', 'tren'];
// Marcadores propios (D-45): los 20 SVG de iconos/marcadores = MarkerIcon.key.
const MARKERS = readdirSync(resolve(HERE, '../../iconos/marcadores')).filter((f) => f.endsWith('.svg'))
  .map((f) => f.slice(0, -4)).sort();
const SPRITES = [...POI.map((p) => `poi-${p}`), ...POI.map((p) => `poi-${p}-on`), 'saved-star', 'saved-casa', 'saved-trabajo',
  ...MARKERS.map((m) => `mk-${m}`), ...MARKERS.map((m) => `mk-${m}-inv`), 'dot-red', 'arrow-nav',
  'pin-dest', 'dest-dot', 'puck', 'puck-cone', 'pattern-bosque', 'pattern-olivar', 'pattern-inver', 'pattern-arena'];

// ---- ids esperados, de abajo arriba (§6: 1–25; 26 = marcadores del contrato) ----
const R = ['servicio', 'menor', 'terciaria', 'secundaria', 'primaria', 'autovia'];
const M = ['coche', 'pie', 'bici'];
const EXPECTED = [
  [1, ['fondo']],
  [2, ['campo', 'campo-usos']],
  [3, ['olivar', 'olivar-patron']],
  [4, ['invernaderos', 'invernaderos-patron']],
  [5, ['residencial']],
  [6, ['verde', 'verde-usos', 'verde-patron', 'verde-usos-patron']],
  [7, ['playa', 'playa-patron']],
  [8, ['plaza', 'plaza-usos', 'plaza-borde', 'plaza-usos-borde']],
  [9, ['agua']],
  [10, ['rios']],
  [11, ['edificios']],
  [12, ['senderos-halo', 'senderos', 'senderos-ferrocarril']],
  [13, ['aceras-halo', 'aceras', 'aceras-escaleras']],
  [14, ['carril-bici-halo', 'carril-bici']],
  [15, R.map((r) => `calles-casing-${r}`)],
  [16, R.map((r) => `calles-relleno-${r}`)],
  [17, [...R.map((r) => `puentes-casing-${r}`), ...R.map((r) => `puentes-relleno-${r}`)]],
  [18, [...R.map((r) => `tuneles-casing-${r}`), ...R.map((r) => `tuneles-relleno-${r}`)]],
  [19, [...M.map((m) => `route-${m}-alt-halo`), ...M.map((m) => `route-${m}-alt`), ...M.map((m) => `route-${m}-traveled`),
    ...M.map((m) => `route-${m}-main-halo`), 'route-coche-main', 'route-pie-main', 'route-pie-main-dots', 'route-bici-main',
    'route-linea-main-halo', 'route-linea-main', 'route-linea-paradas']],
  [20, ['portales']],
  [21, ['calles-nombres', 'calles-nombres-principales']],
  [22, ['pois-accesos', 'pois', 'pois-parking-sin-nombre', 'pois-destacados', 'pois-estaciones', 'pois-guardados-disco',
    'pois-guardados']],
  [23, ['toponimos-agua', 'toponimos-rios', 'toponimos-parques', 'toponimos-picos', 'toponimos-islas', 'toponimos-mar']],
  [24, ['barrios']],
  [25, ['pueblos-regiones', 'pueblos']],
  [26, ['user-markers-disc', 'user-markers', 'result-pins-disc', 'result-pins', 'puck-accuracy', 'puck-cone', 'puck',
    'nav-arrow', 'dest-pin', 'route-bubbles']],
];

const raw = readFileSync(STYLE, 'utf8');
const style = JSON.parse(raw);

// 1) especificación
for (const e of spec.validateStyleMin(style)) err(`spec: ${e.message}`);

// 2) colores
const allowed = new Set(Object.values(PALETTE).map((h) => h.toUpperCase()));
const colorProps = new Set();
for (const group of Object.keys(spec.latest)) {
  if (!/^(paint|layout)_/.test(group)) continue;
  for (const [k, v] of Object.entries(spec.latest[group])) if (v.type === 'color') colorProps.add(k);
}
function checkColorValue(where, v) {
  if (typeof v === 'string') {
    const c = spec.Color.parse(v);
    if (!c) return;
    const hex = '#' + [c.r, c.g, c.b].map((x) => Math.round((x / (c.a || 1)) * 255).toString(16).padStart(2, '0')).join('').toUpperCase();
    if (!allowed.has(hex) || c.a !== 1) err(`color fuera de §3 en ${where}: ${v}`);
    else if (!/^#[0-9A-F]{6}$/.test(v)) warn(`color ${v} en ${where}: escríbelo como hex de la paleta (${hex})`);
  } else if (Array.isArray(v)) v.forEach((x) => checkColorValue(where, x));
  else if (v && typeof v === 'object') Object.values(v).forEach((x) => checkColorValue(where, x));
}
for (const l of style.layers) {
  for (const part of ['paint', 'layout']) {
    for (const [k, v] of Object.entries(l[part] || {})) if (colorProps.has(k)) checkColorValue(`${l.id}.${k}`, v);
  }
}
for (const m of raw.matchAll(/#[0-9a-fA-F]{3,8}\b/g)) {
  if (!allowed.has(m[0].toUpperCase())) err(`literal de color fuera de §3 en el JSON: ${m[0]}`);
}
if (/\b(rgba?|hsla?)\s*\(/i.test(raw)) err('el estilo contiene rgb()/hsl(): usa hex de la paleta y *-opacity');

// 3) ids y orden
const ids = style.layers.map((l) => l.id);
const expectedIds = EXPECTED.flatMap(([, list]) => list);
const dup = ids.filter((id, i) => ids.indexOf(id) !== i);
if (dup.length) err(`ids duplicados: ${dup.join(', ')}`);
for (const id of expectedIds) if (!ids.includes(id)) err(`falta la capa ${id}`);
for (const id of ids) if (!expectedIds.includes(id)) err(`capa no prevista: ${id}`);
if (!errors.some((e) => e.startsWith('falta') || e.startsWith('capa no'))) {
  expectedIds.forEach((id, i) => { if (ids[i] !== id) err(`orden: posición ${i} es ${ids[i]}, se esperaba ${id}`); });
}
const groupOf = Object.fromEntries(EXPECTED.flatMap(([g, list]) => list.map((id) => [id, g])));
let last = 0;
for (const l of style.layers) {
  const g = l.metadata && l.metadata['nm:capa'];
  if (g !== groupOf[l.id]) err(`${l.id}: nm:capa=${g}, se esperaba ${groupOf[l.id]}`);
  if (g < last) err(`${l.id}: la capa ${g} va después de la ${last}`);
  last = Math.max(last, g || 0);
}
for (let g = 1; g <= 25; g++) if (!style.layers.some((l) => l.metadata && l.metadata['nm:capa'] === g)) err(`falta la capa ${g} de §6`);
const lastLabel = Math.max(...style.layers.map((l, i) => (l.type === 'symbol' && groupOf[l.id] <= 25 ? i : -1)));
for (const id of ['user-markers', 'result-pins', 'puck-accuracy', 'puck-cone', 'puck', 'nav-arrow', 'dest-pin', 'route-bubbles']) {
  if (ids.indexOf(id) < lastLabel) err(`${id} debe ir encima de todas las etiquetas`);
}

// 4) contrato de assets
if (style.sprite !== 'asset://sprites/nothing') err(`sprite = ${style.sprite}; contrato: asset://sprites/nothing`);
if (style.glyphs !== 'asset://glyphs/{fontstack}/{range}.pbf') err(`glyphs = ${style.glyphs}`);
const omt = style.sources.openmaptiles;
if (!omt || omt.type !== 'vector' || omt.url !== 'https://tiles.openfreemap.org/planet') err('fuente openmaptiles ≠ OpenFreeMap planet');
for (const s of ['routes', 'markers', 'results', 'saved', 'user-markers']) {
  const src = style.sources[s];
  if (!src || src.type !== 'geojson' || !src.data || src.data.features?.length !== 0) err(`fuente GeoJSON vacía «${s}» ausente o no vacía`);
}
const fontsUsed = new Set();
const imagesUsed = new Set();
function literals(v, out) {
  if (typeof v === 'string') out.add(v);
  else if (Array.isArray(v)) {
    if (v.every((x) => typeof x === 'string') && !spec.expression.isExpression(v)) { v.forEach((x) => out.add(x)); return; }
    if (v[0] === 'get' || v[0] === 'has' || v[0] === 'geometry-type') return;
    if (v[0] === 'concat') {
      // concat('poi-', <match → categoría>, '-on'?) o concat('mk-', <match → icono>, <case → '' | '-inv'>): producto
      // de las salidas de cada parte.
      let acc = [''];
      for (const part of v.slice(1)) {
        const outs = new Set(); partOutputs(part, outs);
        acc = acc.flatMap((a) => [...outs].map((o) => a + o));
      }
      for (const o of acc) if (o && !/^(poi-|mk-)(-on|-inv)?$/.test(o)) out.add(o);
      return;
    }
    if (v[0] === 'match') { matchOutputs(v, out); return; }
    v.slice(1).forEach((x) => literals(x, out));
  }
}
function partOutputs(v, out) {
  if (typeof v === 'string') { out.add(v); return; }
  if (Array.isArray(v) && v[0] === 'case') {
    for (let i = 2; i < v.length - 1; i += 2) partOutputs(v[i], out);
    partOutputs(v[v.length - 1], out);
    return;
  }
  matchOutputs(v, out);
}
function matchOutputs(v, out) {
  if (!Array.isArray(v)) { if (typeof v === 'string') out.add(v); return; }
  if (v[0] === 'get') { out.add('*'); return; }
  if (v[0] !== 'match') { literals(v, out); return; }
  for (let i = 3; i < v.length - 1; i += 2) matchOutputs(v[i], out);
  matchOutputs(v[v.length - 1], out);
}
for (const l of style.layers) {
  const tf = l.layout && l.layout['text-font'];
  if (tf) literals(tf, fontsUsed);
  for (const k of ['icon-image', 'fill-pattern', 'line-pattern']) {
    const v = (l.layout && l.layout[k]) ?? (l.paint && l.paint[k]);
    if (v !== undefined) literals(v, imagesUsed);
  }
}
for (const f of fontsUsed) if (!FONTSTACKS.includes(f)) err(`fontstack fuera del contrato: ${f}`);
const dynamic = [...imagesUsed].filter((n) => n.includes('*') || n.startsWith('bubble'));
for (const n of imagesUsed) if (!dynamic.includes(n) && !SPRITES.includes(n)) err(`imagen fuera del contrato de sprites: ${n}`);
for (const p of POI) if (!imagesUsed.has(`poi-${p}`)) warn(`el estilo no usa poi-${p}`);

// 5) assets de T2.1
for (const suf of ['', '@2x', '@3x']) {
  const f = resolve(ASSETS, `sprites/nothing${suf}.json`);
  if (!existsSync(f)) { warn(`aún no existe sprites/nothing${suf}.json (T2.1)`); continue; }
  const sj = JSON.parse(readFileSync(f, 'utf8'));
  for (const n of SPRITES) if (!sj[n]) err(`sprites/nothing${suf}.json no tiene «${n}»`);
}
for (const fs of FONTSTACKS) {
  for (const range of ['0-255', '8192-8447']) {
    if (!existsSync(resolve(ASSETS, `glyphs/${fs}/${range}.pbf`))) warn(`aún no existe glyphs/${fs}/${range}.pbf (T2.1)`);
  }
}

console.log(`nothing-dark.json: ${style.layers.length} capas, ${fontsUsed.size} fontstacks, ${imagesUsed.size - dynamic.length} imágenes de sprite`);
for (const w of warnings) console.log(`  aviso: ${w}`);
for (const e of errors) console.log(`  ERROR: ${e}`);
console.log(`${errors.length} errores, ${warnings.length} avisos`);
process.exit(errors.length ? 1 : 0);
