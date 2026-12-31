"""Our own letters, drawn pixel by pixel in letters.txt (letter, first row, rows; row 10 stands on the line). Run:
nix shell --impure --expr '(import (builtins.getFlake "nixpkgs") {}).python3.withPackages (p: [ p.fonttools p.brotli ])' -c python3 font.py
writes GeodePixel.ttf and .woff2. 16 pixels are one em, so 16, 32, 48 and 64 px are the sharp sizes."""

import pathlib
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.agl import UV2AGL

HERE = pathlib.Path(__file__).parent
PX = 64
NAME = "Geode Pixel"


def read():
    out = {}
    for line in (HERE / "letters.txt").read_text().splitlines():
        char, top, *rows = line.split(" ")
        assert (
            char not in out
            and len({len(r) for r in rows}) == 1
            and set("".join(rows)) <= set(".#")
            and int(top) + len(rows) <= 14
        ), f"{char}: {[len(r) for r in rows]}"
        out[char] = int(top), rows
    return out


def outline(cells):
    """The edge of a set of pixels as closed lines, the inside at the right hand."""
    nexts = {}
    for x, y in cells:
        for a, b, there in (
            ((x, y), (x, y + 1), (x - 1, y)),
            ((x, y + 1), (x + 1, y + 1), (x, y + 1)),
            ((x + 1, y + 1), (x + 1, y), (x + 1, y)),
            ((x + 1, y), (x, y), (x, y - 1)),
        ):
            if there not in cells:
                nexts.setdefault(a, []).append(b)
    while nexts:
        start = at = next(iter(nexts))
        line, came = [], None
        while True:
            ways = nexts[at]
            # where two pixels meet at a corner, turn right: they stay two shapes
            to = (
                ways[0]
                if len(ways) == 1 or not came
                else max(ways, key=lambda w: came[1] * (w[0] - at[0]) - came[0] * (w[1] - at[1]))
            )
            ways.remove(to)
            if not ways:
                del nexts[at]
            step = (to[0] - at[0], to[1] - at[1])
            if step != came:
                line.append(at)
            at, came = to, step
            if at == start:
                break
        yield line


def area(line):
    return sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(line, line[1:] + line[:1])) / 2


letters = read()
glyphs, widths, names = {}, {}, {}
for name, wide in ((".notdef", 8), ("space", 5)):
    glyphs[name] = TTGlyphPen(None).glyph()
    widths[name] = (wide * PX, 0)
names[32] = names[160] = "space"
for char, (top, rows) in letters.items():
    name = UV2AGL.get(ord(char), f"uni{ord(char):04X}")
    names[ord(char)] = name
    pen = TTGlyphPen(None)
    cells = {(x, 10 - top - y) for y, r in enumerate(rows) for x, c in enumerate(r) if c == "#"}
    lines = list(outline(cells))
    assert -sum(map(area, lines)) == len(cells), f"{char}: the outline is not the pixels"
    for line in lines:
        pen.moveTo(tuple(v * PX for v in line[0]))
        for p in line[1:]:
            pen.lineTo(tuple(v * PX for v in p))
        pen.closePath()
    glyphs[name] = pen.glyph()
    widths[name] = ((len(rows[0]) + 2) * PX, 0)
fb = FontBuilder(16 * PX, isTTF=True)
fb.setupGlyphOrder(list(glyphs))
fb.setupCharacterMap(names)
fb.setupGlyf(glyphs)
glyf = fb.font["glyf"]
fb.setupHorizontalMetrics({n: (w, getattr(glyf[n], "xMin", 0) or 0) for n, (w, _) in widths.items()})
fb.setupHorizontalHeader(ascent=13 * PX, descent=-3 * PX)
fb.setupNameTable(
    dict(
        familyName=NAME,
        styleName="Regular",
        uniqueFontIdentifier="GeodePixel-1",
        fullName=NAME,
        psName="GeodePixel-Regular",
        version="Version 1.000",
        copyright="Copyright 2026 0mega24",
        licenseDescription="SIL Open Font License 1.1",
        licenseInfoURL="https://openfontlicense.org",
    )
)
fb.setupOS2(
    version=4,
    sTypoAscender=13 * PX,
    sTypoDescender=-3 * PX,
    sTypoLineGap=0,
    usWinAscent=13 * PX,
    usWinDescent=3 * PX,
    sxHeight=8 * PX,
    sCapHeight=11 * PX,
    fsSelection=0xC0,
    achVendID="0MGA",
)
fb.setupPost(underlinePosition=-2 * PX, underlineThickness=PX)
fb.save(HERE / "GeodePixel.ttf")
fb.font.flavor = "woff2"
fb.save(HERE / "GeodePixel.woff2")
missing = [chr(c) for c in range(33, 127) if c not in names]
assert not missing, missing
print(len(letters), "letters ok")


# The name as a picture, with a crystal in the o: two rects, no font needed.
def picture(word):
    x, light, gem = 0, "", ""
    for char in word:
        top, rows = letters[char]
        for y, r in enumerate(rows):
            light += "".join(f"M{x + i} {top + y}h1v1h-1z" for i, c in enumerate(r) if c == "#")
            if char == "o":
                gem += "".join(
                    f"M{x + i} {top + y}h1v1h-1z" for i, c in enumerate(r) if c == "." and "#" in r[:i] and "#" in r[i:]
                )
        x += len(rows[0]) + 2
    return x - 2, light, gem


wide, light, gem = picture("Geode")
for name, ink, crystal in (("light", "#faf5ff", "#b181fb"), ("dark", "#1d1628", "#7239cf")):
    (HERE / f"../mark/name-{name}.svg").write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {wide} 11" width="{wide}" height="11" shape-rendering="crispEdges"><path fill="{ink}" d="{light}"/><path fill="{crystal}" d="{gem}"/></svg>\n'
    )
