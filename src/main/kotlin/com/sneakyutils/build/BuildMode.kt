package com.sneakyutils.build

import com.sneakyutils.commands.mayUse
import com.sneakyutils.util.BlockUtils
import io.papermc.paper.event.player.PlayerPickBlockEvent
import org.bukkit.Effect
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.attribute.Attribute
import org.bukkit.attribute.AttributeModifier
import org.bukkit.block.Block
import org.bukkit.block.Campfire
import org.bukkit.block.Chest
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockDamageAbortEvent
import org.bukkit.event.block.BlockDamageEvent
import org.bukkit.event.block.BlockDropItemEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDamageEvent.DamageCause
import org.bukkit.event.entity.EntityTargetLivingEntityEvent
import org.bukkit.event.entity.FoodLevelChangeEvent
import org.bukkit.event.entity.ItemSpawnEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.hanging.HangingPlaceEvent
import org.bukkit.event.player.PlayerAnimationEvent
import org.bukkit.event.player.PlayerBucketEmptyEvent
import org.bukkit.event.player.PlayerEvent
import org.bukkit.event.player.PlayerGameModeChangeEvent
import org.bukkit.event.player.PlayerItemDamageEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.event.server.PluginEnableEvent
import org.bukkit.inventory.BlockInventoryHolder
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.EquipmentSlotGroup
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID

/**
 * What admins use instead of creative (`docs/build-mode.md`): they fly, can't be hurt, break blocks at once and never run
 * out of them, but their game mode is survival, so no plugin meets a creative player. The mode belongs to the character
 * that's on: it ends with a switch, a death or leaving the server.
 */
internal class BuildMode(private val plugin: Plugin, menu: ((BuildMode) -> BuildMenu)? = null) : Listener {
    class Builder(val notes: BuildNotes, val couldFly: Boolean) {
        val looking = BuildMenu.Looking()

        /** The tick of the last broken block and of the last swing: a button held down swings on every tick. */
        var broke = -100
        var swung = -100

        /** The block being dug while the last break is too fresh. */
        var digging: Block? = null
        var waiting: BukkitTask? = null

        /** Which slot was last placed from, in which tick, and what was in it before that tick's first block. */
        var placedFrom = -1
        var placedAt = -1
        var placedOf = 0

        /** How many of its own kind were in the block that was last broken. */
        var sameInside = 0
    }

    private val builders = HashMap<UUID, Builder>()
    private val notes = BuildNotesFiles(plugin)
    val menu = menu?.invoke(this) ?: BuildMenu(plugin, this)

    /** Who just left the mode in the air, and until which tick a fall doesn't hurt them. */
    private val falling = HashMap<UUID, Int>()
    private var upkeep: BukkitTask? = null

    /** The builder whose block breaks right now, for the drops that fall with it; null if they may. */
    private var noDrops = false

    fun start() {
        for (listener in listOf(this, menu, BuildGuard())) plugin.server.pluginManager.registerEvents(listener, plugin)
        plugin.server.pluginManager.getPlugin(SCM)?.takeIf { it.isEnabled }?.let(::watchCharacters)
    }

    fun shutdown() {
        for (id in builders.keys.toList()) plugin.server.getPlayer(id)?.let(::end)
        notes.shutdown()
    }

    fun saveNotes(player: Player) = notes.save(player.uniqueId)

    fun builder(player: Player): Builder? = builders[player.uniqueId]

    fun isOn(player: Player) = player.uniqueId in builders

    fun mayEverything(player: Player) = mayUse(player, EVERY_BLOCK, *CMI_CREATIVE)

    // ---- in and out ----

    /** Answers whether [player] is in Build Mode now. */
    fun begin(player: Player): Boolean {
        if (isOn(player)) return true
        if (player.isDead) return false
        // first, so whoever swaps inventories for creative has given theirs back
        if (player.gameMode != GameMode.SURVIVAL) player.gameMode = GameMode.SURVIVAL
        if (player.gameMode != GameMode.SURVIVAL) return false // somebody forbade it
        clear(player)
        builders[player.uniqueId] = Builder(
            notes.of(player.uniqueId) { if (BuildMenu.of(player.openInventory) != null) menu.open(player) }, // the stars are missing
            player.allowFlight,
        )
        falling.remove(player.uniqueId)
        fit(player)
        player.fireTicks = 0
        player.fallDistance = 0f
        if (upkeep == null) upkeep = plugin.server.scheduler.runTaskTimer(plugin, Runnable(::keepUp), 20, 20)
        menu.open(player)
        return true
    }

    fun end(player: Player) {
        val builder = builders.remove(player.uniqueId) ?: return
        builder.waiting?.cancel()
        if (BuildMenu.of(player.openInventory) != null) player.closeInventory()
        clear(player)
        saveNotes(player)
        for ((attribute, _) in REACH) player.getAttribute(attribute)?.removeModifier(FURTHER)
        if (!builder.couldFly) {
            player.isFlying = false
            player.allowFlight = false
            player.fallDistance = 0f
            falling[player.uniqueId] = plugin.server.currentTick + SOFT_LANDING
        }
        if (builders.isEmpty()) {
            upkeep?.cancel()
            upkeep = null
        }
    }

    /** Takes every block of the menu off [player]. */
    fun clear(player: Player) {
        val inventory = player.inventory
        for (slot in 0 until inventory.size) if (BuildBlocks.isOurs(inventory.getItem(slot))) inventory.setItem(slot, null)
        if (BuildBlocks.isOurs(player.itemOnCursor)) player.setItemOnCursor(null)
    }

    private fun fit(player: Player) {
        if (!player.allowFlight) player.allowFlight = true
        for ((attribute, more) in REACH) {
            val reach = player.getAttribute(attribute) ?: continue
            // not saved with the player, so a crash leaves nothing behind
            if (reach.getModifier(FURTHER) == null) {
                reach.addTransientModifier(AttributeModifier(FURTHER, more, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY))
            }
        }
    }

    /** Other plugins take flying away, for example with a pair of wings. */
    private fun keepUp() {
        for (id in builders.keys) plugin.server.getPlayer(id)?.let(::fit)
    }

    // ---- what ends it ----

    /** LOWEST: before SneakyCharacterManager saves what the character carries. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onQuit(event: PlayerQuitEvent) {
        end(event.player)
        falling.remove(event.player.uniqueId)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onDeath(event: PlayerDeathEvent) = end(event.player)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onGameMode(event: PlayerGameModeChangeEvent) {
        if (event.newGameMode != GameMode.SURVIVAL) end(event.player)
    }

    /** Blocks a crash left in a saved inventory. */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onJoin(event: PlayerJoinEvent) = clear(event.player)

    @EventHandler
    fun onPluginEnable(event: PluginEnableEvent) {
        if (event.plugin.name == SCM) watchCharacters(event.plugin)
    }

    /**
     * By name, as [com.sneakyutils.util.PlayerCheckCache] does it: SneakyCharacterManager is compiled against SneakyUtils, so
     * with an import neither could be built before the other. Without the event there's a warning, and only the other ends
     * of the mode take the blocks away. SneakyCharacterManager saved the old character with the
     * blocks from the menu; they go when that character is next put on, which is this same event.
     */
    private fun watchCharacters(scm: Plugin) {
        val loaded = try {
            scm.javaClass.classLoader.loadClass(CHARACTER_LOADED).asSubclass(Event::class.java)
        } catch (_: ClassNotFoundException) {
            plugin.logger.warning("Build Mode doesn't notice character switches: $CHARACTER_LOADED is missing.")
            return
        }
        plugin.server.pluginManager.registerEvent(loaded, this, EventPriority.LOWEST, { _, event ->
            if (event is PlayerEvent) {
                end(event.player)
                clear(event.player)
            }
        }, plugin)
    }

    // ---- nothing hurts ----

    /** LOWEST: before SneakyRacials turns the damage into real health. `/kill` still works. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onDamage(event: EntityDamageEvent) {
        val player = event.entity as? Player ?: return
        if (isOn(player)) {
            if (event.cause != DamageCause.KILL && event.cause != DamageCause.SUICIDE) event.isCancelled = true
        } else if (event.cause == DamageCause.FALL) {
            val until = falling.remove(player.uniqueId) ?: return
            if (plugin.server.currentTick <= until) event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onHunger(event: FoodLevelChangeEvent) {
        val player = event.entity as? Player ?: return
        if (isOn(player) && event.foodLevel < player.foodLevel) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onTarget(event: EntityTargetLivingEntityEvent) {
        if ((event.target as? Player)?.let(::isOn) == true) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onToolWear(event: PlayerItemDamageEvent) {
        if (isOn(event.player)) event.isCancelled = true
    }

    // ---- breaking ----

    @EventHandler(priority = EventPriority.MONITOR)
    fun onSwing(event: PlayerAnimationEvent) {
        if (builders.isNotEmpty()) builder(event.player)?.swung = plugin.server.currentTick
    }

    /**
     * A click breaks at once. A button held down breaks one block every [PACE] ticks, as in creative, so a wall doesn't
     * vanish before the finger is up.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onDig(event: BlockDamageEvent) {
        val player = event.player
        val builder = builder(player) ?: return
        val block = event.block
        builder.waiting?.cancel()
        builder.digging = null
        if (!mayBreak(player, block)) return
        val now = plugin.server.currentTick
        val held = now - builder.swung <= 1
        val wait = builder.broke + PACE - now
        // always cancelled: the game would go on digging by itself. The client is told what's there now
        event.isCancelled = true
        if (held && wait > 0) {
            builder.digging = block
            builder.waiting = plugin.server.scheduler.runTaskLater(plugin, Runnable {
                if (builder.digging == block && isOn(player)) breakNow(player, builder, block)
            }, wait.toLong())
            return
        }
        breakNow(player, builder, block)
    }

    @EventHandler
    fun onDigStop(event: BlockDamageAbortEvent) {
        val builder = builder(event.player) ?: return
        if (builder.digging == event.block) builder.digging = null
    }

    /** What nobody can dig needs the same block in the hand. */
    private fun mayBreak(player: Player, block: Block): Boolean = when {
        CustomBlocks.isCustom(block) -> true
        block.isEmpty || block.isLiquid -> false
        BuildBlocks.unbreakable(block.type) -> player.inventory.itemInMainHand.type == block.type
        else -> true
    }

    private fun breakNow(player: Player, builder: Builder, block: Block) {
        builder.digging = null
        builder.broke = plugin.server.currentTick
        val data = block.blockData
        val custom = CustomBlocks.isCustom(block)
        // the client breaks these by itself the moment they're clicked
        val seen = custom || block.type.hardness == 0f
        noDrops = !custom && !holdsItems(block)
        val broken = try {
            player.breakBlock(block)
        } finally {
            noDrops = false
        }
        // the client didn't expect it to break yet, so it hasn't shown or played the breaking itself
        if (broken && !seen) player.playEffect(block.location, Effect.STEP_SOUND, data)
    }

    /**
     * No drops and no experience. What was in a chest still falls out, and a filled shulker box stays filled. CraftEngine's
     * blocks come off through its own listener and give their item back, because placing one costs it.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onBreak(event: BlockBreakEvent) {
        if (!isOn(event.player)) return
        event.expToDrop = 0
        if (CustomBlocks.isCustom(event.block)) return
        // without drops the game would throw away what's inside, too
        val inside = inside(event.block)
        if (inside.isEmpty()) event.isDropItems = false
        builder(event.player)?.sameInside = inside.filter { it.type == event.block.type }.sumOf { it.amount }
    }

    private fun holdsItems(block: Block) = inside(block).isNotEmpty()

    private fun inside(block: Block): List<ItemStack> = when (val state = block.getState(false)) {
        is Chest -> state.blockInventory.contents.toList() // not the other half's
        is BlockInventoryHolder -> state.inventory.contents.toList()
        is Campfire -> (0 until state.size).map(state::getItem)
        else -> emptyList()
    }.filterNotNull().filterNot { it.isEmpty }

    /** What was inside stays, the block itself goes, if it dropped at all. It comes last. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onDrops(event: BlockDropItemEvent) {
        val type = event.blockState.type
        val builder = builder(event.player) ?: return
        if (CustomBlocks.isCustom(event.blockState) || BlockUtils.isShulkerBox(type)) return
        if (event.blockState is Campfire) event.items.removeIf { it.itemStack.type in CAMPFIRE_LOOT }
        val same = event.items.filter { it.itemStack.type == type }
        if (same.sumOf { it.itemStack.amount } <= builder.sameInside) return
        same.lastOrNull()?.let(event.items::remove)
    }

    /** The other half of a door, or the torch on the wall. Other plugins' items have a name or a mark; those stay. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    fun onSpawn(event: ItemSpawnEvent) {
        if (noDrops && plain(event.entity.itemStack)) event.isCancelled = true
    }

    // ---- placing ----

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlace(event: BlockPlaceEvent) {
        if (event.canBuild()) keepFull(event.player, event.hand)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onHang(event: HangingPlaceEvent) {
        keepFull(event.player ?: return, event.hand ?: return)
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onEmpty(event: PlayerBucketEmptyEvent) {
        val bucket = event.player.inventory.getItem(event.hand)
        if (isOn(event.player) && bucket.amount == 1 && (BuildBlocks.isOurs(bucket) || plain(bucket))) event.itemStack = bucket.clone()
    }

    /**
     * The block in [hand] was placed: next tick, once the game has taken it, it goes back on its stack. Also for the
     * builder's own plain blocks, but never more than they had, and not for items of other plugins.
     */
    private fun keepFull(player: Player, hand: EquipmentSlot) {
        val builder = builder(player) ?: return
        val inventory = player.inventory
        val before = inventory.getItem(hand).clone()
        if (before.isEmpty || (!plain(before) && !BuildBlocks.isOurs(before))) return
        val slot = if (hand == EquipmentSlot.OFF_HAND) OFF_HAND else inventory.heldItemSlot
        val tick = plugin.server.currentTick
        if (builder.placedFrom != slot || builder.placedAt != tick) builder.placedOf = before.amount
        builder.placedFrom = slot
        builder.placedAt = tick
        val full = builder.placedOf
        plugin.server.scheduler.runTask(plugin, Runnable {
            if (!isOn(player)) return@Runnable
            val now: ItemStack? = inventory.getItem(slot)
            // one more, not "as before": the rest may have been dropped in the meantime
            if (isFree(now)) {
                if (before.amount == 1) inventory.setItem(slot, before)
            } else if (now!!.isSimilar(before) && now.amount < full) {
                inventory.setItem(slot, now.asQuantity(now.amount + 1))
            }
        })
    }

    /**
     * Puts [item] in the hotbar and answers whether there was room: in slot [wanted], or in the one in the hand, the next
     * empty one, or in place of another block of the menu. Never over something the builder owns.
     */
    fun putInHotbar(player: Player, item: Material, wanted: Int? = null): Boolean {
        val inventory = player.inventory
        fun free(slot: Int) = isFree(inventory.getItem(slot))
        fun ours(slot: Int) = BuildBlocks.isOurs(inventory.getItem(slot))
        val hand = inventory.heldItemSlot
        val slot = when {
            wanted != null -> wanted.takeIf { free(it) || ours(it) }
            free(hand) -> hand
            else -> (0..8).firstOrNull(::free) ?: hand.takeIf(::ours) ?: (0..8).firstOrNull(::ours)
        } ?: return false
        inventory.setItem(slot, BuildBlocks.stack(item))
        return true
    }

    /** Middle click: the block looked at, from thin air if they don't carry it. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPick(event: PlayerPickBlockEvent) {
        val player = event.player
        val builder = builder(player) ?: return
        if (event.sourceSlot >= 0 || CustomBlocks.isCustom(event.block)) return
        val item = BuildBlocks.itemOf(event.block.type) ?: return
        event.isCancelled = true
        if (!menu.mayTake(player, item)) return
        val inventory = player.inventory
        fun carried() = (0..8).firstOrNull { slot -> inventory.getItem(slot)?.let { it.type == item && BuildBlocks.isOurs(it) } == true }
        val slot = carried() ?: run {
            // as in creative: into the hand, unless something of their own is in it
            val hand = inventory.heldItemSlot.takeIf { isFree(inventory.getItem(it)) || BuildBlocks.isOurs(inventory.getItem(it)) }
            if (putInHotbar(player, item, hand)) carried() else null
        } ?: return
        inventory.heldItemSlot = slot
        builder.notes.used(item)
    }

    /** LOWEST and first of all plugins: in Build Mode the key is the menu's. With Shift it does what it always does. */
    @EventHandler(priority = EventPriority.LOWEST)
    fun onSwap(event: PlayerSwapHandItemsEvent) {
        if (!isOn(event.player) || event.player.isSneaking) return
        event.isCancelled = true
        menu.open(event.player)
    }

    /** Whether [item] has no name, mark or anything else of its own. */
    private fun plain(item: ItemStack) = item.isSimilar(ItemStack(item.type))

    private fun isFree(item: ItemStack?) = item == null || item.isEmpty

    companion object {
        const val GMC = "sneakyutils.command.gmc"
        const val GMC_OTHERS = "sneakyutils.command.gmc.others"
        const val GMS = "sneakyutils.command.gms"
        const val GMS_OTHERS = "sneakyutils.command.gms.others"
        const val EVERY_BLOCK = "sneakyutils.build.everyblock"

        /** What gave them CMI's `/gmc`. */
        val CMI_CREATIVE = arrayOf("cmi.command.gm", "cmi.command.gm.creative")

        /** Ticks from one block to the next with the button held down: creative's. */
        const val PACE = 6

        /** 20 seconds to come down. */
        private const val SOFT_LANDING = 400
        private const val OFF_HAND = 40
        private val FURTHER = NamespacedKey("sneakyutils", "build_mode_reach")

        /** What a campfire drops itself; nobody can cook it. */
        private val CAMPFIRE_LOOT = setOf(Material.CHARCOAL, Material.SOUL_SOIL)

        /** What creative adds. */
        private val REACH = listOf(Attribute.BLOCK_INTERACTION_RANGE to 0.5, Attribute.ENTITY_INTERACTION_RANGE to 2.0)
        private const val SCM = "SneakyCharacterManager"
        private const val CHARACTER_LOADED = "net.sneakycharactermanager.paper.handlers.character.CharacterLoadedEvent"
    }
}
