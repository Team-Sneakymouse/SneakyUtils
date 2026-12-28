package com.sneakyutils.commands

import io.papermc.paper.event.server.ServerResourcesReloadedEvent
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.PluginIdentifiableCommand
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerCommandPreprocessEvent
import org.bukkit.event.server.ServerCommandEvent
import org.bukkit.event.server.ServerLoadEvent
import org.bukkit.event.server.TabCompleteEvent
import org.bukkit.plugin.Plugin

/**
 * Makes the plain label of each replaced command ours while CMI still has its alias for it switched on. CMI takes a
 * command in two places, so there are two answers:
 * - It rewrites what players (LOW) and the console (NORMAL) type into `/cmi <command>`. At LOWEST the line becomes
 *   `/sneakyutils:<command>`, which CMI has no alias for.
 * - It registers the label in the command map, where `Bukkit.dispatchCommand` and command blocks look, and Paper leaves
 *   a label with whoever had it first. [check] puts ours back once the server has started, after a CMI reload, and
 *   after Paper rebuilds its commands.
 *
 * `/cmi <command>` and `/cmi:<command>` stay CMI's.
 */
internal class CommandTakeover(private val plugin: Plugin, private val commands: Map<String, ReplacedCommand>) : Listener {
    private val namespace = plugin.pluginMeta.namespace()

    fun start() = plugin.server.pluginManager.registerEvents(this, plugin)

    @EventHandler
    fun onServerLoad(event: ServerLoadEvent) = checkSoon()

    /** `/minecraft:reload`: Paper builds its commands anew. */
    @EventHandler
    fun onResourcesReloaded(event: ServerResourcesReloadedEvent) = checkSoon()

    private fun checkSoon() {
        for (ticks in CHECKS) plugin.server.scheduler.runTaskLater(plugin, Runnable { check() }, ticks)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onPlayerCommand(event: PlayerCommandPreprocessEvent) {
        val line = event.message
        event.message = ours(line) ?: return watchForReload(line)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onServerCommand(event: ServerCommandEvent) {
        val line = event.command
        event.command = ours(line) ?: return watchForReload(line)
    }

    /** `/cmi reload` registers CMI's aliases again, some time after the command. */
    private fun watchForReload(line: String) {
        if (CMI_RELOAD.containsMatchIn(line)) checkSoon()
    }

    /** [line] with our namespace before a replaced command's label, or null if it's another command. */
    private fun ours(line: String): String? {
        val slash = if (line.startsWith("/")) "/" else ""
        val label = line.removePrefix("/").substringBefore(' ')
        val name = label.lowercase()
        if (name !in commands) return null
        return "$slash$namespace:$name${line.substring(slash.length + label.length)}"
    }

    /** MONITOR: CMI fills in its own suggestions at HIGHEST, and they name vanished players. */
    @EventHandler(priority = EventPriority.MONITOR)
    fun onTabComplete(event: TabCompleteEvent) {
        val words = event.buffer.removePrefix("/").split(' ')
        val command = commands[words[0].lowercase().removePrefix("$namespace:")] ?: return
        if (words.size < 2) return
        event.completions = if (command.canUse(event.sender)) command.complete(event.sender, words.drop(1)) else emptyList()
    }

    /** Puts our command back under every plain label that another plugin holds. */
    fun check() {
        val known = plugin.server.commandMap.knownCommands
        var changed = false
        for ((name, command) in commands) {
            if ((known[name] as? PluginIdentifiableCommand)?.plugin === plugin) continue
            known[name] = PlainCommand(plugin, command)
            changed = true
        }
        if (changed) plugin.server.onlinePlayers.forEach { it.updateCommands() }
    }

    private companion object {
        /** Ticks until each check: CMI may take a while to register its aliases. */
        val CHECKS = listOf(1L, 100L, 600L)
        val CMI_RELOAD = Regex("^/?(cmi:)?cmi +reload\\b", RegexOption.IGNORE_CASE)
    }

    /** [command] as the command map wants it, under its plain label. */
    private class PlainCommand(private val owner: Plugin, private val command: ReplacedCommand) :
        Command(command.name, command.description, "/${command.name}", emptyList()), PluginIdentifiableCommand {

        override fun getPlugin(): Plugin = owner

        override fun execute(sender: CommandSender, label: String, args: Array<out String>): Boolean {
            if (testPermission(sender)) command.run(sender, args.toList())
            return true
        }

        override fun tabComplete(sender: CommandSender, alias: String, args: Array<out String>): List<String> =
            if (command.canUse(sender)) command.complete(sender, args.toList()) else emptyList()

        override fun testPermissionSilent(target: CommandSender): Boolean = command.canUse(target)
    }
}
