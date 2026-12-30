package com.sneakyutils.build

import com.sneakyutils.SneakyUtils
import io.papermc.paper.event.player.PlayerPickBlockEvent
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.attribute.Attribute
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.Chest
import org.bukkit.damage.DamageSource
import org.bukkit.damage.DamageType
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockDamageEvent
import org.bukkit.event.block.BlockDropItemEvent
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityDamageEvent
import org.bukkit.event.entity.EntityDamageEvent.DamageCause
import org.bukkit.event.entity.ItemSpawnEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.player.PlayerAnimationEvent
import org.bukkit.event.player.PlayerAnimationType
import org.bukkit.event.player.PlayerGameModeChangeEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.ServicePriority
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock

class BuildModeTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: SneakyUtils
    private lateinit var admin: PlayerMock

    /** What other plugins got to see. */
    private val modes = ArrayList<GameMode>()
    private val breaks = ArrayList<BlockBreakEvent>()

    private object Palettes : BuildPalettes {
        override fun districtAt(location: Location) = "dwarven".takeIf { location.x < 100 }
        override fun districts() = mapOf("dwarven" to "Dwarven District", "brickton" to "Brickton")
        override fun blocksOf(district: String) =
            if (district == "dwarven") setOf(Material.STONE_BRICK_STAIRS, Material.STONE_BRICKS, Material.DEEPSLATE) else setOf(Material.BRICKS)
        override fun blocksEverywhere() = setOf(Material.BARREL, Material.ENCHANTING_TABLE)
    }

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.load(SneakyUtils::class.java)
        server.servicesManager.register(BuildPalettes::class.java, Palettes, plugin, ServicePriority.Normal)
        admin = player("Admin", BuildMode.GMC, BuildMode.GMC_OTHERS, BuildMode.GMS, BuildMode.EVERY_BLOCK)
        server.pluginManager.registerEvents(object : Listener {
            @EventHandler
            fun onMode(event: PlayerGameModeChangeEvent) {
                modes += event.newGameMode
            }

            @EventHandler
            fun onBreak(event: BlockBreakEvent) {
                breaks += event
                modes += event.player.gameMode
            }
        }, plugin)
        server.scheduler.performTicks(2)
    }

    @AfterEach
    fun tearDown() = MockBukkit.unmock()

    private fun player(name: String, vararg nodes: String): PlayerMock = server.addPlayer(name).also { p ->
        nodes.forEach { p.addAttachment(plugin, it, true) }
        p.teleport(Location(p.world, 0.0, 5.0, 0.0))
    }

    private fun run(line: String, who: PlayerMock = admin) {
        Bukkit.dispatchCommand(who, line)
        server.scheduler.performTicks(1)
    }

    private fun window(who: PlayerMock = admin) = who.openInventory.takeIf { it.type != InventoryType.CRAFTING }?.let(BuildMenu::of)

    private fun click(slot: Int, type: ClickType = ClickType.LEFT, action: InventoryAction = InventoryAction.PICKUP_ALL, key: Int = -1, who: PlayerMock = admin) =
        InventoryClickEvent(who.openInventory, InventoryType.SlotType.CONTAINER, slot, type, action, key).also {
            it.callEvent()
            server.scheduler.performTicks(1)
        }

    private fun slotOf(item: Material) = window()!!.blocks.entries.first { it.value == item }.key

    private fun block(type: Material, x: Int = 3): Block = admin.world.getBlockAt(x, 5, 3).also { it.type = type }

    private fun dig(block: Block) = BlockDamageEvent(admin, block, BlockFace.UP, admin.inventory.itemInMainHand, false).also { it.callEvent() }

    private fun swing() = PlayerAnimationEvent(admin, PlayerAnimationType.ARM_SWING).callEvent()

    private fun ours() = (admin.inventory.contents.toList() + admin.itemOnCursor).count(BuildBlocks::isOurs)

    /** What the game does: the event, then one less in the hand. */
    private fun place(type: Material) {
        val hand = admin.inventory.itemInMainHand
        val at = block(type, 5)
        BlockPlaceEvent(at, at.state, at.getRelative(BlockFace.DOWN), hand, admin, true, EquipmentSlot.HAND).callEvent()
        admin.inventory.setItemInMainHand(if (hand.amount > 1) hand.asQuantity(hand.amount - 1) else null)
    }

    // ---- no plugin ever sees creative ----

    @Test
    fun noPluginEverSeesCreative() {
        run("gmc")
        assertTrue(SneakyUtils.isBuilding(admin))
        assertEquals(GameMode.SURVIVAL, admin.gameMode)
        dig(block(Material.OBSIDIAN))
        run("gmc")
        assertFalse(SneakyUtils.isBuilding(admin))
        run("gmc")
        run("gms")
        assertEquals(listOf(GameMode.SURVIVAL), modes)
    }

    @Test
    fun whoeverIsInCreativeComesOutOfIt() {
        admin.gameMode = GameMode.CREATIVE
        modes.clear()
        run("gmc")
        assertEquals(GameMode.SURVIVAL, admin.gameMode)
        assertTrue(SneakyUtils.isBuilding(admin))
        assertEquals(listOf(GameMode.SURVIVAL), modes)
    }

    @Test
    fun realCreativeEndsTheMode() {
        run("gmc")
        admin.gameMode = GameMode.CREATIVE
        assertFalse(SneakyUtils.isBuilding(admin))
        run("gms")
        assertEquals(GameMode.SURVIVAL, admin.gameMode)
    }

    @Test
    fun forSomeoneElse() {
        val other = player("Other")
        run("gmc other")
        assertTrue(SneakyUtils.isBuilding(other))
        // without a permission, but it's their own way out
        run("gms", other)
        assertFalse(SneakyUtils.isBuilding(other))
        run("gmc", other)
        assertFalse(SneakyUtils.isBuilding(other))
    }

    @Test
    fun cmiPermissionsStillCount() {
        val old = player("Old", "cmi.command.gm", "cmi.command.gm.creative")
        run("gmc", old)
        assertTrue(SneakyUtils.isBuilding(old))
        val half = player("Half", "cmi.command.gm")
        run("gmc", half)
        assertFalse(SneakyUtils.isBuilding(half))
    }

    // ---- what it does ----

    @Test
    fun fliesReachesFurtherAndGivesItAllBack() {
        val reach = admin.getAttribute(Attribute.BLOCK_INTERACTION_RANGE)
        val before = reach?.value
        run("gmc")
        assertTrue(admin.allowFlight)
        if (before != null) assertTrue(reach.value > before)
        run("gms")
        assertFalse(admin.allowFlight)
        if (before != null) assertEquals(before, reach.value)
    }

    @Test
    fun nothingHurts() {
        fun hurts(cause: DamageCause) = EntityDamageEvent(admin, cause, DamageSource.builder(DamageType.GENERIC).build(), 4.0).callEvent()
        run("gmc")
        assertFalse(hurts(DamageCause.ENTITY_ATTACK))
        assertFalse(hurts(DamageCause.VOID))
        assertTrue(hurts(DamageCause.KILL))
        run("gms")
        assertFalse(hurts(DamageCause.FALL))
        assertTrue(hurts(DamageCause.FALL))
        assertTrue(hurts(DamageCause.ENTITY_ATTACK))
    }

    @Test
    fun breaksAtOnceWithoutDrops() {
        run("gmc")
        val block = block(Material.OBSIDIAN)
        dig(block)
        assertEquals(Material.AIR, block.type)
        assertEquals(admin, breaks.single().player)
        assertFalse(breaks.single().isDropItems)
        assertEquals(0, breaks.single().expToDrop)
    }

    @Test
    fun whatIsInAChestFallsOut() {
        run("gmc")
        val block = block(Material.CHEST)
        (block.state as Chest).inventory.setItem(0, ItemStack(Material.DIAMOND, 3))
        (block.state as Chest).inventory.setItem(1, ItemStack(Material.CHEST, 2))
        val state = block.state
        val event = BlockBreakEvent(block, admin).also { it.callEvent() }
        assertTrue(event.isDropItems)
        val items = listOf(ItemStack(Material.DIAMOND, 3), ItemStack(Material.CHEST, 2), ItemStack(Material.CHEST))
            .mapTo(ArrayList()) { admin.world.dropItem(admin.location, it) }
        BlockDropItemEvent(block, state, admin, items).callEvent()
        assertEquals(listOf(3, 2), items.map { it.itemStack.amount })
        // the block itself dropped nothing: what was inside stays
        BlockDropItemEvent(block, state, admin, items).callEvent()
        assertEquals(listOf(3, 2), items.map { it.itemStack.amount })
    }

    @Test
    fun aHeldButtonBreaksOneByOne() {
        run("gmc")
        dig(block(Material.STONE, 1))
        swing()
        server.scheduler.performTicks(1)
        val second = block(Material.STONE, 2)
        dig(second)
        swing()
        assertEquals(Material.STONE, second.type)
        server.scheduler.performTicks(BuildMode.PACE.toLong())
        assertEquals(Material.AIR, second.type)
        // a new click doesn't wait
        dig(block(Material.STONE, 3))
        server.scheduler.performTicks(3)
        val fourth = block(Material.STONE, 4)
        dig(fourth)
        assertEquals(Material.AIR, fourth.type)
    }

    @Test
    fun aForbiddenBreakStays() {
        server.pluginManager.registerEvents(object : Listener {
            @EventHandler
            fun onBreak(event: BlockBreakEvent) {
                event.isCancelled = true
            }
        }, plugin)
        run("gmc")
        val block = block(Material.STONE)
        dig(block)
        assertEquals(Material.STONE, block.type)
    }

    @Test
    fun barriersOnlyWithABarrierInTheHand() {
        run("gmc")
        val block = block(Material.BARRIER)
        dig(block)
        assertEquals(Material.BARRIER, block.type)
        admin.inventory.setItemInMainHand(ItemStack(Material.BARRIER))
        dig(block)
        assertEquals(Material.AIR, block.type)
    }

    @Test
    fun outsideTheModeNothingChanges() {
        val block = block(Material.STONE)
        assertFalse(dig(block).isCancelled)
        assertEquals(Material.STONE, block.type)
    }

    @Test
    fun placingNeverUsesUp() {
        run("gmc")
        for (stack in listOf(BuildBlocks.stack(Material.STONE), ItemStack(Material.STONE, 64), ItemStack(Material.STONE))) {
            admin.inventory.setItemInMainHand(stack.clone())
            repeat(minOf(2, stack.amount)) { place(Material.STONE) }
            server.scheduler.performTicks(1)
            assertEquals(stack, admin.inventory.itemInMainHand)
        }
    }

    @Test
    fun droppingTheRestRightAfterPlacingDoublesNothing() {
        run("gmc")
        admin.inventory.setItemInMainHand(ItemStack(Material.DIAMOND_BLOCK, 64))
        place(Material.DIAMOND_BLOCK)
        admin.inventory.setItemInMainHand(null) // 63 lie on the ground
        server.scheduler.performTicks(1)
        assertTrue(admin.inventory.itemInMainHand.isEmpty)
    }

    @Test
    fun itemsOfOtherPluginsAreUsedUp() {
        run("gmc")
        val special = ItemStack(Material.STONE, 5).apply { editMeta { it.isUnbreakable = true } }
        admin.inventory.setItemInMainHand(special)
        place(Material.STONE)
        server.scheduler.performTicks(1)
        assertEquals(4, admin.inventory.itemInMainHand.amount)
    }

    // ---- nothing leaves the mode ----

    private fun filled() {
        run("gmc")
        admin.inventory.setItem(3, BuildBlocks.stack(Material.STONE))
        admin.inventory.setItem(20, BuildBlocks.stack(Material.DIAMOND_BLOCK))
        admin.inventory.setItem(4, ItemStack(Material.DIAMOND, 7))
        admin.inventory.setItemInOffHand(BuildBlocks.stack(Material.TORCH))
        admin.setItemOnCursor(BuildBlocks.stack(Material.GOLD_BLOCK))
        assertEquals(4, ours())
    }

    private fun onlyTheirOwnLeft() {
        assertEquals(0, ours())
        assertEquals(ItemStack(Material.DIAMOND, 7), admin.inventory.getItem(4))
    }

    @Test
    fun leavingTakesTheBlocks() {
        filled()
        run("gms")
        onlyTheirOwnLeft()
    }

    @Test
    fun quittingTakesTheBlocks() {
        filled()
        @Suppress("DEPRECATION")
        PlayerQuitEvent(admin, "").callEvent()
        onlyTheirOwnLeft()
        assertFalse(SneakyUtils.isBuilding(admin))
    }

    @Test
    fun aServerStopTakesTheBlocks() {
        filled()
        server.pluginManager.disablePlugin(plugin)
        onlyTheirOwnLeft()
        assertFalse(admin.allowFlight)
    }

    @Test
    fun joiningTakesWhatACrashLeft() {
        admin.inventory.setItem(3, BuildBlocks.stack(Material.STONE))
        @Suppress("DEPRECATION")
        org.bukkit.event.player.PlayerJoinEvent(admin, "").callEvent()
        assertEquals(0, ours())
    }

    @Test
    fun blocksDontLieOnTheGround() {
        val own = admin.world.dropItem(admin.location, ItemStack(Material.STONE))
        assertTrue(ItemSpawnEvent(own).callEvent())
        own.itemStack = BuildBlocks.stack(Material.STONE)
        assertFalse(ItemSpawnEvent(own).callEvent())
    }

    @Test
    fun blocksDontGoIntoAChest() {
        run("gmc")
        val chest = server.createInventory(null, 27)
        admin.openInventory(chest)
        fun blocked(slot: Int, type: ClickType, action: InventoryAction, key: Int = -1) = click(slot, type, action, key).isCancelled
        admin.setItemOnCursor(BuildBlocks.stack(Material.STONE))
        assertTrue(blocked(0, ClickType.LEFT, InventoryAction.PLACE_ALL))
        admin.setItemOnCursor(null)
        admin.inventory.setItem(2, BuildBlocks.stack(Material.STONE))
        assertTrue(blocked(0, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 2))
        fun below(item: Material) = (27 until 63).first { admin.openInventory.getItem(it)?.type == item }
        assertTrue(blocked(below(Material.STONE), ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY))
        admin.inventory.setItem(3, ItemStack(Material.DIAMOND))
        assertFalse(blocked(below(Material.DIAMOND), ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY))
        assertFalse(blocked(0, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 3))
    }

    // ---- the menu ----

    @Test
    fun theMenuShowsTheDistrictFirst() {
        run("gmc")
        assertNotNull(window())
        val window = window()!!
        // one family side by side, the whole block first
        val shown = window.blocks.toSortedMap().values.toList()
        assertEquals(setOf(Material.STONE_BRICKS, Material.STONE_BRICK_STAIRS, Material.DEEPSLATE), shown.toSet())
        assertEquals(1, shown.indexOf(Material.STONE_BRICK_STAIRS) - shown.indexOf(Material.STONE_BRICKS))
        click(BuildTab.PIECES.ordinal)
        assertEquals(setOf(Material.BARREL, Material.ENCHANTING_TABLE), window()!!.blocks.values.toSet())
        click(BuildTab.EVERYTHING.ordinal)
        assertEquals(BuildMenu.PAGE, window()!!.blocks.size)
        click(BuildMenu.RIGHT)
        assertEquals(BuildBlocks.ALL[BuildMenu.PAGE], window()!!.blocks[BuildMenu.FIRST])
    }

    @Test
    fun theMenuFollowsTheBuilder() {
        run("gmc")
        admin.teleport(Location(admin.world, 200.0, 5.0, 0.0))
        PlayerSwapHandItemsEvent(admin, ItemStack.empty(), ItemStack.empty()).also {
            it.callEvent()
            assertTrue(it.isCancelled)
        }
        assertEquals(BuildMenu.PAGE, window()!!.blocks.size)
        click(BuildTab.DISTRICT.ordinal)
        // no district here: choose one. Brickton is the second card on the left
        click(9)
        assertEquals(listOf(Material.BRICKS), window()!!.blocks.values.toList())
    }

    @Test
    fun takingBlocksNeverTouchesTheirOwn() {
        run("gmc")
        val stone = slotOf(Material.STONE_BRICKS)
        admin.setItemOnCursor(ItemStack(Material.DIAMOND))
        assertTrue(click(stone).isCancelled)
        assertEquals(Material.DIAMOND, admin.itemOnCursor.type)
        admin.setItemOnCursor(null)
        click(stone)
        assertTrue(BuildBlocks.isOurs(admin.itemOnCursor))
        admin.inventory.setItem(5, ItemStack(Material.DIAMOND))
        click(stone, ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP, 5)
        assertEquals(Material.DIAMOND, admin.inventory.getItem(5)!!.type)
        for (slot in 0..8) admin.inventory.setItem(slot, ItemStack(Material.DIAMOND))
        click(stone, ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY)
        for (slot in 0..8) assertEquals(Material.DIAMOND, admin.inventory.getItem(slot)!!.type)
    }

    @Test
    fun withoutTheRightOnlyTheDistrictsBlocks() {
        val helper = player("Helper", BuildMode.GMC)
        run("gmc", helper)
        fun shown() = window(helper)!!.blocks
        click(shown().keys.first(), who = helper)
        assertTrue(BuildBlocks.isOurs(helper.itemOnCursor))
        helper.setItemOnCursor(null)
        click(BuildTab.EVERYTHING.ordinal, who = helper)
        assertTrue(shown().isEmpty())
        click(47, who = helper)
        click(9, who = helper)
        assertEquals(listOf(Material.BRICKS), shown().values.toList())
        click(BuildMenu.FIRST, who = helper)
        assertTrue(helper.itemOnCursor.isEmpty)
    }

    @Test
    fun middleClickGetsTheBlockOrTheOneCarried() {
        run("gmc")
        val block = block(Material.STONE)
        fun pick() = PlayerPickBlockEvent(admin, block, ItemStack(Material.STONE), false, 0, -1).callEvent()
        admin.inventory.heldItemSlot = 0
        pick()
        assertEquals(Material.STONE, admin.inventory.getItem(0)!!.type)
        admin.inventory.heldItemSlot = 1
        admin.inventory.setItem(1, BuildBlocks.stack(Material.DIRT))
        pick()
        assertEquals(0, admin.inventory.heldItemSlot)
        assertEquals(Material.DIRT, admin.inventory.getItem(1)!!.type)
    }

    @Test
    fun blocksDontGoIntoABundleWithTheMenuOpen() {
        run("gmc")
        admin.inventory.setItem(3, ItemStack(Material.BUNDLE))
        admin.setItemOnCursor(BuildBlocks.stack(Material.STONE))
        val bundle = (BuildMenu.SIZE until BuildMenu.SIZE + 36).first { admin.openInventory.getItem(it)?.type == Material.BUNDLE }
        assertTrue(click(bundle).isCancelled)
    }

    @Test
    fun favouritesAndLastUsedAreKept() {
        run("gmc")
        click(slotOf(Material.DEEPSLATE), ClickType.RIGHT)
        click(slotOf(Material.STONE_BRICKS))
        run("gms")
        run("gmc")
        click(BuildTab.FAVOURITES.ordinal)
        assertEquals(listOf(Material.DEEPSLATE), window()!!.blocks.values.toList())
        click(BuildTab.RECENT.ordinal)
        assertEquals(listOf(Material.STONE_BRICKS), window()!!.blocks.values.toList())
    }

    @Test
    fun theBinTakesOnlyOurs() {
        filled()
        click(BuildMenu.BIN, ClickType.SHIFT_LEFT)
        onlyTheirOwnLeft()
        admin.setItemOnCursor(ItemStack(Material.DIAMOND))
        click(BuildMenu.BIN)
        assertEquals(Material.DIAMOND, admin.itemOnCursor.type)
    }

    @Test
    fun leavingFromTheMenu() {
        run("gmc")
        click(BuildMenu.LEAVE)
        assertFalse(SneakyUtils.isBuilding(admin))
        assertNull(window())
    }
}
