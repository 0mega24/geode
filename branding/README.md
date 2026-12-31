# Geode branding

![Geode: a cracked stone with quartz crystals beside the name](banner/banner-1280x320.png)

This folder holds the logo, mark, banners, font and colours for Geode, a Fabric mod for Hypixel SkyBlock.

## What is here

- `logo/`: the logo, a cracked grey stone with clear quartz inside, violet at the root.
  - `logo-64.png` is the logo itself. `logo-128` to `logo-1024` are the same pixels at larger sizes.
  - `logo-32` comes from a simpler version of the model, and `logo-16` is drawn by hand.
  - `icon-512.png` is the logo on a dark background, for mod sites and launchers.
  - `logo.blend` is the 3D model (Blender 5.2).
- `mark/`: the simple mark. It is the same stone in one or two flat colours, as SVG, for 32 px and 16 px.
  - white, black and violet are one colour each.
  - two-dark is for dark backgrounds and two-light is for light ones.
  - `name-light.svg` and `name-dark.svg` show the name Geode with a crystal in the o. `name-light` has light letters for dark backgrounds. `name-dark` is for light backgrounds.
- `banner/`: `banner-1280x320.png` for the README, `banner-links-1280x640.png` for link previews, the crystals alone at 320x80, and their 3D model `banner-crystals.blend`.
- `font/`: two fonts made for this project, Geode Pixel and Geode Smooth. They are the same letters, sharp or with round edges, each regular and bold, as `.ttf` and `.woff2`. They are as wide and high as the letters of the game, and sharp at 16, 32, 48 and 64 px. They have only English letters, digits and signs. `letters.txt` holds the drawing of each letter, and `font.py` builds the font files and the letters for the font module of the mod. They use the SIL Open Font License, in `OFL.txt`. They are also two of the four letter choices of the font module in the game. The sharp ones are exact at GUI scale 2 and 4.
- `colors.css`: the colours.
- `source/`: `crystals.py` makes the logo and the banner crystals in Blender. `mark.py` writes the mark SVGs and the logo at 16 px.

## Colours

| Name | Hex | Use |
|---|---|---|
| Night | `#121115` | darkest background |
| Ground | `#1b1a1f` | banner, dark pages, dark text |
| Panel | `#26242b` | second background |
| Rock | `#47434f` | lines, the stone in the mark |
| Stone | `#86828f` | the stone |
| Mist | `#a8a4b0` | quiet text on dark |
| Quartz | `#dddbe2` | crystals, the mark on dark |
| White | `#f8f7fa` | text on dark |
| Root | `#5a4687` | buttons, links on light |
| Violet | `#a493cc` | hints on dark |
| Pale | `#d2c7e8` | links on dark |

## How to use it

- Grey leads. Violet is only a hint: a button, a link, the root of a crystal.
- Always use the pixel versions, never a smooth render of the 3D model.
- Use the logo at 32 px and up. Below 32 px, or when you need one colour, use the mark.
- Scale pixel art only by whole steps (2x, 3x, 4x) and turn off smoothing.
- Do not recolour or stretch the logo.
- Use Geode Pixel, bold, for the name and page titles, Inter for body text, and JetBrains Mono for code.

## How to build

Run these from `branding/`.

To write the mark SVGs and the small logo:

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
