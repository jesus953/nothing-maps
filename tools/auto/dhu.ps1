<#
.SYNOPSIS
  Arranca el Desktop Head Unit (DHU) de Android Auto, ejecuta los comandos pedidos por su
  consola y lo cierra. Ver plan-auto.md §5.1 (T9.2).

.DESCRIPTION
  La consola del DHU instalado (`extras;google;auto`, v2.0-windows, build 2022-03-30) SI
  responde a comandos por su entrada estandar -- una investigacion anterior (T9.0/T9.2, ola 0)
  concluyo lo contrario porque el primer WriteLine() de un StreamWriter de .NET antepone un BOM
  UTF-8 (U+FEFF) invisible; el DHU lo interpreta como parte del texto y responde
  `"<BOM>comando" no es un comando conocido`. A partir del SEGUNDO comando enviado, todo
  funciona: "screenshot <ruta>" deja un PNG real (comprobado con capturas de 800x480 y
  1920x1080 con contenido correcto), "quit" cierra el proceso solo (sale con WaitForExit sin
  necesitar Stop-Process), "tap x y" simula un toque en la superficie.

  Por eso este script SIEMPRE manda un comando de "relleno" (inofensivo, "help") como primer
  envio para absorber el BOM, y luego manda cada entrada de -Commands tal cual, literalmente,
  por la entrada estandar del proceso -- ya no usa PrintWindow/BitBlt para las capturas.

  `tools/auto/capture-window.ps1` (PrintWindow/BitBlt) se deja como alternativa manual/de
  respaldo por si una build futura del DHU no tuviera consola, pero YA NO hace falta con la
  version instalada.

  Comandos de consola relevantes (ver `help` dentro del DHU para la lista completa):
    dpad ..., night/day, restrict ..., focus ..., fuel/range/lowfuel, keycode ...,
    mic ..., accel/compass/gyro/location/odometer/speed, help/quit/exit/licenses/sleep/screenshot,
    tollcard ..., tap x y.
  Nota: "keycode home" vuelve al lanzador de apps; el lanzador es una rejilla con scroll -- para
  bajar de pagina se puede tocar la flecha "v" (aprox. x=44 en 800x480) o usar "dpad down".

.PARAMETER Config
  "800x480" o "1920x720" (usa tools/auto/dhu-<Config>.ini).

.PARAMETER Commands
  Lista de comandos en el mismo formato que la consola del DHU, p.ej.
  "keycode home", "tap 663 400", "screenshot ruta.png", "quit". Se envian en orden, cada uno
  esperando -DelayMs entre comando y comando (algunos, como abrir una app, tardan mas: usa un
  "tap" seguido del "screenshot" con tiempo de sobra, ver ejemplos).

.PARAMETER WindowTitle
  Titulo de la ventana del DHU a esperar (para saber que ya arranco).

.PARAMETER StartupTimeoutSec
  Segundos maximos de espera a que aparezca la ventana del DHU tras lanzarlo.

.PARAMETER DelayMs
  Milisegundos de espera por defecto tras cada comando de -Commands (por defecto 800; sube esto
  para comandos que tardan, como abrir una app antes de un "screenshot").

.EXAMPLE
  powershell -File tools\auto\dhu.ps1 -Config 800x480 -Commands "screenshot docs\capturas\auto\t9.0-lanzador-800x480.png","quit"

.EXAMPLE
  # Lanzador -> Nothing Maps -> captura del stub (coordenadas validas SOLO a 800x480; ajusta si
  # cambia el orden/numero de apps instaladas en el telefono de pruebas)
  powershell -File tools\auto\dhu.ps1 -Config 800x480 -Commands `
    "keycode home", "tap 44 440", "tap 44 366", "tap 44 366", `
    "screenshot docs\capturas\auto\lanzador.png", `
    "tap 155 320", "screenshot docs\capturas\auto\stub.png", "quit" -DelayMs 800

.EXAMPLE
  # Conduccion simulada + logs en paralelo (ver LEEME.md)
  powershell -File tools\auto\dhu.ps1 -Config 1920x720 -Commands "screenshot a.png","quit"
#>
param(
    [ValidateSet("800x480", "1280x720", "1920x720", "1920x720-8x3")]
    [string]$Config = "800x480",
    [string[]]$Commands = @("quit"),
    [string]$WindowTitle = "Android Auto - Desktop Head Unit",
    [int]$StartupTimeoutSec = 30,
    [int]$DelayMs = 800
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$iniPath = Join-Path $root "dhu-$Config.ini"

if (-not (Test-Path $iniPath)) {
    throw "No existe $iniPath"
}

function Get-SdkRoot {
    if ($env:ANDROID_HOME) { return $env:ANDROID_HOME }
    if ($env:ANDROID_SDK_ROOT) { return $env:ANDROID_SDK_ROOT }
    $localProps = Join-Path (Split-Path -Parent (Split-Path -Parent $root)) "local.properties"
    if (Test-Path $localProps) {
        $line = Get-Content $localProps | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { return ($line -replace '^sdk\.dir=', '').Trim() }
    }
    throw "No se encuentra el SDK: define ANDROID_HOME/ANDROID_SDK_ROOT o revisa local.properties."
}

$sdkRoot = Get-SdkRoot
$adbExe = Join-Path $sdkRoot "platform-tools\adb.exe"
$dhuExe = Join-Path $sdkRoot "extras\google\auto\desktop-head-unit.exe"

if (-not (Test-Path $adbExe)) { throw "No se encuentra adb en $adbExe" }
if (-not (Test-Path $dhuExe)) { throw "No se encuentra desktop-head-unit.exe en $dhuExe (instala extras;google;auto)" }

# Crea las carpetas de salida de cualquier "screenshot <ruta>" en -Commands antes de lanzar nada.
foreach ($cmd in $Commands) {
    if ($cmd -match '^\s*screenshot\s+(.+)$') {
        $outFile = $Matches[1].Trim('"', ' ')
        $dir = Split-Path -Parent $outFile
        if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Force -Path $dir | Out-Null }
    }
}

Write-Host "== dhu.ps1: Config=$Config =="

Write-Host "-> adb forward tcp:5277 tcp:5277"
& $adbExe forward tcp:5277 tcp:5277 | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw "adb forward fallo (LASTEXITCODE=$LASTEXITCODE). Comprueba que el telefono este conectado y con 'Iniciar servidor de la unidad principal' activo en Android Auto."
}

Write-Host "-> Lanzando $dhuExe -c $iniPath"
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = $dhuExe
$psi.Arguments = "-c `"$iniPath`""
$psi.UseShellExecute = $false
$psi.RedirectStandardInput = $true
$psi.WorkingDirectory = (Resolve-Path (Split-Path -Parent (Split-Path -Parent $root))).Path
$proc = [System.Diagnostics.Process]::Start($psi)

try {
    Write-Host "-> Esperando la ventana '$WindowTitle' (hasta ${StartupTimeoutSec}s)..."
    $deadline = (Get-Date).AddSeconds($StartupTimeoutSec)
    $found = $false
    while ((Get-Date) -lt $deadline) {
        if ($proc.HasExited) {
            throw "desktop-head-unit.exe termino solo (ExitCode=$($proc.ExitCode)) antes de mostrar la ventana. Revisa que el telefono tenga 'Iniciar servidor de la unidad principal' activo."
        }
        $proc.Refresh()
        if ($proc.MainWindowTitle -eq $WindowTitle) { $found = $true; break }
        Start-Sleep -Milliseconds 500
    }
    if (-not $found) {
        throw "La ventana '$WindowTitle' no aparecio en ${StartupTimeoutSec}s. Comprueba el servidor de la unidad principal en el telefono y que 'Fuentes desconocidas' este activado."
    }
    Write-Host "-> Ventana detectada. Dejando 2s para que termine de dibujar..."
    Start-Sleep -Seconds 2

    function Send-DhuCommand([string]$cmd) {
        $proc.StandardInput.WriteLine($cmd)
        $proc.StandardInput.Flush()
    }

    # El primer WriteLine() lleva un BOM UTF-8 invisible que el DHU no reconoce: se manda un
    # comando de relleno inofensivo para absorberlo antes de la lista real de -Commands.
    Send-DhuCommand "help"
    Start-Sleep -Milliseconds 300

    foreach ($cmd in $Commands) {
        Write-Host "-> Comando: $cmd"
        Send-DhuCommand $cmd
        if ($cmd -match '^\s*quit\s*$') {
            if (-not $proc.WaitForExit(4000)) {
                Write-Host "   El DHU no cerro solo tras 'quit'; forzando Stop-Process."
                Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
            }
        }
        else {
            Start-Sleep -Milliseconds $DelayMs
        }
    }
}
finally {
    if (-not $proc.HasExited) {
        Write-Host "-> Cerrando DHU al terminar (finally)..."
        try { Send-DhuCommand "quit" } catch {}
        if (-not $proc.WaitForExit(4000)) {
            Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
        }
    }
    Write-Host "-> adb forward --remove tcp:5277"
    & $adbExe forward --remove tcp:5277 2>&1 | Out-Null
}

Write-Host "== dhu.ps1: terminado =="
