"""The simple mark, drawn pixel by pixel: S is stone, C is crystal. `python3 mark.py` writes ../mark/mark-*.svg.
The logo at 16 px is drawn here too, because a render is not clear at that size: ../logo/logo-16.png."""

import pathlib
import struct
import zlib

OUT = pathlib.Path(__file__).parent / "../mark"
COLOURS = {
    "white": ("#ffffff", "#ffffff"),
    "black": ("#1b1a1f", "#1b1a1f"),
    "violet": ("#5a4687", "#5a4687"),
    "two-dark": ("#dddbe2", "#a493cc"),
    "two-light": ("#47434f", "#7f6bad"),
}
BIG = """
................................
................................
................SSSSSS..........
.............SSSSSSSSSS.........
............SSSSSSSSSSSSS.......
..........SSSS.......SSSSS......
........SSSS...C.......SSSS.....
.......SSSS....CC.......SSSS....
......SSS.....CCCC.......SSSS...
.....SSS.....CCCCC.......SSSSS..
....SSS.....CCCCCCC....C.SSSSS..
...SSS......CCCCCCC...CC..SSSS..
...SS..CC...CCCCCCC..CCC..SSSS..
..SSS.CCCC..CCCCCCC.CCCC..SSSSS.
..SS..CCCC..CCCCCC..CCCC.SSSSSS.
.SSS..CCCC..CCCCCC..CCCC.SSSSSS.
.SSS..CCCCC.CCCCCC.CCCC.SSSSSSS.
.SSS..CCCCC.CCCCCC.CCC.SSSSSSSS.
.SSSS.CCCCC.CCCCCC.CC.SSSSSSSSS.
.SSSS..CCCC.CCCCCC...SSSSSSSSS..
..SSSS..CCC.CCCCC..SSSSSSSSSSS..
..SSSSS..CC.CCC..SSSSSSSSSSSSS..
...SSSSS....C..SSSSSSSSSSSSSS...
....SSSSSS....SSSSSSSSSSSSSS....
.....SSSSSSSSSSSSSSSSSSSSSS.....
......SSSSSSSSSSSSSSSSSSSS......
.......SSSSSSSSSSSSSSSSSS.......
.........SSSSSSSSSSSSSSS........
...........SSSSSSSSSSS..........
.............SSSSSS.............
................................
................................"""
SMALL = """
.......SSSSS....
.....SSS..SSS...
...SSS......SS..
..SS.....C...SS.
.SS....CCC...SSS
.S..C..CCC.C..SS
SS.CC..CCC.CC.SS
S..CCC.CCC.CC.SS
S..CCC.CCC.C.SSS
SS..CC.CCC..SSSS
SS..C.CCC..SSSSS
.SS.....SSSSSSS.
.SSSSSSSSSSSSSS.
..SSSSSSSSSSSS..
...SSSSSSSSSS...
.....SSSSSS....."""


def svg(rows, stone, crystal):
    n = len(rows)
    assert all(len(row) == n for row in rows)

    def path(kind):
        return "".join(f"M{x} {y}h1v1h-1z" for y, row in enumerate(rows) for x, c in enumerate(row) if c == kind)

    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {n} {n}" width="{n}" height="{n}" '
        f'shape-rendering="crispEdges"><path fill="{stone}" d="{path("S")}"/>'
        f'<path fill="{crystal}" d="{path("C")}"/></svg>\n'
    )


for rows in (BIG.split(), SMALL.split()):
    for colour, pair in COLOURS.items():
        (OUT / f"mark-{len(rows)}-{colour}.svg").write_text(svg(rows, *pair))

LOGO = """
......rrrrr.....
....rrrhhhrrs...
..rrhhhhhhhhrss.
..rhhhhhwhhhrss.
.rhhhhhwwghhhrss
.rhhwhhwwghwhrss
rhhwwghwwghwgrsd
rhhwwghwwghwgrsd
rhhwvghwvghvprsd
rhhvvphvvphvhrsd
.rhhvphvvphhrsdd
.rhhhhhvphrrsddk
..rrhhhhrrrssdk.
..srrrrrrsssddk.
...sssssssddkk..
.....ddddkkk...."""
SHADES = dict(
    r="#dddbe2", s="#86828f", d="#64606d", k="#47434f", h="#231c31", w="#f8f7fa", g="#a8a4b0", v="#a493cc", p="#5a4687"
)


def png(rows):
    def part(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))

    def pixel(c):
        return bytes.fromhex(SHADES[c][1:]) + b"\xff" if c != "." else bytes(4)

    assert len(rows) == 16 and all(len(row) == 16 for row in rows)
    data = b"".join(b"\0" + b"".join(map(pixel, row)) for row in rows)
    head = struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + part(b"IHDR", head) + part(b"IDAT", zlib.compress(data, 9)) + part(b"IEND", b"")


(OUT / "../logo/logo-16.png").write_bytes(png(LOGO.split()))
