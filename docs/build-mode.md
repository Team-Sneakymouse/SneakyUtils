# Build Mode

What admins get from `/gmc` instead of creative (Rob, 2026-12-28). They fly, can't be hurt, break blocks at once and have
every block, but **their game mode stays survival**, so no plugin meets a creative player. It lives in `com.sneakyutils.build`.

## For the admin

- `/gmc` turns it on and opens the menu; `/gmc` again or `/gms` turns it off. `/gmc <player>` and `/gms <player>` do it for
  somebody else. `/gms` also brings you back to survival from creative, spectator and adventure.
- **F** opens and closes the menu. Shift and F swaps hands as always.
- **Menu:** click takes a block, shift click puts it in the hotbar, 1 to 9 in that slot, right click makes it a favourite.
  Nothing goes over an item of your own.
- **Tabs:** this district, every district (workbenches, redstone and so on), favourites, last used, every block. Search looks
  through all of them, the district's own first. Hatched slots aren't blocks of the district. "Districts" shows another one.
- **Breaking:** one click, one block, whatever is in the hand. Holding the button breaks a block every 6 ticks, as in
  creative. No drops, no experience, no tool wear. What was in a chest falls out; a filled shulker box stays filled.
- **Barriers, bedrock, lights** and other blocks nobody can dig need the same block in the hand, because furniture stands on
  barriers.
- **Placing** never uses a block up, your own plain ones included. Items with a name or a mark are used up as always.
- **Middle click** gets the block you look at.
- CraftEngine blocks break at once too, but give their item back, because placing one costs it. Furniture comes off as always.
- Plot rules still count, as they do in creative: `/plot bypass`.

## Nothing leaves it

Blocks from the menu carry the mark `sneakyutils:build_block`. `BuildGuard` keeps them out of every window, frame, animal,
bundle and recipe, and a dropped one is gone. They're taken away when the mode ends: `/gms`, a death, leaving the server, a
character switch, another game mode, a server stop. After a crash they go at the next join or character load. Food isn't in
the menu, nor are command blocks and spawners.

## For other plugins

- Breaks and places are the admin's own `BlockBreakEvent` and `BlockPlaceEvent`, so CoreProtect and plot rules see them.
- `SneakyUtils.isBuilding(player)` tells staff building from play: ask it before you give experience or loot for a block.
- `BuildPalettes` is the service that says what a district is built of. SneakyPlots answers from its live rules. Without it
  the menu only has "every block".

| Permission | Also accepted | For |
|---|---|---|
| `sneakyutils.command.gmc` | `cmi.command.gm` with `cmi.command.gm.creative` | the mode |
| `sneakyutils.command.gmc.others` | those with `cmi.command.gm.others` | somebody else |
| `sneakyutils.command.gms` | `cmi.command.gm` with `cmi.command.gm.survival` | back to survival |
| `sneakyutils.command.gms.others` | those with `cmi.command.gm.others` | somebody else |
| `sneakyutils.build.everyblock` | `cmi.command.gm` with `cmi.command.gm.creative` | blocks outside the district |

Whoever is in the mode can always leave it. `/cmi gm`, `/gm` and `/gamemode` still give the real creative.

## The menu's look

The whole window is drawn in the title with fonts from the pack (`plugins/sneakyutils` in craftengine-resources).
`tools/build-mode/build.py` draws the pictures and writes `BuildThemes.kt`; `BuildSheet` puts them in place.
`tools/build-mode/preview.py` makes mock-ups, and with `--titles` it draws the titles the plugin really sends, which
`BuildMenuPartsTest` writes to `build/build-mode/`.
