# Geode branding

![Geode: a cracked stone with violet crystals beside the name](banner/banner-1280x320.png)

This folder holds the logo, mark, banners, font and colours for Geode, a Fabric mod for Hypixel SkyBlock.

## What is here

- `logo/`: the logo, a cracked stone with violet crystals.
  - `logo-64.png` is the logo itself. `logo-128` to `logo-1024` are the same pixels at larger sizes.
  - `logo-32` and `logo-16` come from a simpler version of the model, made for small sizes.
  - `icon-512.png` is the logo on a violet background, for mod sites and launchers.
  - `logo-smooth-1024.png` is a smooth render.
  - `logo.blend` is the 3D model (Blender 5.2).
- `mark/`: the simple mark. It is the same stone in one or two flat colours, as SVG, for 32 px and 16 px.
  - white, black and violet are one colour each.
  - two-dark is for dark backgrounds and two-light is for light ones.
  - `name-light.svg` and `name-dark.svg` show the name Geode with a crystal in the o. `name-light` has light letters for dark backgrounds. `name-dark` is for light backgrounds.
- `banner/`: `banner-1280x320.png` for the README, `banner-links-1280x640.png` for link previews, the crystals alone at 320x80, and their 3D model `banner-crystals.blend`.
- `font/`: Geode Pixel, a pixel font made for this project (`GeodePixel.ttf` and `.woff2`). It is sharp at 16, 32, 48 and 64 px and has only English letters, digits and signs. `letters.txt` holds the drawing of each letter, and `font.py` builds the font files. It uses the SIL Open Font License, in `OFL.txt`.
- `colors.css`: the colours.
- `source/`: `crystals.py` makes the logo and the banner crystals in Blender. `mark.py` writes the mark SVGs.

## Colours

| Name | Hex | Use |
|---|---|---|
| Ground | `#2e1a47` | banner and top bars |
| Night | `#1d1628` | dark pages and dark text |
| Deep | `#3a1a6b` | second background |
| Violet | `#7239cf` | buttons and the mark |
| Crystal | `#b181fb` | accent on dark |
| Pale | `#e6d4ff` | links and buttons on dark |
| White | `#faf5ff` | text on violet |
| Stone | `#a39eae` | quiet text on dark |
| Rock | `#454052` | the stone in the mark |

## How to use it

- Use the logo at 32 px and up. Below 32 px, or when you need one colour, use the mark.
- Scale pixel art only by whole steps (2x, 3x, 4x) and turn off smoothing.
- Do not recolour or stretch the logo.
- Use Geode Pixel for the name and page titles, Inter for body text, and JetBrains Mono for code.

## How to build

Run these from `branding/`.

To write the mark SVGs:

```sh
python3 source/mark.py
```

To render the logo and banner crystals:

```sh
nice blender -b --factory-startup -P source/crystals.py -- OUT
```

`OUT` is the folder the pictures are written to. Add `--files` to get the `.blend` files instead.

## Note

Geode is not made, approved or supported by Hypixel or Mojang, and nothing here uses their art.
