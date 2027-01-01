package com.sneakyutils.slots

import io.papermc.paper.event.player.PlayerArmSwingEvent
import io.papermc.paper.event.player.PlayerPickBlockEvent
import io.papermc.paper.event.player.PlayerPickEntityEvent
import io.papermc.paper.event.player.PlayerPickItemEvent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerInteractAtEntityEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.event.player.PlayerToggleSneakEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID
import java.util.function.BiConsumer
import java.util.function.Function
import java.util.function.Predicate

/**
 * Hears the buttons of slottable tools and does what is set on them. An empty button stays Minecraft's own (Q drops, Shift + F
 * goes to the other hand); a set one does only what it is set to.
 *
 * A typed command is said by the holder, exactly as if typed in chat: their own permissions, every filter and log on the way.
 * `{target}` in it is the name of whoever they look at.
 *
 * One for each [Slots]; it only answers to that one's tools.
 */
class SlotButtons @JvmOverloads constructor(
    private val plugin: JavaPlugin,
    private val slots: Slots,
    private val lookedAt: Function<Player, Player?>,
    /** Whether an action is hitting for them right now: those hits aren't plain ones. */
    private val hitting: Predicate<Player> = Predicate { false },
    /** Whether their hands are tied: then no button does anything. */
    private val bound: Predicate<Player> = Predicate { false },
    /** Says a line that starts with a slash, as them. */
    private val say: BiConsumer<Player, String> = BiConsumer(Player::chat),
) : Listener {

    private class Hands {
        /** The last swing seen, and the last that did something. */
        var swing = -100
        var did = -100
        /** Their hand did something else, which swings the arm too. */
        var busy = -100
        var right = -100
        /** What the right button was pressed for last. */
        var rightFor: String? = null
        var window = -100
        /** The last time they began to sneak, unless it was the second of two. */
        var sneak = -100
        var sneakWith: String? = null
    }

    private val hands = HashMap<UUID, Hands>()
    private val now get() = plugin.server.currentTick

    private fun hands(p: Player) = hands.getOrPut(p.uniqueId, ::Hands)

    /** What [button] does with what [p] holds; null when it is no tool of theirs. */
    private fun set(p: Player, button: SlotButton): Binding? {
        val item = p.inventory.itemInMainHand
        val tool = slots.tool(item)?.takeIf { it.may(p) && !bound.test(p) } ?: return null
        return does(p, tool, item, button)
    }

    /** What [button] of [item] does for [p]: nothing, when somebody else typed its command. */
    private fun does(p: Player, tool: SlotTool, item: ItemStack, button: SlotButton): Binding {
        val at = slots.pressed(button, p.isSneaking)
        val b = slots.binding(tool, item, at)
        return if (b is Binding.Command && !slots.mayRun(p, item, at)) FOREIGN else b
    }

    private fun press(p: Player, b: Binding) {
        val problem = if (b == FOREIGN) NOT_YOURS else when (b) {
            Binding.Empty -> null
            is Binding.Action -> {
                val a = slots.action(b.id)
                if (a == null) null else if (!a.may(p)) "You may not use ${a.name}." else a.run(p)
            }
            is Binding.Command -> command(p, b.line)
        }
        slots.held(p)?.let { slots.dress(it, p.inventory.itemInMainHand) }
        problem?.let { p.sendMessage(Component.text(it, NamedTextColor.RED)) }
    }

    private fun command(p: Player, line: String): String? {
        val full = if (TARGET !in line) line else line.replace(TARGET, (lookedAt.apply(p) ?: return "Look at somebody first.").name)
        say.accept(p, "/$full")
        return null
    }

    // ---- left

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onSwing(e: PlayerArmSwingEvent) {
        val p = e.player
        if (e.hand != EquipmentSlot.HAND || p.gameMode == GameMode.SPECTATOR) return
        val b = set(p, SlotButton.LEFT) ?: return
        val h = hands(p)
        // held down on a block, the arm swings every tick
        val same = now - h.swing <= 1
        h.swing = now
        if (now - h.busy <= 1 || same && now - h.did < EVERY) return
        if (same && (b as? Binding.Action)?.let { slots.action(it.id)?.holds } != true) return
        h.did = now
        press(p, b)
    }

    /** A set left button does it all: no weak hit of a plain attack comes with it. An empty one hits as in Minecraft. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onPlainHit(e: EntityDamageByEntityEvent) {
        val p = e.damager as? Player ?: return
        if (e.entity.hasMetadata("NPC") || hitting.test(p)) return
        if (e.cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK && e.cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return
        if ((set(p, SlotButton.LEFT) ?: return) != Binding.Empty) e.isCancelled = true
    }

    // ---- right

    /** A click in the air counts as cancelled, so this one asks for the item instead. */
    @EventHandler(priority = EventPriority.LOW)
    fun onUse(e: PlayerInteractEvent) {
        if (!e.action.isRightClick || e.useItemInHand() == Event.Result.DENY) return
        hands(e.player).busy = now
        if (right(e.player, e.hand)) {
            e.setUseItemInHand(Event.Result.DENY)
            e.setUseInteractedBlock(Event.Result.DENY)
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onUse(e: PlayerInteractEntityEvent) {
        hands(e.player).busy = now
        if (right(e.player, e.hand)) e.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onUse(e: PlayerInteractAtEntityEvent) {
        hands(e.player).busy = now
        if (right(e.player, e.hand)) e.isCancelled = true
    }

    /** Whether the click is taken. One press comes as several events, and again every four ticks while held down. */
    private fun right(p: Player, hand: EquipmentSlot?): Boolean {
        val h = hands(p)
        // what the press did may have put the tool away: the other hand's half of the same click is still taken
        if (hand == EquipmentSlot.OFF_HAND && h.right == now) return true
        val b = set(p, SlotButton.RIGHT) ?: return false
        if (b == Binding.Empty) return false
        val same = now - h.right <= HELD
        h.right = now
        if (!same) h.rightFor = null
        val id = (b as? Binding.Action)?.id
        // still held down, but for something else by now (another tool, Shift): what it was pressed for is over
        if (same && h.rightFor != id) h.rightFor = null
        if (!same && hand != EquipmentSlot.OFF_HAND) {
            h.rightFor = id
            press(p, b)
        }
        return true
    }

    /** Ticks since [p]'s right button was last seen held down for action [id]: 0 as it is pressed. Null when it was pressed for something else. */
    fun rightDown(p: Player, id: String): Int? = hands[p.uniqueId]?.takeIf { it.rightFor == id }?.let { now - it.right }

    // ---- F, Q and the middle button

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onSwap(e: PlayerSwapHandItemsEvent) {
        val b = set(e.player, SlotButton.F) ?: return
        if (b == Binding.Empty) return
        e.isCancelled = true
        press(e.player, b)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onWindow(e: InventoryClickEvent) { hands(e.whoClicked as? Player ?: return).window = now }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onDrop(e: PlayerDropItemEvent) {
        val p = e.player
        val h = hands(p)
        h.busy = now
        // thrown out of a window, not with the key
        if (h.window == now) return
        val item = e.itemDrop.itemStack
        val tool = slots.tool(item)?.takeIf { it.may(p) && !bound.test(p) } ?: return
        val b = does(p, tool, item, SlotButton.Q)
        if (b == Binding.Empty) return
        e.isCancelled = true
        val at = p.inventory.heldItemSlot
        val thrown = item.clone()
        // that very tool is back in their hand by then
        plugin.server.scheduler.runTask(plugin, Runnable { if (p.isOnline && !p.isDead && !bound.test(p) && p.inventory.heldItemSlot == at && p.inventory.itemInMainHand.isSimilar(thrown) && tool.may(p)) press(p, b) })
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onPick(e: PlayerPickBlockEvent) = pick(e)

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onPick(e: PlayerPickEntityEvent) = pick(e)

    private fun pick(e: PlayerPickItemEvent) {
        if (SlotButton.MIDDLE !in slots.buttons) return
        val b = set(e.player, SlotButton.MIDDLE) ?: return
        if (b == Binding.Empty) return
        e.isCancelled = true
        press(e.player, b)
    }

    // ---- sneak, twice

    /** Sneaking itself stays as it is: the first press can't know of the second. In a seat it means getting off. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onSneak(e: PlayerToggleSneakEvent) {
        val p = e.player
        if (!e.isSneaking || p.isInsideVehicle || p.gameMode == GameMode.SPECTATOR) return
        val b = set(p, SlotButton.DOUBLE_SNEAK) ?: return
        if (b == Binding.Empty) return
        val h = hands(p)
        val tool = slots.held(p)?.id
        val twice = now - h.sneak <= TWICE && h.sneakWith == tool
        h.sneakWith = tool
        h.sneak = if (twice) -100 else now
        if (twice) press(p, b)
    }

    @EventHandler
    fun onQuit(e: PlayerQuitEvent) { hands.remove(e.player.uniqueId) }

    companion object {
        const val TARGET = "{target}"
        const val NOT_YOURS = "Somebody else set that command. Set it again with /slot to use it."
        private val FOREIGN = Binding.Action("somebody else's command")
        /** Ticks between two strikes while the left button is held down; clicking has no limit. */
        const val EVERY = 6
        /** Right clicks this close together are one button held down. */
        const val HELD = 5
        /** Ticks between two presses of sneak that count as one double press. */
        const val TWICE = 7
    }
}
