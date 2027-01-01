package com.sneakyutils.slots

import com.sneakyutils.SneakyUtils
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import com.mojang.brigadier.tree.LiteralCommandNode
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.server.PluginDisableEvent
import org.bukkit.plugin.IllegalPluginAccessException
import org.bukkit.plugin.Plugin
import java.util.concurrent.CompletableFuture
import java.util.function.Predicate

/**
 * `/slot`: the window that sets the buttons of the slottable tool in hand, whichever plugin's it is ([SlotCommand.join]).
 * `/slot <button> <what>` sets one straight away: an action's id, `empty`, `default`, or a command with its slash.
 * `/slot passive <1-5> <passive|empty> [held|hotbar|inventory]` does it for a passive.
 *
 * Every plugin with tools registers it ([create]). They are all the same command, so it doesn't matter whose the server keeps.
 */
object SlotCommand {
    const val EMPTY = "empty"
    const val DEFAULT = "default"

    private class Tools(val owner: Plugin, val slots: Slots, val window: SlotWindow, val may: Predicate<Player>)

    private val sets = ArrayList<Tools>()

    /** From now on `/slot` knows the tools of [slots], for whoever [may]. It is one for each plugin: another one takes its place, and it goes when [owner] is disabled. */
    @JvmStatic
    fun join(owner: Plugin, slots: Slots, window: SlotWindow, may: Predicate<Player>) {
        window.may = may
        if (sets.none { it.owner === owner }) owner.server.pluginManager.registerEvents(Leaving(owner), owner)
        sets.removeAll { it.owner === owner || !it.owner.isEnabled }
        sets += Tools(owner, slots, window, may)
    }

    /** A plugin that stops takes its tools along. */
    private class Leaving(private val owner: Plugin) : Listener {
        @EventHandler
        fun onDisable(e: PluginDisableEvent) { if (e.plugin === owner) sets.removeAll { it.owner === owner } }
    }

    private fun mine(p: Player) = sets.filter { it.owner.isEnabled && it.may.test(p) }

    /** The plugin's tools [p] holds one of; of none, the first they may set. */
    private fun at(p: Player): Tools? = mine(p).let { all ->
        all.firstOrNull { it.slots.tool(p.inventory.itemInMainHand) != null } ?: all.firstOrNull { it.slots.tools.isNotEmpty() } ?: all.firstOrNull()
    }

    /** What they can type next. Paper may ask off the server thread, where nobody's hands may be looked at. */
    private fun suggest(who: CommandSender, b: SuggestionsBuilder, words: (Player) -> List<String>): CompletableFuture<Suggestions> {
        val p = who as? Player ?: return b.buildFuture()
        val said = CompletableFuture<Suggestions>()
        val look = Runnable {
            try {
                words(p).filter { it.startsWith(b.remainingLowerCase) }.forEach(b::suggest)
            } finally {
                said.complete(b.build())
            }
        }
        if (p.server.isPrimaryThread) look.run() else try {
            p.server.scheduler.runTask(SneakyUtils.instance, look)
        } catch (_: IllegalPluginAccessException) {
            return b.buildFuture()   // the server is stopping
        }
        return said
    }

    /** For the plugin's own `LifecycleEvents.COMMANDS` handler. */
    @JvmStatic
    fun create(): LiteralCommandNode<CommandSourceStack> =
        Commands.literal("slot")
            .requires { (it.sender as? Player)?.let { p -> mine(p).isNotEmpty() } == true }
            .executes { ctx -> tell(ctx.source, open(ctx.source.sender as Player)) }
            .then(Commands.literal("passive").then(
                Commands.argument("place", IntegerArgumentType.integer(1, Slots.PASSIVES)).then(
                    Commands.argument("what", StringArgumentType.word())
                        .suggests { ctx, b ->
                            suggest(ctx.source.sender, b) { p -> at(p)?.slots?.passives?.filter { it.may(p) }.orEmpty().map { it.id } + EMPTY }
                        }
                        .executes { ctx -> tell(ctx.source, passive(ctx.source.sender as Player, IntegerArgumentType.getInteger(ctx, "place"), StringArgumentType.getString(ctx, "what"), null)) }
                        .then(
                            Commands.argument("where", StringArgumentType.word())
                                .suggests { _, b -> Where.entries.map { it.id }.filter { it.startsWith(b.remainingLowerCase) }.forEach(b::suggest); b.buildFuture() }
                                .executes { ctx -> tell(ctx.source, passive(ctx.source.sender as Player, IntegerArgumentType.getInteger(ctx, "place"), StringArgumentType.getString(ctx, "what"), StringArgumentType.getString(ctx, "where"))) },
                        ),
                ),
            ))
            .then(
                Commands.argument("button", StringArgumentType.word())
                    .suggests { ctx, b -> suggest(ctx.source.sender, b) { p -> (at(p)?.slots?.buttons ?: SlotButton.entries).map { it.id } } }
                    .then(
                        Commands.argument("what", StringArgumentType.greedyString())
                            .suggests { ctx, b ->
                                suggest(ctx.source.sender, b) { p -> at(p)?.slots?.actions?.filter { it.may(p) }.orEmpty().map { it.id } + EMPTY + DEFAULT }
                            }
                            .executes { ctx -> tell(ctx.source, set(ctx.source.sender as Player, StringArgumentType.getString(ctx, "button"), StringArgumentType.getString(ctx, "what"))) },
                    ),
            )
            .build()

    private fun tell(source: CommandSourceStack, problem: String?): Int {
        problem?.let { source.sender.sendMessage(Component.text(it, NamedTextColor.RED)) }
        return if (problem == null) 1 else 0
    }

    /** Opens the window for what [p] holds. Null, or why not. */
    @JvmStatic
    fun open(p: Player): String? = (at(p) ?: return NOBODY).window.open(p)

    /** Null, or why not. */
    @JvmStatic
    fun set(p: Player, button: String, what: String): String? {
        val slots = (at(p) ?: return NOBODY).slots
        val tool = slots.held(p) ?: return slots.whyNot(p)
        val b = SlotButton.of(button)?.takeIf { it in slots.buttons } ?: return "The buttons are ${slots.buttons.joinToString { it.id }}."
        val to = when {
            what.startsWith("/") -> Binding.command(what) ?: return "That is no command."
            what.equals(EMPTY, ignoreCase = true) -> Binding.Empty
            what.equals(DEFAULT, ignoreCase = true) -> null
            else -> slots.action(what.lowercase())?.takeIf { it.may(p) }?.let { Binding.Action(it.id) } ?: return "Nothing is called $what. A command starts with /."
        }
        val item = p.inventory.itemInMainHand
        slots.bind(tool, item, b, to, p.uniqueId)
        p.inventory.setItemInMainHand(item)
        p.sendMessage("${b.label}: ${slots.words(slots.binding(tool, item, b))}")
        return null
    }

    /** Puts passive [what] in [place] (from 1), to work [where] the tool is; null, or why not. */
    @JvmStatic
    fun passive(p: Player, place: Int, what: String, where: String?): String? {
        if (place !in 1..Slots.PASSIVES) return "The places are 1 to ${Slots.PASSIVES}."
        val slots = (at(p) ?: return NOBODY).slots
        val tool = slots.held(p) ?: return slots.whyNot(p)
        val to = if (what.equals(EMPTY, ignoreCase = true)) null else {
            val passive = slots.passive(what.lowercase())?.takeIf { it.may(p) } ?: return "No passive is called $what."
            SetPassive(passive.id, if (where == null) passive.where else Where.of(where) ?: return "Where is one of ${Where.entries.joinToString { it.id }}.")
        }
        val item = p.inventory.itemInMainHand
        slots.setPassive(tool, item, place - 1, to)
        p.inventory.setItemInMainHand(item)
        p.sendMessage("Passive $place: " + if (to == null) "Empty" else "${slots.passiveName(to)}, ${to.where.label.lowercase()}")
        return null
    }

    private const val NOBODY = "There are no slottable tools for you."
}
