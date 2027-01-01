package com.sneakyutils.slots

import com.sneakyutils.SneakyUtils
import io.papermc.paper.event.player.PlayerArmSwingEvent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.block.BlockFace
import org.bukkit.event.Event
import org.bukkit.event.block.Action
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryType
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.event.player.PlayerToggleSneakEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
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

/** The buttons of slottable tools, what older tools already have on them, and two plugins with tools at once. */
class SlotsTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: JavaPlugin
    private lateinit var p: PlayerMock
    private val ran = ArrayList<String>()

    /** As Darkvale has them: every button, on paper. */
    private val all = Slots(whereFrom = "They are in the chest.")
    private val whip = SlotTool("whip", "Whip", mapOf(SlotButton.LEFT to Binding.Action("cut")), { it.type == Material.PAPER }, { true }, { listOf(Component.text("Value: 5 Gold"), Component.text("A whip.")) })

    /** Five buttons, on sticks. */
    private val five = Slots(buttons = SlotButton.FIVE)
    private val staff = SlotTool("staff", "Staff", emptyMap(), { it.type == Material.STICK }, { true })
    private lateinit var allWindow: SlotWindow
    private lateinit var fiveWindow: SlotWindow

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        server.addSimpleWorld("world")
        plugin = MockBukkit.load(SneakyUtils::class.java)
        for (id in listOf("cut", "pull")) all.add(SlotAction(id, id.replaceFirstChar(Char::uppercase), "") { ran += id; null })
        for (n in 1..12) five.add(SlotAction("s$n", "Spell $n", "") { ran += "s$n"; null })
        all.add(whip)
        five.add(staff)
        allWindow = SlotWindow(plugin, all)
        fiveWindow = SlotWindow(plugin, five)
        for (l in listOf(SlotButtons(plugin, all, { null }), SlotButtons(plugin, five, { null }), allWindow, fiveWindow)) server.pluginManager.registerEvents(l, plugin)
        p = server.addPlayer()
        SlotCommand.join(plugin, all, allWindow) { it.hasPermission("test.whip") }
        SlotCommand.join(plugin, five, fiveWindow) { true }
    }

    @AfterEach
    fun tearDown() = MockBukkit.unmock()

    private val item get() = p.inventory.itemInMainHand
    private fun hold(m: Material) = p.inventory.setItemInMainHand(ItemStack(m))
    private fun tick(n: Int) = server.scheduler.performTicks(n.toLong())
    private fun <E : Event> call(e: E): E = e.also { server.pluginManager.callEvent(it) }
    private fun lore() = item.lore().orEmpty().map(PlainTextComponentSerializer.plainText()::serialize)

    private fun press(b: SlotButton) {
        p.isSneaking = b.sneak
        when (b.with(false)) {
            SlotButton.LEFT -> call(PlayerArmSwingEvent(p, EquipmentSlot.HAND))
            SlotButton.RIGHT -> call(PlayerInteractEvent(p, Action.RIGHT_CLICK_AIR, item, null, BlockFace.SELF, EquipmentSlot.HAND))
            SlotButton.F -> call(PlayerSwapHandItemsEvent(p, ItemStack.empty(), item))
            SlotButton.Q -> call(PlayerDropItemEvent(p, p.world.dropItem(p.location, item.clone())))
            SlotButton.DOUBLE_SNEAK -> { sneak(); tick(3); sneak() }
            else -> error("not here")
        }
        tick(10)
        p.isSneaking = false
    }

    private fun sneak() {
        call(PlayerToggleSneakEvent(p, true))
        call(PlayerToggleSneakEvent(p, false))
    }

    /** Written by hand, as SneakyDarkvale 2026.12.31 and before wrote it: this test must never need a change. */
    @Test
    fun `tools from before do what they did`() {
        hold(Material.PAPER)
        item.editPersistentDataContainer {
            fun put(k: String, v: String) = it.set(NamespacedKey("sneakydarkvale", k), PersistentDataType.STRING, v)
            put("slot_left", "-"); put("slot_sneak_right", "a:pull"); put("slot_sneak_q", "c:me grins"); put("slot_sneak_q_by", p.uniqueId.toString())
            put("slot_middle", "a:gone"); put("passive_1", "gaze|hotbar"); put("passive_5", "walk|inventory")
        }
        assertEquals(
            mapOf("left" to "-", "sneak_left" to "-", "right" to "-", "sneak_right" to "a:pull", "f" to "-", "sneak_f" to "-", "q" to "-", "sneak_q" to "c:me grins", "middle" to "-", "sneak_middle" to "-", "double_sneak" to "-"),
            SlotButton.entries.associate { it.id to all.binding(whip, item, it).write() },
        )
        assertTrue(all.mayRun(p, item, SlotButton.SNEAK_Q))
        assertEquals(SetPassive("gaze", Where.HOTBAR), all.passive(item, 0))
        assertEquals(SetPassive("walk", Where.INVENTORY), all.passive(item, 4))
        press(SlotButton.SNEAK_RIGHT)
        assertEquals(listOf("pull"), ran)
        assertEquals(listOf("Value: 5 Gold", "A whip."), lore().take(2))
        assertTrue("Shift+\uE001 Pull" in lore())
    }

    @Test
    fun `sneak twice, quickly, is a button of its own`() {
        hold(Material.STICK)
        call(PlayerToggleSneakEvent(p, true)); call(PlayerToggleSneakEvent(p, true))
        assertTrue(ran.isEmpty(), "nothing is set on it")
        tick(20)
        assertNull(SlotCommand.set(p, "double_sneak", "s1"))
        sneak(); tick(20); sneak()
        assertTrue(ran.isEmpty(), "too slow")
        tick(3); sneak()
        assertEquals(listOf("s1"), ran)
        tick(3); sneak()
        assertEquals(1, ran.size, "a third press starts anew")
        tick(3); sneak()
        assertEquals(2, ran.size)
        assertEquals(SlotButton.DOUBLE_SNEAK, SlotButton.DOUBLE_SNEAK.with(true))
    }

    @Test
    fun `with five buttons Shift changes nothing`() {
        hold(Material.STICK)
        for ((n, b) in SlotButton.FIVE.withIndex()) assertNull(SlotCommand.set(p, b.id, "s${n + 1}"))
        for (b in SlotButton.FIVE) press(b)
        assertEquals(listOf("s1", "s2", "s3", "s4", "s5"), ran)
        ran.clear()
        press(SlotButton.SNEAK_F)
        assertEquals(listOf("s3"), ran)
        assertNotNull(SlotCommand.set(p, "sneak_f", "s1"), "it has no such button")
    }

    @Test
    fun `slot knows every plugin's tools, and only for whoever may`() {
        hold(Material.PAPER)
        assertNotNull(SlotCommand.open(p))
        p.addAttachment(plugin, "test.whip", true)
        assertNull(SlotCommand.open(p))
        assertNotNull(allWindow.shown(p))
        assertNull(SlotCommand.set(p, "f", "pull"))
        assertNotNull(SlotCommand.set(p, "f", "s1"), "the other plugin's")
        hold(Material.STICK)
        assertNull(SlotCommand.open(p))
        assertNotNull(fiveWindow.shown(p))
        assertNotNull(SlotCommand.set(p, "f", "pull"))
        hold(Material.STONE)
        assertTrue("They are in the chest." in SlotCommand.open(p)!!)
    }

    private fun click(slot: Int) {
        assertTrue(call(InventoryClickEvent(p.openInventory, InventoryType.SlotType.CONTAINER, slot, ClickType.LEFT, InventoryAction.PICKUP_ALL)).isCancelled)
        tick(2)
    }

    @Test
    fun `words fit the cards`() {
        for (a in listOf("Pull", "/msg Somebody_With_A_Name hello there" + "x".repeat(200))) {
            val lines = SlotWindow.lines(a)
            assertTrue(lines.size in 1..2 && lines.all { WindowText.width(it) <= 68 }, "$lines")
        }
    }

    @Test
    fun `both windows set the sneak button`() {
        p.addAttachment(plugin, "test.whip", true)
        hold(Material.PAPER)
        allWindow.open(p)
        click(52)
        assertEquals(SlotButton.DOUBLE_SNEAK, allWindow.shown(p)!!.button)
        click(SlotWindow.cells(0, true).first)
        assertEquals(Binding.Action("pull"), all.binding(whip, item, SlotButton.DOUBLE_SNEAK))
        hold(Material.STICK)
        fiveWindow.open(p)
        click(SlotWindow.cells(4, true).first)
        click(SlotWindow.cells(1, false).first)
        assertEquals(Binding.Action("s3"), five.binding(staff, item, SlotButton.DOUBLE_SNEAK))
        click(SlotWindow.cells(5, false).first)
        assertTrue(item.persistentDataContainer.isEmpty, "reset")
        click(SlotWindow.cells(5, true).first)
        assertNull(fiveWindow.shown(p))
        assertFalse(ran.isNotEmpty())
    }
}
