"""Radares de España para Nothing Maps (plan-radares-voz.md §1): DGT + Generalitat de Catalunya + OpenStreetMap, sin
duplicados, en un JSON compacto que viaja en el APK.

Fuentes
- DGT, DATEX II «PredefinedLocations/radares» (noRestriction / broadcast): cabinas fijas (CabinasCinemometro) y tramos
  de velocidad media (CinemometrosVelocidadMedia: inicio y fin). Toda España salvo Catalunya y País Vasco. Sin límite.
- Servei Català de Trànsit, radars.txt: radares fijos de Catalunya en UTM 31N (ETRS89), con límite.
- OpenStreetMap (ODbL) vía Overpass, por cuadrículas de 2°: `highway=speed_camera` (límite y sentido si los trae) y
  relaciones `type=enforcement` (maxspeed → fijo, average_speed → tramo from/to, traffic_signals → semáforo). Cubre
  País Vasco, semáforos y radares que faltan en las oficiales.

Sin duplicados («no poner 3 avisos del mismo»)
- Prioridad DGT/Catalunya > OSM: un radar OSM fijo a < 120 m de uno oficial se descarta, pero si trae límite o sentido
  se copian al oficial. Tramos: mismo inicio y fin a < 300 m → uno. Semáforos OSM a < 40 m entre sí → uno.
- El motor de avisos de la app vuelve a fusionar en tiempo real los que caen a < 150 m sobre la misma ruta.

Salida: feature-navigation/src/main/assets/radares-es.json
  {"v": fecha, "fuentes": {...}, "f": [[lat, lon, limite|0, rumbo|-1, fuente]], "s": [[lat, lon]],
   "t": [[latIni, lonIni, latFin, lonFin, limite|0, fuente]]}   fuente: 0 DGT, 1 Catalunya, 2 OSM

Uso: python tools/radares/build_radars.py [--cache DIR]   (la caché evita volver a pedir lo ya bajado)
"""
import argparse
import datetime
import json
import math
import pathlib
import re
import time
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "feature-navigation/src/main/assets/radares-es.json"
DGT_URL = "https://infocar.dgt.es/datex2/dgt/PredefinedLocationsPublication/radares/content.xml"
CAT_URL = "https://transit.gencat.cat/web/.content/documents/seguretat_viaria/radars.txt"
OVERPASS = ["https://overpass-api.de/api/interpreter", "https://overpass.private.coffee/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter"]
UA = "NothingMaps/1.0 (radares; uso personal)"
# Península + Baleares (lat 35-44, lon -10..5) y Canarias, en cuadrículas de 2°; Ceuta y Melilla caen en la primera fila.
TILES = [(la, lo, la + 2, lo + 2) for la in range(35, 44, 2) for lo in range(-10, 5, 2)] + \
        [(27, -19, 29.5, -16), (27, -16, 29.5, -13)]
SRC_DGT, SRC_CAT, SRC_OSM = 0, 1, 2


def fetch(url: str, data: bytes | None = None, timeout: int = 120) -> bytes:
    req = urllib.request.Request(url, data=data, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def cached(cache: pathlib.Path, name: str, producer) -> bytes:
    path = cache / name
    if path.exists() and path.stat().st_size > 0:
        return path.read_bytes()
    data = producer()
    path.write_bytes(data)
    return data


def dist_m(a, b) -> float:
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 2 * 6371000 * math.asin(math.sqrt(h))


# ---------------------------------------------------------------- DGT
def parse_dgt(xml: bytes):
    ns = {"d": "http://datex2.eu/schema/1_0/1_0"}
    root = ET.fromstring(xml)
    fixed, sections = [], []
    for s in root.iter("{http://datex2.eu/schema/1_0/1_0}predefinedLocationSet"):
        kind = s.get("id", "")
        for loc in s.findall("d:predefinedLocation", ns):
            coords = [(float(p.find("d:latitude", ns).text), float(p.find("d:longitude", ns).text))
                      for p in loc.iter("{http://datex2.eu/schema/1_0/1_0}pointCoordinates")]
            if "VelocidadMedia" in kind:
                inner = loc.find("d:predefinedLocation", ns)
                frm = inner.find(".//d:from/d:pointCoordinates", ns)
                to = inner.find(".//d:to/d:pointCoordinates", ns)
                if frm is not None and to is not None:
                    sections.append([float(frm.find("d:latitude", ns).text), float(frm.find("d:longitude", ns).text),
                                     float(to.find("d:latitude", ns).text), float(to.find("d:longitude", ns).text), 0, SRC_DGT])
            elif coords:
                fixed.append([coords[0][0], coords[0][1], 0, -1, SRC_DGT])
    return fixed, sections


# ---------------------------------------------------------------- Catalunya (UTM 31N ETRS89 → WGS84)
def utm_to_latlon(x: float, y: float, zone: int = 31):
    a, f = 6378137.0, 1 / 298.257222101
    e2 = f * (2 - f)
    ep2 = e2 / (1 - e2)
    k0 = 0.9996
    x -= 500000.0
    m = y / k0
    mu = m / (a * (1 - e2 / 4 - 3 * e2 ** 2 / 64 - 5 * e2 ** 3 / 256))
    e1 = (1 - math.sqrt(1 - e2)) / (1 + math.sqrt(1 - e2))
    p1 = mu + (3 * e1 / 2 - 27 * e1 ** 3 / 32) * math.sin(2 * mu) + (21 * e1 ** 2 / 16 - 55 * e1 ** 4 / 32) * math.sin(4 * mu) \
        + (151 * e1 ** 3 / 96) * math.sin(6 * mu) + (1097 * e1 ** 4 / 512) * math.sin(8 * mu)
    n1 = a / math.sqrt(1 - e2 * math.sin(p1) ** 2)
    t1 = math.tan(p1) ** 2
    c1 = ep2 * math.cos(p1) ** 2
    r1 = a * (1 - e2) / (1 - e2 * math.sin(p1) ** 2) ** 1.5
    d = x / (n1 * k0)
    lat = p1 - (n1 * math.tan(p1) / r1) * (d ** 2 / 2 - (5 + 3 * t1 + 10 * c1 - 4 * c1 ** 2 - 9 * ep2) * d ** 4 / 24
                                          + (61 + 90 * t1 + 298 * c1 + 45 * t1 ** 2 - 252 * ep2 - 3 * c1 ** 2) * d ** 6 / 720)
    lon = (d - (1 + 2 * t1 + c1) * d ** 3 / 6 + (5 - 2 * c1 + 28 * t1 - 3 * c1 ** 2 + 8 * ep2 + 24 * t1 ** 2) * d ** 5 / 120) / math.cos(p1)
    return math.degrees(lat), math.degrees(lon) + (zone - 1) * 6 - 180 + 3


def parse_cat(txt: bytes):
    fixed = []
    for line in txt.decode("latin-1").splitlines():
        m = re.match(r"^(\S+)\s+([\d,]+(?:\s*-[\d,]+)?)\s+(\d+)\s+([\d,]+)\s+([\d,]+)\s*$", line.strip())
        if not m:
            continue
        lat, lon = utm_to_latlon(float(m.group(4).replace(",", ".")), float(m.group(5).replace(",", ".")))
        fixed.append([round(lat, 6), round(lon, 6), int(m.group(3)), -1, SRC_CAT])
    return fixed


# ---------------------------------------------------------------- OSM
def overpass(query: str) -> dict:
    body = urllib.parse.urlencode({"data": query}).encode()
    last = None
    for attempt in range(4):
        url = OVERPASS[attempt % len(OVERPASS)]
        try:
            return json.loads(fetch(url, body, timeout=200))
        except Exception as e:  # 429/504/500 de Overpass: esperar y probar otro espejo
            last = e
            time.sleep(10 * (attempt + 1))
    raise RuntimeError(f"Overpass no contesta: {last}")


def speed(v: str | None) -> int:
    if not v:
        return 0
    m = re.match(r"\s*(\d+)", v)
    return int(m.group(1)) if m else 0


CARDINAL = {"N": 0, "NE": 45, "E": 90, "SE": 135, "S": 180, "SW": 225, "SO": 225, "W": 270, "O": 270, "NW": 315, "NO": 315}


def bearing(v: str | None) -> int:
    if not v:
        return -1
    v = v.strip().upper()
    if v in CARDINAL:
        return CARDINAL[v]
    m = re.match(r"^(\d+(?:\.\d+)?)$", v)
    return int(float(m.group(1))) % 360 if m else -1


def parse_osm(tiles: list[dict]):
    fixed, sections, lights = [], [], []
    nodes, rels = {}, []
    for d in tiles:
        for e in d.get("elements", []):
            if e["type"] == "node":
                nodes[e["id"]] = e
            elif e["type"] == "relation":
                rels.append(e)
    in_relation = set()
    for r in {r["id"]: r for r in rels}.values():
        tags = r.get("tags", {})
        kind = tags.get("enforcement")
        members = r.get("members", [])
        role = {m["role"]: nodes.get(m["ref"]) for m in members if m["type"] == "node"}
        for m in members:
            if m["type"] == "node":
                in_relation.add(m["ref"])
        limit = speed(tags.get("maxspeed"))
        dev = role.get("device")
        if kind == "average_speed" and role.get("from") and role.get("to"):
            f, t = role["from"], role["to"]
            sections.append([f["lat"], f["lon"], t["lat"], t["lon"], limit, SRC_OSM])
        elif kind == "traffic_signals" and dev:
            lights.append([dev["lat"], dev["lon"]])
        elif kind == "maxspeed" and dev:
            dev_tags = dev.get("tags", {})
            fixed.append([dev["lat"], dev["lon"], limit or speed(dev_tags.get("maxspeed")), bearing(dev_tags.get("direction")), SRC_OSM])
    for nid, n in nodes.items():
        tags = n.get("tags", {})
        if tags.get("highway") == "speed_camera" and nid not in in_relation:
            fixed.append([n["lat"], n["lon"], speed(tags.get("maxspeed")), bearing(tags.get("direction")), SRC_OSM])
    return fixed, sections, lights


# ---------------------------------------------------------------- fusión
def merge(official: list, osm_fixed: list, sections: list, lights: list):
    grid: dict[tuple, list] = {}

    def key(p):
        return int(p[0] * 100), int(p[1] * 100)  # celdas de ≈ 1 km

    def near(p, radius):
        k = key(p)
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                for q in grid.get((k[0] + dx, k[1] + dy), []):
                    if dist_m(p, q) < radius:
                        yield q

    for p in official:
        grid.setdefault(key(p), []).append(p)
    added = dropped = 0
    for p in osm_fixed:
        match = min(near(p, 120), key=lambda q: dist_m(p, q), default=None)
        if match is not None:
            if match[2] == 0 and p[2]:
                match[2] = p[2]
            if match[3] < 0 <= p[3]:
                match[3] = p[3]
            dropped += 1
        else:
            grid.setdefault(key(p), []).append(p)
            added += 1
    fixed = [p for cell in grid.values() for p in cell]

    uniq_sections = []
    for s in sorted(sections, key=lambda s: s[5]):
        if not any(dist_m(s[:2], u[:2]) < 300 and dist_m(s[2:4], u[2:4]) < 300 for u in uniq_sections):
            uniq_sections.append(s)
    uniq_lights = []
    for p in lights:
        if not any(dist_m(p, q) < 40 for q in uniq_lights):
            uniq_lights.append(p)
    return fixed, uniq_sections, uniq_lights, added, dropped


def apply_corrections(fixed: list, sections: list):
    """tools/radares/correcciones.json: límites vistos en la carretera, que mandan sobre cualquier fuente."""
    path = pathlib.Path(__file__).with_name("correcciones.json")
    if not path.exists():
        return fixed, sections
    for c in json.loads(path.read_text(encoding="utf-8")).get("correcciones", []):
        p, r, lim = (c["lat"], c["lon"]), c.get("radio_m", 200), c["limite"]
        n = 0
        for f in fixed:
            if dist_m(p, f[:2]) <= r:
                f[2] = lim
                n += 1
        for s in sections:
            if dist_m(p, s[:2]) <= r or dist_m(p, s[2:4]) <= r:
                s[4] = lim
                n += 1
        print(f"Corrección ({c.get('nota', '')[:60]}…): {n} radares a {lim} km/h")
    return fixed, sections


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--cache", default=str(ROOT / "build/radares-cache"))
    args = ap.parse_args()
    cache = pathlib.Path(args.cache)
    cache.mkdir(parents=True, exist_ok=True)

    dgt_fixed, dgt_sections = parse_dgt(cached(cache, "dgt.xml", lambda: fetch(DGT_URL)))
    cat_fixed = parse_cat(cached(cache, "cat.txt", lambda: fetch(CAT_URL)))
    print(f"DGT: {len(dgt_fixed)} fijos, {len(dgt_sections)} tramos · Catalunya: {len(cat_fixed)} fijos")

    tiles, missing = [], []

    def tile(s, w, n, e, depth=0):
        q = (f"[out:json][timeout:120];(node[\"highway\"=\"speed_camera\"]({s},{w},{n},{e});"
             f"relation[\"type\"=\"enforcement\"]({s},{w},{n},{e}););out body;>;out skel qt;")
        name = f"osm_{s}_{w}_{n}_{e}.json"
        try:
            data = json.loads(cached(cache, name, lambda: json.dumps(overpass(q)).encode()))
        except RuntimeError:
            if depth >= 1:
                missing.append(name)
                print(f"  OSM {name}: SIN DATOS (Overpass no contesta)", flush=True)
                return
            ms, mw = (s + n) / 2, (w + e) / 2  # se parte en 4 y se reintenta
            for sub in ((s, w, ms, mw), (s, mw, ms, e), (ms, w, n, mw), (ms, mw, n, e)):
                tile(*sub, depth=depth + 1)
            return
        tiles.append(data)
        print(f"  OSM {name}: {len(data.get('elements', []))} elementos", flush=True)

    for t in TILES:
        tile(*t)
    if missing:
        print(f"AVISO: faltan {len(missing)} cuadrículas de OSM; vuelve a lanzar el script para completarlas: {missing}")
    osm_fixed, osm_sections, osm_lights = parse_osm(tiles)
    print(f"OSM: {len(osm_fixed)} fijos, {len(osm_sections)} tramos, {len(osm_lights)} semáforos")

    fixed, sections, lights, added, dropped = merge(dgt_fixed + cat_fixed, osm_fixed, dgt_sections + osm_sections, osm_lights)
    fixed, sections = apply_corrections(fixed, sections)
    print(f"Fusión: {len(fixed)} fijos (OSM añade {added}, {dropped} duplicados fusionados), {len(sections)} tramos, {len(lights)} semáforos")

    rnd = lambda v: round(v, 6)
    out = {
        "v": datetime.date.today().isoformat(),
        "fuentes": {"0": "DGT (DATEX II)", "1": "Servei Català de Trànsit", "2": "© OpenStreetMap (ODbL)"},
        "f": [[rnd(p[0]), rnd(p[1]), p[2], p[3], p[4]] for p in fixed],
        "s": [[rnd(p[0]), rnd(p[1])] for p in lights],
        "t": [[rnd(s[0]), rnd(s[1]), rnd(s[2]), rnd(s[3]), s[4], s[5]] for s in sections],
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(out, separators=(",", ":")), encoding="utf-8")
    print(f"{OUT} ({OUT.stat().st_size // 1024} KB)")


if __name__ == "__main__":
    main()
