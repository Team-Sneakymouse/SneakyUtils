package com.sneakyutils.signals

import org.bukkit.Bukkit
import org.bukkit.ExplosionResult
import org.bukkit.GameEvent
import org.bukkit.Location
import org.bukkit.block.Block
import org.bukkit.entity.AbstractWindCharge
import org.bukkit.entity.Entity
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.block.BlockExplodeEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.entity.FireworkExplodeEvent
import org.bukkit.event.world.GenericGameEvent
import org.bukkit.plugin.Plugin

/**
 * Something exploded at [location], and what is within [radius] blocks of it is hit. [by] is the entity that exploded or
 * set it off, when known.
 *
 * SneakyUtils fires it for every explosion the server makes, a tick later: TNT, creepers and every `createExplosion`,
 * also one that breaks no blocks (Paper has no explode event for those). Not for fireworks, wind charges or an
 * explosion another plugin cancelled. A plugin whose explosion is only sounds, particles and its own damage calls
 * [fire] itself, once per explosion. One explosion can be heard twice; a listener must not mind. See `docs/blasts.md`.
 */
class BlastEvent(location: Location, val radius: Double, val by: Entity?) : Event() {
    private val at = location.clone()

    /** Where it went off (a copy). */
    val location: Location get() = at.clone()

    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        /** The [radius] of an explosion the server made: about what a block of TNT reaches (its own power isn't told). */
        const val SERVER_RADIUS = 4.0

        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS

        /** Server thread. Does nothing without a listener, a world or a radius above 0. */
        @JvmStatic
        fun fire(location: Location, radius: Double, by: Entity?) {
            if (HANDLERS.registeredListeners.isEmpty() || location.world == null || radius <= 0) return
            Bukkit.getPluginManager().callEvent(BlastEvent(location, radius, by))
        }
    }
}

/**
 * [blocks] were just removed as damage, through [com.sneakyutils.util.AlteredBlockManager.apply] with a cause that is or
 * implies `damage` and air in their place: everything of one tick with the same name, a tick later. [explosion]: the
 * cause was an explosion.
 */
class BlocksDamagedEvent(val name: String, val blocks: List<Block>, val explosion: Boolean) : Event() {
    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS

        internal fun heard(): Boolean = HANDLERS.registeredListeners.isNotEmpty()
    }
}

/**
 * Finds the server's explosions for [BlastEvent] and collects removed blocks for [BlocksDamagedEvent]. An explosion
 * always sends out the `explode` game event before it does anything; its explode event, if it has one, follows in the
 * same call and tells whether it was cancelled or only pushed things about (a wind burst).
 */
internal class Blasts(private val plugin: Plugin) : Listener {

    private class Pending(val at: Location, val by: Entity?)

    private data class Damage(val name: String, val explosion: Boolean)

    private val pending = ArrayList<Pending>()
    /** Fireworks bursting this moment: their game event is an explosion's too. */
    private val fireworks = ArrayList<Location>()
    private val damaged = LinkedHashMap<Damage, MutableList<Block>>()
    private var scheduled = false

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onFirework(e: FireworkExplodeEvent) {
        if (BlastEvent.getHandlerList().registeredListeners.isEmpty()) return
        fireworks += e.entity.location
        flushSoon()
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onGameEvent(e: GenericGameEvent) {
        if (e.event !== GameEvent.EXPLODE || e.isAsynchronous) return
        if (BlastEvent.getHandlerList().registeredListeners.isEmpty()) return
        val burst = fireworks.indexOfFirst { same(it, e.location) }
        if (burst >= 0) {
            fireworks.removeAt(burst)
            return
        }
        if (e.entity is AbstractWindCharge) return
        pending += Pending(middle(e.location), e.entity)
        flushSoon()
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onEntityExplode(e: EntityExplodeEvent) = settle(e.isCancelled, e.explosionResult) { it.by == e.entity }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onBlockExplode(e: BlockExplodeEvent) = settle(e.isCancelled, e.explosionResult) { it.by == null && it.at.block == e.block }

    private fun settle(cancelled: Boolean, result: ExplosionResult, its: (Pending) -> Boolean) {
        if (!cancelled && result != ExplosionResult.TRIGGER_BLOCK) return
        val i = pending.indexOfLast(its)
        if (i >= 0) pending.removeAt(i)
    }

    /** [block] was removed under [name]. */
    fun damaged(name: String, block: Block, explosion: Boolean) {
        if (!BlocksDamagedEvent.heard()) return
        damaged.getOrPut(Damage(name, explosion)) { ArrayList() } += block
        flushSoon()
    }

    private fun flushSoon() {
        if (scheduled || !plugin.isEnabled) return
        scheduled = true
        plugin.server.scheduler.runTask(plugin, Runnable { flush() })
    }

    private fun flush() {
        scheduled = false
        fireworks.clear()
        val blasts = pending.toList()
        pending.clear()
        val blocks = damaged.toList()
        damaged.clear()
        for (b in blasts) BlastEvent.fire(b.at, BlastEvent.SERVER_RADIUS, b.by)
        for ((d, list) in blocks) Bukkit.getPluginManager().callEvent(BlocksDamagedEvent(d.name, list, d.explosion))
    }

    /** The server only tells a game event's block (its corner), never the exact spot. */
    private fun same(a: Location, b: Location) =
        a.world == b.world && a.blockX == b.blockX && a.blockY == b.blockY && a.blockZ == b.blockZ

    private fun middle(l: Location) = Location(l.world, l.blockX + 0.5, l.blockY + 0.5, l.blockZ + 0.5)
}
