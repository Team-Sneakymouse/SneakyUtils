# Drawing a player's body

`com.sneakyutils.body` draws a player out of item displays: any skin (classic or slim), hat and held items, in any pose,
without a shader. Use it for anything that stands in for a player and moves (a dance, a double).

ModelEngine's player limbs and other shader-drawn bodies don't show for players with Voxy (in our modpack): their parts
are sent over a thousand blocks too low, and the shader that brings them back needs the distance fog Voxy removes.

```kotlin
val look = BodyLook(SneakyUtils.getPlayerSkins())
look.look(player)                                   // again every half second or so: the skin arrives a moment later
for (part in BodyPart.all) {                        // one item display each, at the feet, the body's yaw, no pitch
    display.itemDisplayTransform = part.display
    display.setItemStack(look.item(part))           // null: nothing (no hat, empty hand, skin not here yet)
    display.transformation = part.place(offset, turn, look.skull)   // the pose of part.limb
}
```

- Not `BodyPart.entries`: it is a Kotlin type, and plugins each carry their own Kotlin (LinkageError on the server; unit
  tests don't show it).
- `place` takes the pose of `part.limb` as the vanilla player model has it (pixels; x to the player's left, y down, z to
  the back). `Vector3f()` and `Quaternionf()` is a player standing still.
- `SneakyUtils.getPlayerSkins().get(url)` before the body is needed starts fetching the skin early.
- The models are in craftengine-resources: `lom:mermaid_skin_<part>` (`SkinPart`) and `lom:mermaid_helmet_<armour>`, made
  by `modelengine/generators/sneakytails_mermaid_v2.py`.
- On ModelEngine item bones (`ir_`) use `SkinPart` alone; add the model before setting anything on its bones.
- The player themselves still has to be hidden; their own client draws what an invisible player wears and holds.
