package com.sneakyutils.network

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerKickEvent.Cause
import org.bukkit.plugin.Plugin
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * Takes a player off the whole network, not only off this server (Rob, 2026-12-30). The proxy treats a kick by a
 * server as a lost server and moves the player to the fallback, which is live; so on dev the proxy is asked to
 * disconnect them itself. Only the dev server does this; everywhere else [ask] does nothing and returns false.
 *
 * Kicks of players in the world need no call: [NetworkKicks] handles every deliberate one. [ask] is for a player who
 * is still connecting. See `docs/network-kick.md`.
 */
object NetworkKick {
    /** The channel the proxy offers to servers when its `bungee-plugin-message-channel` setting is on. */
    const val CHANNEL = "bungeecord:main"

    /** The one server that kicks off the network, by its `ServerUtil.getServerId()`. */
    const val DEV_SERVER = "dev-main"

    /** Kicks somebody meant. Time-outs, restarts and everything the server decides by itself keep the fallback. */
    private val DELIBERATE = setOf(Cause.KICK_COMMAND, Cause.BANNED, Cause.IP_BANNED, Cause.PLUGIN)

    @Volatile
    private var plugin: Plugin? = null

    internal fun start(plugin: Plugin?) {
        this.plugin = plugin
    }

    internal fun appliesOn(serverId: String?): Boolean = serverId == DEV_SERVER

    internal fun isDeliberate(cause: Cause): Boolean = cause in DELIBERATE

    /** The proxy's own request to disconnect [name] with [reason], colours and fonts kept. */
    internal fun message(name: String, reason: Component): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use {
            it.writeUTF("KickPlayerRaw")
            it.writeUTF(name)
            it.writeUTF(GsonComponentSerializer.gson().serialize(reason))
        }
        return bytes.toByteArray()
    }

    /**
     * Asks the proxy to disconnect the account called [name], over the connection of any player in the world. True
     * when the request was sent, which doesn't prove the proxy acted on it: always disconnect the player here too,
     * a moment later. False on every other server, when nobody is online to carry it, or when the proxy doesn't
     * offer the channel. Any thread.
     */
    @JvmStatic
    fun ask(name: String, reason: Component): Boolean = Bukkit.getOnlinePlayers().any { ask(it, name, reason) }

    /** The same over one connection, so it arrives before anything sent to [carrier] afterwards. */
    internal fun ask(carrier: Player, name: String, reason: Component): Boolean {
        val plugin = plugin ?: return false
        return try {
            // Paper drops a message on a channel the other side hasn't registered, without a word
            if (CHANNEL !in carrier.listeningPluginChannels) return false
            carrier.sendPluginMessage(plugin, CHANNEL, message(name, reason))
            true
        } catch (error: Exception) {
            plugin.logger.warning("Couldn't ask the proxy to disconnect $name: $error")
            false
        }
    }
}
