package com.sneakyutils.tracking

import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.server.PluginDisableEvent
import org.bukkit.plugin.Plugin
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Level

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
class TrackedThings internal constructor(private val plugin: Plugin) {
    private class Entry<T>(val owner: Plugin, val value: T, val list: MutableList<Entry<T>>) : TrackingRegistration {
        override fun close() {
            list.remove(this)
        }
    }

    private val sources = ArrayList<Entry<TrackedThingSource>>()
    private val listeners = ArrayList<Entry<Runnable>>()
    private val pending = AtomicBoolean(false)
    @Volatile private var running = false

    /** Source classes that threw, so each is logged once (until it works again). */
    private val failing = HashSet<String>()

    private val disableListener = object : Listener {
        @EventHandler
        fun onDisable(event: PluginDisableEvent) {
            sources.removeIf { it.owner == event.plugin }
            listeners.removeIf { it.owner == event.plugin }
        }
    }

    internal fun start() {
        running = true
        Bukkit.getPluginManager().registerEvents(disableListener, plugin)
    }

    internal fun shutdown() {
        running = false
        HandlerList.unregisterAll(disableListener)
        sources.clear()
        listeners.clear()
    }

    /** Adds [owner]'s things to every [snapshot] until the registration is closed or [owner] disables. */
    fun register(owner: Plugin, source: TrackedThingSource): TrackingRegistration =
        Entry(owner, source, sources).also { sources += it }

    /**
     * Runs [listener] on the server thread soon after one of the things changed ([changed]); several changes in one
     * tick run it once.
     */
    fun onChanged(owner: Plugin, listener: Runnable): TrackingRegistration =
        Entry(owner, listener, listeners).also { listeners += it }

    /**
     * Something a source describes changed state (picked up, driven, parked, gone). Works on any thread and never
     * throws; the [onChanged] listeners run once on the next tick, however often this is called before it.
     * A thing that only moves needs no call: readers take a snapshot every second anyway.
     */
    fun changed() {
        if (!running || !pending.compareAndSet(false, true)) return
        try {
            Bukkit.getScheduler().runTask(plugin, Runnable { notifyListeners() })
        } catch (e: Exception) {
            pending.set(false) // disabling: nobody is left to tell
        }
    }

    private fun notifyListeners() {
        pending.set(false)
        for (entry in listeners.toList()) {
            try {
                entry.value.run()
            } catch (e: Exception) {
                plugin.logger.log(Level.WARNING, "A tracked-things listener of ${entry.owner.name} threw", e)
            }
        }
    }

    /**
     * Every registered source's things, sorted by category, kind and id. When two sources name the same `kind:id`,
     * the one registered first wins. A source that throws is left out of this snapshot (logged once until it works).
     */
    fun snapshot(): List<TrackedThing> {
        val byKey = LinkedHashMap<String, TrackedThing>()
        for (entry in sources.toList()) {
            val name = "${entry.owner.name}/${entry.value.javaClass.name}"
            val things = try {
                entry.value.things()
            } catch (e: Exception) {
                if (failing.add(name)) plugin.logger.log(Level.WARNING, "Tracked-things source $name threw", e)
                continue
            }
            if (failing.remove(name)) plugin.logger.info("Tracked-things source $name works again")
            for (thing in things) byKey.putIfAbsent(thing.key, thing)
        }
        return byKey.values.sortedWith(ORDER)
    }

    companion object {
        private val ORDER = compareBy<TrackedThing>({ it.category }, { it.kind }, { it.id })
    }
}

/** A registration with [TrackedThings]; [close] ends it. Closing twice does nothing. */
fun interface TrackingRegistration : AutoCloseable {
    override fun close()
}
