#!/usr/bin/env python3
# Usage: python3 scripts/make_glyphless_font.py app/src/main/assets/glyphless.ttf  (needs fontTools)
# Builds a minimal TrueType font with empty glyphs (advance 500/1000 em) for invisible PDF text.
import sys
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
fb = FontBuilder(1000, isTTF=True)
fb.setupGlyphOrder([".notdef", "g"])
fb.setupCharacterMap({0x20: "g"})
empty = TTGlyphPen(None).glyph()
fb.setupGlyf({".notdef": empty, "g": TTGlyphPen(None).glyph()})
fb.setupHorizontalMetrics({".notdef": (500, 0), "g": (500, 0)})
fb.setupHorizontalHeader(ascent=800, descent=-200)
fb.setupNameTable({"familyName": "GlyphLessFont", "styleName": "Regular"})
fb.setupOS2(sTypoAscender=800, sTypoDescender=-200, usWinAscent=800, usWinDescent=200)
fb.setupPost()
fb.save(sys.argv[1])
