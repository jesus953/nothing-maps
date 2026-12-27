# Third-party notices

This project bundles or ports the following third-party material. Libraries pulled in by Gradle keep their own
licences (listed at the end for convenience).

## Fonts (SIL Open Font License 1.1)

Doto, Space Grotesk, Space Mono and Noto Sans, bundled in `fuentes/`, `core-ui/src/main/res/font/` and (as SDF
glyph ranges generated from Noto Sans) in `core-map/src/main/assets/glyphs/`. Copyright notices and the full licence
text: [`fuentes/OFL.txt`](fuentes/OFL.txt).

## earcut (ISC)

`map-data/src/main/kotlin/com/nothingmaps/map/data/Earcut.kt` is a Kotlin port of Mapbox's earcut polygon
triangulation (https://github.com/mapbox/earcut).

```
ISC License

Copyright (c) 2016, Mapbox

Permission to use, copy, modify, and/or distribute this software for any purpose
with or without fee is hereby granted, provided that the above copyright notice
and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH
REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND
FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT,
INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS
OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER
TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF
THIS SOFTWARE.
```

## Glyph geometry of the Nothing Phone (2) (MIT)

`glyph/phone2_glyphs.svg` comes from the glyph-studio project; licence in
[`glyph/LICENSE-glyph-studio.txt`](glyph/LICENSE-glyph-studio.txt).

## font-maker (BSD)

`tools/map_assets/vendor/font-maker/` (build tool only, not shipped in the app); licence in
[`tools/map_assets/vendor/font-maker/LICENSE.txt`](tools/map_assets/vendor/font-maker/LICENSE.txt).

## Map data and online services

- Map data © OpenStreetMap contributors, available under the Open Database License (ODbL):
  https://www.openstreetmap.org/copyright
- Vector tiles: OpenFreeMap (https://openfreemap.org), OpenMapTiles schema (https://openmaptiles.org).
- Routing: Valhalla (MIT), public FOSSGIS server. Search: Photon by komoot (Apache-2.0).
- Weather: Open-Meteo (https://open-meteo.com, CC BY 4.0).
- Public transport (routes, lines and departures): Transitous (https://transitous.org), a community-run MOTIS
  service. Timetable data © the respective transport operators and agencies; sources and licences at
  https://transitous.org/sources/. The JSON responses under `transit-data/src/test/resources/transitous/` were
  recorded from this service.
- Speed cameras (`feature-navigation/src/main/assets/radares-es.json`): DGT (DATEX II), Servei Català de Trànsit
  and © OpenStreetMap contributors.
- The `.pbf` vector tiles and JSON responses under `testdata/` were recorded from these services and are
  © OpenStreetMap contributors (ODbL) / OpenMapTiles.

## Libraries (resolved by Gradle, not vendored)

- MapLibre Native for Android (BSD-2-Clause)
- AndroidX (Jetpack Compose, Car App Library, Room, DataStore, Navigation…), Dagger/Hilt, Retrofit, OkHttp,
  Kotlin and kotlinx libraries (Apache-2.0)
- OpeningHoursParser by Simon Poole (`ch.poole:OpeningHoursParser`)
- Google Play services location (Android SDK licence; not redistributed as source)
- Test only: JUnit (EPL-1.0), Robolectric (MIT), Roborazzi (Apache-2.0)

## Hera voice prompts (Complete edition only)

The 176 `app/src/completa/res/raw/hera_*.ogg` clips (Spanish turn-by-turn and speed-camera prompts) were generated
with Coqui XTTS v2, a model released under the Coqui Public Model License 1.0.0 (https://coqui.ai/cpml), which allows
non-commercial use only. **These clips may not be used for commercial purposes.** The voice is used with the
speaker's permission. The Apache-2.0 licence of this repository covers the code, not these clips. The basic edition
does not include them.
