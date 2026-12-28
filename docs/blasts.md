# Blasts: hearing explosions

Most explosions in our plugins break no blocks, and Paper only has an event for the ones that do. `BlastEvent` is heard
for all of them (Rob, 2026-12-28: explosions destroy theme park rides).

```kotlin
// a plugin whose things can be blown up
@EventHandler
fun onBlast(e: BlastEvent) { /* e.location, e.radius, e.by */ }

// a plugin whose explosion is only sounds, particles and its own damage: once per explosion
BlastEvent.fire(at, radius, player)
```

- **By itself:** TNT, creepers, fireballs and every `World.createExplosion`, with or without broken blocks. The radius is
  always `SERVER_RADIUS`, because the server doesn't tell the explosion's power. Call `fire` too for a much bigger one.
- **Never:** fireworks, wind charges and wind bursts, and explosions another plugin cancelled.
- The location of a server's explosion is the middle of its block; the server doesn't tell the exact spot.
- It comes a tick after the server's explosion, and at once from `fire`. The same explosion can be heard twice.
- `BlocksDamagedEvent` has the blocks that `AlteredBlockManager.apply` removed as `damage`, `explosion` or `fire`: one
  event per tick and name, with explosions in one of their own. Bulk changes (`bulk`) aren't in it.
- A plugin that may run with an older SneakyUtils catches `LinkageError` around `fire`.
- With an older SneakyUtils a listener class that handles either event isn't registered at all, so give them a class of
  their own.
- An explosion whose game event another plugin cancels isn't heard either.
