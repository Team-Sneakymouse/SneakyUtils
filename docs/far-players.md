# Far players

LodServerSupport (LSS) is on the server and in our modpack. Its client mod draws every player the client wasn't sent, however
near they are, and a default copy of whatever they ride (only its type is sent). ModelEngine's `setBaseEntityVisible(false)` on
a player means nobody is sent their real body, so people with the mod saw a second body beside the model, or one sitting on a
wooden armor stand (Rob, 2026-12-30).

Whoever hides a player's base does this along with it:

```kotlin
val far = PlayerUtil.hideFromFarPlayers(plugin, player) // when the base is hidden
far.close()                                             // when it shows again
```

- Each call is its own hold; the player's own "share my position" choice in the mod counts again when the last is closed.
- Closing twice does nothing. Holds also end when the player leaves and when the owning plugin is disabled.
- LSS leaves out invisible, disguised and vanished players and those hidden with `hideEntity` by itself, so none of those
  need it, nor does `PlayerUtil.conceal`.
- Main thread. Without LSS it does nothing. It uses LSS's internals by reflection (0.22.0): when those change, the console
  says so once and the second bodies are back.
