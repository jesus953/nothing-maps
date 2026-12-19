# Herramientas del DHU (Desktop Head Unit) — T9.2

Ver `docs/plan-auto.md` §5.1 para el procedimiento completo. Resumen práctico.

## Requisitos (una vez)
1. `sdkmanager "extras;google;auto"` (con `JAVA_HOME` = JBR de Android Studio) instala
   `%ANDROID_HOME%\extras\google\auto\desktop-head-unit.exe`.
   - Comprobado el 2026-09-26: `sdkmanager --list` sigue ofreciendo la revisión **2.0**, la misma
     que ya está instalada. No hay una versión más nueva que probar.
2. En el Phone (2) (lo hace el cliente, una vez): Android Auto → «Versión» ×10 → ⋮ → Ajustes para
   desarrolladores → activar **«Fuentes desconocidas»**.
3. En cada sesión, en el móvil: Android Auto → ⋮ → **«Iniciar servidor de la unidad principal»**.
   Si se cierra Android Auto en el móvil, el servidor se apaga y el DHU se queda con la pantalla
   en negro o se cae solo. (El 2026-09-26 el servidor ya estaba activo de una sesión anterior del
   cliente y `dhu.ps1` conectó a la primera sin que nadie tocara el móvil.)

## Corrección importante: el DHU SÍ tiene consola por stdin
Una investigación anterior (ola 0 de T9.0/T9.2) concluyó que esta build (v2.0-windows,
2022-03-30) no obedecía comandos por su entrada estándar. **Es incorrecto.** La causa real: el
primer `WriteLine()` de un `StreamWriter` de .NET antepone un BOM UTF-8 invisible (U+FEFF); el
DHU lo trata como parte del texto y responde `"<BOM>comando" no es un comando conocido`. A partir
del **segundo** comando enviado, la consola funciona perfectamente:
- `screenshot <ruta.png>` deja un PNG real con el contenido de la ventana (comprobado a 800×480 y
  a 1920×1080, tamaños de fichero de cientos de KB, no capturas en negro).
- `quit` cierra el proceso solo (sale de `WaitForExit` sin necesitar matar el proceso).
- `tap x y` simula un toque; sirve para navegar el lanzador y abrir apps sin tocar el móvil.
- `keycode home` vuelve al lanzador de apps.
- `help` (como segundo comando, no el primero) imprime la lista completa: `dpad ...`,
  `night`/`day`/`daynight`/`nightday`, `restrict none|all`, `focus audio|nav|video|video toggle`,
  `fuel`/`range`/`lowfuel`, `keycode home|back|call|endcall|search|media_*|navigation|tel`,
  `mic begin|play|repeat|reject`, `accel|compass|gyro|location|odometer|speed`,
  `help|quit|exit|licenses|sleep|screenshot`, `tollcard insert|remove`, `tap x y`.

`tools/auto/dhu.ps1` ya se encarga de mandar un comando de relleno (`help`) como primer envío
para absorber el BOM; **los `-Commands` que le pases se ejecutan todos tal cual, de verdad**, no
hace falta trabajar alrededor del problema al llamarlo.

`tools/auto/capture-window.ps1` (PrintWindow/BitBlt sobre la ventana) se deja en el repo como
alternativa manual/de respaldo por si una build futura no tuviera consola, pero **no hace falta
con la versión instalada**: usa el comando `screenshot` de la consola en su lugar.

## Uso de `dhu.ps1`
```powershell
powershell -File tools\auto\dhu.ps1 -Config 800x480 `
  -Commands "screenshot docs\capturas\auto\t9.0-lanzador-800x480.png","quit"

powershell -File tools\auto\dhu.ps1 -Config 1920x720 `
  -Commands "screenshot docs\capturas\auto\t9.0-lanzador-1920x720.png","quit"
```
El script:
1. `adb forward tcp:5277 tcp:5277`.
2. Lanza `desktop-head-unit.exe -c tools\auto\dhu-<Config>.ini`.
3. Espera hasta 30 s a que aparezca la ventana `Android Auto - Desktop Head Unit`.
4. Manda un comando de relleno para absorber el BOM y ejecuta la lista de `-Commands` en orden,
   cada uno literal por la consola del DHU.
5. Al terminar (incluso si algo falla): cierra el DHU si sigue vivo (`quit`, o `Stop-Process` si
   no responde) y hace `adb forward --remove tcp:5277`.

Requiere `ANDROID_HOME`/`ANDROID_SDK_ROOT`, o en su defecto lee `sdk.dir` de `local.properties`.
Admite cualquier comando de consola en `-Commands`, no solo `screenshot`/`quit` — ver la lista de
`help` arriba. Ejemplo para navegar el lanzador y abrir una app sin tocar el móvil (coordenadas
válidas para el layout de apps del Phone (2) el 2026-09-26; si cambia el número/orden de apps
instaladas hay que volver a localizarlas con un `screenshot` intermedio):
```powershell
powershell -File tools\auto\dhu.ps1 -Config 800x480 -DelayMs 800 -Commands `
  "keycode home", "tap 44 440", "tap 44 366", "tap 44 366", `
  "screenshot docs\capturas\auto\lanzador.png", `
  "tap 155 320", `
  "screenshot docs\capturas\auto\stub.png", `
  "quit"
```
(`tap 44 440` abre la rejilla de apps; los dos `tap 44 366` bajan de página hasta la fila donde
está «Nothing Maps»; `tap 155 320` toca su icono. A 1920×720 el icono de rejilla está en la franja
lateral, abajo del todo, y conviene `keycode home` en vez de `tap` sobre la franja para volver
limpio al lanzador entre apps.)

## Capturar a mano (respaldo, no hace falta con esta versión)
```powershell
powershell -File tools\auto\capture-window.ps1 -OutFile docs\capturas\auto\captura.png
```
Si no encuentra la ventana, lista los títulos de ventana visibles para depurar.

## Los `.ini`
- `dhu-800x480.ini`: `resolution = 800x480` (pantalla de referencia estrecha).
- `dhu-1920x720.ini`: esta build del DHU solo valida resoluciones estándar en `resolution`, así
  que se usa `1920x1080` (16:9 completo); el host reserva ~180 px arriba/abajo de barras del
  sistema, dejando ~1920×720 de contenido real (equivalente a la pantalla ancha de referencia).

## Conducción simulada (D-38)
```
adb shell dumpsys activity service com.nothingmaps.app/com.nothingmaps.feature.auto.NothingCarAppService AUTO_DRIVE
```
Debe disparar `onAutoDriveEnabled()` en el `Session`, que a su vez habilita
`LocationSimulation.enable()` (solo en debug). Solo tiene efecto con la app abierta en el coche
(DHU) y con una navegación en curso.

## Logs
```
adb logcat -s CarApp CarAppService NothingMaps MapLibre AndroidRuntime
```

## Cerrojos y orden al terminar
- `tools/auto/dhu.ps1` usa `adb`: coordínate con `.adb-turno` como el resto de agentes (créalo
  antes de tocar el teléfono/DHU, bórralo siempre al acabar).
- Al terminar la sesión de DHU: `quit` (o deja que `dhu.ps1` lo cierre), «Detener servidor» en el
  móvil, `adb forward --remove tcp:5277` (lo hace `dhu.ps1` en su `finally`), borrar `.adb-turno`.

## Pendiente
- Emulador de Android Auto del propio móvil del cliente (segunda comprobación en T9.9): pendiente
  de saber qué app usa el cliente para eso. No bloquea T9.0/T9.2.

## Pantalla flotante de 10,25" (8:3)
`dhu-1920x720-8x3.ini`: pantalla flotante de 10,25" (8:3) → vídeo 1920x1080 con `margins = 180,180,0,0` (1920x720 útiles) a
200 dpi. Ojo: esta build del DHU lee `margins` como **arriba,abajo,izquierda,derecha**. Probado el 8-oct: Inicio, vista
previa, navegación y resumen se ven bien.
