# Tracked things

The admins follow some things on the Dashboard's map besides players: vehicles, unique items (the Dragon Orbs, and
later named swords, hair clips, hats), Citizens NPCs. The plugin that owns them describes them through
`TrackedThings` (`com.sneakyutils.tracking`); SneakyDashboardLink reads all of them and sends them to the Dashboard.
Neither side depends on the other, only on SneakyUtils.

```java
TrackedThings tracked = SneakyUtils.getTrackedThings();
tracked.register(plugin, () -> vehicles.values().stream().map(v ->
    TrackedThing.builder("vehicle", "vehicle", v.id.toString())
        .type(v.type.id).label(v.displayName()).state(v.driver != null ? "driven" : "parked")
        .holder(v.driver).place(v.location()).owner(v.owner).since(v.stateSince)
        .build()).toList());

// wherever a vehicle is put down, driven, parked or put away:
tracked.changed();
```

## The source

`register(owner, source)` adds a `TrackedThingSource`, a function returning the owner's things as they are now. It
is called on the server thread about once a second and soon after `changed()`. Keep it cheap: read what the plugin
keeps in memory, never the disk or database, and never load a chunk. A source that throws is left out of that
snapshot (logged once until it works again) and the other sources still count. The registration ends with
`close()` or when the owner disables.

Call `changed()` when one of the things changes state: picked up, dropped, driven, parked, gone. It works on any
thread and is cheap to call often (several calls in one tick become one). It makes the Dashboard show the change at
once instead of within a second. A thing that only moves needs no call.

## Describing a thing

| Field | Meaning |
|---|---|
| `category` | What the map groups and toggles by: `vehicle`, `legendary`, `npc`. A new category needs an icon on the Dashboard; until then it is drawn with a plain marker. |
| `kind`, `id` | The same kind and id as the thing's chronicle events (`ChronicleEvent.thing(kind, id)`), so the Dashboard can link to its history: `orb` `3`, `vehicle` `<uuid>`, `item` `<magic item id>`, `npc` `<citizens id>`. Stable for as long as the thing exists. `kind:id` must be unique across plugins; the first registered source wins a clash. |
| `type` | What sort of thing it is, for the icon: a vehicle type id, a magic item id. |
| `label` | The name the map shows, plain text. Defaults to the id. |
| `state` | One lower-case word; `present` when not set. Use the common ones where they fit: `parked`, `driven`, `towed`, `autopilot`, `moving`, `held`, `worn`, `ground`, `placed`, `seated`, `spawned`, `despawned`, `gone`. |
| `holder` | Account of the player it is with (held, worn, driven). The map draws it on that player's marker, so it moves with them. |
| `attachedTo` | The tracked thing it moves with (a towed vehicle with its tow truck). |
| `place` | Where it is now, or last known. Set it even with a holder: it is the fallback while that player isn't on the map. Null when it has no position (in a garage, gone). |
| `owner` | Account that owns it. |
| `riders` | Accounts aboard other than the holder. |
| `since` | When it entered `state`, epoch milliseconds, when known. |
| `skin` | For something that looks like a player (an NPC): the hash at the end of its skin's `textures.minecraft.net/texture/<hash>` URL, 1 to 128 hex digits. The map draws that face in the marker instead of the category icon. Paper's `PlayerProfile.getTextures().getSkin()` gives the URL. |
| `character` | The SneakyCharacterManager character it is, for a character left behind as an NPC. The Dashboard links it to that character's page. |

The builder checks the format (lower-case words for category, kind and state; ids of `[A-Za-z0-9_.:-]`, at most 64
characters) and throws `IllegalArgumentException` on a mistake. Text that the Dashboard can't show in full (a label
past 32 characters) is shortened by the reader, not refused.

Include a thing without a position when the admins would want to see that it exists (a unique orb that is gone, so
the map can say so); leave out what they wouldn't (toys, vehicles put away in a garage).

`place(null)` is ambiguous between the `TrackedPlace` and `Location` overloads; leave the call out instead (no
position is the default).
