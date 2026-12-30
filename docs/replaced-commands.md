# Replaced CMI commands

We are replacing CMI commands with our own, one at a time (Rob, 2026-12-28). They live in `com.sneakyutils.commands`.

| Command | Replaces | Class |
|---|---|---|
| `/heal [player]` | `/cmi heal` | `HealCommand`, `Healing` |
| `/gmc [player]` | `/cmi gm creative` | `GmcCommand`, `com.sneakyutils.build` ([build-mode.md](build-mode.md)) |
| `/gms [player]` | `/cmi gm survival` | `GmsCommand` |

## How the plain command becomes ours

`CommandTakeover` gives us the plain label (`/heal`) for players, the console, command blocks and
`Bukkit.dispatchCommand`, whatever the load order and after a CMI reload. CMI's config doesn't have to change.
`/cmi heal` is still CMI's version.

CMI's own switch is `heal: Enabled:` under `Alias:` in `plugins/CMI/Settings/Alias.yml`. Setting it to `false` is
tidier but not needed.

## Adding one

1. Write a class that implements `ReplacedCommand`.
2. Add it to the list in `ReplacedCommands`.
3. Declare its permissions in `paper-plugin.yml`. Check them with `mayUse`, which also accepts the CMI nodes, so nobody
   loses the command.
4. Add it to the table above.

## /heal

- Health goes to the full maximum at once, SneakyRacials' real health included.
- Harmful potion effects, fire, freezing and lack of air go, and so do MagicSpells' damage over time, stuns and
  silences. Good and neutral effects stay. Food isn't touched.
- No damage for 3 seconds (`Healing.IMMUNE_TICKS`). Healing again restarts them. `/kill` and the void still work, and so
  does whatever sets health directly instead of dealing damage.
- Nobody gets a message, sound or effect. Only a mistake is answered: a player who isn't online (or whom the sender
  can't see), no permission, or wrong arguments.
- Another plugin that heals somebody calls `SneakyUtils.heal(player)`: the same, without the 3 seconds. It answers `false`
  for the dead.
- The dead are left alone: dead, spectating (the respawn scene is), or a ghost waiting for the Clerics.

| Permission | Also accepted | For |
|---|---|---|
| `sneakyutils.command.heal` | `cmi.command.heal` | yourself |
| `sneakyutils.command.heal.others` | `cmi.command.heal` with `cmi.command.heal.others` | someone else |

Both default to operators. Set to `false` on an account, ours wins over the CMI node.
