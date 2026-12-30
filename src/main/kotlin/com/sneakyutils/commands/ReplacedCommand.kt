package com.sneakyutils.commands

import com.sneakyutils.build.BuildMode
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin

/** A CMI command we replaced with our own (`docs/replaced-commands.md`). One class per command. */
internal interface ReplacedCommand : BasicCommand {
    /** What's typed after the slash, in lower case. */
    val name: String
    val description: String

    fun run(sender: CommandSender, args: List<String>)

    /** What to suggest for the last of [args] (the words after the label, the last one maybe empty). */
    fun complete(sender: CommandSender, args: List<String>): List<String>

    override fun execute(source: CommandSourceStack, args: Array<String>) = run(source.sender, args.toList())

    override fun suggest(source: CommandSourceStack, args: Array<String>): Collection<String> =
        complete(source.sender, args.toList())
}

/** Every CMI command we replaced. To replace another: write its class, add it to [all], and add it to the docs page. */
internal class ReplacedCommands(plugin: Plugin) {
    val healing = Healing(plugin)
    val buildMode = BuildMode(plugin)
    private val all: List<ReplacedCommand> = listOf(HealCommand(healing), GmcCommand(buildMode), GmsCommand(buildMode))
    private val takeover = CommandTakeover(plugin, all.associateBy { it.name })

    fun register(registrar: Commands) {
        for (command in all) registrar.register(command.name, command.description, command)
    }

    fun start() {
        healing.start()
        buildMode.start()
        takeover.start()
    }

    fun shutdown() = buildMode.shutdown()
}

/**
 * Whether [sender] has [ours], or one of the CMI nodes that gave them the command before ([cmi], all of them needed).
 * Ours set to false takes the command away whatever the CMI nodes say.
 */
internal fun mayUse(sender: CommandSender, ours: String, vararg cmi: String): Boolean =
    sender.hasPermission(ours) || (cmi.isNotEmpty() && !sender.isPermissionSet(ours) && cmi.all { sender.hasPermission(it) })

/** The online player called [name]; one [sender] can't see counts as not online. */
internal fun findPlayer(sender: CommandSender, name: String): Player? =
    sender.server.getPlayerExact(name)?.takeIf { visible(sender, it) }

/** The names to suggest for [typed]. */
internal fun playerNames(sender: CommandSender, typed: String): List<String> =
    sender.server.onlinePlayers.filter { visible(sender, it) && it.name.startsWith(typed, ignoreCase = true) }.map { it.name }.sorted()

private fun visible(sender: CommandSender, player: Player) = sender !is Player || sender == player || sender.canSee(player)

internal fun refuse(sender: CommandSender, why: String) = sender.sendMessage(Component.text(why, NamedTextColor.RED))
