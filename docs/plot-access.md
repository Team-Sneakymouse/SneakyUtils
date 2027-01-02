# Plot access: housemates tidy up

Everyone with access to a plot may pick up the things that were put down on it, no matter who put them there (Rob,
2027-01-01). `com.sneakyutils.plots.PlotAccess` is the shared check, here so a plugin with placeable things needs no
dependency on SneakyPlots.

```kotlin
if (!PlotAccess.mayPickUp(player, thing.location, placedIt = mine(thing, player), staff = "myplugin.admin")) return
```

- `mayPickUp(player, at, placedIt, staff)`: whoever placed it (the plugin's own rule, unchanged), the plugin's staff
  permission if it has one, or someone with access to the plot at `at`.
- `has(player, at)`: only the plot part, for a plugin whose own check is more than one line.
- `at` is where the **thing** stands, never the player. Off plots the answer is no, so nothing changes there.
- **Access** is the plot's owner (the account) and its members (the character being played), as SneakyPlots decides.
  Renters and guests who may only open doors don't have it.

## When you use it

- The item goes to the player who picks it up, with its contents and state.
- Clear what you keep about the placer (limits, records) by the id **saved on the thing**, never the clicking player's.
- Take the thing out of the world before handing it over, so two players can't both get it.
- Leave out what holds money, earns for its owner, belongs to one character, or is a pet or vehicle.
- Until every server runs this SneakyUtils, catch `LinkageError` around the call and answer with your own check.

## The owner

SneakyPlots registers the `PlotAccess.Source` on enable. Without it nobody has plot access.
