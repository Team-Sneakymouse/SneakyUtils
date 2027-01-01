# Slottable tools

An item whose buttons its holder sets with `/slot`: each does an action a plugin offers, or a typed command. It began in
SneakyDarkvale; SneakyClasses uses it too. All of it is `com.sneakyutils.slots`. Depend on SneakyUtils as usual.

```kotlin
private lateinit var window: SlotWindow

override fun onEnable() {
    val slots = Slots(SneakyItemsAPI::keyOf, SlotButton.FIVE, whereFrom = "Get one with /class.")
    window = SlotWindow(this, slots)
    slots.add(SlotAction("slam", "Slam", "They can't move for 3 seconds.", may = { knows(it, "slam") }) { p -> slam(p) })  // null, or why not
    slots.add(SlotTool("halberd", "Halberd", defaults = emptyMap(), isIt = { false }, may = { p -> true }, item = HALBERD))  // its SneakyItems id
    server.pluginManager.registerEvents(SlotButtons(this, slots, lookedAt = { null }), this)
    server.pluginManager.registerEvents(window, this)
    SlotCommand.join(this, slots, window) { it.hasPermission("myplugin.use") }
    lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { it.registrar().register(SlotCommand.create(), "Choose what the buttons of the tool in your hand do") }
}

override fun onDisable() = window.stop()
```

- **One `Slots` for each plugin.** Its tools are only offered its own actions. A tool is a SneakyItems item, known by its id (`item`);
  SneakyUtils can't ask SneakyItems itself, so the plugin passes `SneakyItemsAPI::keyOf`.
- **Buttons.** `SlotButton.entries` is left, right, F, Q and the middle button, each with and without Shift, and double sneak.
  `SlotButton.FIVE` is left, right, F, Q and double sneak; with it Shift changes nothing. Two presses of sneak within 7 ticks are a
  double sneak. In a seat sneaking means getting off, so it doesn't count there.
- **An empty button** stays Minecraft's own.
- **`/slot`** is one command for all. Every plugin with tools registers `SlotCommand.create()`; whichever the server keeps knows
  them all. `join` says who may set that plugin's tools.
- **On the item**: `sneakydarkvale:slot_<button>` (`-` empty, `a:<action>`, `c:<command>`), `slot_<button>_by` (the account that typed
  the command; it runs for nobody else) and `passive_1` to `passive_5`. Players' tools have them: never rename one, nor an action's id.
- **Passives**: `Slots` keeps them on the item and the window sets them. What starts and stops them needs SneakyItems and is in
  SneakyDarkvale (`slots/SlotPassives.kt`).
- The window's picture is the pack font `lom:slots/window`, drawn by SneakyDarkvale's `tools/slots/window.py`.
