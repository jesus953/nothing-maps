"""Regenera glifos SDF, sprite y hoja de comprobación del mapa. Uso: python tools/map_assets/build_all.py"""
import build_glyphs
import build_sprites

if __name__ == '__main__':
    build_glyphs.main()
    build_sprites.main()
