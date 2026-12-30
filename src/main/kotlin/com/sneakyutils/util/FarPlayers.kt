package com.sneakyutils.util

import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.server.PluginDisableEvent
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID

/**
 * Keeps players out of LodServerSupport's far players ([PlayerUtil.hideFromFarPlayers], `docs/far-players.md`). Clients with
 * that mod draw every player they weren't sent, however near, on a plain copy of whatever they ride. So a player whose real
 * body isn't sent, because a ModelEngine model stands in for it, got a second body. Main thread.
 */
internal class FarPlayers(private val plugin: Plugin) : Listener {

    private val sharing = FarSharing(::service, plugin.logger::warning)
    private var task: BukkitTask? = null

    fun start() = Bukkit.getPluginManager().registerEvents(this, plugin)

    fun shutdown() {
        task?.cancel()
        task = null
        sharing.clear()
        HandlerList.unregisterAll(this)
    }

    fun hide(owner: Plugin, player: Player): PlayerUtil.FarHold {
        val hold = sharing.hide(owner.name, player.uniqueId)
        // their client can send its choice at any time
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, Runnable { tick() }, 1L, 1L)
        return hold
    }

    private fun tick() {
        sharing.keep()
        if (!sharing.isEmpty()) return
        task?.cancel()
        task = null
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(e: PlayerQuitEvent) = sharing.forget(e.player.uniqueId)

    @EventHandler
    fun onDisable(e: PluginDisableEvent) = sharing.release(e.plugin.name)

    private fun service(): Any? {
        val lss = Bukkit.getPluginManager().getPlugin("LodServerSupport")?.takeIf { it.isEnabled } ?: return null
        val requests = lss.javaClass.getMethod("getRequestService").invoke(lss) ?: return null
        return requests.javaClass.getMethod("getFarPlayerService").invoke(requests)
    }
}

/**
 * LSS lets everybody turn off sharing their own position. That choice is held at "off" for as long as anyone holds the player
 * here, and their own choice comes back with the last one. Reflection, because LSS publishes no API; checked against LSS
 * 0.22.0. Nothing is saved, here or there: after a crash everybody's own choice counts.
 */
internal class FarSharing(private val service: () -> Any?, private val warn: (String) -> Unit) {

    private inner class Hold(val owner: String, val id: UUID) : PlayerUtil.FarHold {
        override fun close() = drop(this)
    }

    /** What is in LSS for them now, and what was there before (null: nothing). */
    private class Put(val off: Any, val own: Any?)

    private val holds = HashMap<UUID, MutableSet<Hold>>()
    private val puts = HashMap<UUID, Put>()
    private var broken = false

    fun isEmpty() = holds.isEmpty()

    fun hide(owner: String, id: UUID): PlayerUtil.FarHold {
        val hold = Hold(owner, id)
        holds.getOrPut(id) { LinkedHashSet() } += hold
        off(id)
        return hold
    }

    /** Puts "off" back wherever a client sent its own choice meanwhile. */
    fun keep() = holds.keys.forEach(::off)

    /** Everything [owner] holds is let go. */
    fun release(owner: String) = holds.values.flatten().filter { it.owner == owner }.forEach(::drop)

    /** They left. */
    fun forget(id: UUID) {
        if (holds.remove(id) != null) own(id)
    }

    fun clear() = holds.keys.toList().forEach(::forget)

    private fun drop(hold: Hold) {
        val left = holds[hold.id] ?: return
        if (left.remove(hold) && left.isEmpty()) forget(hold.id)
    }

    private fun off(id: UUID) = safely {
        val service = service() ?: return@safely
        val choices = choices(service)
        val now = choices[id]
        if (now != null && now === puts[id]?.off) return@safely
        val off = switchedOff(service, now)
        puts[id] = Put(off, now)
        choices[id] = off
    }

    private fun own(id: UUID) {
        val put = puts.remove(id) ?: return
        safely {
            val choices = choices(service() ?: return@safely)
            if (choices[id] !== put.off) return@safely // LSS forgot them, or they chose again
            if (put.own == null) choices.remove(id) else choices[id] = put.own
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun choices(service: Any): MutableMap<UUID, Any> =
        service.javaClass.getDeclaredField("retainedPrefs").apply { isAccessible = true }.get(service) as MutableMap<UUID, Any>

    /** [own] with sharing off; for someone without a choice, everything else at "no preference". */
    private fun switchedOff(service: Any, own: Any?): Any {
        val type = service.javaClass.methods.first { it.name == "onPrefs" }.parameterTypes[1]
        val parts = type.recordComponents
        check(parts.any { it.name == "shareSelf" }) { "no shareSelf in ${type.name}" }
        val values = parts.map { part ->
            when {
                part.name == "shareSelf" -> false
                own != null -> part.accessor.invoke(own)
                part.type == Boolean::class.javaPrimitiveType -> true
                else -> 0
            }
        }
        return type.getDeclaredConstructor(*parts.map { it.type }.toTypedArray()).newInstance(*values.toTypedArray())
    }

    private fun safely(work: () -> Unit) {
        if (broken) return
        try {
            work()
        } catch (e: Exception) {
            broken = true
            warn("LodServerSupport changed: players drawn as a model may show a second body to players with its mod ($e)")
        }
    }
}
