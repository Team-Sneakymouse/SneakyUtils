package com.sneakyutils.commands

import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import org.bukkit.command.CommandSender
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
    private val healing = Healing(plugin)
    private val all: List<ReplacedCommand> = listOf(HealCommand(healing))
    private val takeover = CommandTakeover(plugin, all.associateBy { it.name })

    fun register(registrar: Commands) {
        for (command in all) registrar.register(command.name, command.description, command)
    }

    fun start() {
        healing.start()
        takeover.start()
    }
}

/**
 * Whether [sender] has [ours], or one of the CMI nodes that gave them the command before ([cmi], all of them needed).
 * Ours set to false takes the command away whatever the CMI nodes say.
 */
internal fun mayUse(sender: CommandSender, ours: String, vararg cmi: String): Boolean =
    sender.hasPermission(ours) || (cmi.isNotEmpty() && !sender.isPermissionSet(ours) && cmi.all { sender.hasPermission(it) })
