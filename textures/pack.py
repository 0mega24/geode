#!/usr/bin/env python3
"""Build the resource pack from what is drawn: textures/build/geode-textures.zip

usage: pack.py [--out FILE]
Reads armor/<set>/, icon/<name>.png, sign/<name>.png and gui/<name>.png; blank_sheets.py makes the empty ones. The mod looks for these names in
GeodeTextures.kt. What is not drawn yet is left out, and the game shows what it had. A mistake stops the build.
"""

import argparse
import json
import re
import struct
import sys
import zipfile
from pathlib import Path

from blank_sheets import HERE, PIECES, is_drawn, wanted

# The resource version of Minecraft 26.3.
FORMAT = 97
ASSETS = "assets/geode"


def size(path):
    head = path.read_bytes()[:24]
    if head[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"{path.relative_to(HERE)} is not a PNG")
    return struct.unpack(">II", head[16:24])


class Pack:
    def __init__(self):
        self.files = {}
        self.looks = {}

    def json(self, path, value):
        self.files[path] = json.dumps(value, indent=2).encode() + b"\n"

    def picture(self, path, source, want):
        w, h = size(source)
        # Twice or four times as fine is fine too, as long as the shape fits.
        if w * want[1] != h * want[0] or w % want[0]:
            raise ValueError(f"{source.relative_to(HERE)} is {w}x{h}, it must be {want[0]}x{want[1]} or a multiple")
        self.files[path] = source.read_bytes()

    def item(self, name, layers, tint=None):
        """A flat item; with a tint its first layer takes the dye."""
        self.json(
            f"{ASSETS}/models/item/{name}.json",
            {
                "parent": "minecraft:item/generated",
                "textures": {f"layer{i}": f"geode:item/{layer}" for i, layer in enumerate(layers)},
            },
        )
        model = {"type": "minecraft:model", "model": f"geode:item/{name}"}
        if tint is not None:
            model["tints"] = [{"type": "minecraft:dye", "default": tint}]
        self.json(f"{ASSETS}/items/{name}.json", {"model": model})

    def armor(self, folder):
        name = folder.name
        config = json.loads((folder / "set.json").read_text())
        if not re.fullmatch(r"#[0-9A-Fa-f]{6}", config["color"]):
            raise ValueError(f"armor/{name}/set.json: the colour must look like #A06540")
        # The game wants it as a signed number with full alpha.
        colour = int(config["color"][1:], 16) - 0x1000000
        for n, layer in ((1, "humanoid"), (2, "humanoid_leggings")):
            for kind, end in (("base", ""), ("overlay", "_overlay")):
                target = f"{ASSETS}/textures/entity/equipment/{layer}/{name}{end}.png"
                self.picture(target, folder / f"{kind}_{n}.png", (64, 32))
        layers = [
            {"texture": f"geode:{name}", "dyeable": {"color_when_undyed": colour}},
            {"texture": f"geode:{name}_overlay"},
        ]
        self.json(f"{ASSETS}/equipment/{name}.json", {"layers": {"humanoid": layers, "humanoid_leggings": layers}})
        for piece in PIECES:
            pictures = [folder / f"{piece}{end}.png" for end in ("", "_overlay")]
            look = {"armor": f"geode:{name}"}
            if is_drawn(pictures[0], 16, 16) and pictures[1].exists():
                for p in pictures:
                    self.picture(f"{ASSETS}/textures/item/{name}/{p.name}", p, (16, 16))
                self.item(f"{name}/{piece}", [f"{name}/{p.stem}" for p in pictures], colour)
                look["model"] = f"geode:{name}/{piece}"
            for item in config["items"].get(piece, []):
                if item in self.looks:
                    raise ValueError(f"{item} is in two sets, one of them is {name}")
                self.looks[item] = look

    def icons(self):
        names = wanted()
        for path in sorted([*HERE.glob("icon/*.png"), *HERE.glob("sign/*.png"), *HERE.glob("gui/*.png")]):
            key = f"{path.parent.name}/{path.stem}"
            if key not in names:
                raise ValueError(f"{key}.png: the mod asks for no such icon; see blank_sheets.py list")
            if not is_drawn(path, *names[key]):
                continue
            if path.parent.name == "gui":
                self.picture(f"{ASSETS}/textures/gui/sprites/{path.name}", path, names[key])
            elif path.parent.name == "sign":
                self.picture(f"{ASSETS}/textures/gui/sprites/icon/{path.stem}.png", path, names[key])
            else:
                self.picture(f"{ASSETS}/textures/item/{key}.png", path, names[key])
                self.item(key, [key])
        return names


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--out", type=Path, default=HERE / "build/geode-textures.zip")
    out = p.parse_args().out
    pack = Pack()
    try:
        sets = sorted(f.parent for f in HERE.glob("armor/*/set.json"))
        for folder in sets:
            pack.armor(folder)
        names = pack.icons()
    except (ValueError, KeyError, OSError) as e:
        sys.exit(f"not built: {e}")
    pack.json("pack.mcmeta", {"pack": {"description": "Geode textures", "min_format": FORMAT, "max_format": FORMAT}})
    pack.json(f"{ASSETS}/looks.json", pack.looks)
    pack.files["LICENSE"] = (HERE / "LICENSE").read_bytes()
    out.parent.mkdir(parents=True, exist_ok=True)
    part = out.with_suffix(".part")
    with zipfile.ZipFile(part, "w", zipfile.ZIP_DEFLATED) as target:
        for path, data in sorted(pack.files.items()):
            # A fixed time, so the same pictures give the same file.
            target.writestr(zipfile.ZipInfo(path, (2026, 1, 1, 0, 0, 0)), data, zipfile.ZIP_DEFLATED)
    part.replace(out)
    drawn = sum(is_drawn(HERE / f"{n}.png", *wh) for n, wh in names.items())
    print(f"{out}: {len(sets)} sets for {len(pack.looks)} items, {drawn}/{len(names)} icons")


if __name__ == "__main__":
    main()
