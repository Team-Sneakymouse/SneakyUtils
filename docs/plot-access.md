# Plot access: housemates tidy up

Everyone with access to a plot may pick up the things that were put down on it, no matter who put them there (Rob,
2027-01-01). `com.sneakyutils.plots.PlotAccess` is the shared check for that. It says who a thing may go to, not
whether it may be removed: SneakyPlots' build rules decide that, so a pick-up asks both.

```kotlin
if (!PlotAccess.mayPickUp(player, thing.location, placedIt = mine(thing, player), staff = "myplugin.admin")) return
if (!mayRemove(player, NamespacedKey(plugin, "my_thing"), thing.location)) return // SneakyPlots' break rule, see below
```

- `mayPickUp(player, at, placedIt, staff)`: whoever placed it (the plugin's own rule, unchanged), the plugin's staff
  permission if it has one, or someone with access to the plot at `at`.
- `has(player, at)`: only the plot part, for a plugin whose own check is more than one line.
- `at` is where the **thing** stands, never the player. Off plots the answer is no, so nothing changes there.
- **Access** is the plot's owner (the account) and its members (the character being played), as SneakyPlots decides.
  Renters and guests who may only open doors don't have it.

## Ask SneakyPlots too

Plot access doesn't replace the build rules. The team policy
([build protection](https://github.com/Team-Sneakymouse/team-development-policy/blob/main/policy/paper-conventions.md#build-protection))
has a plugin call `SneakyPlotsApi.attempt(...)` before a player removes one of its things, and stop when it returns
false:

```kotlin
/** Whether SneakyPlots lets [player] take [thing] away at [at] now; a no shows them its feedback. True without SneakyPlots. */
fun mayRemove(player: Player, thing: NamespacedKey, at: Location): Boolean {
    if (!Bukkit.getPluginManager().isPluginEnabled("SneakyPlots")) return true
    val api = Bukkit.getServicesManager().load(SneakyPlotsApi::class.java) ?: return true
    return api.attempt(player, Action.BREAK, thing, at)
}
```

- Ask `mayPickUp` first, so someone who has no claim to the thing gets your own "not yours" message, and `attempt` last,
  right before you remove it.
- Use the id you place it with (`myplugin:my_thing`). If the plugin already has a helper for the build rules, add the
  break check there.
- This needs SneakyPlots as an optional dependency. Name `Action` only after the enabled check, as above: passing
  `Action.BREAK` in from outside fails with `NoClassDefFoundError` on a server without SneakyPlots.
- The two can disagree. Plot access counts the owner on any character, while the rule that lets people break things on
  their plot (`plot-basics`) is for member characters. An owner playing a character that isn't a member is refused.
  Don't skip the break rule to get around that; it would have to change in SneakyPlots.

## When you use it

- The item goes to the player who picks it up, with its contents and state.
- Clear what you keep about the placer (limits, records) by the id **saved on the thing**, never the clicking player's.
- Take the thing out of the world before handing it over, so two players can't both get it.
- Leave out what holds money, earns for its owner, belongs to one character, or is a pet or vehicle.
- Until every server runs this SneakyUtils, catch `LinkageError` around the call and answer with your own check.

## The owner

SneakyPlots registers the `PlotAccess.Source` on enable. Without it nobody has plot access.
