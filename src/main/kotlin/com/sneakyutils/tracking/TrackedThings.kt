package com.sneakyutils.tracking

import org.bukkit.plugin.Plugin

/**
 * The things the admins follow on the Dashboard's map, from every plugin that has some. Plugins that own vehicles,
 * unique items or NPCs [register] a [TrackedThingSource] and call [changed] when one of their things changes state;
 * a reader (SneakyDashboardLink) takes a [snapshot] about once a second and whenever [onChanged] says so.
 *
 * Get it with `SneakyUtils.getTrackedThings()` (or `trackedThingsOrNull()`). Everything but [changed] is for the
 * server thread. Registrations end with [TrackingRegistration.close] or when their owner disables.
 *
 * Usage and rules: `docs/tracking.md`.
 */
class TrackedThings internal constructor(plugin: Plugin) {
    private val hub = SourceHub<TrackedThingSource>(plugin, "Tracked-things")

    internal fun start() = hub.start()

    internal fun shutdown() = hub.shutdown()

    /** Adds [owner]'s things to every [snapshot] until the registration is closed or [owner] disables. */
    fun register(owner: Plugin, source: TrackedThingSource): TrackingRegistration = hub.register(owner, source)

    /**
     * Runs [listener] on the server thread soon after one of the things changed ([changed]); several changes in one
     * tick run it once.
     */
    fun onChanged(owner: Plugin, listener: Runnable): TrackingRegistration = hub.onChanged(owner, listener)

    /**
     * Something a source describes changed state (picked up, driven, parked, gone). Works on any thread and never
     * throws; the [onChanged] listeners run once on the next tick, however often this is called before it.
     * A thing that only moves needs no call: readers take a snapshot every second anyway.
     */
    fun changed() = hub.changed()

    /**
     * Every registered source's things, sorted by category, kind and id. When two sources name the same `kind:id`,
     * the one registered first wins. A source that throws is left out of this snapshot (logged once until it works).
     */
    fun snapshot(): List<TrackedThing> {
        val byKey = LinkedHashMap<String, TrackedThing>()
        for (thing in hub.collect { it.things() }) byKey.putIfAbsent(thing.key, thing)
        return byKey.values.sortedWith(ORDER)
    }

    companion object {
        private val ORDER = compareBy<TrackedThing>({ it.category }, { it.kind }, { it.id })
    }
}
