# testdata/

Recursos de test compartidos por `:core-model` y los `:feature-*` (respuestas grabadas de las APIs
externas y trazas de ejemplo), para que los tests no dependan de red.

Convención de subcarpetas (se crean según haga falta, cada agente añade las suyas sin tocar las de otro):

- `valhalla/` — respuestas JSON de `/route`, `/height` y `/trace_attributes` (Valhalla), una por caso de
  prueba (p. ej. `olmar_nira_coche.json`, `ruta_con_rotonda.json`). Usadas por `:feature-routes`,
  `:feature-navigation` (recálculo, `TraceSimulator`) y `tools/style-preview/render.mjs` (T2.2).
- `photon/` — respuestas de búsqueda de Photon para `:feature-search`. Las `search_*_olmar.json` de negocios (iglesia, movistar, puertas de nira…) se grabaron con `zoom=14&location_bias_scale=0.2&limit=20` y User-Agent propio, cerca de Olmar (37.1524, -1.8945).
- `osm/` — etiquetas de elementos de la API de OpenStreetMap (`api/0.6/{node|way|relation}/{id}.json`) para la ficha de `:feature-search` (`OsmPlaceDetailsRepository`).
- `nominatim/` — respuestas de ficha (reverse/details) para `:feature-place`.
- `polylines/` — geometrías codificadas en polyline6 sueltas, para tests de `RouteGeometry`/`Polyline6`.

Formato: JSON tal cual lo devuelve la API real (sin recortar campos), UTF-8, sin BOM. El nombre de fichero
describe el caso, en minúsculas y con guiones bajos. Los módulos Android los leen como recurso de test
(`src/test/resources` o, si el módulo es JVM puro como `:core-model`, con
`File("../testdata/…").readText()` relativo a la raíz del proyecto — cada test que lo use debe poder
correr desde cualquier directorio de trabajo, por lo que resuelve la ruta buscando `testdata/` hacia
arriba desde `user.dir` en vez de asumirla fija).
