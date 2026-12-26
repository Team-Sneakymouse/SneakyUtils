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
 * Sources that plugins register, and listeners told soon after one changed: what [TrackedThings] and
 * [com.sneakyutils.boards.Boards] share. [what] names it in the log ("Tracked-things"). Everything but [changed] is
 * for the server thread. Registrations end with [TrackingRegistration.close] or when their owner disables.
 */
internal class SourceHub<S : Any>(private val plugin: Plugin, private val what: String) {
    private class Entry<T>(val owner: Plugin, val value: T, val list: MutableList<Entry<T>>) : TrackingRegistration {
        override fun close() {
            list.remove(this)
        }
    }

    private val sources = ArrayList<Entry<S>>()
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

    fun start() {
        running = true
        Bukkit.getPluginManager().registerEvents(disableListener, plugin)
    }

    fun shutdown() {
        running = false
        HandlerList.unregisterAll(disableListener)
        sources.clear()
        listeners.clear()
    }

    fun register(owner: Plugin, source: S): TrackingRegistration = Entry(owner, source, sources).also { sources += it }

    fun onChanged(owner: Plugin, listener: Runnable): TrackingRegistration =
        Entry(owner, listener, listeners).also { listeners += it }

    /** Any thread, never throws; several calls in one tick run the listeners once, on the next. */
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
                plugin.logger.log(Level.WARNING, "A $what listener of ${entry.owner.name} threw", e)
            }
        }
    }

    /** What [read] gets from every source, in the order they registered. One that throws is left out. */
    fun <T> collect(read: (S) -> Collection<T>): List<T> {
        val all = ArrayList<T>()
        for (entry in sources.toList()) {
            val name = "${entry.owner.name}/${entry.value.javaClass.name}"
            val items = try {
                read(entry.value)
            } catch (e: Exception) {
                if (failing.add(name)) plugin.logger.log(Level.WARNING, "$what source $name threw", e)
                continue
            }
            if (failing.remove(name)) plugin.logger.info("$what source $name works again")
            all += items
        }
        return all
    }
}

/** A registration with [TrackedThings] or [com.sneakyutils.boards.Boards]; [close] ends it. Closing twice does nothing. */
fun interface TrackingRegistration : AutoCloseable {
    override fun close()
}
