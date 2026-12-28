package com.sneakyutils.util

import org.bukkit.Bukkit
import org.bukkit.event.EventHandler
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.server.PluginEnableEvent
import org.bukkit.plugin.Plugin
import java.util.logging.Level

/** Working with plugins that load in no particular order (`load: OMIT` in `paper-plugin.yml`). */
object Plugins {

    /**
     * Runs [action] once the plugin [pluginName] is enabled: now if it is already, else right after it enables. Without
     * that plugin on the server it never runs. Call it from [owner]'s `onEnable` or later, on the server thread; it is
     * forgotten when [owner] is disabled.
     *
     * It runs at most once per call, also when the other plugin is disabled and enabled again: Paper closes a plugin's
     * jar on disable, and what [action] registered the first time would be there twice. That takes a server restart.
     * So code that calls the other plugin later still checks that it is enabled.
     *
     * An [action] that throws, also because a class of the other plugin is missing, is logged and doesn't stop [owner].
     */
    @JvmStatic
    fun whenEnabled(owner: Plugin, pluginName: String, action: Runnable) {
        val plugins = Bukkit.getPluginManager()
        if (plugins.isPluginEnabled(pluginName)) return run(owner, pluginName, action)
        plugins.registerEvents(object : Listener {
            @EventHandler
            fun onEnable(event: PluginEnableEvent) {
                // Looked up rather than compared by name, so a name the plugin only `provides` works too.
                if (event.plugin !== plugins.getPlugin(pluginName)) return
                HandlerList.unregisterAll(this)
                run(owner, pluginName, action)
            }
        }, owner)
    }

    private fun run(owner: Plugin, pluginName: String, action: Runnable) {
        try {
            action.run()
        } catch (e: Exception) {
            owner.logger.log(Level.SEVERE, "Could not set up what ${owner.name} does with $pluginName", e)
        } catch (e: LinkageError) {
            owner.logger.log(Level.SEVERE, "Could not set up what ${owner.name} does with $pluginName", e)
        }
    }
}
