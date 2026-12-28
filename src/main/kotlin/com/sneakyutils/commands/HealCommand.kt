package com.sneakyutils.commands

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/heal` and `/heal <player>`: [Healing.heal], and nothing to see or hear for anyone when it works. */
internal class HealCommand(private val healing: Healing) : ReplacedCommand {
    override val name = "heal"
    override val description = "Heal yourself or someone else"

    override fun canUse(sender: CommandSender): Boolean = maySelf(sender) || mayOthers(sender)

    override fun run(sender: CommandSender, args: List<String>) {
        // CMI's flags (-s, -nofeed, ...) are still typed out of habit
        val words = args.filterNot { it.startsWith("-") }
        if (words.size > 1 || (words.isEmpty() && sender !is Player)) return refuse(sender, "Use /heal <player>.")
        val target = if (words.isEmpty()) sender as Player else find(sender, words[0])
        when {
            target == null -> refuse(sender, "No player called ${words[0]} is online.")
            target == sender && !maySelf(sender) -> refuse(sender, "You can't heal yourself.")
            target != sender && !mayOthers(sender) -> refuse(sender, "You can't heal other players.")
            else -> healing.heal(target, protect = true)
        }
    }

    override fun complete(sender: CommandSender, args: List<String>): List<String> {
        if (args.size > 1 || !mayOthers(sender)) return emptyList()
        val typed = args.firstOrNull().orEmpty()
        return sender.server.onlinePlayers.filter { visible(sender, it) && it.name.startsWith(typed, ignoreCase = true) }
            .map { it.name }.sorted()
    }

    /** The online player called [name]; one [sender] can't see counts as not online. */
    private fun find(sender: CommandSender, name: String): Player? =
        sender.server.getPlayerExact(name)?.takeIf { visible(sender, it) }

    private fun visible(sender: CommandSender, player: Player) = sender !is Player || sender == player || sender.canSee(player)

    private fun maySelf(sender: CommandSender) = mayUse(sender, SELF, CMI_SELF)

    private fun mayOthers(sender: CommandSender) = mayUse(sender, OTHERS, CMI_SELF, CMI_OTHERS)

    private fun refuse(sender: CommandSender, why: String) = sender.sendMessage(Component.text(why, NamedTextColor.RED))

    companion object {
        const val SELF = "sneakyutils.command.heal"
        const val OTHERS = "sneakyutils.command.heal.others"
        const val CMI_SELF = "cmi.command.heal"
        const val CMI_OTHERS = "cmi.command.heal.others"
    }
}
