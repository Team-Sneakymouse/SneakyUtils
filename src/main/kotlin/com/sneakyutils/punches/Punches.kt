package com.sneakyutils.punches

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDamageEvent.DamageCause
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.Plugin
import java.util.UUID

/**
 * A player's first bare-handed punches at another player do nothing: no damage, no knockback ([PunchRules],
 * `docs/punches.md`). Only the swing itself counts: powers and weapons that damage in a player's name while their hand
 * is empty aren't punches.
 */
internal class Punches(
    private val plugin: Plugin,
    private val rules: PunchRules = PunchRules { System.nanoTime() / 1_000_000 },
    private val tick: () -> Int = Bukkit::getCurrentTick,
    private val isOnline: (Player) -> Boolean = { Bukkit.getPlayer(it.uniqueId) != null },
) : Listener {
    private class Swing(val puncher: UUID, val target: UUID, val tick: Int)

    private var swing: Swing? = null

    fun start() = plugin.server.pluginManager.registerEvents(this, plugin)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onSwing(event: PrePlayerAttackEntityEvent) {
        val target = event.attacked as? Player
        // NPCs are players too, but never online
        swing = if (target != null && event.player.inventory.itemInMainHand.isEmpty && isOnline(target)) {
            Swing(event.player.uniqueId, target.uniqueId, tick())
        } else {
            null
        }
    }

    /** Before everyone else, so that nothing that answers a hit answers a free punch. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onPunch(event: EntityDamageByEntityEvent) {
        val punch = swing ?: return
        if (event.cause != DamageCause.ENTITY_ATTACK) return
        if (event.damager.uniqueId != punch.puncher || event.entity.uniqueId != punch.target) return
        swing = null
        if (punch.tick == tick() && rules.isFree(punch.puncher, punch.target)) event.isCancelled = true
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) = rules.forget(event.player.uniqueId)
}
