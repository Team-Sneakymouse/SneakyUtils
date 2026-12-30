package com.sneakyutils.commands

import com.sneakyutils.build.BuildMode
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.GameMode
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/gmc [player]`: Build Mode on, and off again. Nobody ends up in creative (`docs/build-mode.md`). */
internal class GmcCommand(private val mode: BuildMode) : ModeCommand(mode, "gmc", "creative", BuildMode.GMC, BuildMode.GMC_OTHERS) {
    override val description = "Build Mode: fly, break at once, and a menu with blocks"

    override fun change(target: Player): String? = when {
        mode.isOn(target) -> {
            mode.end(target)
            "Build Mode is off"
        }
        mode.begin(target) -> "Build Mode is on"
        else -> null
    }
}

/** `/gms [player]`: out of Build Mode, and back to survival from every other game mode. */
internal class GmsCommand(private val mode: BuildMode) : ModeCommand(mode, "gms", "survival", BuildMode.GMS, BuildMode.GMS_OTHERS) {
    override val description = "Leave Build Mode, or go back to survival"

    override fun change(target: Player): String? {
        val building = mode.isOn(target)
        mode.end(target)
        if (target.gameMode != GameMode.SURVIVAL) target.gameMode = GameMode.SURVIVAL
        return when {
            target.gameMode != GameMode.SURVIVAL -> null // somebody forbade it
            building -> "Build Mode is off"
            else -> "Survival"
        }
    }
}

internal sealed class ModeCommand(
    private val mode: BuildMode,
    final override val name: String,
    cmiMode: String,
    private val self: String,
    private val others: String,
) : ReplacedCommand {
    private val cmiSelf = arrayOf(CMI, "$CMI.$cmiMode")
    private val cmiOthers = arrayOf(CMI, "$CMI.$cmiMode", "$CMI.others")

    /** Changes [target] and answers what it is now, or null if that can't be done. */
    protected abstract fun change(target: Player): String?

    override fun canUse(sender: CommandSender): Boolean = maySelf(sender) || mayOthers(sender)

    override fun run(sender: CommandSender, args: List<String>) {
        // CMI's flags (-s) are still typed out of habit
        val words = args.filterNot { it.startsWith("-") }
        if (words.size > 1 || (words.isEmpty() && sender !is Player)) return refuse(sender, "Use /$name <player>.")
        val target = if (words.isEmpty()) sender as Player else findPlayer(sender, words[0])
        when {
            target == null -> return refuse(sender, "No player called ${words[0]} is online.")
            target == sender && !maySelf(sender) -> return refuse(sender, "You can't use /$name.")
            target != sender && !mayOthers(sender) -> return refuse(sender, "You can't use /$name on other players.")
        }
        val now = change(target) ?: return refuse(sender, "That doesn't work right now.")
        // the menu that opens says it for yourself
        if (target != sender) sender.sendMessage(Component.text("$now for ${target.name}.", NamedTextColor.GRAY))
        else if (!mode.isOn(target)) sender.sendMessage(Component.text("$now.", NamedTextColor.GRAY))
    }

    override fun complete(sender: CommandSender, args: List<String>): List<String> =
        if (args.size > 1 || !mayOthers(sender)) emptyList() else playerNames(sender, args.firstOrNull().orEmpty())

    /** Whoever is in Build Mode may always leave it. */
    private fun maySelf(sender: CommandSender) = mayUse(sender, self, *cmiSelf) || (sender is Player && mode.isOn(sender))

    private fun mayOthers(sender: CommandSender) = mayUse(sender, others, *cmiOthers)

    private companion object {
        const val CMI = "cmi.command.gm"
    }
}
