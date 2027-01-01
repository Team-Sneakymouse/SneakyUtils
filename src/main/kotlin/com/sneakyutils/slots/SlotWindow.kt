package com.sneakyutils.slots

import com.sneakyutils.util.DisplayOnlyInventoryHolder
import io.papermc.paper.datacomponent.DataComponentTypes
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.entity.HumanEntity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID
import java.util.function.Consumer
import java.util.function.Predicate

/**
 * The `/slot` window: every button of the tool in hand with what it does now, alone on the left and with Shift on the right; for
 * tools with the five of [SlotButton.FIVE], the button on the left and what it does on the right. A click on one leads to a page of everything it can do; the five passives have a page of their own. Drawn by the title (`lom:slots/window`, drawn by SneakyDarkvale's `tools/slots/window.py`),
 * with invisible buttons over the painted cards; it only covers its own six rows.
 */
class SlotWindow @JvmOverloads constructor(
    private val plugin: JavaPlugin,
    private val slots: Slots,
    private val type: CommandBox = CommandBox { p, was, answer -> TypedCommand.ask(plugin, p, was, answer) },
) : Listener {

    /** Lets them type a command, starting from [was]; the answer is null when they went back. */
    fun interface CommandBox {
        fun ask(player: Player, was: String, answer: Consumer<String?>)
    }

    /** Who may set buttons, asked again at every click ([SlotCommand.join]). */
    internal var may: Predicate<Player> = Predicate { true }
    private var stopped = false

    /** [button]: the one being set, null on the first page and on those of the passives ([passive]). */
    internal class View(val tool: SlotTool, val button: SlotButton?, val page: Int, val passive: Boolean = false) : DisplayOnlyInventoryHolder {
        lateinit var view: Inventory
        /** The tool it is about, and where it was: another one put in its place meanwhile isn't changed. */
        lateinit var item: ItemStack
        var at = 0
        val does = HashMap<Int, () -> Unit>()
        override fun getInventory(): Inventory = view
    }

    private val open = HashMap<UUID, View>()

    internal fun shown(p: HumanEntity): View? = open[p.uniqueId]?.takeIf { p.openInventory.topInventory == it.view }

    /** Null, or why not. */
    fun open(p: Player): String? {
        return if (buttons(p, slots.held(p) ?: return slots.whyNot(p), tell = false)) null else BLOCKED
    }

    /** Whether it opened; [tell]: they hear when it didn't. */
    private fun buttons(p: Player, tool: SlotTool, tell: Boolean = true): Boolean {
        if (slots.buttons.none(SlotButton::sneak)) return few(p, tool, tell)
        val item = p.inventory.itemInMainHand
        val v = View(tool, null, 0)
        val t = WindowText(ART).picture(BUTTONS)
        t.center(LEFT_X, 6, "Press", PALE)
        t.center(RIGHT_X, 6, "With Shift", PALE)
        val cards = ArrayList<Triple<IntRange, String, String>>()
        for (b in slots.buttons - SlotButton.DOUBLE_SNEAK) {
            val row = b.ordinal / 2
            val to = slots.binding(tool, item, b)
            card(t, if (b.sneak) RIGHT_X else LEFT_X, row, slots.words(to), if (to == Binding.Empty) DULL else if (to is Binding.Command) GOLD else WHITE)
            val at = cells(row, b.sneak)
            cards += Triple(at, b.label, slots.words(to))
            at.forEach { v.does[it] = { pick(p, tool, b, 0) } }
        }
        val filled = (0 until Slots.PASSIVES).count { slots.passive(item, it) != null }
        val twice = slots.binding(tool, item, SlotButton.DOUBLE_SNEAK)
        t.center(35, LAST_ROW, "Reset all", WHITE)
        t.center(88, LAST_ROW, "Passives", if (filled > 0) GOLD else WHITE)
        t.center(141, LAST_ROW, SlotButton.DOUBLE_SNEAK.label, if (twice == Binding.Empty) WHITE else GOLD)
        cards += Triple(45..47, "Reset all", "Every button as it came. Passives stay.")
        cards += Triple(48..50, "Passives", "$filled of ${Slots.PASSIVES} set. They work by themselves.")
        cards += Triple(51..53, SlotButton.DOUBLE_SNEAK.label, slots.words(twice))
        for (i in 45..47) v.does[i] = { change(p, tool) { slots.reset(tool, it) } }
        for (i in 48..50) v.does[i] = { passives(p, tool) }
        for (i in 51..53) v.does[i] = { pick(p, tool, SlotButton.DOUBLE_SNEAK, 0) }
        return show(p, v, t, cards, tell)
    }

    /** The first page of a tool without Shift versions: up to five buttons, one under the other. */
    private fun few(p: Player, tool: SlotTool, tell: Boolean): Boolean {
        val item = p.inventory.itemInMainHand
        val v = View(tool, null, 0)
        val t = WindowText(ART).picture(PASSIVES)
        t.center(LEFT_X, 6, "Press", PALE)
        t.center(RIGHT_X, 6, "What it does", PALE)
        val cards = ArrayList<Triple<IntRange, String, String>>()
        slots.buttons.take(ROWS).forEachIndexed { row, b ->
            val to = slots.binding(tool, item, b)
            card(t, LEFT_X, row, b.label, WHITE)
            card(t, RIGHT_X, row, slots.words(to), if (to == Binding.Empty) DULL else if (to is Binding.Command) GOLD else WHITE)
            for (right in listOf(false, true)) cells(row, right).let { at ->
                cards += Triple(at, b.label, slots.words(to))
                at.forEach { v.does[it] = { pick(p, tool, b, 0) } }
            }
        }
        val last = if (slots.passives.isEmpty()) "Close" else "Passives"
        t.center(LEFT_X, LAST_ROW, "Reset all", WHITE)
        t.center(RIGHT_X, LAST_ROW, last, WHITE)
        cells(ROWS, false).let { at -> cards += Triple(at, "Reset all", "Every button as it came."); at.forEach { v.does[it] = { change(p, tool) { i -> slots.reset(tool, i) } } } }
        cells(ROWS, true).let { at ->
            cards += Triple(at, last, "")
            at.forEach { v.does[it] = { if (slots.passives.isEmpty()) p.closeInventory() else passives(p, tool) } }
        }
        return show(p, v, t, cards, tell)
    }

    /** Its five places for passives, each with where the tool has to be for it. */
    private fun passives(p: Player, tool: SlotTool) {
        val item = p.inventory.itemInMainHand
        val v = View(tool, null, 0, true)
        val t = WindowText(ART).picture(PASSIVES)
        t.center(LEFT_X, 6, "Passive", PALE)
        t.center(RIGHT_X, 6, "Works while", PALE)
        val cards = ArrayList<Triple<IntRange, String, String>>()
        for (n in 0 until Slots.PASSIVES) {
            val set = slots.passive(item, n)
            val name = set?.let(slots::passiveName) ?: "Empty"
            card(t, LEFT_X, n, name, if (set == null) DULL else WHITE)
            cells(n, false).let { at ->
                cards += Triple(at, "Passive ${n + 1}: $name", "Works by itself, without a button.")
                at.forEach { v.does[it] = { pickPassive(p, tool, n, 0) } }
            }
            if (set == null) continue
            card(t, RIGHT_X, n, set.where.label, GOLD)
            cells(n, true).let { at ->
                cards += Triple(at, set.where.label, "Click: ${set.where.next().label}")
                at.forEach { v.does[it] = { if (slots.passive(set.id)?.may(p) == true) change(p, tool, ::passives) { i -> slots.setPassive(tool, i, n, set.copy(where = set.where.next())) } } }
            }
        }
        t.center(LEFT_X, LAST_ROW, "Buttons", WHITE)
        t.center(RIGHT_X, LAST_ROW, "Close", WHITE)
        cells(5, false).let { at -> cards += Triple(at, "Buttons", ""); at.forEach { v.does[it] = { buttons(p, tool) } } }
        cells(5, true).let { at -> cards += Triple(at, "Close", ""); at.forEach { v.does[it] = { p.closeInventory() } } }
        show(p, v, t, cards)
    }

    private fun pickPassive(p: Player, tool: SlotTool, n: Int, page: Int) {
        val v = View(tool, null, page, true)
        val now = slots.passive(p.inventory.itemInMainHand, n)
        val put = { to: SetPassive? -> change(p, tool, ::passives) { slots.setPassive(tool, it, n, to) } }
        val t = WindowText(ART).picture(CHOICES)
        t.center(88, 6, "Passive ${n + 1}", PALE)
        val cards = ArrayList<Triple<IntRange, String, String>>()
        val all = slots.passives.filter { it.may(p) }.map { a -> Choice(a.name, a.line, now?.id == a.id) { if (a.may(p)) put(SetPassive(a.id, now?.takeIf { it.id == a.id }?.where ?: a.where)) } }
        choices(v, t, cards, all) { pickPassive(p, tool, n, it) }
        t.center(35, LAST_ROW, "Empty", if (now == null) GOLD else WHITE)
        t.center(141, LAST_ROW, "Back", WHITE)
        cards += Triple(45..47, "Empty", "No passive here.")
        cards += Triple(51..53, "Back", "")
        for (i in 45..47) v.does[i] = { put(null) }
        for (i in 51..53) v.does[i] = { passives(p, tool) }
        show(p, v, t, cards)
    }

    private class Choice(val name: String, val line: String, val now: Boolean, val choose: () -> Unit)

    /** Up to ten of [all] as cards, and the way to the next page. */
    private fun choices(v: View, t: WindowText, cards: MutableList<Triple<IntRange, String, String>>, all: List<Choice>, turn: (Int) -> Unit) {
        all.drop(v.page * PER_PAGE).take(PER_PAGE).forEachIndexed { i, a ->
            val right = i % 2 == 1
            card(t, if (right) RIGHT_X else LEFT_X, i / 2, a.name, if (a.now) GOLD else WHITE)
            val at = cells(i / 2, right)
            cards += Triple(at, a.name, a.line)
            at.forEach { v.does[it] = a.choose }
        }
        if (all.size <= PER_PAGE) return
        val pages = (all.size + PER_PAGE - 1) / PER_PAGE
        t.center(88, 95, ">", GOLD)
        cards += Triple(MORE..MORE, "More", "Page ${v.page + 1} of $pages")
        v.does[MORE] = { turn((v.page + 1) % pages) }
    }

    private fun pick(p: Player, tool: SlotTool, b: SlotButton, page: Int) {
        val v = View(tool, b, page)
        val now = slots.binding(tool, p.inventory.itemInMainHand, b)
        val t = WindowText(ART).picture(CHOICES)
        t.center(88, 6, b.label, PALE)
        val cards = ArrayList<Triple<IntRange, String, String>>()
        val all = slots.actions.filter { it.may(p) }.map { a -> Choice(a.name, a.line, now == Binding.Action(a.id)) { if (a.may(p)) set(p, tool, b, Binding.Action(a.id)) } }
        choices(v, t, cards, all) { pick(p, tool, b, it) }
        t.center(35, LAST_ROW, "Empty", if (now == Binding.Empty) GOLD else WHITE)
        t.center(88, LAST_ROW, "Command", if (now is Binding.Command) GOLD else WHITE)
        t.center(141, LAST_ROW, "Back", WHITE)
        cards += Triple(45..47, "Empty", "The button does what it always does in Minecraft.")
        cards += Triple(48..50, "Command", if (now is Binding.Command) "/${now.line}" else "Type any command you may use.")
        cards += Triple(51..53, "Back", "")
        for (i in 45..47) v.does[i] = { set(p, tool, b, Binding.Empty) }
        for (i in 48..50) v.does[i] = { ask(p, tool, b, (now as? Binding.Command)?.line.orEmpty()) }
        for (i in 51..53) v.does[i] = { buttons(p, tool) }
        show(p, v, t, cards)
    }

    private fun ask(p: Player, tool: SlotTool, b: SlotButton, was: String) {
        p.closeInventory()
        val item = p.inventory.itemInMainHand.clone()
        val at = p.inventory.heldItemSlot
        type.ask(p, was) { typed ->
            // the same tool in the same place, and they may still
            if (stopped || !p.isOnline || !may.test(p) || p.inventory.heldItemSlot != at || p.inventory.itemInMainHand != item || slots.held(p)?.id != tool.id) return@ask
            val line = typed?.let(Binding::command)
            if (line == null) pick(p, tool, b, 0) else set(p, tool, b, line)
        }
    }

    private fun set(p: Player, tool: SlotTool, b: SlotButton, to: Binding) = change(p, tool) { slots.bind(tool, it, b, to, p.uniqueId) }

    private fun change(p: Player, tool: SlotTool, then: (Player, SlotTool) -> Unit = { who, what -> buttons(who, what) }, how: (ItemStack) -> Unit) {
        val item = p.inventory.itemInMainHand
        how(item)
        p.inventory.setItemInMainHand(item)
        then(p, tool)
    }

    private fun card(t: WindowText, x: Int, row: Int, words: String, color: Int) {
        val y = 18 + 18 * row
        val lines = lines(words)
        if (lines.size == 1) t.center(x, y + 6, lines[0], color) else { t.center(x, y + 1, lines[0], color); t.center(x, y + 9, lines[1], color) }
    }

    private fun show(p: Player, v: View, t: WindowText, cards: List<Triple<IntRange, String, String>>, tell: Boolean = true): Boolean {
        v.view = Bukkit.createInventory(v, SIZE, t.build())
        for ((at, name, line) in cards) {
            val item = ItemStack(Material.PAPER).apply { setData(DataComponentTypes.ITEM_MODEL, INVISIBLE) }
            item.editMeta {
                it.displayName(Component.text(name, NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false))
                if (line.isNotEmpty()) it.lore(line.chunked(60).map { l -> Component.text(l, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false) })
            }
            at.forEach { v.view.setItem(it, item) }
        }
        if (p.openInventory(v.view) == null) {
            if (tell) p.sendMessage(Component.text(BLOCKED, NamedTextColor.RED))
            return false
        }
        v.item = p.inventory.itemInMainHand.clone()
        v.at = p.inventory.heldItemSlot
        // after it: opening one closes the one before
        open[p.uniqueId] = v
        return true
    }

    @EventHandler
    fun onDrag(e: InventoryDragEvent) { if (shown(e.whoClicked) != null) e.isCancelled = true }

    @EventHandler
    fun onClick(e: InventoryClickEvent) {
        val v = shown(e.whoClicked) ?: return
        e.isCancelled = true
        val p = e.whoClicked as? Player ?: return
        if (e.clickedInventory != e.view.topInventory) return
        val slot = e.slot
        // never close or open a window inside a click
        plugin.server.scheduler.runTask(plugin, Runnable {
            if (!p.isOnline || shown(p) !== v) return@Runnable
            if (!may.test(p) || p.inventory.heldItemSlot != v.at || p.inventory.itemInMainHand != v.item || slots.held(p)?.id != v.tool.id) p.closeInventory() else v.does[slot]?.invoke()
        })
    }

    @EventHandler
    fun onClose(e: InventoryCloseEvent) {
        open[e.player.uniqueId]?.takeIf { it.view == e.inventory }?.let { open.remove(e.player.uniqueId) }
    }

    /** Nobody keeps a window open whose plugin is gone. */
    fun stop() {
        stopped = true
        open.keys.toList().mapNotNull(Bukkit::getPlayer).forEach { it.closeInventory() }
    }

    companion object {
        /** Another listener kept the window shut. */
        const val BLOCKED = "The window can't open now: you are held in the air, in a ritual, or something else keeps windows shut. Try again after it."
        private const val SIZE = 54
        private const val ROWS = 5
        private const val PER_PAGE = 10
        private const val MORE = 40
        private val ART = Key.key("lom", "slots/window")
        private val INVISIBLE = Key.key("lom", "invisible")
        /** Left and right half of each page. */
        private const val BUTTONS = "\uE300\uE301"
        private const val CHOICES = "\uE302\uE303"
        private const val PASSIVES = "\uE304\uE305"
        private const val LEFT_X = 44
        private const val RIGHT_X = 134
        private const val LAST_ROW = 114
        private const val WIDE = 68
        private const val PALE = 0xD8A8A0
        private const val WHITE = 0xFFF0EA
        private const val GOLD = 0xFFC24A
        private const val DULL = 0x8A6E6A

        /** The slots of a card: four columns left or right of the middle one. */
        internal fun cells(row: Int, right: Boolean): IntRange = (row * 9 + if (right) 5 else 0).let { it..it + 3 }

        /** One or two lines that fit a card, cut between words when they can be. */
        internal fun lines(words: String): List<String> {
            if (WindowText.width(words) <= WIDE) return listOf(WindowText.fit(words, WIDE))
            var n = words.indices.last { WindowText.width(words.take(it + 1)) <= WIDE } + 1
            words.lastIndexOf(' ', n).takeIf { it > 0 }?.let { n = it }
            return listOf(WindowText.fit(words.take(n), WIDE), WindowText.fit(words.drop(n), WIDE))
        }
    }
}
