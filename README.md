<h1><img src="branding/banner/banner-1280x320.png" alt="Geode" width="100%"></h1>

A client-side Fabric mod for Hypixel SkyBlock on Minecraft 26.3. The modpack that it is played with and,
later, its home server live here too.

Early work. What runs now:

- **HUD**: item grid, bars, a scoreboard card for each place, tab list, info strip, gear, pickups,
  goal line and rates per hour with NPC prices. The recording sign of ReplayMod is one of its parts.
- **Alerts** in two weights: big with a sound for what you must do now, a small card for the rest.
- **Timers**: forge, events of the calendar, cakes, God Potion, full minions and your own (`/geode timer 30m Tea`) in one list that stays
  when you leave. `/geode timer` tells what is next, and a message has a button for the way there.
- **Chat** box with spam as small lines, tabs for players, server and mods, and a right click to copy; each kind of message is full, small or hidden. Your own rules,
  links, pictures, and a key to look back.
- **Party**: `/geode ping` or a key sends the place you look at. Coordinates in chat become waypoints, `!warp` and the like become a button for you to click.
- **Share with party**: dungeon secrets, pings without a chat line and goals that you gather together, over a server that
  one of you [hosts](server/nix/module.nix). It is off, asks before anything leaves your PC, and `/geode party-share` shows, saves and deletes what the server has of you.
- **Items**: rarity and levels in menus, kept items, locked slots, tooltips with missing enchants,
  and with `/geode tooltips museum on` what you have not donated. `/coopadd` needs a second time.
- **Recipes and wiki**: SkyBlock recipes in REI, and `W` on an item opens its wiki page in the game.
- **Craft helper**: `C` on an item shows what it takes, how many you own, where they are and what to make first.
- **Paths**: `/geode go Bank` or `/geode go 10 70 -20` draws the way there at the height of your eyes: around walls, up ladders, over
  gaps. The marked chest, places from party chat and Fairy Souls (`/geode soul next`) lead you the same way.
- **Mining**: `/geode commission` or a key shows the way to a gem in sight or the nearest place for one of your
  commissions, each time another one, then to an emissary. While one is done, all emissaries of the map are waypoints.
  Precision Mining gets a mark on the block, and what chests, trees and finds give adds up in one line in chat. What Fetchur wants and how much
  you own, and the block that Puzzler means.
- **Sessions**: `/geode session` keeps what you got each time; `name`, `pause` and `new` it, and `compare 1 2` puts two
  side by side by the hour.
- **Chance**: `/geode chance 1/500 300 mf 150` tells how likely a drop is by now, and the tries for 50%, 90% and 95%.
- **Waypoints**: `/geode waypoint add Forge` keeps where you stand, in groups with colours. Copy a list from another mod, or
  coordinates from the chat, and click Paste in `/geode waypoint`: Geode finds out which form it is.

  | Mod | Paste from it | Copy for it |
  | --- | --- | --- |
  | Skyblocker | yes, both forms | yes |
  | Skytils | yes, V1 and V2 | yes, V1 |
  | SkyHanni, Coleweight | yes | yes, one group, places are numbered |
  | Firmament | yes, also from where you stand | yes, one group, without names and colours |
  | Odin | yes | yes |
  | Soopy, Skysoft | yes | no |
  | waypointer | what it exports for another mod, not its own text | yes: it reads all of these |
- **HUD extras**: vitality, air, pressure and speed when they matter, your equipment (`/geode gear on`), and the song
  that Spotify plays (`/geode music on`, Linux with `playerctl`).
- **Goals and sacks**: `/geode goals add 80 Flawless Ruby` counts all that you own. `/geode pull` takes the parts
  out of your sacks, one click for one `/gfs`; the items you mark stay on the HUD.
- **Storage**: every ender chest page and backpack in sight at once, the open one large above your own items,
  your own layouts of pages that belong together, a search over all that you own with sacks
  and island chests, sums in the same box, and ideas that free slots. `/geode find ruby` works anywhere.
- **Keys**: hold G for a small wheel, move the mouse a little, let go: sacks, storage, pets, loadouts, warps. Any key, or
  Alt and a key, can send a command, and `/h` can stand for `/warp hub`. One press is always one command.
  Tab finishes `/warp`, `/gfs`, `/viewrecipe`, `/bz`, `/ahs` and `/joindungeon`: `/warp hollows` finds `crystals`.
- **Sounds**: mute single sounds or make them quieter, `entity.phantom, block.anvil.land 30%`.
- **World**: beams on rare drops and raffle tickets, zoom, light, hidden mobs, a line or a flat colour on
  the mobs you hunt while you can see them, block outline and where an etherwarp goes. What a Treecapitator, a
  builder's wand or Pickobulus will take is one lit area. Titanium, glowing mushrooms and frozen treasure get a line
  when you can see them, and your slayer boss a bar with its health and time.
- **Dungeons**: the rooms of the game's own map with you and your party, how many secrets the room has and you found, your
  score with what is missing for the next letter, one line with what to do next, and the end of the run as one line in
  the chat. It leads you to each secret of the room step by
  step (`Lever > Chest`), on foot or with the tools that you say you have, and shows where the TNT goes. In each puzzle
  room of the Catacombs you see what to do: the next step is bright green, later steps are dim, numbers show the order,
  and the word Click marks where to click.
- **Island events**: the raffle, the goblin raid or the festival of now with its time and place, and the one that is about to
  start, in one small card in place of boss bars and lines of the scoreboard.
- **Fishing hotspots**: a ring that turns green when your bobber is inside, a waypoint from the Hotspot Radar, and
  `/geode hotspot` writes the nearest one in the chat for you to send.
- **Your hand**: the drill swings in time with the blocks it breaks, stays still when only its fuel or lore changes, and a
  mob you hit takes the colour you choose (`/geode hand hit aqua`). `/geode light on` lowers the flames before your
  eyes and lets you see far in water and lava.
- **Look of your items**: `/geode look` opens a page with your worn item or a hotbar item large on the left.
  Beside it you change name, color, trim, glint and model, see it at once and can reset each. Only you see it.
  Typed forms like `/geode look name &bCoral` still work for the item in your hand.
- **Powder chests**: `/geode chests on` puts the seconds left over each treasure chest you dig out, and leads you to the
  one that is gone first if you like.
- **Crystal Hollows**: `/geode nucleus on` works out where the metal detector and two uses of a Wishing Compass lead. It
  marks the temple, the city and the others when you come in, when you see who stands there, and when somebody writes
  where they are; those have a question mark until you were there. Nothing behind a wall counts.
- **Kills**: the mob you kill most, per hour, and `/geode kills` for all of them.
- **Rates in your unit**: `/geode rates unit raw` counts 5 enchanted diamonds as 800; `enchanted` and `coins` work too. A
  collection in your tab list tells how long it is to the next level. `/geode times` says where the session went.
- **Daily quests**: `/geode timer` lists those of your tab list that are open, with an alert when one opens again.
- **Luck**: `/geode chance 1/500 Ghost mf 150 got 2` takes your kills and tells how many players have fewer or more.
- **Menus**: chests, shops, the SkyBlock menu and your inventory in one look, with what is new, done or ready to claim
  marked on the item. A shop is a list with prices. Commissions, slayers, skills and quests are a
  list with bars, and all of a row takes the click. Your inventory keeps its places and adds your equipment, stats,
  pet, warps and own buttons. REI shows only where you handle items.
- **Wardrobe, equipment, loadouts**: each set on a model of you. Pin the sets you use and give them names; tabs switch
  between the pinned ones, all of them, and an editor (one set at a time, columns, or models with slots). A click or
  its number wears a set.
- **Pets**: a grid with levels, or a list with bars to the next level.
- **Heart of the Mountain and of the Forest**: all tiers in one screen with levels and bars. At the side stands what the
  perk under the mouse does, what the way to its last level costs and how far your powder goes.
- **Inventory**: your stats, pet and buttons in a column beside your items, or at vanilla width
  (`/geode menu bagStats inside`).
- **Minions, anvil, stash, accessory powers**: a minion shows its storage, upgrades and your own items at once; the anvil
  says what is new on the result; the stash puts the same things together, as lines or as a grid when there are many.
- **Keys in menus**: `1` to `9` pick a pet, a set or a loadout, the arrows turn the page. `B` on two slots of your
  inventory makes a pair that a shift click swaps.
- **Buttons in the foot**: the way back, pages and other buttons of a menu are one row of small icons, centered in
  the foot of the card, in the same order on all pages. Pointing at one shows its name right above it.
  `/geode menu card off` takes the dark card away.
- **Size of menus**: `/geode menu size 3` makes menus larger or smaller than the rest of the screen.
- **Own look for items**: another name, dye, trim, shine or model for one item, seen by you alone.
- **Streamer mode**: names and the lobby are other words in all text on the screen (`/geode privacy on`). Skins stay.
- **Backup and sharing**: a copy of all you set, once a day (`/geode restore`), and your settings in the clipboard for a
  friend (`/geode share`). `/geode copy` puts an item, menu or tab list there, to make rules with.

## Good to know

- **Picture previews**: They are off at first. To show a picture, the game asks
  the site that hosts it, and that site sees your IP address, as with any link that you open in a browser.
- **Chat lines sliding in**: The mod Chat Animation moves chat lines too. Use only one of the two.
- **Font**: A resource pack that brings its own letters wins over the font of Geode.
- **Hiding players**: Geode knows who is in your co-op only after you joined SkyBlock once with this module on.
- **Hiding particles**: Some particles show where something is, for example where to dig. Hidden ones cannot help you.
- **Hidden mobs and players**: They are still there and can be hit.
- **Locked items**: Items that you lock with the V key cannot be dropped, sold or traded.
- **Alerts**: A big alert is a title with a sound. A small alert is a card at the top right.
- **Recorder**: It saves what the server sends to a file on your PC, without names.
- **Spotify**: The song shows only on Linux with playerctl.

## Install

The whole pack, with [Prism Launcher](https://prismlauncher.org):

1. Download [Geode.zip](https://github.com/0mega24/geode/releases/latest/download/Geode.zip).
2. In Prism: **Add Instance**, **Import**, choose the file.
3. Press **Launch**. The first start downloads all mods, later starts only what changed.

An update comes by itself at the next start. Your worlds, keys, video options and all you set in Geode stay as you left
them; the mods and their technical settings follow the pack. Prism picks Java 25; the game may use 4 GB of memory, which you change under
**Edit**, **Settings**.

Only the mod: put `geode-26.3-<version>.jar` from the [releases](https://github.com/0mega24/geode/releases) in your
`mods` folder. It needs Minecraft 26.3 with Fabric Loader, [Fabric API](https://modrinth.com/mod/fabric-api) and
[Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin). It does not update itself.

## Modules that swap while you play

Geode is a small core plus modules. Each module is its own jar, and the core can load, replace and
drop one in a running game: no restart, no relog.

```
/geode                        the settings screen
/geode recorder               is it on, and what can you set
/geode recorder off           stop it, and free all that it used
/geode recorder toggle        turn it on when it is off, and off when it is on
/geode scoreboard card off    change one setting
/geode scoreboard card reset  back to the default
/geode perf                   what each module needs: usual, worst, and memory with "memory"
```

Drop a jar in `<game folder>/geode/modules` and it starts. Take it out and it is gone. A module that
throws is stopped by itself; the rest of the game goes on.

The core can be swapped too: `make live` puts a new build into the open game in less than a second, menu open or not.
Only a new mixin, a new picture or another Minecraft needs a restart. Code that does not start gives way to the old one.

Settings are one JSON file, `config/geode/settings.json`. Save it in your editor and the running game
follows.

## Build and play

You need [Nix](https://nixos.org) with flakes. Everything else comes from the dev shell.

```sh
make build        # jar in mod/build/libs
make run          # the game with the dev build
make modules      # rebuild the modules; a running `make run` picks them up
make instance     # a Prism Launcher instance "Geode" with all pinned mods
make install      # put the jar in it
make live         # new code into the open game of that instance, no restart
```

`make` lists the rest.

The modpack is a [packwiz](https://packwiz.infra.link) pack in `pack/`: add a mod there with
`packwiz modrinth add <name>`, then `make refresh`. The instance downloads it at its next start.

## Release a version

The mod and the pack have one version. A merge to main reaches no player; a tag does. The number says what changed:

| Number | When |
|---|---|
| patch, 0.1.0 to 0.1.1 | only repairs; nothing new |
| minor, 0.1.1 to 0.2.0 | anything new or changed for the player, also a new mod in the pack |
| major, 1.0.0 and up | the player's settings or modules of others stop working; before 1.0 this is a minor |

A version is one step after the last tag. A patch stops when a merge since then is a `feat` or has a `!`;
from 1.0 on, a minor stops at a `!` too.

1. Raise `version` in `mod/gradle.properties` and in `pack/pack.toml` to the same number and merge to main.
2. `make release files` shows what players would get, in `build/release`. It publishes nothing.
3. Tag that commit of main:

```sh
git tag -m "Geode 0.2.0" v0.2.0
git push origin v0.2.0
```

GitHub then builds the jar and `Geode.zip`, puts them on the release page and moves the branch `release`, which the
launchers read. Nobody commits to that branch by hand. When a step fails, run the failed jobs again on the page of the
workflow. To take a version back, revert the change and release a higher number.

When main already has new things that must wait, a repair goes out from the branch `hotfix`:

1. `git switch -c hotfix v0.2.0`, from the last tag. Commit the fix and the version 0.2.1 in both files.
2. `git push origin hotfix`, then tag that commit `v0.2.1` and push the tag, as above.
3. Merge `hotfix` into main with a merge commit, not a squash, and delete the branch. Until then main can release nothing.

A file under `pack/config` that players change in the game gets `preserve = true` in `pack/index.toml`: they get it
once and then it is theirs. `make refresh` keeps these marks.

## Write a module

A folder in `mod/modules/<id>` with a class `dev.omega24.geode.module.<id>.Main`:

```kotlin
class Main : Module() {
    override val page = Page.HUD
    override val title = "Where am I"
    override val help = "/geode where"

    override fun Scope.start() {
        val color by setting("color", "Colour", "aqua", Kind.Text)
        Incoming.hud.listen { /* draw */ }
        command("where", "prints the area") { Boards.place.area }
    }
}
```

There is no stop function. Whatever goes through the scope is taken back when the module stops.

## Folders

| Folder | What is in it |
| --- | --- |
| `mod/` | the core, `mod/modules/` the modules |
| `pack/` | the modpack: pinned mods and their settings, linked into the instance |
| `textures/` | armor and block art, under [its own licence](textures/LICENSE) |

## Tests

`make test game` starts the real game on a hidden, silent display and talks to it the way SkyBlock
does: sidebar, tab list, action bar, menus and items with hidden data, from a local world. No account
and no server.
`make test game ARGS=-Ponly=RecipesTest` runs one test class.
To keep a PC free of test games, write the ssh name of another machine to `~/.config/geode/tests-host`: then
`scripts/game-tests` runs all of them there, and nothing else starts one here.

`make profile` plays the busiest screen with a flight recorder running and writes one page with flame
graphs, heat maps and the cost of each change. The speed test fails when Geode needs more than 0.3 ms or
40 KB of new memory for a frame. In the game, `/geode perf` shows the same for each module, anything that
holds the game for 5 ms is logged, and `geode/perf.csv` gets one line a minute.

## Licence

Code: [GPL-3.0-or-later](LICENSE), Sean Lidy (0mega24/omega24). Textures: all rights reserved, see
[textures/LICENSE](textures/LICENSE). Items and recipes come from the
[NotEnoughUpdates data](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO) (MIT), which the mod
downloads while you play. NPC prices come from Hypixel's public item list. Wiki pages are read from the
[SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki) (CC BY-NC-SA) when you open one.

Much of Geode is ported from other open mods, and the file that has it says so:
[Skyblocker](https://github.com/SkyblockerMod/Skyblocker) (LGPL-3.0),
[SkyHanni](https://github.com/hannibal002/SkyHanni) (LGPL-2.1),
[NotEnoughUpdates](https://github.com/NotEnoughUpdates/NotEnoughUpdates) (LGPL-3.0),
[Firmament](https://github.com/FirmamentMC/Firmament) (GPL-3.0),
[CommandKeys](https://github.com/TerminalMC/CommandKeys) (Apache-2.0),
[SkyblockAddons](https://github.com/Fix3dll/SkyblockAddons) (LGPL-3.0),
[Odin](https://github.com/odtheking/Odin) (BSD-3-Clause),
[DungeonRoomsMod](https://github.com/Quantizr/DungeonRoomsMod) (GPL-3.0),
[SecretRoutes](https://github.com/yourboykyle/SecretRoutes) (GPL-3.0),
[ChatEmojis](https://github.com/RMJTromp/ChatEmojis) (GPL-3.0) and
[Compact Chat](https://github.com/caoimhebyrne/compact-chat) (MIT).

Geode is not made or approved by Hypixel or Mojang; use it at your own risk.
