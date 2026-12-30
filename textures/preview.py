#!/usr/bin/env python3
"""Preview a two-layer dyeable armor set.

usage: preview.py DIR [--dyes dyes.json] [--anim DYE_AURORA]
DIR holds base_1.png overlay_1.png (chest, arms, boots) and base_2.png overlay_2.png (leggings), 64x32.
Writes DIR/preview.png (still dyes) and DIR/preview.gif (one animated dye, 100 ms a frame).
Needs Pillow.
"""

import argparse
import json
import math
import os

from PIL import Image, ImageDraw

STILL = ["#FFFFFF", "#A32038", "#2884A8", "#50C878", "#FDBE02", "#301934"]
# name, texture u v, box w h d, min corner x y z, inflate, mirrored, which texture
BODY = [
    (0, 0, 8, 8, 8, -4, 24, -4, 0, 0, "body"),
    (16, 16, 8, 12, 4, -4, 12, -2, 0, 0, "body"),
    (40, 16, 4, 12, 4, -8, 12, -2, 0, 0, "body"),
    (40, 16, 4, 12, 4, 4, 12, -2, 0, 1, "body"),
    (0, 16, 4, 12, 4, -4, 0, -2, 0, 0, "body"),
    (0, 16, 4, 12, 4, 0, 0, -2, 0, 1, "body"),
]
ARMOR = [
    (16, 16, 8, 12, 4, -4, 12, -2, 0.5, 0, "legs"),
    (0, 16, 4, 12, 4, -4, 0, -2, 0.5, 0, "legs"),
    (0, 16, 4, 12, 4, 0, 0, -2, 0.5, 1, "legs"),
    (0, 16, 4, 12, 4, -4, 0, -2, 1, 0, "boots"),
    (0, 16, 4, 12, 4, 0, 0, -2, 1, 1, "boots"),
    (16, 16, 8, 12, 4, -4, 12, -2, 1, 0, "chest"),
    (40, 16, 4, 12, 4, -8, 12, -2, 1, 0, "chest"),
    (40, 16, 4, 12, 4, 4, 12, -2, 1, 1, "chest"),
]


def rgb(c):
    return tuple(int(c[i : i + 2], 16) for i in (1, 3, 5))


def tint(im, colour):
    r, g, b, a = im.split()
    cr, cg, cb = rgb(colour)
    return Image.merge(
        "RGBA",
        (r.point(lambda v: v * cr // 255), g.point(lambda v: v * cg // 255), b.point(lambda v: v * cb // 255), a),
    )


def render(tex, s=8, yaw=-28, pitch=10):
    ya, pi, k = math.radians(yaw), math.radians(pitch), s * 2
    w0, h0 = 26 * k, 38 * k
    im, polys = Image.new("RGBA", (w0, h0)), []

    def project(x, y, z):
        x, z = x * math.cos(ya) - z * math.sin(ya), x * math.sin(ya) + z * math.cos(ya)
        y -= 16
        y, z = y * math.cos(pi) - z * math.sin(pi), y * math.sin(pi) + z * math.cos(pi)
        return w0 / 2 + x * k, h0 / 2 - y * k, z

    for u, v, w, h, d, x, y, z, f, mirror, name in BODY + ARMOR:
        x0, y0, z0, x1, y1, z1 = x - f, y - f, z - f, x + w + f, y + h + f, z + d + f
        for (tu, tv, tw, th), o, a, c, shade in (
            ((u + d, v + d, w, h), (x0, y1, z1), (x1 - x0, 0, 0), (0, y0 - y1, 0), 1),
            ((u + d + w, v + d, d, h), (x1, y1, z1), (0, 0, z0 - z1), (0, y0 - y1, 0), 0.74),
            ((u, v + d, d, h), (x0, y1, z0), (0, 0, z1 - z0), (0, y0 - y1, 0), 0.74),
            ((u + d, v, w, d), (x0, y1, z0), (x1 - x0, 0, 0), (0, 0, z1 - z0), 0.94),
        ):
            for j in range(th):
                for i in range(tw):
                    px = tex[name].getpixel((tu + (tw - 1 - i if mirror else i), tv + j))
                    if px[3] < 8:
                        continue
                    q = [
                        project(*(o[n] + a[n] * (i + p) / tw + c[n] * (j + r) / th for n in range(3)))
                        for p, r in ((0, 0), (1, 0), (1, 1), (0, 1))
                    ]
                    if (q[1][0] - q[0][0]) * (q[3][1] - q[0][1]) - (q[1][1] - q[0][1]) * (q[3][0] - q[0][0]) > 0:
                        polys.append(
                            (
                                sum(p[2] for p in q) / 4 + f * 0.01,
                                [p[:2] for p in q],
                                tuple(int(t * shade) for t in px[:3]),
                            )
                        )
    draw = ImageDraw.Draw(im)
    for _, q, c in sorted(polys, key=lambda p: p[0]):
        draw.polygon(q, fill=c + (255,))
    return im.resize((w0 // 2, h0 // 2), Image.LANCZOS)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("dir")
    p.add_argument(
        "--dyes",
        default=os.path.expanduser("~/.cache/skyblock-refs/NotEnoughUpdates_NotEnoughUpdates-REPO/constants/dyes.json"),
    )
    p.add_argument("--anim", default="DYE_AURORA")
    a = p.parse_args()
    t = {}
    for n in ("base_1", "overlay_1", "base_2", "overlay_2"):
        t[n] = Image.open(os.path.join(a.dir, n + ".png")).convert("RGBA")
        if t[n].size != (64, 32):
            p.error(f"{n}.png is {t[n].size}, it must be 64x32")
    body = Image.new("RGBA", (64, 32), (96, 92, 106, 255))

    def dressed(chest, legs, boots):
        out = {"body": body}
        for name, n, c in (("chest", 1, chest), ("legs", 2, legs), ("boots", 1, boots)):
            out[name] = tint(t[f"base_{n}"], c)
            out[name].alpha_composite(t[f"overlay_{n}"])
        return render(out)

    still = [dressed(c, c, c) for c in STILL]
    w, h = still[0].size
    sheet = Image.new("RGBA", (w * len(still), h), (40, 38, 46, 255))
    for i, im in enumerate(still):
        sheet.alpha_composite(im, (i * w, 0))
    sheet.save(os.path.join(a.dir, "preview.png"))
    with open(a.dyes) as file:
        frames = json.load(file)["animated"][a.anim]
    gif = []
    for k in range(len(frames)):
        # each slot runs 5 frames ahead of the one below it, as SkyOcean does
        im = Image.new("RGBA", (w, h), (40, 38, 46, 255))
        im.alpha_composite(dressed(*(frames[(k + o) % len(frames)] for o in (10, 5, 0))))
        gif.append(im.convert("RGB"))
    gif[0].save(os.path.join(a.dir, "preview.gif"), save_all=True, append_images=gif[1:], duration=100, loop=0)
    print(f"wrote preview.png and preview.gif in {a.dir}")


if __name__ == "__main__":
    main()
