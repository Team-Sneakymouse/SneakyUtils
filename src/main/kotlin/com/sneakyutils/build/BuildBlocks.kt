package com.sneakyutils.build

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType

/** The blocks Build Mode has, their order in the menu, and the marked items it hands out. */
internal object BuildBlocks {
    /** Frozen: items in saved inventories carry it. Whoever isn't in Build Mode loses the items that have it. */
    private val MARK = NamespacedKey("sneakyutils", "build_block")

    /** As many as an item can stack to. It never gets less, so the number means nothing. */
    const val AMOUNT = 99

    /** Things that run commands or make monsters, and what isn't a block to anybody. */
    private val NEVER = setOf(
        "command_block", "chain_command_block", "repeating_command_block", "structure_block", "jigsaw", "test_block",
        "test_instance_block", "spawner", "trial_spawner", "vault", "air", "cave_air", "void_air",
    )

    /** Not blocks, but built with like them. */
    private val EXTRA = listOf(Material.WATER_BUCKET, Material.LAVA_BUCKET, Material.ITEM_FRAME, Material.GLOW_ITEM_FRAME, Material.PAINTING)

    /** Blocks nobody can dig up: they only come off with the same block in the hand, so nothing goes by accident. */
    private val UNBREAKABLE = setOf(
        "bedrock", "barrier", "light", "end_portal_frame", "end_portal", "end_gateway", "nether_portal", "command_block",
        "chain_command_block", "repeating_command_block", "structure_block", "jigsaw", "reinforced_deepslate", "moving_piston",
    )

    /** Every item there is to build with, in the game's own order. */
    val ALL: List<Material> by lazy {
        @Suppress("DEPRECATION")
        (Material.entries.filter { !it.isLegacy && it.isBlock }.mapNotNull(::itemOf) + EXTRA).distinct()
    }

    private val order: Map<Material, Int> by lazy { ALL.withIndex().associate { (n, m) -> m to n } }

    /** The item that places [block] (redstone for a redstone wire), or null if there's none or it's not for building. */
    fun itemOf(block: Material): Material? {
        if (block.key.key in NEVER) return null
        if (block in EXTRA) return block
        val item = if (block.isItem) block else if (block.isBlock) placing(block) else null
        // food isn't handed out: it could be eaten
        return item?.takeIf { it.isItem && !it.isAir && !it.isEdible && it.key.key !in NEVER }
    }

    private fun placing(block: Material): Material? = try {
        block.createBlockData().placementMaterial
    } catch (_: RuntimeException) {
        null
    }

    fun unbreakable(block: Material) = block.key.key in UNBREAKABLE

    /** [blocks] with everything of one material side by side: the whole block, then its stairs, slabs and so on. */
    fun sorted(blocks: Collection<Material>): List<Material> {
        val items = blocks.mapNotNull(::itemOf).distinct()
        val first = items.groupBy(::family).mapValues { (_, of) -> of.minOf { order[it] ?: Int.MAX_VALUE } }
        return items.sortedWith(compareBy({ first[family(it)] }, { family(it) }, ::isPart, { order[it] ?: Int.MAX_VALUE }))
    }

    /** What [item] is made of: `stone_brick` for stone bricks and for their stairs. */
    private fun family(item: Material): String {
        val name = item.key.key.removePrefix("stripped_")
        val shape = SHAPES.firstOrNull { name.endsWith(it) } ?: return name.removeSuffix("s")
        return name.removeSuffix(shape).removeSuffix("s")
    }

    private fun isPart(item: Material) = PARTS.any { item.key.key.endsWith(it) }

    private val PARTS = listOf(
        "_wall_hanging_sign", "_hanging_sign", "_wall_sign", "_sign", "_fence_gate", "_fence", "_stairs", "_slab", "_wall", "_trapdoor",
        "_door", "_pressure_plate", "_button",
    )
    private val SHAPES = PARTS + listOf(
        "_planks", "_log", "_wood", "_stem", "_hyphae", "_leaves", "_sapling", "_block",
    )

    /** `stone brick stairs` */
    fun words(item: Material): String = item.key.key.replace('_', ' ')

    /** Those of [items] with every word of [query] in their name; the ones that start with it first. */
    fun search(query: String, items: Collection<Material>): List<Material> {
        val wanted = query.lowercase().split(' ', '_').filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return emptyList()
        return items.filter { item -> wanted.all { it in words(item) } }.sortedBy { !words(it).startsWith(wanted[0]) }
    }

    /** A stack of [item] for building only. */
    fun stack(item: Material): ItemStack = ItemStack(item).apply {
        editMeta {
            it.setMaxStackSize(amountOf(item))
            it.lore(listOf(Component.text("Build Mode", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)))
            it.persistentDataContainer.set(MARK, PersistentDataType.BYTE, 1)
        }
        amount = amountOf(item)
    }

    /** One bucket: the game puts the bucket you get back next to a stack, not on it. */
    private fun amountOf(item: Material) = if (item == Material.WATER_BUCKET || item == Material.LAVA_BUCKET) 1 else AMOUNT

    /** Whether [item] came from the menu. */
    fun isOurs(item: ItemStack?): Boolean =
        item != null && !item.isEmpty && item.hasItemMeta() && item.persistentDataContainer.has(MARK)
}
