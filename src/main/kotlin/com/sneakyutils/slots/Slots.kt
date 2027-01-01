package com.sneakyutils.slots

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.UUID

/** The buttons of a slottable tool. [id] is written on items: never rename one. */
enum class SlotButton(val id: String, val label: String, val sneak: Boolean) {
    LEFT("left", "Left click", false),
    SNEAK_LEFT("sneak_left", "Shift + left click", true),
    RIGHT("right", "Right click", false),
    SNEAK_RIGHT("sneak_right", "Shift + right click", true),
    F("f", "F", false),
    SNEAK_F("sneak_f", "Shift + F", true),
    Q("q", "Q", false),
    SNEAK_Q("sneak_q", "Shift + Q", true),
    /** The game only sends it with a block or a creature in reach. */
    MIDDLE("middle", "Middle click", false),
    SNEAK_MIDDLE("sneak_middle", "Shift + middle click", true),
    /** Sneak pressed twice, quickly. It has no version with Shift. */
    DOUBLE_SNEAK("double_sneak", "Double sneak", false),
    ;

    /** As the tooltips write it. */
    val glyph: String get() = (if (sneak) "Shift+" else "") + when (this) {
        LEFT, SNEAK_LEFT -> "\uE000"
        RIGHT, SNEAK_RIGHT -> "\uE001"
        F, SNEAK_F -> "F"
        Q, SNEAK_Q -> "Q"
        MIDDLE, SNEAK_MIDDLE -> "Middle click"
        DOUBLE_SNEAK -> "Double sneak"
    }

    /** This button with or without Shift. */
    fun with(sneaking: Boolean): SlotButton = if (sneaking == sneak || this == DOUBLE_SNEAK) this else entries[ordinal xor 1]

    companion object {
        /** Five buttons, for tools without Shift versions. */
        @JvmField
        val FIVE: List<SlotButton> = listOf(LEFT, RIGHT, F, Q, DOUBLE_SNEAK)

        @JvmStatic
        fun of(id: String): SlotButton? = entries.firstOrNull { it.id == id.lowercase() }
    }
}

/** What a button does. */
sealed interface Binding {
    /** Nothing of ours: the button is Minecraft's own. */
    data object Empty : Binding
    data class Action(val id: String) : Binding
    /** Typed by hand, without its slash. */
    data class Command(val line: String) : Binding

    fun write(): String = when (this) {
        Empty -> "-"
        is Action -> "a:$id"
        is Command -> "c:$line"
    }

    companion object {
        const val LONGEST = 200

        fun read(s: String): Binding? = when {
            s == "-" -> Empty
            s.startsWith("a:") -> Action(s.drop(2))
            s.startsWith("c:") -> command(s.drop(2))
            else -> null
        }

        /** What somebody typed, tidied; null when there is no command in it. */
        fun command(typed: String): Command? = typed.filter { it >= ' ' && it != '§' && it.code != 127 }.trim().removePrefix("/").trim().take(LONGEST).takeIf { it.isNotEmpty() }?.let(::Command)
    }
}

/**
 * Something a button can do. [run] gets whoever holds the tool and answers null, or why it can't (only they are told).
 * [holds]: it goes on while the left button is held down on a block, as a sword does.
 */
class SlotAction @JvmOverloads constructor(
    val id: String,
    val name: String,
    val line: String,
    val holds: Boolean = false,
    /** Whether they may do this one at all; without it, it isn't in their list either. */
    val may: (Player) -> Boolean = { true },
    val run: (Player) -> String?,
)

/** Where the tool has to be for a passive to work. [id] is written on items: never rename one. */
enum class Where(val id: String, val label: String) {
    HELD("held", "In a hand"),
    HOTBAR("hotbar", "In the hotbar"),
    INVENTORY("inventory", "Carried"),
    ;

    /** Whether a tool in [slot] of a player's inventory, who has [selected] in the main hand, is there. */
    fun covers(slot: Int, selected: Int): Boolean = when (this) {
        HELD -> slot == selected || slot == OFF_HAND
        HOTBAR -> slot in 0..8 || slot == OFF_HAND
        INVENTORY -> true
    }

    fun next(): Where = entries[(ordinal + 1) % entries.size]

    companion object {
        const val OFF_HAND = 40
        fun of(id: String) = entries.firstOrNull { it.id == id.lowercase() }
    }
}

/**
 * Something a tool does by itself while it is where it has to be ([where] until its holder chooses otherwise). [started] and
 * [stopped] get the player and a copy of the tool that set it off; once each, however many tools have it. Every [started] is
 * followed by a [stopped] ([SlotPassives]), also when they switch character, log out or the plugin stops.
 */
class SlotPassive(
    val id: String,
    val name: String,
    val line: String,
    val where: Where = Where.HELD,
    val may: (Player) -> Boolean = { true },
    val started: (Player, ItemStack) -> Unit,
    val stopped: (Player, ItemStack) -> Unit,
)

/** A passive in one of a tool's [Slots.PASSIVES] places. */
data class SetPassive(val id: String, val where: Where)

/** An item whose buttons can be set with /slot. In the hands of anybody [may] says no to, it does nothing. */
class SlotTool @JvmOverloads constructor(
    val id: String,
    val name: String,
    /** Its buttons as it comes. */
    val defaults: Map<SlotButton, Binding>,
    val isIt: (ItemStack) -> Boolean,
    val may: (Player) -> Boolean,
    /** Its tooltip as it comes. */
    val lore: () -> List<Component> = { emptyList() },
    /** Its SneakyItems id. Without one its passives never start. */
    val item: String? = null,
)

/** Every slottable tool and action, and what is set on an item. */
class Slots @JvmOverloads constructor(
    /** An item's SneakyItems id. With it a tool that has one is known by that alone: it is asked for whatever anybody swings. */
    private val keyOf: ((ItemStack) -> String?)? = null,
    /** The buttons its tools have: every one, or [SlotButton.FIVE]. */
    val buttons: List<SlotButton> = SlotButton.entries,
    /** Where to get such a tool, for somebody who holds none: "They are all in /darkvale chest." */
    private val whereFrom: String = "",
    /** Said instead when there are no tools at all. */
    private val noTools: String = "There are no slottable tools now.",
) {
    private val byId = LinkedHashMap<String, SlotAction>()
    private val passivesById = LinkedHashMap<String, SlotPassive>()
    val tools = ArrayList<SlotTool>()

    val actions: Collection<SlotAction> get() = byId.values
    val passives: Collection<SlotPassive> get() = passivesById.values

    fun add(action: SlotAction) { require(byId.putIfAbsent(action.id, action) == null) { "two slot actions ${action.id}" } }
    fun add(passive: SlotPassive) { require(passivesById.putIfAbsent(passive.id, passive) == null) { "two passives ${passive.id}" } }
    fun add(tool: SlotTool) { tools += tool }

    fun action(id: String): SlotAction? = byId[id]
    fun passive(id: String): SlotPassive? = passivesById[id]

    fun tool(item: ItemStack?): SlotTool? {
        if (tools.isEmpty() || item == null || item.isEmpty) return null
        val read = keyOf ?: return tools.firstOrNull { it.isIt(item) }
        val id = read(item)
        return tools.firstOrNull { if (it.item != null) it.item == id else it.isIt(item) }
    }

    /** The tool in [p]'s main hand, if they may use it. */
    fun held(p: Player): SlotTool? = tool(p.inventory.itemInMainHand)?.takeIf { it.may(p) }

    /** Why [held] is null for [p], in words that say what to do. */
    fun whyNot(p: Player): String {
        val mine = tool(p.inventory.itemInMainHand)
        if (mine != null) return "${mine.name} isn't yours to use."
        val what = tools.map { it.name }.distinct()
        return if (what.isEmpty()) noTools
        else "What you hold has no buttons to set. Hold one of these: ${what.joinToString()}. $whereFrom".trim()
    }

    /** The button that answers when [button] is pressed: with Shift its own version, where tools have one. */
    fun pressed(button: SlotButton, sneaking: Boolean): SlotButton = button.with(sneaking).takeIf { it in buttons } ?: button

    /** What is set on [b]. An action that isn't there any more leaves an empty place. */
    fun binding(tool: SlotTool, item: ItemStack, b: SlotButton): Binding =
        (item.persistentDataContainer.get(key(b), PersistentDataType.STRING)?.let(Binding::read) ?: tool.defaults[b])?.takeUnless { it is Binding.Action && it.id !in byId } ?: Binding.Empty

    /** The account that typed the command on button [b] of [item]. */
    fun setBy(item: ItemStack, b: SlotButton): UUID? =
        item.persistentDataContainer.get(byKey(b), PersistentDataType.STRING)?.let { runCatching { UUID.fromString(it) }.getOrNull() }

    /** Whether the command on button [b] of [item] runs for [p]: never with the rights of somebody who didn't set it. */
    fun mayRun(p: Player, item: ItemStack, b: SlotButton): Boolean = setBy(item, b) == p.uniqueId

    /**
     * Sets a button of [item]; null puts it back as the tool comes. Nothing else of the item changes. A command only ever runs
     * for the account that set it, [by].
     */
    fun bind(tool: SlotTool, item: ItemStack, b: SlotButton, to: Binding?, by: UUID? = null) {
        item.editPersistentDataContainer {
            if (to is Binding.Command && by != null) it.set(byKey(b), PersistentDataType.STRING, by.toString()) else it.remove(byKey(b))
            if (to == null || to == (tool.defaults[b] ?: Binding.Empty)) it.remove(key(b)) else it.set(key(b), PersistentDataType.STRING, to.write())
        }
        dress(tool, item)
    }

    /** What is in place [n] of [item], from 0. */
    fun passive(item: ItemStack, n: Int): SetPassive? = item.persistentDataContainer.get(passiveKey(n), PersistentDataType.STRING)?.split('|')?.let { s ->
        SetPassive(s[0], s.getOrNull(1)?.let(Where::of) ?: passive(s[0])?.where ?: Where.HELD)
    }

    /** Puts [to] in place [n] of [item], or nothing. It is in one place only: it leaves any other. */
    fun setPassive(tool: SlotTool, item: ItemStack, n: Int, to: SetPassive?) {
        val twice = (0 until PASSIVES).filter { it != n && to != null && passive(item, it)?.id == to.id }
        item.editPersistentDataContainer {
            twice.forEach { other -> it.remove(passiveKey(other)) }
            if (to == null) it.remove(passiveKey(n)) else it.set(passiveKey(n), PersistentDataType.STRING, "${to.id}|${to.where.id}")
        }
        dress(tool, item)
    }

    /** [item] with the passive [id] in its first place, where that one likes to be; null when it is no tool or there is no such passive. */
    fun ready(item: ItemStack, id: String): ItemStack? {
        setPassive(tool(item) ?: return null, item, 0, SetPassive(id, (passive(id) ?: return null).where))
        return item
    }

    fun passiveName(set: SetPassive): String = passive(set.id)?.name ?: "Gone: ${set.id}"

    /** The buttons only: the passives stay. */
    fun reset(tool: SlotTool, item: ItemStack) = SlotButton.entries.forEach { bind(tool, item, it, null) }

    /** What was set on [from] is set on [to] too. */
    fun copy(from: ItemStack, to: ItemStack) {
        val set = KEYS.mapNotNull { k -> from.persistentDataContainer.get(k, PersistentDataType.STRING)?.let { k to it } }
        if (set.isNotEmpty()) to.editPersistentDataContainer { for ((k, s) in set) it.set(k, PersistentDataType.STRING, s) }
    }

    /**
     * The tooltip says what the buttons are set to. As it comes, it has the tool's own; and after SneakyItems has renewed an
     * item with set buttons, the next press puts this right.
     */
    fun dress(tool: SlotTool, item: ItemStack) {
        val own = tool.lore()
        if (own.isEmpty()) return
        val changed = KEYS.any { item.persistentDataContainer.has(it, PersistentDataType.STRING) }
        val want = if (!changed) own else own.take(1 + valueLines(own)) + buttons.mapNotNull { b ->
            val to = binding(tool, item, b)
            if (to == Binding.Empty) null else Component.text(b.glyph, NamedTextColor.WHITE).append(Component.text(" " + short(words(to)), NamedTextColor.GRAY)).decoration(TextDecoration.ITALIC, false)
        } + (0 until PASSIVES).mapNotNull { passive(item, it) }.map {
            Component.text(it.where.label, TextColor.color(0xFF463C)).append(Component.text(" " + short(passiveName(it)), NamedTextColor.GRAY)).decoration(TextDecoration.ITALIC, false)
        }
        val plain = PlainTextComponentSerializer.plainText()
        if (item.lore().orEmpty().map(plain::serialize) != want.map(plain::serialize)) item.editMeta { it.lore(want) }
    }

    /** A tooltip that starts with what the item is worth keeps that line too. */
    private fun valueLines(lore: List<Component>) = if (PlainTextComponentSerializer.plainText().serialize(lore[0]).startsWith("Value: ")) 1 else 0

    private fun short(s: String) = if (s.length <= 32) s else s.take(31).trimEnd() + "…"

    /** A binding in a few words. */
    fun words(b: Binding): String = when (b) {
        Binding.Empty -> "Empty"
        is Binding.Action -> action(b.id)?.name ?: b.id
        is Binding.Command -> "/${b.line}"
    }

    companion object {
        /** Slots began in SneakyDarkvale, and the tools players have carry its name. Never rename. */
        private const val NAMESPACE = "sneakydarkvale"

        /** On the item: what a button was set to. Never rename. */
        @JvmStatic
        fun key(b: SlotButton) = NamespacedKey(NAMESPACE, "slot_${b.id}")

        /** On the item: the account whose command is on a button. Never rename. */
        @JvmStatic
        fun byKey(b: SlotButton) = NamespacedKey(NAMESPACE, "slot_${b.id}_by")

        /** How many passives a tool can have. */
        const val PASSIVES = 5

        /** On the item: which passive is in place [n], and where it works. Never rename. */
        @JvmStatic
        fun passiveKey(n: Int) = NamespacedKey(NAMESPACE, "passive_${n + 1}")

        private val KEYS = SlotButton.entries.map(::key) + SlotButton.entries.map(::byKey) + (0 until PASSIVES).map(::passiveKey)
    }
}
