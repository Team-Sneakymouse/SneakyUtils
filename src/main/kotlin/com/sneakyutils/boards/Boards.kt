package com.sneakyutils.boards

import com.sneakyutils.tracking.SourceHub
import com.sneakyutils.tracking.TrackingRegistration
import org.bukkit.plugin.Plugin

/**
 * The score boards the admins watch on the Dashboard's Shows page while something is on: a fashion show, a contest, a
 * race. The plugin that runs it [register]s a [BoardSource] and calls [changed] when a score moves; SneakyDashboardLink
 * takes a [snapshot] about once a second and whenever [onChanged] says so.
 *
 * Get it with `SneakyUtils.getBoards()` (or `boardsOrNull()`). Everything but [changed] is for the server thread.
 * Registrations end with [TrackingRegistration.close] or when their owner disables.
 *
 * Boards go one way, from the game to the Dashboard. What an action button does comes back through the owning plugin's
 * own database function (`docs/boards.md`).
 */
class Boards internal constructor(plugin: Plugin) {
    private val hub = SourceHub<BoardSource>(plugin, "Boards")

    internal fun start() = hub.start()

    internal fun shutdown() = hub.shutdown()

    /** Adds [owner]'s boards to every [snapshot] until the registration is closed or [owner] disables. */
    fun register(owner: Plugin, source: BoardSource): TrackingRegistration = hub.register(owner, source)

    /** Runs [listener] on the server thread soon after a board changed; several changes in one tick run it once. */
    fun onChanged(owner: Plugin, listener: Runnable): TrackingRegistration = hub.onChanged(owner, listener)

    /** Something on a board changed. Works on any thread, never throws and is cheap to call often. */
    fun changed() = hub.changed()

    /**
     * Every board that is on now, sorted by kind and id. When two sources name the same `kind:id`, the one registered
     * first wins. A source that throws is left out of this snapshot (logged once until it works).
     */
    fun snapshot(): List<Board> {
        val byKey = LinkedHashMap<String, Board>()
        for (board in hub.collect { it.boards() }) byKey.putIfAbsent(board.key, board)
        return byKey.values.sortedWith(ORDER)
    }

    companion object {
        private val ORDER = compareBy<Board>({ it.kind }, { it.id })
    }
}
