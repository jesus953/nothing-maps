# Módulo `:glyph` — guiado por luces con los Glyphs reales del Phone (2)

Código listo para copiar en el proyecto Android (brief §11). No depende del resto de la app: la app le pasa
un `Flow<GlyphNavInput>` (derivado de su `NavigationState`) y un `Flow<Boolean>` con el estado del botón.

## Integración en 5 pasos
1. Copia esta carpeta como módulo `glyph/` y añade `include(":glyph")` en `settings.gradle.kts`.
2. Descarga el AAR del Glyph Developer Kit (repo oficial `Nothing-Developer-Programme/Glyph-Developer-Kit`) en `glyph/libs/glyph-developer-kit.aar`.
   Compila con el flavor `nothing` en el Phone (2) y con `generic` en cualquier otro móvil (sin SDK).
3. Depuración en el móvil (48 h, repetir cuando caduque): `adb shell settings put global nt_glyph_interface_debug_enable 1`.
4. En la pantalla de navegación:
   ```kotlin
   val session = GlyphNavigationSession(GlyphControllerFactory.create(context), viewModelScope, GlyphNavigationMapper(mirror = prefs.mirror.first()))
   session.bind(
       input = navigationState.map { it.toGlyphInput() },          // ver abajo
       enabled = prefs.enabledFor(mode),                            // botón por modo (coche OFF por defecto)
   )
   // en onCleared / al cerrar la navegación: session.stop()
   ```
   ```kotlin
   fun NavigationState.toGlyphInput() = GlyphNavInput(
       mode = mode.toGlyphMode(), maneuver = currentManeuver.kind.toGlyphKind(),
       distanceToManeuverM = distanceToManeuverM, offRoute = offRoute, recalculating = recalculating, arrived = arrived,
   )
   ```
5. Barra inferior de navegación: `GlyphToggleButton(enabled, available = session.available && showButton, onToggle = { prefs.setEnabled(mode, !enabled) })`
   colocado a la izquierda del botón de silenciar voz (ver maquetas `07_nav_coche.png` / `08_nav_pie.png`).

## Reglas
- El guiado por Glyph **no depende de la postura del móvil**: se activa/desactiva con el botón (y se recuerda por modo). En coche viene apagado.
- Las luces complementan al TTS, nunca lo sustituyen.
- El SDK solo funciona con la app en primer plano: la sesión se abre en la Activity de navegación y se cierra al salir (`stop()`).
- `GlyphNavigationMapper` es puro (sin Android): tests en `src/test`. Ajusta los umbrales ahí si en pruebas reales se encienden demasiado pronto/tarde.
- Si el arco C1 no responde a `displayProgress`, comprueba que el frame incluye los 16 canales `Phone2.C1` (ya se añaden en `NothingGlyphController.render`).
- Pantalla de calibración (pendiente): reproduce cada frame 2 s (`IDLE`, dirección, cuenta atrás, rotonda, llegada) y ofrece el interruptor `mirror`.
