package com.sneakyutils.handouts

import org.bukkit.Location
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.logging.Level
import java.util.logging.Logger

/**
 * How a plugin hands a player what they harvested, dug up or found (Rob, 2026-12-29): into their Bag of Holding when
 * its automatic collecting is on for that item, as far as it has room; the rest into the inventory; what doesn't fit
 * there drops. Without a bag on the server everything goes to the inventory, as with `addItem`.
 *
 * ```kotlin
 * Handouts.give(player, stack)
 * ```
 * For harvests and loot, not for something bought, crafted or taken back out of a menu. Main thread. See
 * `docs/handouts.md`.
 */
object Handouts {
    /** The plugin that keeps the bags (SneakyBagOfHolding). */
    fun interface Bag {
        /**
         * Puts as much of [stack] in [player]'s bag as they want collected and it has room for, and returns how many
         * went in. Doesn't change [stack]. Throws only with nothing stored: the whole stack is then handed over
         * another way, so whatever had gone in would be there twice.
         */
        fun store(player: Player, stack: ItemStack): Int
    }

    private var bag: Bag? = null

    /** Registers the bags' owner (on its enable); null on its disable. */
    @JvmStatic
    fun bag(bag: Bag?) {
        this.bag = bag
    }

    /**
     * Only the bag's part, for a caller with its own way of handing over the rest: what of [stack] is left, null when
     * all of it went in the bag. [stack] itself isn't changed.
     */
    @JvmStatic
    fun store(player: Player, stack: ItemStack): ItemStack? {
        if (stack.amount <= 0 || stack.type.isAir) return null
        val bag = bag ?: return stack
        val stored = try {
            bag.store(player, stack.clone())
        } catch (e: Exception) {
            failed(e)
        } catch (e: LinkageError) {
            failed(e)
        }
        return when {
            stored <= 0 -> stack
            stored >= stack.amount -> null
            else -> stack.clone().also { it.amount = stack.amount - stored }
        }
    }

    /** Hands [player] [stacks]: bag, then inventory, then the ground at [at]. The stacks themselves aren't changed. */
    @JvmStatic
    @JvmOverloads
    fun give(player: Player, stacks: Collection<ItemStack>, at: Location = player.location) {
        for (stack in stacks) {
            val rest = store(player, stack) ?: continue
            for (left in player.inventory.addItem(rest.clone()).values) at.world.dropItem(at, left)
        }
    }

    /** Hands [player] one [stack]; see the other [give]. */
    @JvmStatic
    @JvmOverloads
    fun give(player: Player, stack: ItemStack, at: Location = player.location) = give(player, listOf(stack), at)

    private fun failed(e: Throwable): Int {
        Logger.getLogger("SneakyUtils").log(Level.SEVERE, "The Bag of Holding couldn't take a handout; it goes to the inventory", e)
        return 0
    }
}
