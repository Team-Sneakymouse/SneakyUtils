package com.sneakyutils.util

import org.bukkit.event.server.PluginEnableEvent
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import java.util.logging.Handler
import java.util.logging.LogRecord

class PluginsTest {
    private lateinit var server: ServerMock
    private lateinit var owner: Plugin
    private var runs = 0

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        owner = MockBukkit.createMockPlugin("Owner")
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun count() = Plugins.whenEnabled(owner, "Shops") { runs++ }

    /** Loads a plugin and tells it as Paper does, whether or not MockBukkit does. */
    private fun enable(name: String): Plugin {
        val plugin = server.pluginManager.getPlugin(name) ?: MockBukkit.createMockPlugin(name)
        server.pluginManager.enablePlugin(plugin)
        server.pluginManager.callEvent(PluginEnableEvent(plugin))
        return plugin
    }

    @Test
    fun runsAtOnceWhenThePluginIsEnabled() {
        enable("Shops")
        count()
        assertEquals(1, runs)
    }

    @Test
    fun runsWhenThePluginEnablesLaterAndForNoOther() {
        count()
        enable("Other")
        assertEquals(0, runs)
        enable("Shops")
        assertEquals(1, runs)
    }

    @Test
    fun runsOnceEvenWhenThePluginIsEnabledAgain() {
        count()
        val shops = enable("Shops")
        server.pluginManager.disablePlugin(shops)
        enable("Shops")
        assertEquals(1, runs)
    }

    @Test
    fun aDisabledOwnerIsForgotten() {
        count()
        server.pluginManager.disablePlugin(owner)
        enable("Shops")
        assertEquals(0, runs)
    }

    @Test
    fun aFailingActionIsLoggedAndGoesNoFurther() {
        val logged = ArrayList<Throwable?>()
        owner.logger.addHandler(object : Handler() {
            override fun publish(record: LogRecord) { logged += record.thrown }
            override fun flush() = Unit
            override fun close() = Unit
        })
        Plugins.whenEnabled(owner, "Shops") { throw NoClassDefFoundError("com/shops/Shop") }
        enable("Shops")
        Plugins.whenEnabled(owner, "Shops") { error("broken") }

        assertEquals(2, logged.size)
        assertTrue(logged[0] is NoClassDefFoundError && logged[1] is IllegalStateException)
        assertTrue(owner.isEnabled)
    }
}
