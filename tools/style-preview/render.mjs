// Renderiza el estilo en Chromium (maplibre-gl-js) a PNG 1080×2412 (412×920 dp @2.62) en docs/capturas/mapa/.
//   node render.mjs [escena…]      (sin argumentos: todas)
// Escenas: centro de Madrid z16, casco antiguo z18 (portales), costa z14, las tres codificaciones de ruta (§5) y
// dos vistas de navegación (coche con pitch 45° y rumbo arriba; a pie). Rutas: fixtures/rutas-centro.geojson
// (Valhalla FOSSGIS, de Sol a la plaza de España, grabadas una vez).
import { chromium } from 'playwright';
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { startServer, used } from './server.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = resolve(HERE, '../../docs/capturas/mapa');
const DPR = 2.62, W_PX = 1080, H_PX = 2412;
const W = W_PX / DPR, H = H_PX / DPR; // 412.2 × 920.6 dp
const PORT = 8766;
const ROUTES = JSON.parse(readFileSync(resolve(HERE, 'fixtures/rutas-centro.geojson'), 'utf8'));

const fc = (features) => ({ type: 'FeatureCollection', features });
const pt = (coord, props) => ({ type: 'Feature', properties: props, geometry: { type: 'Point', coordinates: coord } });
const ln = (coords, props) => ({ type: 'Feature', properties: props, geometry: { type: 'LineString', coordinates: coords } });
const route = (mode, role) => ROUTES.features.find((f) => f.properties.mode === mode && f.properties.role === role);
const bearing = ([lon1, lat1], [lon2, lat2]) => {
  const r = Math.PI / 180, y = Math.sin((lon2 - lon1) * r) * Math.cos(lat2 * r);
  const x = Math.cos(lat1 * r) * Math.sin(lat2 * r) - Math.sin(lat1 * r) * Math.cos(lat2 * r) * Math.cos((lon2 - lon1) * r);
  return (Math.atan2(y, x) / r + 360) % 360;
};

function plannerScene(mode) {
  const main = route(mode, 'main'), alt = route(mode, 'alt');
  const mc = main.geometry.coordinates, ac = alt.geometry.coordinates;
  const coords = [...mc, ...ac];
  const lons = coords.map((c) => c[0]), lats = coords.map((c) => c[1]);
  return {
    name: `ruta-${mode}`,
    // Encaje de §6: bounds de todas las rutas con 36 dp + lo que tapan las tarjetas (en 04–06 el mapa visible va de y≈244 a y≈646 dp).
    fit: { bounds: [[Math.min(...lons), Math.min(...lats)], [Math.max(...lons), Math.max(...lats)]], padding: { top: 250, bottom: 300, left: 36, right: 36 } },
    bubbles: [[`bubble-${mode}-main`, `${main.properties.min} min`, mode, false], [`bubble-${mode}-alt`, `${alt.properties.min} min`, mode, true]],
    data: {
      routes: fc([
        ln(ac, { id: `${mode}-1`, mode, role: 'alt' }),
        ln(mc, { id: `${mode}-0`, mode, role: 'main' }),
        pt(mc[Math.floor(mc.length * 0.5)], { kind: 'bubble', image: `bubble-${mode}-main`, anchor: 'bottom-left' }),
        pt(ac[Math.floor(ac.length * 0.55)], { kind: 'bubble', image: `bubble-${mode}-alt`, anchor: 'top-right' }),
      ]),
      markers: fc([
        pt(mc[0], { kind: 'puck', accuracy_m: 12, lat: mc[0][1], heading: bearing(mc[0], mc[3]) }),
        pt(mc[mc.length - 1], { kind: 'dest' }),
      ]),
    },
  };
}

function navScene(mode, { zoom, pitch, frac }) {
  const mc = route(mode, 'main').geometry.coordinates;
  const k = Math.floor(mc.length * frac);
  const pos = mc[k], b = bearing(mc[k], mc[Math.min(k + 2, mc.length - 1)]);
  const markers = mode === 'coche'
    ? [pt(pos, { kind: 'nav-arrow', bearing: b })]
    : [pt(pos, { kind: 'puck', accuracy_m: 6, lat: pos[1], heading: b })];
  return {
    name: `nav-${mode}`,
    // Punto focal al 70 % de la altura (§7.3): padding superior = 0,4·H.
    camera: { center: pos, zoom, bearing: b, pitch, padding: { top: Math.round(0.4 * H), bottom: 0, left: 0, right: 0 } },
    data: {
      routes: fc([
        ln(mc.slice(0, k + 1), { id: `${mode}-0`, mode, role: 'traveled' }),
        ln(mc.slice(k), { id: `${mode}-0`, mode, role: 'main' }),
      ]),
      markers: fc([...markers, pt(mc[mc.length - 1], { kind: 'dest' })]),
    },
  };
}

// Marcadores propios (D-45): los 20 iconos en una rejilla 4×5 alrededor del centro (uno seleccionado, invertido), los
// tres tipos de guardado (estrella, Casa, Trabajo) y el puck y el pin de destino encima de un marcador: tienen que
// quedar por encima de los marcadores (grupo 26: user-markers debajo de pines, puck, flecha y pin).
function markersScene() {
  const keys = ['punto', 'corazon', 'banderin', 'mi_coche', 'tienda', 'cumbre', 'fuente', 'arbol', 'pesca', 'barco',
    'foto', 'cama', 'copa', 'compras', 'huella', 'grupo', 'maletin', 'llave', 'enchufe', 'peligro'];
  const names = { punto: 'Punto', mi_coche: 'Mi coche', fuente: 'Fuente vieja', cumbre: 'Cerro', copa: 'Bar Pepe',
    huella: 'Paseo de Luna', peligro: 'Bache' };
  const dLon = 1 / (111320 * Math.cos(CENTRO[1] * Math.PI / 180)), dLat = 1 / 111320;
  const at = (eastM, northM) => [CENTRO[0] + eastM * dLon, CENTRO[1] + northM * dLat];
  const users = keys.map((k, i) => {
    const col = i % 4, row = Math.floor(i / 4);
    return pt(at((col - 1.5) * 85, (1.9 - row) * 150), {
      id: `mk:${k}`, icon: k, ...(names[k] ? { label: names[k] } : {}), selected: k === 'fuente',
    });
  });
  // El seleccionado, el último (como MarkerFeatures.userMarkers).
  users.sort((a, b) => Number(a.properties.selected) - Number(b.properties.selected));
  return {
    name: 'marcadores-z16', camera: { center: CENTRO, zoom: 16 },
    data: {
      'user-markers': fc(users),
      saved: fc([
        pt(at(-110, -390), { id: 'osm:fav', name: 'Café Plaza', kind: 'fav' }),
        pt(at(0, -390), { id: 'osm:casa', name: 'Casa', kind: 'casa' }),
        pt(at(110, -390), { id: 'osm:trabajo', name: 'Trabajo', kind: 'trabajo' }),
      ]),
      markers: fc([
        pt(users.find((u) => u.properties.icon === 'punto').geometry.coordinates,
          { kind: 'puck', accuracy_m: 14, lat: CENTRO[1], heading: 35 }),
        pt(users.find((u) => u.properties.icon === 'copa').geometry.coordinates, { kind: 'dest' }),
      ]),
    },
  };
}

// Centro por defecto: Puerta del Sol (Madrid), el mismo que el estilo y el motor propio.
const CENTRO = [-3.7035, 40.4169];
const SCENES = [
  {
    name: 'centro-z16', camera: { center: CENTRO, zoom: 16 },
    data: { markers: fc([pt(CENTRO, { kind: 'puck', accuracy_m: 14, lat: CENTRO[1], heading: 35 })]) },
  },
  { name: 'casco-z18', camera: { center: [-3.7074, 40.4155], zoom: 18 } },
  { name: 'costa-z14', camera: { center: [2.1900, 41.3850], zoom: 14 } },
  plannerScene('coche'), plannerScene('pie'), plannerScene('bici'),
  navScene('coche', { zoom: 17, pitch: 45, frac: 0.3 }),
  navScene('pie', { zoom: 18, pitch: 0, frac: 0.4 }),
  markersScene(),
  // Transporte público (27-dic): estaciones desde z12–13, tranvía desde z15, accesos del metro desde z17.
  { name: 'transporte-madrid-z13', camera: { center: CENTRO, zoom: 13 } },
  { name: 'transporte-madrid-z15', camera: { center: CENTRO, zoom: 15 } },
  { name: 'transporte-madrid-z17', camera: { center: CENTRO, zoom: 17.3 } },
  { name: 'transporte-lisboa-z13', camera: { center: [-9.1393, 38.7106], zoom: 13 } },
  { name: 'transporte-lisboa-z15', camera: { center: [-9.1393, 38.7106], zoom: 15.3 } },
  { name: 'transporte-almeria-z15', camera: { center: [-2.4637, 36.8381], zoom: 15 } },
];

const want = process.argv.slice(2);
const server = await startServer(PORT);
const browser = await chromium.launch({ args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'] });
const ctx = await browser.newContext({ viewport: { width: Math.ceil(W), height: Math.ceil(H) }, deviceScaleFactor: DPR });
mkdirSync(OUT, { recursive: true });
let failures = 0;
for (const sc of SCENES.filter((s) => !want.length || want.includes(s.name))) {
  const page = await ctx.newPage();
  page.on('console', (m) => { if (m.type() === 'error') console.log(`  [${sc.name}] consola: ${m.text()}`); });
  const cam = sc.camera || { center: CENTRO, zoom: 16 };
  await page.goto(`http://127.0.0.1:${PORT}/?lon=${cam.center[0]}&lat=${cam.center[1]}&z=${cam.zoom}`);
  await page.waitForFunction(() => window.nm);
  await page.evaluate(() => window.nm.ready);
  await page.evaluate(async (sc) => {
    const { map, nm } = window;
    for (const b of sc.bubbles || []) await nm.bubble(...b);
    for (const [src, data] of Object.entries(sc.data || {})) await nm.set(src, data);
    // Encaje con zoom entero (floor): MapLibre escala el patrón de guiones con el zoom de la tesela, así que los
    // puntos de la ruta a pie solo son círculos exactos a zoom entero (entre enteros se alargan hasta 2×).
    if (sc.fit) {
      const cam = map.cameraForBounds(sc.fit.bounds, { padding: sc.fit.padding });
      map.jumpTo({ ...cam, zoom: Math.floor(cam.zoom), padding: sc.fit.padding });
    }
    else if (sc.camera) map.jumpTo({ ...sc.camera, padding: sc.camera.padding || { top: 0, bottom: 0, left: 0, right: 0 } });
  }, sc);
  await page.evaluate(() => window.nm.idle());
  await page.waitForTimeout(300);
  await page.evaluate(() => window.nm.idle());
  const errors = await page.evaluate(() => window.nmErrors);
  const file = resolve(OUT, `${sc.name}.png`);
  // Playwright recorta en px CSS enteros (412×920 → 1079×2410): se copia el lienzo del mapa (413×921 dp = 1082×2413 px)
  // a uno de 1080×2412 exactos.
  const png = await page.evaluate(({ w, h }) => {
    const out = document.createElement('canvas'); out.width = w; out.height = h;
    out.getContext('2d').drawImage(window.map.getCanvas(), 0, 0);
    return out.toDataURL('image/png').split(',')[1];
  }, { w: W_PX, h: H_PX });
  writeFileSync(file, Buffer.from(png, 'base64'));
  const z = await page.evaluate(() => window.map.getZoom().toFixed(2));
  console.log(`${sc.name}.png  z${z}${errors.length ? '  ERRORES: ' + [...new Set(errors)].join(' | ') : ''}`);
  if (errors.length) failures++;
  await page.close();
}
await browser.close();
server.close();
console.log(`sprite desde: ${[...used.sprite].join(', ') || '-'} · glifos desde: ${[...used.glyphs].join(', ') || '-'}`);
process.exit(failures ? 1 : 0);
