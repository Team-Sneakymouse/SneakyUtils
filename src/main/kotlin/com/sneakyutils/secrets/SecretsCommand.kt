package com.sneakyutils.secrets

import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.tree.LiteralCommandNode
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import net.kyori.adventure.text.Component
import java.time.Instant

/** `/secrets` (status) and `/secrets refresh` (permission [PERMISSION], op by default). Shows names, never values. */
internal class SecretsCommand(private val running: () -> SecretService?) {

    fun create(): LiteralCommandNode<CommandSourceStack> =
        Commands.literal("secrets")
            .requires { it.sender.hasPermission(PERMISSION) }
            .executes { status(it) }
            .then(Commands.literal("refresh").executes { refresh(it) })
            .build()

    private fun status(context: CommandContext<CommandSourceStack>): Int {
        val sender = context.source.sender
        val service = running() ?: return notRunning(context)
        for (line in statusLines(service.status())) sender.sendMessage(Component.text(line))
        return 1
    }

    private fun refresh(context: CommandContext<CommandSourceStack>): Int {
        val sender = context.source.sender
        val service = running() ?: return notRunning(context)
        sender.sendMessage(Component.text("Loading secrets from Infisical..."))
        service.refresh { result -> sender.sendMessage(Component.text(describe(result))) }
        return 1
    }

    private fun notRunning(context: CommandContext<CommandSourceStack>): Int {
        context.source.sender.sendMessage(Component.text("SneakyUtils secrets are not running."))
        return 0
    }

    companion object {
        const val PERMISSION = "sneakyutils.command.secrets"

        fun describe(result: LoadResult): String = when (result) {
            is LoadResult.Success -> "Loaded ${result.count} secrets; changed: ${result.changed.sorted().ifEmpty { listOf("none") }.joinToString(", ")}"
            is LoadResult.Failure -> "Load failed: ${result.reason}"
            is LoadResult.NotLoaded -> "Nothing loaded: ${result.state.name.lowercase().replace('_', ' ')}"
        }

        fun statusLines(s: SecretsStatus): List<String> {
            val out = ArrayList<String>()
            val state = when (s.state) {
                SecretsState.PENDING -> "not loaded yet"
                SecretsState.CONFIGURED -> "configured"
                SecretsState.NOT_CONFIGURED -> "not configured (environment variables only)"
                SecretsState.MISCONFIGURED -> "misconfigured: several environment folders (${s.ambiguousDirs.joinToString(", ")})"
            }
            out += "Secrets: $state"
            s.environment?.let { out += "Environment: $it" }
            out += "Loaded: ${s.names.size}" + if (s.names.isEmpty()) "" else " (${s.names.joinToString(", ")})"
            out += "Last success: ${s.lastLoaded?.let(Instant::toString) ?: "never"}"
            if (s.lastAttemptFailed) out += "The last attempt failed; keeping the last good secrets."
            return out
        }
    }
}
