// Servidor HTTP local del banco de pruebas del estilo (T2.2).
//   node server.mjs [puerto]   → http://localhost:8765/?lat=40.4169&lon=-3.7035&z=16
// Sirve core-map/src/main/assets/ y reescribe asset:// del estilo a http://localhost:<puerto>/assets/.
// Sprites y glifos salen SOLO de assets/ (los genera T2.1 con tools/map_assets); si falta alguno, 404 y el
// render lo avisa. Los directorios de glifos llevan espacios («Noto Sans Regular»): se decodifica el %20.
import http from 'node:http';
import { readFile, stat } from 'node:fs/promises';
import { resolve, dirname, extname, normalize, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = resolve(HERE, '../..');
export const ASSETS = resolve(ROOT, 'core-map/src/main/assets');
const MIME = {
  '.json': 'application/json', '.png': 'image/png', '.pbf': 'application/x-protobuf', '.js': 'text/javascript',
  '.mjs': 'text/javascript', '.css': 'text/css', '.html': 'text/html; charset=utf-8', '.geojson': 'application/json',
  '.woff2': 'font/woff2', '.map': 'application/json',
};
export const used = { sprite: new Set(), glyphs: new Set() };

async function exists(p) { try { return (await stat(p)).isFile(); } catch { return false; } }
function inside(base, rel) {
  const p = normalize(resolve(base, rel));
  return p === base || p.startsWith(base + sep) ? p : null;
}

async function assetFile(rel) {
  const a = inside(ASSETS, rel);
  return a && await exists(a) ? { file: a, from: 'assets' } : null;
}

export async function styleFor(base) {
  const raw = await readFile(resolve(ASSETS, 'style/nothing-dark.json'), 'utf8');
  return raw.replaceAll('asset://', `${base}/assets/`);
}

export function startServer(port = 8765) {
  const srv = http.createServer(async (req, res) => {
    try {
      const url = new URL(req.url, `http://${req.headers.host}`);
      const path = decodeURIComponent(url.pathname);
      const send = (code, body, type) => { res.writeHead(code, { 'Content-Type': type, 'Cache-Control': 'no-store' }); res.end(body); };
      if (path === '/' || path === '/index.html') return send(200, await readFile(resolve(HERE, 'page/index.html')), MIME['.html']);
      if (path === '/style.json') return send(200, await styleFor(`http://${req.headers.host}`), MIME['.json']);
      if (path.startsWith('/assets/')) {
        const rel = path.slice('/assets/'.length);
        const hit = await assetFile(rel);
        if (!hit) return send(404, 'no existe: ' + rel, 'text/plain');
        if (rel.startsWith('sprites/')) used.sprite.add(hit.from);
        if (rel.startsWith('glyphs/')) used.glyphs.add(hit.from);
        return send(200, await readFile(hit.file), MIME[extname(hit.file)] || 'application/octet-stream');
      }
      const statics = [
        ['/vendor/', resolve(HERE, 'node_modules/maplibre-gl/dist')],
        ['/page/', resolve(HERE, 'page')],
        ['/fixtures/', resolve(HERE, 'fixtures')],
        ['/fuentes/', resolve(ROOT, 'fuentes')],
      ];
      for (const [prefix, dir] of statics) {
        if (path.startsWith(prefix)) {
          const f = inside(dir, path.slice(prefix.length));
          if (f && await exists(f)) return send(200, await readFile(f), MIME[extname(f)] || 'application/octet-stream');
        }
      }
      send(404, 'no encontrado', 'text/plain');
    } catch (e) {
      res.writeHead(500, { 'Content-Type': 'text/plain' }); res.end(String(e && e.stack || e));
    }
  });
  return new Promise((ok) => srv.listen(port, '127.0.0.1', () => ok(srv)));
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const port = Number(process.argv[2] || 8765);
  await startServer(port);
  console.log(`banco de pruebas: http://localhost:${port}/?lat=40.4169&lon=-3.7035&z=16`);
}
