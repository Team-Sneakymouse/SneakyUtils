package com.sneakyutils.paystubs

import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.server.PluginEnableEvent
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask

/**
 * When [Paystubs] offers the paystubs that waited: at midnight, and a moment after a join or character load. Nothing is
 * scheduled while nobody waits for one.
 */
internal class PaystubDays(private val plugin: Plugin) : Listener {
    private var task: BukkitTask? = null

    fun start() {
        Paystubs.open(plugin.dataFolder.toPath().resolve("paystubs.txt")) { plugin.logger.warning(it) }
        plugin.server.pluginManager.registerEvents(this, plugin)
        plugin.server.pluginManager.getPlugin(SCM)?.takeIf { it.isEnabled }?.let(::hook)
        Paystubs.waits = ::midnight
        midnight()
    }

    fun shutdown() {
        task?.cancel()
        task = null
        Paystubs.close()
    }

    /** One task for the next midnight, while somebody waits for it. */
    private fun midnight() {
        if (task != null || !Paystubs.anyWaiting()) return
        val ticks = Paystubs.untilTomorrow().toMillis() / 50 + 20
        task = plugin.server.scheduler.runTaskLater(plugin, Runnable {
            task = null
            // slow ticks only make it late; a clock set back makes it early, and then nothing is ready yet
            Paystubs.savingOnce { plugin.server.onlinePlayers.toList().forEach(Paystubs::offer) }
            midnight()
        }, ticks)
    }

    private fun soon(player: Player) {
        if (!Paystubs.anyWaiting()) return
        // after the plugins' own looks at a join or load, when the economy has read the character's accounts
        plugin.server.scheduler.runTaskLater(plugin, Runnable { if (player.isOnline) Paystubs.offer(player) }, LOADED_TICKS)
    }

    @EventHandler
    fun onJoin(e: PlayerJoinEvent) = soon(e.player)

    @EventHandler
    fun onEnable(e: PluginEnableEvent) {
        if (e.plugin.name == SCM) hook(e.plugin)
    }

    private fun hook(scm: Plugin) {
        try {
            val type = Class.forName(LOADED, false, scm.javaClass.classLoader).asSubclass(Event::class.java)
            plugin.server.pluginManager.registerEvent(type, this, EventPriority.MONITOR, { _, e ->
                if (type.isInstance(e)) (e as? PlayerEvent)?.player?.let(::soon)
            }, plugin)
        } catch (e: ReflectiveOperationException) {
            plugin.logger.warning("No $LOADED: paystubs that waited come at a join or at midnight.")
        } catch (e: LinkageError) {
            plugin.logger.warning("No $LOADED: paystubs that waited come at a join or at midnight.")
        }
    }

    private companion object {
        const val SCM = "SneakyCharacterManager"
        const val LOADED = "net.sneakycharactermanager.paper.handlers.character.CharacterLoadedEvent"
        const val LOADED_TICKS = 80L
    }
}
