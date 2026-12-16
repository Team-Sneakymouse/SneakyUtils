package com.sneakyutils.secrets

import org.bukkit.event.Event
import org.bukkit.event.HandlerList
import java.time.Instant

/**
 * Fired on the main thread after every successful Infisical load, the first included, even when nothing changed.
 * Names only, never values: read them with `Secrets.get`.
 */
class SecretsLoadedEvent(changed: Set<String>, private val loadedAt: Instant) : Event() {
    private val changed: Set<String> = java.util.Set.copyOf(changed)

    /** Names added, removed or with a changed value since the previous good load; every name on the first load. */
    fun getChanged(): Set<String> = changed

    fun getLoadedAt(): Instant = loadedAt

    override fun getHandlers(): HandlerList = HANDLERS

    companion object {
        private val HANDLERS = HandlerList()

        @JvmStatic
        fun getHandlerList(): HandlerList = HANDLERS
    }
}
