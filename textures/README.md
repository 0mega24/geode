# Texture template

Every picture that Geode asks for is here, ready to draw on. Geode finds the names by itself.

| Folder | What | Size |
|---|---|---|
| `sign/` | small signs of the HUD, in gray: the theme gives them their colour | 7x7, 8x8 |
| `icon/` | buttons and settings pages; blank ones keep the item of the game | 16x16 |
| `gui/` | slots and the marks on items | as they are |
| `armor/<set>/` | armor sets that take a dye | 64x32, 16x16 |

Two or four times as many pixels work too, as long as the shape stays.

```sh
textures/blank_sheets.py all         # brings back pictures that are missing
textures/blank_sheets.py list        # what is drawn and what is not
textures/blank_sheets.py armor NAME  # a new armor set with a guide
textures/preview.py DIR              # the set on a body, in several dyes
textures/pack.py                     # textures/build/geode-textures.zip, a resource pack of what is drawn
```

Colours of tiles, lines and text are not pictures. They are in `config/geode/theme.json`, and a save shows at once.
