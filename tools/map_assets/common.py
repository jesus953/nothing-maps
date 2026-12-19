"""Rutas, paleta cerrada (brief §3) y descarga verificada de spreet, compartidas por los scripts de map_assets."""
import hashlib
import io
import os
import platform
import shutil
import subprocess
import sys
import tarfile
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]                      # raíz del repo
CACHE = HERE / '.cache'                     # ignorado por git: TTF intermedios, SVG fuente, binarios
ASSETS = ROOT / 'core-map' / 'src' / 'main' / 'assets'
GLYPHS_OUT = ASSETS / 'glyphs'
SPRITES_OUT = ASSETS / 'sprites'
SHEET_OUT = ROOT / 'docs' / 'capturas' / 'mapa' / 'sprite.png'

# Paleta OBLIGATORIA Y CERRADA (brief §3). Nada fuera de aquí puede acabar en un sprite.
PALETTE = {
    'negro': '#000000', 'g09': '#181818', 'g11': '#1C1C1C', 'g14': '#232323', 'g16': '#2A2A2A',
    'g20': '#343434', 'g25': '#404040', 'g28': '#484848', 'g36': '#5C5C5C', 'g48': '#7A7A7A',
    'g57': '#929292', 'g79': '#C9C9C9', 'g95': '#F3F3F3', 'blanco': '#FFFFFF',
    'rojo': '#D71921', 'amarillo': '#FFC700',
}

# spreet (https://github.com/flother/spreet), versión fijada y SHA-256 de cada binario publicado.
SPREET_VERSION = 'v0.13.1'
SPREET_ASSETS = {
    ('Windows', 'AMD64'): ('spreet-x86_64-pc-windows-msvc.zip',
                           'a9cd066f39b4738863757fbc48a6b5984ed731258c3858d5323bae5239e14d2a'),
    ('Linux', 'x86_64'): ('spreet-x86_64-unknown-linux-musl.tar.gz',
                          '0119329214870da10b256f1eae314b9346a7d0a404e3350df902d76796117e64'),
    ('Darwin', 'arm64'): ('spreet-aarch64-apple-darwin.tar.gz',
                          '59c369168fce28b4314026b63561a99970cd8b756afdd92d8b55a1cc61138be3'),
    ('Darwin', 'x86_64'): ('spreet-x86_64-apple-darwin.tar.gz',
                           '02ec53d37d311e302dfe3cdd96a6b7213b57f6d2428f0ff059e786f96a8d0acf'),
}


def ensure_spreet() -> Path:
    """Devuelve la ruta de spreet: el del PATH si es la versión fijada; si no, lo descarga en .cache/bin."""
    exe = 'spreet.exe' if os.name == 'nt' else 'spreet'
    local = CACHE / 'bin' / exe
    if local.exists():
        return local
    on_path = shutil.which('spreet')
    if on_path:
        out = subprocess.run([on_path, '--version'], capture_output=True, text=True).stdout
        if SPREET_VERSION.lstrip('v') in out:
            return Path(on_path)
    key = (platform.system(), platform.machine())
    if key not in SPREET_ASSETS:
        sys.exit(f'No hay binario de spreet {SPREET_VERSION} para {key}: instálalo con '
                 f'`cargo install spreet --version {SPREET_VERSION.lstrip("v")}` y ponlo en el PATH.')
    name, sha = SPREET_ASSETS[key]
    url = f'https://github.com/flother/spreet/releases/download/{SPREET_VERSION}/{name}'
    print(f'Descargando {url}')
    data = urllib.request.urlopen(url, timeout=60).read()
    got = hashlib.sha256(data).hexdigest()
    if got != sha:
        sys.exit(f'SHA-256 de {name} no coincide: {got} (esperado {sha})')
    local.parent.mkdir(parents=True, exist_ok=True)
    if name.endswith('.zip'):
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            local.write_bytes(z.read(exe))
    else:
        with tarfile.open(fileobj=io.BytesIO(data), mode='r:gz') as t:
            local.write_bytes(t.extractfile(exe).read())
    local.chmod(0o755)
    return local


def run(cmd, **kw):
    print("  $", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run([str(c) for c in cmd], check=True, **kw)


def hex_rgb(h):
    h = h.lstrip('#')
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))
