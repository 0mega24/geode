#!/usr/bin/env python3
"""Make the empty sheets that you draw on.

usage: blank_sheets.py all          every picture that Geode asks for, to draw on: signs and marks as they are, icons blank
       blank_sheets.py armor NAME   a dyeable set in textures/armor/NAME: blank sheets, guide.png and set.json
       blank_sheets.py icon NAME    a blank picture for a button, a page or a sign of the HUD
       blank_sheets.py list         every icon that the mod asks for, and whether it is drawn
A file that is there already is never written over. Then: preview.py for a set, pack.py for the resource pack.
"""

import json
import re
import struct
import sys
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
CODE = HERE.parent / "mod/src/client/kotlin/dev/omega24/geode"
PIECES = ("helmet", "chestplate", "leggings", "boots")
CLEAR = (0, 0, 0, 0)
GRAY = (190, 190, 190, 255)
SPRITES = HERE.parent / "mod/src/client/resources/assets/geode/textures/gui/sprites"
SHADES = {".": CLEAR, "+": (255, 255, 255, 255), "#": (205, 205, 205, 255), "-": (150, 150, 150, 255)}
# Parts of a sheet: u v and the box w h d. Sheet 1 is worn as helmet, chest and boots, sheet 2 as leggings.
SHEETS = {
    1: {"head": (0, 0, 8, 8, 8), "chest": (16, 16, 8, 12, 4), "arm": (40, 16, 4, 12, 4), "boot": (0, 16, 4, 12, 4)},
    2: {"waist": (16, 16, 8, 12, 4), "leg": (0, 16, 4, 12, 4)},
}
# Top, bottom, right, front, left and back, each in its own colour on the guide.
FACES = ((240, 200, 80), (130, 100, 60), (90, 160, 230), (120, 210, 120), (190, 120, 220), (225, 110, 100))


def png(width, height, dot):
    """The bytes of a PNG; dot(x, y) gives red, green, blue and alpha."""
    rows = b"".join(b"\0" + bytes(c for x in range(width) for c in dot(x, y)) for y in range(height))

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    head = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def save(path, width, height, dot):
    if path.exists():
        print(f"kept   {path.relative_to(HERE)}")
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png(width, height, dot))
    print(f"wrote  {path.relative_to(HERE)}")


def is_drawn(path, width, height):
    """False for no file and for one that is still as blank_sheets.py made it: a blank one would make the thing invisible."""
    return path.exists() and path.read_bytes() != template(path, width, height)


def template(path, width, height):
    """What there is before anybody draws. The mod paints a sign in a colour of the theme, so it is gray here."""
    if path.parent.name == "gui":
        return (SPRITES / path.name).read_bytes()
    rows = signs().get(path.stem) if path.parent.name == "sign" else None
    return png(width, height, lambda x, y: SHADES[rows[y][x]] if rows else CLEAR)


def faces(u, v, w, h, d):
    """The six sides of a box on its sheet, in the order of FACES."""
    return (
        (u + d, v, w, d),
        (u + d + w, v, w, d),
        (u, v + d, d, h),
        (u + d, v + d, w, h),
        (u + d + w, v + d, d, h),
        (u + 2 * d + w, v + d, w, h),
    )


def side(sheet, x, y):
    for box in SHEETS[sheet].values():
        for colour, (left, top, w, h) in zip(FACES, faces(*box)):
            if left <= x < left + w and top <= y < top + h:
                return colour
    return None


def armor(name):
    folder = HERE / "armor" / name
    for n in SHEETS:
        save(folder / f"base_{n}.png", 64, 32, lambda x, y, n=n: GRAY if side(n, x, y) else CLEAR)
        save(folder / f"overlay_{n}.png", 64, 32, lambda x, y: CLEAR)

    def guide(x, y):
        colour = side(1 if y < 32 else 2, x, y % 32)
        return (*colour, 255) if colour else CLEAR

    save(folder / "guide.png", 64, 64, guide)
    for piece in PIECES:
        save(folder / f"{piece}.png", 16, 16, lambda x, y: CLEAR)
        save(folder / f"{piece}_overlay.png", 16, 16, lambda x, y: CLEAR)
    config = folder / "set.json"
    if not config.exists():
        config.write_text(json.dumps({"color": "#A06540", "items": {p: [] for p in PIECES}}, indent=2) + "\n")
        print(f'wrote  {config.relative_to(HERE)}: put the SkyBlock ids in it, such as ["WISE_DRAGON_BOOTS"]')
    print(
        "guide: sheet 1 above, sheet 2 below; yellow top, brown bottom, blue right, green front, purple left, red back"
    )


def wanted():
    """Name -> size, read from the code so that this list is never old."""
    icons = re.findall(r'^\s+"([a-z]+)" to Items\.', (CODE / "game/Icons.kt").read_text(), re.M)
    pages = re.findall(r"^\s+Page\.([A-Z]+) to Items\.", (CODE / "ui/SettingsScreen.kt").read_text(), re.M)
    return (
        {f"icon/{n}": (16, 16) for n in sorted(icons)}
        | {f"icon/page_{p.lower()}": (16, 16) for p in pages}
        | {f"sign/{n}": (len(rows[0]), len(rows)) for n, rows in signs().items()}
        | {f"gui/{p.stem}": struct.unpack(">II", p.read_bytes()[16:24]) for p in sorted(SPRITES.glob("*.png"))}
    )


def signs():
    """Name -> the rows of the small pictures that the code has itself."""
    text = (CODE / "hud/Icon.kt").read_text()
    return {
        name: re.findall(r'"([.#+-]+)"', re.search(rf"val {value} = Icon\((.*)\)", text)[1])
        for name, value in re.findall(r'^\s+"([a-z]+)" to ([A-Z]+),', text, re.M)
    }


def main():
    word, name = (sys.argv[1:] + ["", ""])[:2]
    if word == "list":
        for path, (w, h) in wanted().items():
            print(f"{'drawn' if is_drawn(HERE / f'{path}.png', w, h) else '-':6} {path}.png {w}x{h}")
    elif word == "armor" and re.fullmatch(r"[a-z0-9_]+", name):
        armor(name)
    elif word == "all":
        for path, (w, h) in wanted().items():
            target = HERE / f"{path}.png"
            if not target.exists():
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(template(target, w, h))
                print(f"wrote  {path}.png")
    elif word == "icon" and name:
        found = {p: size for p, size in wanted().items() if name in (p, p.split("/")[1])}
        if not found:
            sys.exit(f"the mod asks for no icon {name}; see blank_sheets.py list")
        for path, (w, h) in found.items():
            save(HERE / f"{path}.png", w, h, lambda x, y: CLEAR)
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
