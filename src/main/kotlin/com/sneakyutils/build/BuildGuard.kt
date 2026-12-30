package com.sneakyutils.build

import com.destroystokyo.paper.event.player.PlayerRecipeBookClickEvent
import org.bukkit.Material
import org.bukkit.Tag
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.entity.ItemSpawnEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.inventory.PrepareItemCraftEvent
import org.bukkit.event.inventory.TradeSelectEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerInteractAtEntityEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.ItemStack

/**
 * Blocks from the menu are for building and nothing else: they can be placed or thrown away. They can't go into any
 * window, onto the ground, into a frame, an animal, a bundle or a recipe. Watches everybody who has one, in Build Mode or not.
 */
internal class BuildGuard : Listener {
    private fun ours(item: ItemStack?) = BuildBlocks.isOurs(item)

    /** A dropped block is gone. So is every other one that would lie on the ground, whatever put it there. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onSpawn(event: ItemSpawnEvent) {
        if (ours(event.entity.itemStack)) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onDrop(event: PlayerDropItemEvent) {
        if (ours(event.itemDrop.itemStack)) event.itemDrop.remove()
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onDeath(event: PlayerDeathEvent) {
        event.drops.removeIf(::ours)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onClick(event: InventoryClickEvent) {
        val top = event.view.topInventory
        val cursor = event.cursor
        val clicked = event.currentItem
        if ((ours(cursor) && bundle(clicked)) || (ours(clicked) && bundle(cursor))) {
            event.isCancelled = true
            return
        }
        if (BuildMenu.of(event.view) != null) return // it sees to its own slots
        val foreign = foreign(event.view, event.rawSlot)
        event.isCancelled = when {
            event.action == InventoryAction.MOVE_TO_OTHER_INVENTORY && ours(clicked) && top.type != InventoryType.CRAFTING -> true
            !foreign -> return
            ours(cursor) -> true
            event.click == ClickType.NUMBER_KEY && ours(event.whoClicked.inventory.getItem(event.hotbarButton)) -> true
            event.click == ClickType.SWAP_OFFHAND && ours(event.whoClicked.inventory.itemInOffHand) -> true
            else -> return
        }
    }

    /** Whether [slot] is somebody else's: every upper window, and the little crafting grid of the player's own. */
    private fun foreign(view: InventoryView, slot: Int) = slot in 0 until view.topInventory.size

    private fun bundle(item: ItemStack?) = item != null && item.type.key.key.endsWith("bundle")

    @EventHandler(priority = EventPriority.LOWEST)
    fun onDrag(event: InventoryDragEvent) {
        if (ours(event.oldCursor) && event.rawSlots.any { foreign(event.view, it) }) event.isCancelled = true
    }

    /** The recipe book fetches the ingredients itself. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onRecipeBook(event: PlayerRecipeBookClickEvent) {
        if (event.player.inventory.storageContents.any(::ours)) event.isCancelled = true
    }

    /** So does choosing a villager's trade. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onTrade(event: TradeSelectEvent) {
        if (event.whoClicked.inventory.storageContents.any(::ours)) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun onCraft(event: PrepareItemCraftEvent) {
        if (event.inventory.matrix.any(::ours)) event.inventory.result = null
    }

    /** Frames, armour stands, animals: whoever would take the block. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onEntity(event: PlayerInteractEntityEvent) = keep(event)

    @EventHandler(priority = EventPriority.LOWEST)
    fun onEntityAt(event: PlayerInteractAtEntityEvent) = keep(event)

    private fun keep(event: PlayerInteractEntityEvent) {
        if (ours(event.player.inventory.getItem(event.hand))) event.isCancelled = true
    }

    /** Blocks that take what's in the hand. While sneaking the game places against them instead, as always. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onBlock(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_BLOCK || event.player.isSneaking || !ours(event.item)) return
        val type = event.clickedBlock?.type ?: return
        if (type in TAKES || type.key.key.endsWith("_shelf") || Tag.CAMPFIRES.isTagged(type)) event.setUseInteractedBlock(Event.Result.DENY)
    }

    private companion object {
        val TAKES = setOf(
            Material.DECORATED_POT, Material.COMPOSTER, Material.JUKEBOX, Material.LECTERN, Material.CHISELED_BOOKSHELF, Material.FLOWER_POT,
            Material.CAULDRON, Material.WATER_CAULDRON, Material.LAVA_CAULDRON, Material.POWDER_SNOW_CAULDRON,
        )
    }
}
