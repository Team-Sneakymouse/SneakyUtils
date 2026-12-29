# Handouts: harvests and loot into the Bag of Holding

When a player has the Bag of Holding's automatic collecting on for an item, whatever a plugin hands them of it goes into
the bag first (Rob, 2026-12-29). `com.sneakyutils.handouts.Handouts` is the shared way to do that, here in SneakyUtils so
every plugin can call it without a new dependency.

```kotlin
Handouts.give(player, stack)          // or a list of stacks, and where to drop what doesn't fit
```

- Bag as far as it has room, then the inventory, then the ground at the player's feet (or at `at`).
- `Handouts.store(player, stack)` does the bag's part only and returns what is left (null when all of it went in), for a
  plugin with its own way of handing over the rest.
- The stacks passed in aren't changed. Main thread only.
- Things dropped on the ground on purpose need nothing: the bag collects them as the player picks them up.

Use it for harvests, finds and loot. Don't use it for something bought, crafted, handed back or taken out of a menu: the
player expects that in their hands.

## The owner

SneakyBagOfHolding registers a `Handouts.Bag` on enable (`Handouts.bag(null)` on disable). It decides whether the item is
one of its own, whether the player collects it and how many fit. Without it, or with one from before this existed,
everything goes to the inventory.
