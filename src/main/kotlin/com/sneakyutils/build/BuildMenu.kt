package com.sneakyutils.build

import com.sneakyutils.util.DisplayOnlyInventoryHolder
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin

/** The menu with the blocks, over the builder's own inventory, which stays usable. */
internal class BuildMenu(
    private val plugin: Plugin,
    private val mode: BuildMode,
    /** Asks the player what to search for; a parameter for tests, which have no dialogs. */
    private val ask: (Player, String, (String?) -> Unit) -> Unit = { player, before, answer -> player.showDialog(BuildSearch.dialog(before, answer)) },
) : Listener {
    /** What a builder looks at. It stays as it was while the mode is on. */
    class Looking {
        var tab: BuildTab? = null
        var page = 0

        /** The district chosen to look at, or null for the one they stand in. */
        var district: String? = null
        var query: String? = null

        fun show(tab: BuildTab) {
            this.tab = tab
            page = 0
            query = null
        }
    }

    /** One open window: which block lies in which slot, and what the other slots do. */
    class Window(val blocks: Map<Int, Material>, val buttons: Map<Int, (Player, InventoryClickEvent) -> Unit>) : DisplayOnlyInventoryHolder {
        lateinit var view: Inventory
        override fun getInventory(): Inventory = view
    }

    private fun palettes(): BuildPalettes? = plugin.server.servicesManager.load(BuildPalettes::class.java)

    /** The blocks [player] may take without the right to every block: their district's and those for all of them. */
    fun allowedHere(player: Player): Set<Material> {
        val rules = palettes() ?: return emptySet()
        val here = rules.districtAt(player.location)?.let(rules::blocksOf).orEmpty()
        return (here + rules.blocksEverywhere()).mapNotNullTo(HashSet(), BuildBlocks::itemOf)
    }

    fun mayTake(player: Player, item: Material): Boolean = mode.mayEverything(player) || item in allowedHere(player)

    fun open(player: Player) {
        val builder = mode.builder(player) ?: return
        val look = builder.looking
        val rules = palettes()
        val here = rules?.districtAt(player.location)
        val district = look.district ?: here
        val everything = mode.mayEverything(player)
        val tab = look.tab ?: if (district != null) BuildTab.DISTRICT else if (everything) BuildTab.EVERYTHING else BuildTab.PIECES

        val own = BuildBlocks.sorted(district?.let { rules?.blocksOf(it) }.orEmpty())
        val pieces = BuildBlocks.sorted(rules?.blocksEverywhere().orEmpty())
        val query = look.query
        val blocks = when {
            query != null -> LinkedHashSet<Material>().apply {
                addAll(BuildBlocks.search(query, own))
                addAll(BuildBlocks.search(query, pieces))
                if (everything) addAll(BuildBlocks.search(query, BuildBlocks.ALL))
            }.toList()
            tab == BuildTab.DISTRICT -> own
            tab == BuildTab.PIECES -> pieces
            tab == BuildTab.FAVOURITES -> builder.notes.favourites.toList()
            tab == BuildTab.RECENT -> builder.notes.recent.toList()
            else -> if (everything) BuildBlocks.ALL else emptyList()
        }
        val pages = maxOf(1, (blocks.size + PAGE - 1) / PAGE)
        look.page = look.page.coerceIn(0, pages - 1)
        val shown = blocks.drop(look.page * PAGE).take(PAGE)

        val name = district?.let { rules?.districts()?.get(it) ?: it }
        val sheet = BuildSheet(BuildThemes.of(district))
        sheet.window()
        if (query == null) sheet.tab(tab)
        if (look.page > 0) sheet.left()
        if (look.page < pages - 1) sheet.right()
        // marks only where they tell something: not on a page where every block would have one
        val home = (own + pieces).toHashSet()
        val hatch = district != null && (query != null || tab == BuildTab.FAVOURITES || tab == BuildTab.RECENT)
        for ((n, item) in shown.withIndex()) {
            if (hatch && item !in home) sheet.foreign(n)
            if (tab != BuildTab.FAVOURITES || query != null) if (item in builder.notes.favourites) sheet.star(n)
        }
        val title = when {
            query != null -> if (blocks.isEmpty()) "Nothing found" else "${blocks.size} found"
            tab == BuildTab.DISTRICT -> name ?: "No district here"
            else -> tab.label
        }
        sheet.heading(title, if (pages > 1) "${look.page + 1}/$pages" else "")
        sheet.search(query)
        sheet.districtsLabel()
        sheet.footer("Press F to open this menu")

        val items = HashMap<Int, ItemStack>()
        val buttons = HashMap<Int, (Player, InventoryClickEvent) -> Unit>()
        fun button(slots: IntRange, name: String, vararg lines: String, does: ((Player, InventoryClickEvent) -> Unit)?) {
            val icon = icon(name, *lines)
            for (slot in slots) {
                items[slot] = icon
                if (does != null) buttons[slot] = does
            }
        }
        fun again(change: () -> Unit): (Player, InventoryClickEvent) -> Unit = { p, _ ->
            change()
            soon(p) { open(p) }
        }
        for (t in BuildTab.entries) {
            val says = if (t == BuildTab.EVERYTHING && !everything) "You only have the blocks of the districts" else t.says
            val label = if (t == BuildTab.DISTRICT) name ?: t.label else t.label
            button(t.ordinal..t.ordinal, label, says) { p, _ ->
                // outside the districts there's nothing to show, so choose one
                if (t == BuildTab.DISTRICT && district == null && rules != null) soon(p) { openDistricts(p) }
                else {
                    look.show(t)
                    soon(p) { open(p) }
                }
            }
        }
        button(5..8, if (query == null) "Search" else "Search again", "The district's own blocks come first") { p, _ -> soon(p) { search(p) } }
        if (look.page > 0) button(LEFT..LEFT, "Page back", does = again { look.page-- })
        if (look.page < pages - 1) button(RIGHT..RIGHT, "Next page", does = again { look.page++ })
        button(47..50, "Districts", "See what another district is built of") { p, _ -> if (rules != null) soon(p) { openDistricts(p) } }
        button(HELP..HELP, "How it works", *HELP_LINES, does = null)
        button(BIN..BIN, "Bin", "$LEFT_BUTTON Throw away the block you hold", "Shift+$LEFT_BUTTON Throw away all Build Mode blocks") { p, click ->
            if (BuildBlocks.isOurs(p.itemOnCursor)) p.setItemOnCursor(null)
            if (click.isShiftClick) mode.clear(p)
        }
        button(LEAVE..LEAVE, "Leave Build Mode", "The same as /gms") { p, _ -> soon(p) { mode.end(p) } }
        val slots = HashMap<Int, Material>()
        val allowed = if (everything) emptySet() else allowedHere(player)
        for ((n, item) in shown.withIndex()) {
            slots[FIRST + n] = item
            items[FIRST + n] = ItemStack(item).apply {
                if (!everything && item !in allowed) editMeta { it.lore(listOf(plain("Not for the district you're in", NamedTextColor.GRAY))) }
            }
        }
        show(player, Window(slots, buttons), sheet, items)
    }

    fun openDistricts(player: Player) {
        val look = mode.builder(player)?.looking ?: return
        val rules = palettes() ?: return
        val names = rules.districts()
        val sheet = BuildSheet(BuildThemes.DEFAULT)
        sheet.districts()
        val items = HashMap<Int, ItemStack>()
        val buttons = HashMap<Int, (Player, InventoryClickEvent) -> Unit>()
        for ((n, card) in BuildThemes.CARDS.withIndex()) {
            val district = card.takeIf { n > 0 }
            val name = if (district == null) "Where I am" else names[district] ?: continue
            if (look.district == district) sheet.card(n)
            // the full names are longer than a card
            sheet.cardLabel(n, name.removeSuffix(" District"), BuildThemes.of(district).label)
            val icon = icon(name, if (district == null) "The menu follows you from district to district" else "Look at the blocks of $name")
            for (slot in (n % 6 * 9 + n / 6 * 5).let { it..it + 3 }) {
                items[slot] = icon
                buttons[slot] = { p, _ ->
                    look.district = district
                    look.show(BuildTab.DISTRICT)
                    if (district == null) look.tab = null
                    soon(p) { open(p) }
                }
            }
        }
        sheet.heading("Which district?")
        sheet.footer("Press F to open this menu")
        show(player, Window(emptyMap(), buttons), sheet, items)
    }

    private fun search(player: Player) {
        val look = mode.builder(player)?.looking ?: return
        player.closeInventory()
        ask(player, look.query.orEmpty()) { typed ->
            soon(player) {
                if (typed != null) {
                    look.query = typed.trim().ifEmpty { null }
                    look.page = 0
                }
                open(player)
            }
        }
    }

    /** Opens [window], and leaves what the player holds on the mouse there. */
    private fun show(player: Player, window: Window, sheet: BuildSheet, items: Map<Int, ItemStack>) {
        window.view = plugin.server.createInventory(window, SIZE, sheet.build())
        items.forEach(window.view::setItem)
        val held = player.itemOnCursor
        player.setItemOnCursor(null)
        val opened = player.openInventory(window.view) != null
        if (held.isEmpty) return
        if (opened) player.setItemOnCursor(held)
        else player.inventory.addItem(held).values.forEach { player.world.dropItem(player.location, it) }
    }

    /** On the next tick: a window can't be opened in the middle of a click. */
    private fun soon(player: Player, does: () -> Unit) {
        plugin.server.scheduler.runTask(plugin, Runnable { if (player.isOnline && mode.builder(player) != null) does() })
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onClick(event: InventoryClickEvent) {
        val window = of(event.view) ?: return
        val player = event.whoClicked as? Player ?: return
        if (event.rawSlot !in 0 until SIZE) return ownSlots(event, player)
        event.isCancelled = true
        if (event.click == ClickType.SWAP_OFFHAND) return soon(player) { player.closeInventory() }
        // the second click of a double click comes as one more, with the first already done
        if (event.click == ClickType.DOUBLE_CLICK) return
        window.buttons[event.rawSlot]?.let { return it(player, event) }
        val item = window.blocks[event.rawSlot] ?: return
        val builder = mode.builder(player) ?: return
        if (event.click == ClickType.RIGHT) {
            builder.notes.toggle(item)
            mode.saveNotes(player)
            return soon(player) { open(player) }
        }
        if (!mayTake(player, item)) return
        val taken = when {
            event.click == ClickType.NUMBER_KEY -> mode.putInHotbar(player, item, event.hotbarButton)
            event.isShiftClick -> mode.putInHotbar(player, item)
            event.click != ClickType.LEFT -> false
            !event.cursor.isEmpty && !BuildBlocks.isOurs(event.cursor) -> false // their own item is on the mouse
            else -> {
                player.setItemOnCursor(BuildBlocks.stack(item))
                true
            }
        }
        if (taken) builder.notes.used(item)
    }

    /** The builder's own inventory under the menu: everything works, but nothing goes into the menu or comes out of it. */
    private fun ownSlots(event: InventoryClickEvent, player: Player) {
        if (event.click == ClickType.SWAP_OFFHAND && event.currentItem?.isEmpty != false) {
            event.isCancelled = true
            return soon(player) { player.closeInventory() }
        }
        when (event.action) {
            InventoryAction.COLLECT_TO_CURSOR -> event.isCancelled = true
            InventoryAction.MOVE_TO_OTHER_INVENTORY -> {
                event.isCancelled = true
                if (BuildBlocks.isOurs(event.currentItem)) event.currentItem = null
            }
            else -> Unit
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onDrag(event: InventoryDragEvent) {
        if (of(event.view) == null) return
        if (event.rawSlots.any { it < SIZE }) event.isCancelled = true
    }

    /** What a button's slots hold: nothing to see, its name and what it does under the mouse. */
    private fun icon(name: String, vararg lines: String): ItemStack = ItemStack(Material.PAPER).apply {
        editMeta { meta ->
            meta.itemModel = NamespacedKey("lom", "invisible")
            meta.displayName(plain(name, NamedTextColor.GREEN))
            meta.lore(lines.map(::line))
        }
    }

    /** [text] in grey, with the pack's pictures of the mouse buttons in white. */
    private fun line(text: String): Component =
        if (text[0] == LEFT_BUTTON || text[0] == RIGHT_BUTTON) plain(text.take(1), NamedTextColor.WHITE).append(plain(text.drop(1), NamedTextColor.GRAY))
        else plain(text, NamedTextColor.GRAY)

    private fun plain(text: String, color: NamedTextColor) = Component.text(text, color).decoration(TextDecoration.ITALIC, false)

    companion object {
        /** Our window in [view]. Asks chests of this size only: a real chest copies itself to answer. */
        fun of(view: InventoryView): Window? = view.topInventory.takeIf { it.type == InventoryType.CHEST && it.size == SIZE }?.holder as? Window

        const val SIZE = 54
        const val PAGE = 36

        /** The first slot with a block. */
        const val FIRST = 9
        const val LEFT = 45
        const val RIGHT = 46
        const val HELP = 51
        const val BIN = 52
        const val LEAVE = 53

        private const val LEFT_BUTTON = '\uE000'
        private const val RIGHT_BUTTON = '\uE001'

        private val HELP_LINES = arrayOf(
            "$LEFT_BUTTON a block: Take it",
            "Shift+$LEFT_BUTTON Put it in your hotbar",
            "1 to 9: Put it in that slot",
            "$RIGHT_BUTTON a block: Favourite",
            "Middle mouse button in the world: Get that block",
            "Q: Throw a Build Mode block away",
            "Shift+F: Swap hands",
        )
    }
}
