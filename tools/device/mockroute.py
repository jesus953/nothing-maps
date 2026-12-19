"""Recorrido GPS simulado en el Phone (2) con proveedores de prueba de Android (cmd location).

Uso:
  python mockroute.py set LAT LON                      -> fija una posición
  python mockroute.py route MODE OLAT OLON DLAT DLON KMH [--factor F] [--dev START DUR METROS]
  python mockroute.py cleanup                           -> quita los proveedores de prueba (¡siempre al acabar!)
MODE: auto | bicycle | pedestrian
"""
import json, math, os, subprocess, sys, time, urllib.request

ADB = os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk", "platform-tools", "adb.exe")
PROVIDERS = ["gps", "network"]


def adb(*args):
    return subprocess.run([ADB, "shell", *args], capture_output=True, text=True).stdout.strip()


def setup():
    adb("appops", "set", "com.android.shell", "android:mock_location", "allow")
    for p in PROVIDERS:
        adb("cmd", "location", "providers", "add-test-provider", p)
        adb("cmd", "location", "providers", "set-test-provider-enabled", p, "true")


def cleanup():
    for p in PROVIDERS:
        adb("cmd", "location", "providers", "remove-test-provider", p)
    adb("appops", "set", "com.android.shell", "android:mock_location", "default")
    print("proveedores de prueba retirados")


def push(lat, lon, acc=4.0):
    for p in PROVIDERS:
        adb("cmd", "location", "providers", "set-test-provider-location", p,
            "--location", f"{lat:.7f},{lon:.7f}", "--accuracy", str(acc))


def decode6(s):
    coords, idx, lat, lon = [], 0, 0, 0
    while idx < len(s):
        for which in (0, 1):
            shift, result = 0, 0
            while True:
                b = ord(s[idx]) - 63; idx += 1
                result |= (b & 0x1F) << shift; shift += 5
                if b < 0x20: break
            d = ~(result >> 1) if result & 1 else result >> 1
            if which == 0: lat += d
            else: lon += d
        coords.append((lat / 1e6, lon / 1e6))
    return coords


def hav(a, b):
    R = 6371000.0
    p1, p2 = math.radians(a[0]), math.radians(b[0])
    dp, dl = p2 - p1, math.radians(b[1] - a[1])
    h = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * R * math.asin(math.sqrt(h))


def route(mode, o, d):
    costing_options = {"bicycle": {"use_roads": 0.2}} if mode == "bicycle" else {}
    body = {"locations": [{"lat": o[0], "lon": o[1]}, {"lat": d[0], "lon": d[1]}],
            "costing": mode, "costing_options": costing_options, "units": "kilometers"}
    req = urllib.request.Request("https://valhalla1.openstreetmap.de/route", data=json.dumps(body).encode(),
                                 headers={"Content-Type": "application/json", "User-Agent": "NothingMaps/0.1 (pruebas)"})
    with urllib.request.urlopen(req, timeout=30) as r:
        data = json.load(r)
    leg = data["trip"]["legs"][0]
    return decode6(leg["shape"]), data["trip"]["summary"]["length"]


def walk(points, step_m):
    """Puntos cada step_m metros a lo largo de la polilínea, con el rumbo de cada tramo."""
    out = [points[0]]
    carry = 0.0
    for a, b in zip(points, points[1:]):
        seg = hav(a, b)
        if seg <= 0: continue
        pos = step_m - carry
        while pos <= seg:
            t = pos / seg
            out.append((a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t))
            pos += step_m
        carry = seg - (pos - step_m)
    out.append(points[-1])
    return out


def offset(p, q, meters):
    """Desplaza p perpendicularmente al tramo p->q."""
    lat0 = math.radians(p[0])
    dx = (q[1] - p[1]) * math.cos(lat0); dy = q[0] - p[0]
    n = math.hypot(dx, dy) or 1
    nx, ny = -dy / n, dx / n  # normal a la izquierda
    deg = meters / 111320.0
    return (p[0] + ny * deg, p[1] + nx * deg / math.cos(lat0))


def main():
    cmd = sys.argv[1]
    if cmd == "cleanup":
        cleanup(); return
    setup()
    if cmd == "set":
        push(float(sys.argv[2]), float(sys.argv[3])); print("posición fijada"); return
    mode = sys.argv[2]
    o = (float(sys.argv[3]), float(sys.argv[4])); d = (float(sys.argv[5]), float(sys.argv[6]))
    kmh = float(sys.argv[7])
    factor = 1.0; dev = None
    if "--factor" in sys.argv: factor = float(sys.argv[sys.argv.index("--factor") + 1])
    if "--dev" in sys.argv:
        i = sys.argv.index("--dev"); dev = (float(sys.argv[i + 1]), float(sys.argv[i + 2]), float(sys.argv[i + 3]))
    pts, km = route(mode, o, d)
    step = kmh / 3.6 * factor  # metros por segundo real
    seq = walk(pts, step)
    print(f"ruta {mode}: {km:.2f} km, {len(seq)} fixes a {kmh} km/h x{factor}", flush=True)
    t0 = time.time()
    for i, p in enumerate(seq):
        q = seq[min(i + 1, len(seq) - 1)] if i + 1 < len(seq) else p
        if dev and dev[0] <= i < dev[0] + dev[1]:
            p = offset(p, q, dev[2])
        push(*p)
        if i % 10 == 0: print(f"t={i}s {p[0]:.5f},{p[1]:.5f}", flush=True)
        time.sleep(max(0.0, t0 + i + 1 - time.time()))
    print("recorrido terminado", flush=True)


if __name__ == "__main__":
    main()
