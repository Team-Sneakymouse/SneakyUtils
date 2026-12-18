package com.sneakyutils.danger

import org.bukkit.entity.Player
import java.util.WeakHashMap

/**
 * Danger Mode (Rob, 2026-12-17): a character's own switch that lets it do the dangerous things (shoot guns, throw
 * dynamite) and puts it at risk of dying for good. This is the one check every plugin calls; the switch itself, its
 * storage and its death rules belong to the plugin that registers the [Source] (SneakyHoldover, which keeps it as a
 * per-character SneakyVariables player setting).
 *
 * Putting something dangerous behind it is one line where the action starts:
 * ```kotlin
 * if (!Danger.allow(player, "shoot guns")) return
 * ```
 * Main thread. See `docs/danger.md`.
 */
object Danger {
    /**
     * Holding this does the gated things without Danger Mode. `default: false`, so operators don't have it; a
     * wildcard grant (`*`) does.
     */
    const val BYPASS = "sneakyutils.danger.bypass"

    /** How long a player isn't told again after a refusal (a held trigger asks every tick). */
    const val NOTICE_GAP_MS = 3_000L

    /** The plugin that owns Danger Mode. */
    interface Source {
        /** Whether the character [player] is playing now is in Danger Mode. */
        fun isOn(player: Player): Boolean

        /** Tells [player] that [action] ("shoot guns") needs Danger Mode. Called at most once per [NOTICE_GAP_MS]. */
        fun refuse(player: Player, action: String) {}
    }

    private var source: Source? = null
    private val told = WeakHashMap<Player, Long>()
    internal var clock: () -> Long = System::currentTimeMillis

    /** Registers the owner (on its enable); null on its disable. */
    @JvmStatic
    fun source(source: Source?) {
        this.source = source
        told.clear()
    }

    /** Whether the character [player] is playing is in Danger Mode. False while no plugin owns it. */
    @JvmStatic
    fun isOn(player: Player): Boolean = runCatching { source?.isOn(player) }.getOrNull() ?: false

    /**
     * Whether [player] may do a gated thing now: in Danger Mode, or holding [BYPASS]. While no plugin owns Danger
     * Mode everything is allowed, so a server without it plays as before.
     */
    @JvmStatic
    fun isAllowed(player: Player): Boolean = source == null || player.hasPermission(BYPASS) || isOn(player)

    /**
     * The gate: true when [player] may do [action]. Otherwise false, and the player is told through the owner's
     * notice (a SneakyHud popup, never chat or the action bar), at most once every [NOTICE_GAP_MS].
     * [action] finishes "You can only ... in Danger Mode": "shoot guns", "throw dynamite".
     */
    @JvmStatic
    fun allow(player: Player, action: String): Boolean {
        if (isAllowed(player)) return true
        val now = clock()
        val last = told[player]
        if (last == null || now - last >= NOTICE_GAP_MS) {
            told[player] = now
            runCatching { source?.refuse(player, action) }
        }
        return false
    }
}
