"""Our own letters, drawn pixel by pixel in letters.txt: letter, first row, rows, and row*3 is the same row three times.
They have the measures of the game: 16 rows are its 8 pixels, a capital is 14 high, row 13 stands on the line. Run:
nix shell --impure --expr '(import (builtins.getFlake "nixpkgs") {}).python3.withPackages (p: [ p.fonttools p.brotli p.pillow ])' -c python3 font.py
writes Geode Pixel and Geode Smooth, both regular and bold, as .ttf and .woff2, and the two sheets of the font module.
16, 32, 48 and 64 px are the sharp sizes."""

import math, pathlib, struct, zlib
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.agl import UV2AGL
from PIL import Image, ImageDraw, ImageFont

HERE = pathlib.Path(__file__).parent
PX = 64
LINE = 14


def read():
    out = {}
    for line in (HERE / "letters.txt").read_text().splitlines():
        char, top, *parts = line.split(" ")
        rows = []
        for part in parts:
            row, _, times = part.partition("*") if len(part) > 1 else (part, "", "")
            rows += [row] * int(times or 1)
        assert (
            char not in out
            and len({len(r) for r in rows}) == 1
            and set("".join(rows)) <= set(".#")
            and int(top) + len(rows) <= 16
        ), f"{char}: {top} {[len(r) for r in rows]}"
        # a letter stands on the line or hangs below it, a sign may float
        assert not char.isalnum() or int(top) + len(rows) in (14, 16), f"{char} ends at row {int(top) + len(rows)}"
        out[char] = int(top), rows
    return out


def pixels(char, bold):
    top, rows = letters[char]
    cells = {(x, LINE - 1 - top - y) for y, r in enumerate(rows) for x, c in enumerate(r) if c == "#"}
    return cells | {(x + 1, y) for x, y in cells} if bold else cells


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


def straight(line):
    """A stair of single pixels becomes one slope through the middles of its steps; longer edges stay where they are."""
    n = len(line)
    way = lambda i: tuple(q - p for p, q in zip(line[i % n], line[(i + 1) % n]))
    long = lambda i: max(map(abs, way(i))) > 1
    first = next((i for i in range(n) if long(i)), 0)
    sides = []
    i = first
    while i < first + n:  # each side: two points of its line, and the corner where it ends
        end = i + 1
        while end < first + n and not long(i) and not long(end) and (end == i + 1 or way(end) == way(end - 2)):
            end += 1
        middle = lambda k: tuple((p + q) / 2 for p, q in zip(line[k % n], line[(k + 1) % n]))
        sides.append(
            (middle(i), middle(end - 1), line[end % n]) if end > i + 1 else (line[i % n], line[end % n], line[end % n])
        )
        i = end
    out = []
    for k, (a, b, corner) in enumerate(sides):
        c, d, _ = sides[(k + 1) % len(sides)]
        u, v = (b[0] - a[0], b[1] - a[1]), (d[0] - c[0], d[1] - c[1])
        cross = u[0] * v[1] - u[1] * v[0]
        far = ((c[0] - a[0]) * v[1] - (c[1] - a[1]) * v[0]) / cross if cross else 0
        at = (a[0] + u[0] * far, a[1] + u[1] * far)
        out.append(at if cross and math.dist(at, corner) < 1.2 else corner)
    return out


def smooth(line, pen, radius=1.6):
    line = [p for p, q in zip(line, line[1:] + line[:1]) if p != q]
    n = len(line)
    grid = lambda p: tuple(round(v * PX) for v in p)

    def toward(a, b):
        k = min(radius, math.dist(a, b) / 2) / math.dist(a, b)
        return tuple(v + (w - v) * k for v, w in zip(a, b))

    pen.moveTo(grid(toward(line[0], line[-1])))
    for i, at in enumerate(line):
        if i:
            pen.lineTo(grid(toward(at, line[i - 1])))
        pen.qCurveTo(grid(at), grid(toward(at, line[(i + 1) % n])))
    pen.closePath()


def area(line):
    return sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(line, line[1:] + line[:1])) / 2


letters = read()


def build(family, round_, bold):
    glyphs, widths, names = {}, {}, {}
    for name, wide in ((".notdef", 10), ("space", 8)):
        glyphs[name] = TTGlyphPen(None).glyph()
        widths[name] = (wide * PX, 0)
    names[32] = names[160] = "space"
    for char, (top, rows) in letters.items():
        name = UV2AGL.get(ord(char), f"uni{ord(char):04X}")
        names[ord(char)] = name
        pen = TTGlyphPen(None)
        cells = pixels(char, bold)
        lines = list(outline(cells))
        assert -sum(map(area, lines)) == len(cells), f"{char}: the outline is not the pixels"
        for line in lines:
            if round_:
                smooth(straight(line), pen)
                continue
            pen.moveTo(tuple(v * PX for v in line[0]))
            for p in line[1:]:
                pen.lineTo(tuple(v * PX for v in p))
            pen.closePath()
        glyphs[name] = pen.glyph()
        widths[name] = ((len(rows[0]) + 2 + bold) * PX, 0)
    fb = FontBuilder(16 * PX, isTTF=True)
    fb.setupGlyphOrder(list(glyphs))
    fb.setupCharacterMap(names)
    fb.setupGlyf(glyphs)
    glyf = fb.font["glyf"]
    fb.setupHorizontalMetrics({n: (w, getattr(glyf[n], "xMin", 0) or 0) for n, (w, _) in widths.items()})
    fb.setupHorizontalHeader(ascent=15 * PX, descent=-3 * PX)
    style = "Bold" if bold else "Regular"
    file = f"{family.replace(' ', '')}-{style}"
    fb.setupNameTable(
        dict(
            familyName=family,
            styleName=style,
            uniqueFontIdentifier=f"{file}-2",
            fullName=f"{family} {style}",
            psName=file,
            version="Version 2.000",
            copyright="Copyright 2026 0mega24",
            licenseDescription="SIL Open Font License 1.1",
            licenseInfoURL="https://openfontlicense.org",
        )
    )
    fb.setupOS2(
        version=4,
        sTypoAscender=15 * PX,
        sTypoDescender=-3 * PX,
        sTypoLineGap=0,
        usWinAscent=15 * PX,
        usWinDescent=3 * PX,
        sxHeight=10 * PX,
        sCapHeight=14 * PX,
        usWeightClass=700 if bold else 400,
        fsSelection=0xA0 if bold else 0xC0,
        achVendID="0MGA",
    )
    fb.setupPost(underlinePosition=-2 * PX, underlineThickness=PX)
    fb.font["head"].macStyle = int(bold)
    missing = [chr(c) for c in range(33, 127) if c not in names]
    assert not missing, missing
    fb.save(HERE / f"{file}.ttf")
    fb.font.flavor = "woff2"
    fb.save(HERE / f"{file}.woff2")


for family, round_ in (("Geode Pixel", False), ("Geode Smooth", True)):
    for bold in (False, True):
        build(family, round_, bold)

# The letters as the game wants them: 16 x 16 cells in the order of ASCII, white on clear. A cell has 16 pixels, or 48 when smooth.
GAME = HERE / "../../mod/modules/font/resources"
for cell, file, name in ((16, "GeodePixel", "letters"), (48, "GeodeSmooth", "letters-smooth")):
    font = ImageFont.truetype(HERE / f"{file}-Regular.ttf", cell)
    alpha = Image.new("L", (cell * 16, cell * 16))
    for char in letters:
        if ord(char) > 126:
            continue
        one = Image.new("L", (cell, cell))
        ImageDraw.Draw(one).text((0, cell * LINE // 16), char, 255, font, "ls")
        alpha.paste(one, (ord(char) % 16 * cell, ord(char) // 16 * cell))
    if cell == 16:
        assert sum(v == 255 for v in alpha.tobytes()) == sum(
            len(pixels(c, False)) for c in letters if ord(c) < 127
        ) and set(alpha.tobytes()) == {0, 255}, "the sheet is not the pixels"
    Image.merge("LA", (Image.new("L", alpha.size, 255), alpha)).save(GAME / f"{name}.png", optimize=True)
print(len(letters), "letters ok")


# The name as a picture, with a crystal in the o: no font needed.
def picture(word):
    x, light, gem = 0, "", ""
    square = lambda cells: "".join(f"M{x + i} {LINE - 1 - j}h1v1h-1z" for i, j in sorted(cells))
    for char in word:
        cells = pixels(char, True)
        light += square(cells)
        if char == "o":
            gem += square(
                {
                    (i, j)
                    for i in range(12)
                    for j in range(16)
                    if (i, j) not in cells
                    and {(i, k) for k in range(j)} & cells
                    and {(i, k) for k in range(j, 16)} & cells
                }
            )
        x += len(letters[char][1][0]) + 3
    return x - 2, light, gem


wide, light, gem = picture("Geode")
for name, ink, crystal in (("light", "#f8f7fa", "#a493cc"), ("dark", "#1b1a1f", "#7f6bad")):
    (HERE / f"../mark/name-{name}.svg").write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {wide} 14" width="{wide}" height="14" shape-rendering="crispEdges"><path fill="{ink}" d="{light}"/><path fill="{crystal}" d="{gem}"/></svg>\n'
    )
