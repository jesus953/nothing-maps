// Comprueba con el motor de expresiones de MapLibre (style-spec) el filtro «ocultar negocios» que aplica
// core-map (PoiVisibility.hideBusinessesJson) sobre class/subclass reales de OpenMapTiles, y que el filtro de la
// capa `pois` del estilo deja pasar cada uno de esos POIs con icono.
//   node check-business-filter.mjs   → código de salida 1 si algo no cuadra
import { readFileSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import * as spec from '@maplibre/maplibre-gl-style-spec';

const HERE = dirname(fileURLToPath(import.meta.url));
const style = JSON.parse(readFileSync(resolve(HERE, '../../core-map/src/main/assets/style/nothing-dark.json'), 'utf8'));
const always = style.metadata['nm:poi-siempre-clases'];
const alwaysSub = style.metadata['nm:poi-siempre-subclases'];
const q = (l) => JSON.stringify(l);
// Misma cadena que PoiVisibility.hideBusinessesJson() en Kotlin.
const hide = JSON.parse(`["match",["get","class"],${q(always)},true,["match",["get","subclass"],${q(alwaysSub)},true,false]]`);

const evalFilter = (filter, props) => {
  const f = spec.featureFilter(filter, 'layers[0].filter');
  return f.filter({ zoom: 15 }, { type: 'Point', properties: props, id: 1 });
};
const pois = style.layers.find((l) => l.id === 'pois');
const combined = ['all', pois.filter, hide];

// [class, subclass, ¿negocio?]
const samples = [
  ['place_of_worship', 'christian', false], ['castle', 'castle', false], ['castle', 'ruins', false],
  ['museum', 'museum', false], ['monument', 'monument', false], ['attraction', 'viewpoint', false],
  ['attraction', 'attraction', false], ['art_gallery', 'artwork', false], ['beach', 'beach', false], ['park', 'park', false],
  ['town_hall', 'townhall', false], ['parking', 'parking', false], ['bus', 'bus_stop', false], ['school', 'school', false],
  ['hospital', 'hospital', false], ['theatre', 'theatre', false],
  ['shop', 'mobile_phone', true], ['clothing_store', 'clothes', true], ['grocery', 'supermarket', true],
  ['bar', 'bar', true], ['beer', 'pub', true], ['restaurant', 'restaurant', true], ['fast_food', 'fast_food', true],
  ['cafe', 'cafe', true], ['bakery', 'bakery', true], ['ice_cream', 'ice_cream', true], ['bank', 'bank', true],
  ['atm', 'atm', true], ['lodging', 'hotel', true], ['pharmacy', 'pharmacy', true], ['fuel', 'fuel', true],
  ['hairdresser', 'hairdresser', true], ['office', 'telecommunication', true], ['dentist', 'dentist', true],
];
let bad = 0;
for (const [cls, sub, business] of samples) {
  const props = { class: cls, subclass: sub, name: 'Nombre' };
  const shownOn = evalFilter(pois.filter, props);
  const shownOff = evalFilter(combined, props);
  if (!shownOn) { console.log(`FALLO: ${cls}/${sub} no se ve ni con el ajuste activado`); bad++; }
  if (business && shownOff) { console.log(`FALLO: negocio ${cls}/${sub} sigue visible con el ajuste apagado`); bad++; }
  if (!business && !shownOff) { console.log(`FALLO: emblemático ${cls}/${sub} desaparece con el ajuste apagado`); bad++; }
}
// Aparcamientos (cliente, 8-oct): sin nombre solo en su capa de z17; plazas sueltas y entradas, nunca.
const parkingZ17 = style.layers.find((l) => l.id === 'pois-parking-sin-nombre');
if (evalFilter(pois.filter, { class: 'parking', subclass: 'parking' })) { console.log('FALLO: parking sin nombre en pois'); bad++; }
if (!parkingZ17 || parkingZ17.minzoom !== 17 || !evalFilter(parkingZ17.filter, { class: 'parking', subclass: 'parking' })) {
  console.log('FALLO: parking sin nombre no sale a z17'); bad++;
}
for (const sub of ['parking_space', 'parking_entrance']) {
  for (const l of [pois, parkingZ17]) {
    if (evalFilter(l.filter, { class: 'parking', subclass: sub, name: 'x' }) || evalFilter(l.filter, { class: 'parking', subclass: sub })) {
      console.log(`FALLO: ${sub} visible en ${l.id}`); bad++;
    }
  }
}
// Sin icono (p. ej. papeleras) no se ve nunca.
if (evalFilter(pois.filter, { class: 'waste_basket', subclass: 'waste_basket' })) { console.log('FALLO: waste_basket visible'); bad++; }
// Transporte público (27-dic): es infraestructura, nunca se oculta; cada tipo sale desde su zoom y en una sola capa.
const at = (layerId, zoom, props, withHide = false) => {
  const l = style.layers.find((x) => x.id === layerId);
  if (zoom < (l.minzoom ?? 0) || zoom >= (l.maxzoom ?? 99)) return false;
  const f = spec.featureFilter(withHide ? ['all', l.filter, hide] : l.filter, 'layers[0].filter');
  return f.filter({ zoom }, { type: 'Point', properties: props, id: 1 });
};
const layersAt = (zoom, props, withHide) => ['pois-accesos', 'pois', 'pois-parking-sin-nombre', 'pois-destacados', 'pois-estaciones']
  .filter((id) => at(id, zoom, props, withHide)).join('+');
// [class, subclass, rank, zoom, capas esperadas]
const transit = [
  ['railway', 'subway', 2, 12, ''], ['railway', 'subway', 40, 13, 'pois-estaciones'], ['railway', 'subway', 2, 13, 'pois-estaciones'],
  ['railway', 'subway', 2, 14, 'pois'], ['railway', 'subway', 40, 16, 'pois'],
  ['railway', 'station', 2, 12, 'pois-estaciones'], ['railway', 'station', 9, 12, ''], ['railway', 'station', 9, 13, 'pois-estaciones'],
  ['railway', 'halt', 30, 13, 'pois-estaciones'], ['railway', 'halt', 30, 15, 'pois'],
  ['ferry_terminal', 'ferry_terminal', 1, 12, 'pois-estaciones'], ['ferry_terminal', 'ferry_terminal', 20, 14, 'pois'],
  ['railway', 'tram_stop', 1, 13, ''], ['railway', 'tram_stop', 1, 14, ''], ['railway', 'tram_stop', 30, 15, 'pois'],
  ['aerialway', 'station', 3, 13, 'pois-destacados'], ['aerialway', 'station', 30, 14, 'pois'],
  ['entrance', 'subway_entrance', 50, 16, ''], ['entrance', 'subway_entrance', 50, 17, 'pois-accesos'],
  ['entrance', 'train_station_entrance', 50, 18, 'pois-accesos'], ['entrance', 'main', 50, 18, ''],
  ['bus', 'bus_stop', 3, 13, 'pois-destacados'], ['bus', 'bus_stop', 30, 14, 'pois'],
];
for (const [cls, sub, rank, zoom, expected] of transit) {
  for (const withHide of [false, true]) {
    const got = layersAt(zoom, { class: cls, subclass: sub, rank, name: 'Nombre' }, withHide);
    if (got !== expected) {
      console.log(`FALLO: ${cls}/${sub} rank ${rank} z${zoom}${withHide ? ' (negocios ocultos)' : ''}: capas «${got}», esperado «${expected}»`);
      bad++;
    }
  }
}
console.log(`${transit.length} casos de transporte comprobados`);
console.log(`${samples.length} POIs comprobados, ${bad} fallos; pois minzoom ${pois.minzoom}`);
process.exit(bad ? 1 : 0);
