package com.sneakyutils.plots

import org.bukkit.Location
import org.bukkit.entity.Player
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Who may tidy up on a plot (Rob, 2027-01-01): everyone with access to a plot, its owner and its members, may pick up
 * what was put down there, whoever put it there. Plugins with placeable things call this next to their own "is this
 * theirs", and then still ask SneakyPlots' break rule (`SneakyPlotsApi.attempt`), which this doesn't:
 * ```kotlin
 * if (!PlotAccess.mayPickUp(player, thing.location, placedIt = thing.owner == character, staff = "myplugin.admin")) return
 * if (!mayRemove(player, thingId, thing.location)) return // SneakyPlots' break rule, see docs/plot-access.md
 * ```
 * Who has access is SneakyPlots' answer, given through the [Source] it registers; without it nobody has access to
 * anything and only the one who placed a thing (and staff) picks it up, as before. Not for things that hold money,
 * earn for their owner or belong to one character. Main thread. See `docs/plot-access.md`.
 */
object PlotAccess {
    /** The plugin that keeps the plots (SneakyPlots). */
    fun interface Source {
        /** Whether [player] owns the plot at [at] (the account) or the character they are playing is a member. False off plots. */
        fun hasAccess(player: Player, at: Location): Boolean
    }

    private var source: Source? = null

    /** Registers the plots' owner (on its enable); null on its disable. */
    @JvmStatic
    fun source(source: Source?) {
        this.source = source
    }

    /** Whether [player] has access to the plot at [at], where the thing stands (not the player). False off plots. */
    @JvmStatic
    fun has(player: Player, at: Location): Boolean {
        val source = source ?: return false
        return try {
            source.hasAccess(player, at)
        } catch (e: Exception) {
            failed(e)
        } catch (e: LinkageError) {
            failed(e)
        }
    }

    /**
     * Whether [player] may pick up a thing standing at [at]: they put it there ([placedIt], by the plugin's own
     * rule), they hold the plugin's [staff] permission (null: it has none), or they have access to the plot it's on.
     */
    @JvmStatic
    @JvmOverloads
    fun mayPickUp(player: Player, at: Location, placedIt: Boolean, staff: String? = null): Boolean =
        placedIt || (staff != null && player.hasPermission(staff)) || has(player, at)

    private fun failed(e: Throwable): Boolean {
        Logger.getLogger("SneakyUtils").log(Level.SEVERE, "Plot access couldn't be checked; answering no", e)
        return false
    }
}
