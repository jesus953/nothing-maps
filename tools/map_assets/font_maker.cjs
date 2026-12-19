// Genera los PBF de glifos SDF de MapLibre con @maplibre/font-maker (su build WASM oficial,
// vendorizado en vendor/font-maker/) desde Node, sin navegador.
//
//   node font_maker.cjs <dir_salida_fontstack> <fuente1.ttf> [fuente2.ttf ...]
//
// Escribe los 256 rangos <inicio>-<fin>.pbf (0-255 ... 65280-65535), igual que la web de font-maker:
// MapLibre Native pide un rango por cada bloque de 256 codepoints que aparezca en una etiqueta, y un
// fichero ausente deja esa tesela sin etiquetas, así que se generan todos (los vacíos pesan ~30 B).
'use strict';
const fs = require('fs');
const path = require('path');

const [outDir, ...fonts] = process.argv.slice(2);
if (!outDir || fonts.length === 0) {
  console.error('uso: node font_maker.cjs <dir_salida> <fuente.ttf> [...]');
  process.exit(2);
}

// El JS de Emscripten 1.39 usa fetch() para el .wasm si existe (Node >= 18 lo tiene) y falla con
// rutas locales; sin fetch cae a fs.readFileSync(__dirname/sdfglyph.wasm).
const savedFetch = globalThis.fetch;
globalThis.fetch = undefined;
const M = require('./vendor/font-maker/sdfglyph.js');

function cString(ptr) {
  let end = ptr;
  while (M.HEAPU8[end]) end++;
  return Buffer.from(M.HEAPU8.subarray(ptr, end)).toString('utf8');
}

M.onRuntimeInitialized = () => {
  globalThis.fetch = savedFetch;
  const stack = M.ccall('create_fontstack', 'number', ['number'], [0]);
  const faces = [];
  for (const f of fonts) {
    const buf = fs.readFileSync(f);
    const ptr = M._malloc(buf.length);
    M.HEAPU8.set(buf, ptr);
    faces.push(ptr);
    M.ccall('fontstack_add_face', null, ['number', 'number', 'number'], [stack, ptr, buf.length]);
  }
  const namePtr = M.ccall('fontstack_name', 'number', ['number'], [stack]);
  const name = cString(namePtr);
  fs.mkdirSync(outDir, { recursive: true });
  let total = 0;
  for (let start = 0; start < 65536; start += 256) {
    const g = M.ccall('generate_glyph_buffer', 'number', ['number', 'number'], [stack, start]);
    const data = M.ccall('glyph_buffer_data', 'number', ['number'], [g]);
    const size = M.ccall('glyph_buffer_size', 'number', ['number'], [g]);
    fs.writeFileSync(path.join(outDir, `${start}-${start + 255}.pbf`), Buffer.from(M.HEAPU8.subarray(data, data + size)));
    total += size;
    M.ccall('free_glyph_buffer', null, ['number'], [g]);
  }
  for (const p of faces) M._free(p);
  M._free(namePtr);
  M.ccall('free_fontstack', 'number', ['number'], [stack]);
  console.log(`${path.basename(outDir)}: 256 rangos, ${total} B (nombre interno font-maker: "${name}")`);
};
