"""The simple mark, drawn pixel by pixel: S is stone, C is crystal. `python3 mark.py` writes ../mark/mark-*.svg."""

import pathlib

OUT = pathlib.Path(__file__).parent / "../mark"
COLOURS = {
    "white": ("#ffffff", "#ffffff"),
    "black": ("#1d1628", "#1d1628"),
    "violet": ("#7239cf", "#7239cf"),
    "two-dark": ("#e4e1ea", "#b181fb"),
    "two-light": ("#454052", "#7239cf"),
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
