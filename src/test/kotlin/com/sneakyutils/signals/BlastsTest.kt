package com.sneakyutils.signals

import com.sneakyutils.SneakyUtils
import com.sneakyutils.util.AlteredBlockCauses
import org.bukkit.ExplosionResult
import org.bukkit.GameEvent
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.entity.Entity
import org.bukkit.entity.Firework
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.entity.FireworkExplodeEvent
import org.bukkit.event.world.GenericGameEvent
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock

class BlastsTest {
    private lateinit var server: ServerMock
    private lateinit var world: World
    private lateinit var owner: Plugin
    private val heard = ArrayList<BlastEvent>()
    private val damaged = ArrayList<BlocksDamagedEvent>()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        MockBukkit.load(SneakyUtils::class.java)
        owner = MockBukkit.createMockPlugin("Park")
        server.pluginManager.registerEvents(object : Listener {
            @EventHandler
            fun on(e: BlastEvent) {
                heard += e
            }

            @EventHandler
            fun on(e: BlocksDamagedEvent) {
                damaged += e
            }
        }, owner)
    }

    @AfterEach
    fun tearDown() {
        HandlerList.unregisterAll(owner)
        MockBukkit.unmock()
    }

    private val at get() = Location(world, 10.5, 5.0, 10.5)

    /** What the server sends out first for any explosion: at the corner of the block it's in, never the exact spot. */
    private fun boom(where: Location, by: Entity? = null) {
        val corner = Location(where.world, where.blockX.toDouble(), where.blockY.toDouble(), where.blockZ.toDouble())
        server.pluginManager.callEvent(GenericGameEvent(GameEvent.EXPLODE, corner, by, 16, false))
    }

    private fun blockExplodes(result: ExplosionResult, cancelled: Boolean = false) =
        server.pluginManager.callEvent(BlockExplodeEvent(at.block, at.block.state, ArrayList(), 0f, result).also { it.isCancelled = cancelled })

    @Test
    fun anExplosionThatBreaksNothingIsHeardATickLater() {
        boom(at)
        assertTrue(heard.isEmpty())
        server.scheduler.performOneTick()
        assertEquals(Location(world, 10.5, 5.5, 10.5), heard.single().location)   // the middle of its block
        assertEquals(BlastEvent.SERVER_RADIUS, heard.single().radius)
        server.scheduler.performTicks(5)
        assertEquals(1, heard.size)
    }

    @Test
    fun otherGameEventsArentHeard() {
        server.pluginManager.callEvent(GenericGameEvent(GameEvent.STEP, at, null, 16, false))
        server.scheduler.performTicks(3)
        assertTrue(heard.isEmpty())
    }

    @Test
    fun oneThatBreaksBlocksIsHeardOnceAndACancelledOneOrAWindBurstNot() {
        boom(at)
        blockExplodes(ExplosionResult.DESTROY)
        server.scheduler.performOneTick()
        assertEquals(1, heard.size)
        heard.clear()
        boom(at)
        blockExplodes(ExplosionResult.DESTROY, cancelled = true)
        boom(at)
        blockExplodes(ExplosionResult.TRIGGER_BLOCK)
        server.scheduler.performOneTick()
        assertTrue(heard.isEmpty())
    }

    @Test
    fun aCancelledEntityExplosionLeavesTheOthersOfThatTick() {
        val creeper = server.addPlayer()
        boom(at, creeper)
        boom(at.add(30.0, 0.0, 0.0))
        server.pluginManager.callEvent(EntityExplodeEvent(creeper, at, ArrayList(), 0f, ExplosionResult.DESTROY).also { it.isCancelled = true })
        server.scheduler.performOneTick()
        assertEquals(40.5, heard.single().location.x)
    }

    @Test
    fun aFireworkIsNoExplosion() {
        val rocket = world.spawn(Location(world, 10.3, 5.7, -10.2), Firework::class.java)
        server.pluginManager.callEvent(FireworkExplodeEvent(rocket))
        boom(rocket.location)
        boom(at.add(3.0, 0.0, 0.0))
        server.scheduler.performOneTick()
        assertEquals(13.5, heard.single().location.x)
    }

    @Test
    fun aPluginsOwnExplosionIsHeardAtOnce() {
        BlastEvent.fire(at, 7.0, null)
        assertEquals(7.0, heard.single().radius)
        BlastEvent.fire(at, 0.0, null)
        assertEquals(1, heard.size)
    }

    @Test
    fun blocksRemovedAsDamageComeTogether() {
        val abm = SneakyUtils.getAlteredBlockManager()
        val row = (0..2).map { world.getBlockAt(it, 10, 0).also { b -> b.type = Material.STONE } }
        abm.apply("boom", row[0], Material.AIR, false, AlteredBlockCauses.EXPLOSION)
        abm.apply("boom", row[1], Material.AIR, false, AlteredBlockCauses.EXPLOSION)
        abm.apply("dig", row[2], Material.AIR, false, AlteredBlockCauses.DAMAGE)
        // paint isn't removal, and decoration isn't damage
        abm.apply("graffiti", world.getBlockAt(5, 10, 0), Material.STONE, false, AlteredBlockCauses.DAMAGE)
        abm.apply("show", world.getBlockAt(5, 10, 0), Material.AIR, false, AlteredBlockCauses.DECORATION)
        server.scheduler.performOneTick()
        assertEquals(listOf("boom" to true, "dig" to false), damaged.map { it.name to it.explosion })
        assertEquals(row.take(2), damaged[0].blocks)
        assertEquals(listOf(row[2]), damaged[1].blocks)
    }
}
