# Nothing Maps

An Android navigation app with the look of Nothing OS: monochrome UI, dot-matrix type and red accents, for the
phone and for Android Auto. It uses open map data only (OpenStreetMap), has no account, no ads and no tracking.

> **Unofficial fan project — not affiliated with Nothing Technology Limited.** "Nothing", "Glyph" and
> "Nothing Phone" are trademarks of Nothing Technology Limited, used here only to describe the visual style. This app
> is not endorsed by, sponsored by or connected with Nothing in any way.

## Screenshots

<p>
<img src="docs/screenshots/aa-neoncoast-day-rain.webp" alt="Daytime rain with distance fog" title="Daytime rain with distance fog" width="49%">
<img src="docs/screenshots/aa-neoncoast-day-route.webp" alt="Neon Coast by day: soft haze, pink route and arrival card" title="Neon Coast by day: soft haze, pink route and arrival card" width="49%">
<img src="docs/screenshots/aa-neoncoast-dusk-route.webp" alt="Dusk palette with a slight-right maneuver card" title="Dusk palette with a slight-right maneuver card" width="49%">
<img src="docs/screenshots/aa-neoncoast-fog.webp" alt="Dense fog weather mode" title="Dense fog weather mode" width="49%">
<img src="docs/screenshots/aa-neoncoast-night-controls.webp" alt="On-map controls and POI markers" title="On-map controls and POI markers" width="49%">
<img src="docs/screenshots/aa-neoncoast-night-rain.webp" alt="Night rain in the Neon Coast skin" title="Night rain in the Neon Coast skin" width="49%">
<img src="docs/screenshots/aa-neoncoast-night-route.webp" alt="Neon Coast at night, with maneuver card and route line" title="Neon Coast at night, with maneuver card and route line" width="49%">
<img src="docs/screenshots/aa-nothing-world-idle.webp" alt="Home screen in Android Auto with search and voice" title="Home screen in Android Auto with search and voice" width="49%">
<img src="docs/screenshots/app-icon-variants.webp" alt="App icon variants" title="App icon variants" width="49%">
<img src="docs/screenshots/phone-routes-screen.webp" alt="Record a free route on foot or by bike" title="Record a free route on foot or by bike" width="49%">
</p>

*Android Auto screenshots were taken with the Desktop Head Unit (DHU).*

## Features

- **Phone app**: explore the map, search places and addresses, plan routes by car, on foot or by bike, and get
  turn-by-turn navigation with voice prompts, speed-camera alerts (Spain), saved places and lists, and trip recording.
- **Public transport**: metro, train, tram, bus and ferry stops on the map. Tap a stop to see its lines and next
  departures, or plan a door-to-door trip by public transport with line colours, stop names, platforms and transfers.
  Timetables come from [Transitous](https://transitous.org) and are only requested when you ask for them (nothing
  runs in the background). Coverage depends on the feeds Transitous has for each city.
- **Languages**: English, Spanish and Portuguese (Brazil and Portugal). The app follows the phone's language, or the
  per-app language setting on Android 13+.
- **Android Auto**: a full navigation app in the car (Car App Library navigation templates) with search, voice
  search, route preview, turn-by-turn guidance and its own map drawn on the car screen.
- **Custom OpenGL engine** (`:map-engine`): a small OpenGL ES 3 renderer that draws OpenStreetMap vector tiles
  directly (tile decoding, triangulation, 3D buildings, sky, fog), used for the map skins on the phone and in the car.
- **Map skins**:
  - **Nothing**: the default dark, monochrome style (MapLibre).
  - **Neon Coast**: a neon, retro-coastal minimap style with a chase camera, soft low buildings and hazy horizon.
- **Dynamic time and weather**: skins follow the real sun position (dawn, day, dusk, night) and the local weather
  (clear, cloudy, rain, fog) from Open-Meteo, or can be fixed by hand from the car settings. A demo mode drives a
  short route through central Madrid to show it off without GPS.

## Editions

Each release has two APKs. They share the package name, so install one or the other.

| | **Nothing Maps** (recommended) | **Nothing Maps Complete** |
|---|---|---|
| Download | [`nothing-maps-basic.apk`](https://github.com/jesus953/nothing-maps/releases/latest/download/nothing-maps-basic.apk) | [`nothing-maps-complete.apk`](https://github.com/jesus953/nothing-maps/releases/latest/download/nothing-maps-complete.apk) |
| Voice prompts | Soft chime + the system's text-to-speech | Recorded **Hera** voice (Spanish) |
| Screen mirror | — | Hidden in the car settings (tap *Version* 7 times) |
| Extra permissions | — | Screen capture + an accessibility service |
| Koodous scan | Coming soon (this is the one we scan) | Not the recommended download (see below) |

**Screen mirror (Complete only).** Shows the phone screen on the car display and repeats your taps on the phone. It
**only works while the car is parked**: it pauses as soon as the phone's GPS speed goes over ~5 km/h and resumes after
a few seconds stopped. To repeat taps it uses an accessibility service ("Car touches") that only injects taps and does
not read the screen. Screen capture plus accessibility is also a pattern used by malware, so antivirus scanners may
flag this edition; that is why the scanned, recommended download is the basic one.

**Hera voice (Complete only).** The clips were generated with Coqui XTTS and are for **non-commercial use only**
(Coqui Public Model License); see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Android Auto

**Android Auto: installing the APK with KingInstaller is mandatory for the app to appear in Android Auto.**

Android Auto only lists apps that it considers installed from Google Play. An APK installed any other way (browser,
file manager, `adb install`) will run on the phone but will not show up in the car. KingInstaller installs the APK
so that Android Auto accepts it. After installing, open Android Auto → *Customize launcher* and enable Nothing Maps
if it is not visible.

## Building

Requirements: Android Studio (or JDK 17+) and the Android SDK (compileSdk 37, minSdk 29). The project uses the Gradle
wrapper, so no separate Gradle install is needed.

```bash
# Debug APKs (signed with the standard Android debug key)
./gradlew assembleGenericBasicaDebug       # basic edition
./gradlew assembleGenericCompletaDebug     # Complete edition (screen mirror + Hera voice)

# Release APKs
./gradlew assembleGenericBasicaRelease assembleGenericCompletaRelease

# Unit tests of every module and edition
./gradlew testDebugUnitTest testGenericDebugUnitTest testBasicaDebugUnitTest testCompletaDebugUnitTest \
          testGenericBasicaDebugUnitTest testGenericCompletaDebugUnitTest :core-model:test :map-data:test
```

The APKs end up in `app/build/outputs/apk/genericBasica/` and `app/build/outputs/apk/genericCompleta/`. The
edition is a product flavor (`basica` / `completa`, in `:app` and `:feature-auto`): the screen mirror lives in
`feature-auto/src/completa/` and the voice clips in `app/src/completa/res/raw/`. The build is `arm64-v8a` only.

**Signing.** Release builds are signed with your own key if a `keystore.properties` file exists in the project root:

```properties
storeFile=/absolute/path/to/your.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without it, the release APK is signed with the local Android debug key so it can still be installed for testing.
Never commit `keystore.properties` or keystores (they are in `.gitignore`).

**Flavors.** `generic` is the normal APK. `nothing` is reserved for a future Glyph interface integration for the
Nothing Phone (2): the `glyph-code` module exists but is not wired into the app yet, and it needs the Glyph Developer
Kit AAR from Nothing (not included; see `glyph-code/README.md`).

## Project layout

| Module | What it does |
|---|---|
| `app` | Activity, navigation graph, dependency injection |
| `core-model` | Domain model and pure logic (routing, navigation engine, formatting) |
| `core-ui` | Nothing-style design system (Compose components, icons, palette, fonts) |
| `core-map` | MapLibre map, style and overlays |
| `map-data`, `map-engine` | Vector tile decoding and the custom OpenGL ES renderer with its skins |
| `transit-data` | Public transport client (Transitous / MOTIS API): trips, lines and departures |
| `feature-*` | Search, place sheet, routes, navigation, saved places, settings, Android Auto |
| `glyph-code` | Glyph interface integration (work in progress, not used by the app yet) |
| `tools/` | Asset generators (icons, map glyphs, style preview, speed cameras, DHU profiles) |

## Map data and attribution

- Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), available under the ODbL.
- Vector tiles from [OpenFreeMap](https://openfreemap.org) using the [OpenMapTiles](https://openmaptiles.org) schema.
- Map rendering on the phone by [MapLibre Native](https://maplibre.org).
- Routing by [Valhalla](https://github.com/valhalla/valhalla) (public FOSSGIS server), search by
  [Photon](https://photon.komoot.io) (komoot), weather by [Open-Meteo](https://open-meteo.com).
- Public transport trips, lines and departures by [Transitous](https://transitous.org); timetable data © the
  respective operators and agencies ([sources](https://transitous.org/sources/)).
- Speed cameras: DGT (DATEX II), Servei Català de Trànsit and OpenStreetMap.

The public servers above are run by volunteers and companies for free; please be gentle with them.

## License

The source code is released under the [Apache License 2.0](LICENSE). Bundled fonts are under the SIL Open Font
License 1.1 (`fuentes/OFL.txt`), and other third-party material keeps its own licence: see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

## En español

**Nothing Maps** es una app de navegación para Android con la estética de Nothing OS, para el móvil y para Android
Auto, con datos abiertos de OpenStreetMap y sin cuentas, anuncios ni rastreo. Es un **proyecto no oficial de un
fan, sin relación con Nothing Technology Limited**.

- Buscar sitios, planificar rutas en coche, a pie o en bici y navegar con voz y avisos de radares.
- Transporte público: paradas de metro, tren, tranvía, bus y ferri en el mapa, las líneas y próximas salidas de cada
  parada, y rutas puerta a puerta con nombres de paradas, andenes y transbordos. Los horarios son de
  [Transitous](https://transitous.org) y solo se piden cuando tú los pides.
- Interfaz en español, inglés y portugués (Brasil y Portugal).
- Android Auto completo: búsqueda, búsqueda por voz, vista previa y navegación con mapa propio en la pantalla del coche.
- Motor OpenGL propio con dos skins: **Nothing** (oscura y monocroma) y **Neon Coast** (minimapa de neón de estilo
  retro costero), con hora del día y clima reales.
- **Android Auto: para que la app aparezca en Android Auto es obligatorio instalar el APK con KingInstaller.**
- **Dos versiones**: *Nothing Maps* (la recomendada, la que se analiza en Koodous) y *Nothing Maps Completa*, que añade la
  voz grabada de Hera (solo uso no comercial) y el espejo de pantalla escondido en los ajustes del coche (7 toques en
  «Versión»). El espejo **solo funciona con el coche parado** y usa la captura de pantalla y un servicio de
  accesibilidad, por eso algún antivirus puede marcar esa versión.
- Compilar: `./gradlew assembleGenericBasicaDebug` o `assembleGenericCompletaDebug` (o sus `…Release`). Para firmar con tu clave, crea
  `keystore.properties` en la raíz (nunca lo subas).
