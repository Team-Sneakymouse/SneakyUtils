package com.sneakyutils.network

import com.sneakyutils.util.ServerUtil
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerKickEvent
import org.bukkit.event.player.PlayerRegisterChannelEvent
import org.bukkit.plugin.Plugin

/**
 * Turns every deliberate kick on the dev server into one off the network ([NetworkKick]). The kick itself always goes
 * on: the proxy has handled the request by the time the server's own disconnect reaches it, and if the request is
 * lost, the player still leaves this server the usual way.
 */
internal class NetworkKicks(
    private val plugin: Plugin,
    private val serverId: String? = ServerUtil.getServerId(),
    private val isStopping: () -> Boolean = { plugin.server.isStopping },
) : Listener {
    private var offered = false

    fun start() {
        if (!NetworkKick.appliesOn(serverId)) return
        plugin.server.messenger.registerOutgoingPluginChannel(plugin, NetworkKick.CHANNEL)
        plugin.server.pluginManager.registerEvents(this, plugin)
        NetworkKick.start(plugin)
    }

    fun shutdown() = NetworkKick.start(null)

    @EventHandler
    fun onChannel(event: PlayerRegisterChannelEvent) {
        if (offered || event.channel != NetworkKick.CHANNEL) return
        offered = true
        plugin.logger.info("The proxy takes kick requests: kicks on this server disconnect from the whole network.")
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onKick(event: PlayerKickEvent) {
        // A server going down hands its players to the fallback, and SneakyReconnect brings them back
        if (isStopping() || !NetworkKick.isDeliberate(event.cause)) return
        val name = event.player.name
        if (NetworkKick.ask(event.player, name, event.reason())) {
            plugin.logger.info("Asked the proxy to disconnect $name from the network (${event.cause}).")
        } else {
            plugin.logger.warning(
                "$name was only kicked from this server (${event.cause}): the proxy doesn't offer ${NetworkKick.CHANNEL}. " +
                    "Is bungee-plugin-message-channel on in velocity.toml?",
            )
        }
    }
}
