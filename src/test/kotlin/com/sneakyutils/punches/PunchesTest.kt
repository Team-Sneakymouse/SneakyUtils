package com.sneakyutils.punches

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent
import org.bukkit.Material
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent.DamageCause
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockito.Mockito

class PunchesTest {
    private var time = 0L
    private var tick = 0
    private var npc: Player? = null
    private lateinit var punches: Punches
    private lateinit var ann: Player
    private lateinit var bob: Player
    private lateinit var cat: Player

    @BeforeEach
    fun setUp() {
        val server = MockBukkit.mock()
        ann = server.addPlayer("Ann")
        bob = server.addPlayer("Bob")
        cat = server.addPlayer("Cat")
        punches = Punches(Mockito.mock(Plugin::class.java), PunchRules { time }, { tick }, { it !== npc })
    }

    @AfterEach
    fun tearDown() = MockBukkit.unmock()

    private fun damage(from: Player, to: Entity, cause: DamageCause = DamageCause.ENTITY_ATTACK): Boolean {
        val event = Mockito.mock(EntityDamageByEntityEvent::class.java)
        Mockito.`when`(event.damager).thenReturn(from)
        Mockito.`when`(event.entity).thenReturn(to)
        Mockito.`when`(event.cause).thenReturn(cause)
        punches.onPunch(event)
        return Mockito.mockingDetails(event).invocations.none { it.method.name == "setCancelled" }
    }

    /** One punch; true when it hurts. */
    private fun punch(from: Player, to: Entity): Boolean {
        punches.onSwing(PrePlayerAttackEntityEvent(from, to, true))
        return damage(from, to).also { tick++ }
    }

    private fun assertFree(from: Player, to: Player, times: Int) = repeat(times) { assertFalse(punch(from, to), "punch ${it + 1}") }

    @Test
    fun `five punches do nothing, the sixth and all after it hurt`() {
        assertFree(ann, bob, 5)
        repeat(10) { assertTrue(punch(ann, bob)) }
    }

    @Test
    fun `a minute after the last punch the five free ones are back`() {
        assertFree(ann, bob, 5)
        time = 50_000
        assertTrue(punch(ann, bob))
        time = 109_999
        assertTrue(punch(ann, bob), "the minute runs from the last punch")
        time = 169_999
        assertFree(ann, bob, 5)
        assertTrue(punch(ann, bob))
    }

    @Test
    fun `each pair counts on its own`() {
        assertFree(ann, bob, 5)
        assertFree(ann, cat, 5)
        assertFree(bob, ann, 5)
        assertTrue(punch(ann, bob))
    }

    @Test
    fun `a weapon hurts at once and uses up no free punch`() {
        ann.inventory.setItemInMainHand(ItemStack(Material.IRON_SWORD))
        assertTrue(punch(ann, bob))
        ann.inventory.setItemInMainHand(null)
        assertFree(ann, bob, 5)
    }

    @Test
    fun `a power's damage isn't a punch`() {
        assertTrue(damage(ann, bob))
        punches.onSwing(PrePlayerAttackEntityEvent(ann, bob, true))
        assertTrue(damage(ann, cat), "someone else than the one swung at")
        assertTrue(damage(ann, bob, DamageCause.MAGIC))
        tick++
        assertTrue(damage(ann, bob), "later than the swing")
    }

    @Test
    fun `NPCs are hurt at once`() {
        npc = cat
        assertTrue(punch(ann, cat))
    }
}
