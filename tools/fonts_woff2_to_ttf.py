import sys, os, glob
from fontTools.ttLib import TTFont
from fontTools.merge import Merger
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
def to_ttf(woff2, ttf):
    f = TTFont(woff2); f.flavor = None; f.save(ttf); return ttf
tmp = os.path.join(out, "_tmp"); os.makedirs(tmp, exist_ok=True)
plan = {  # res/font name -> (latin woff2, latin-ext woff2 or None)
 "doto": ("doto-latin-full-normal.woff2", None),
 "space_grotesk_400": ("space-grotesk-latin-400-normal.woff2", "space-grotesk-latin-ext-400-normal.woff2"),
 "space_grotesk_500": ("space-grotesk-latin-500-normal.woff2", "space-grotesk-latin-ext-500-normal.woff2"),
 "space_grotesk_600": ("space-grotesk-latin-600-normal.woff2", "space-grotesk-latin-ext-600-normal.woff2"),
 "space_grotesk_700": ("space-grotesk-latin-700-normal.woff2", None),
 "space_mono_400": ("space-mono-latin-400-normal.woff2", "space-mono-latin-ext-400-normal.woff2"),
 "space_mono_700": ("space-mono-latin-700-normal.woff2", "space-mono-latin-ext-700-normal.woff2"),
}
SPANISH = "áéíóúüñÁÉÍÓÚÜÑ¿¡ºª€·–—"
for name, (a, b) in plan.items():
    ta = to_ttf(os.path.join(src, a), os.path.join(tmp, name + "_a.ttf"))
    final = os.path.join(out, name + ".ttf")
    merged = False
    if b:
        tb = to_ttf(os.path.join(src, b), os.path.join(tmp, name + "_b.ttf"))
        try:
            m = Merger(); f = m.merge([ta, tb]); f.save(final); merged = True
        except Exception as e:
            print("  merge failed for", name, "->", repr(e)[:120]); TTFont(ta).save(final)
    else:
        TTFont(ta).save(final)
    f = TTFont(final); cmap = f.getBestCmap()
    missing = [c for c in SPANISH if ord(c) not in cmap]
    axes = [(ax.axisTag, ax.minValue, ax.defaultValue, ax.maxValue) for ax in f["fvar"].axes] if "fvar" in f else []
    print(f"{name}.ttf  glyphs={len(f.getGlyphOrder())} cps={len(cmap)} merged={merged} missing={''.join(missing) or '-'} axes={axes} size={os.path.getsize(final)}")
import shutil; shutil.rmtree(tmp)
