package com.sneakyutils.util

import org.bukkit.Bukkit
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDismountEvent
import org.bukkit.event.entity.EntityMountEvent
import org.bukkit.event.player.PlayerHideEntityEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerShowEntityEvent
import org.bukkit.plugin.Plugin
import java.util.UUID

/**
 * Keeps whatever rides a player (display entities, nametags, chat bubbles, models; not other players) hidden from every
 * viewer who can't see that player. Without it, a vanished staff member's hat, backpack or nametag keeps floating where
 * they stand. Event-driven: Paper fires [PlayerHideEntityEvent] / [PlayerShowEntityEvent] when vanish plugins call
 * hidePlayer/showPlayer, and mounts/dismounts cover riders that come and go. No loop over players.
 *
 * Hides are plugin-scoped to SneakyUtils, so they never undo another plugin's hideEntity (or [PlayerConcealment]'s).
 */
internal class VanishRiders(private val plugin: Plugin) : Listener {

    /** Rider → the viewers this class hid it from. */
    private val hidden = HashMap<UUID, HashSet<UUID>>()

    fun start() {
        Bukkit.getPluginManager().registerEvents(this, plugin)
        for (owner in Bukkit.getOnlinePlayers()) for (viewer in Bukkit.getOnlinePlayers()) {
            if (viewer != owner && !viewer.canSee(owner)) hideFrom(owner, viewer)
        }
    }

    fun shutdown() {
        HandlerList.unregisterAll(this)
        for ((rider, viewers) in hidden) {
            val r = Bukkit.getEntity(rider) ?: continue
            for (v in viewers) Bukkit.getPlayer(v)?.showEntity(plugin, r)
        }
        hidden.clear()
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onHide(e: PlayerHideEntityEvent) {
        val owner = e.entity as? Player ?: return
        hideFrom(owner, e.player)
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onShow(e: PlayerShowEntityEvent) {
        val owner = e.entity as? Player ?: return
        showTo(owner, e.player)
    }

    /** Something new climbs onto a player (or onto something riding one): hide it from whoever can't see that player. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onMount(e: EntityMountEvent) {
        val rider = e.entity
        if (rider is Player) return
        val owner = rootPlayer(e.mount) ?: return
        Bukkit.getScheduler().runTask(plugin, Runnable {
            if (!rider.isValid || rootPlayer(rider) != owner) return@Runnable
            for (v in Bukkit.getOnlinePlayers()) if (v != owner && !v.canSee(owner)) hideOne(rider, v)
        })
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onDismount(e: EntityDismountEvent) {
        val rider = e.entity
        val viewers = hidden.remove(rider.uniqueId) ?: return
        for (v in viewers) Bukkit.getPlayer(v)?.showEntity(plugin, rider)
        val nested = ArrayList<Entity>()
        collect(rider, nested)
        for (n in nested) hidden.remove(n.uniqueId)?.forEach { Bukkit.getPlayer(it)?.showEntity(plugin, n) }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun onQuit(e: PlayerQuitEvent) {
        val id = e.player.uniqueId
        for (viewers in hidden.values) viewers.remove(id)
        val riders = ArrayList<Entity>()
        collect(e.player, riders)
        for (r in riders) hidden.remove(r.uniqueId)
        hidden.values.removeIf { it.isEmpty() }
    }

    private fun hideFrom(owner: Player, viewer: Player) {
        val riders = ArrayList<Entity>()
        collect(owner, riders)
        for (r in riders) hideOne(r, viewer)
    }

    private fun showTo(owner: Player, viewer: Player) {
        val riders = ArrayList<Entity>()
        collect(owner, riders)
        for (r in riders) {
            val set = hidden[r.uniqueId] ?: continue
            if (set.remove(viewer.uniqueId)) viewer.showEntity(plugin, r)
            if (set.isEmpty()) hidden.remove(r.uniqueId)
        }
    }

    private fun hideOne(rider: Entity, viewer: Player) {
        if (hidden.getOrPut(rider.uniqueId) { HashSet() }.add(viewer.uniqueId)) viewer.hideEntity(plugin, rider)
    }

    private fun collect(e: Entity, into: MutableList<Entity>) {
        for (r in e.passengers) {
            if (r is Player) continue
            into.add(r)
            collect(r, into)
        }
    }

    private fun rootPlayer(e: Entity): Player? {
        var cur: Entity? = e
        while (cur != null) {
            if (cur is Player) return cur
            cur = cur.vehicle
        }
        return null
    }
}
