package com.sneakyutils.network

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerKickEvent
import org.bukkit.event.player.PlayerKickEvent.Cause
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import java.io.DataInputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

class NetworkKickTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: Plugin
    private val sent = mutableListOf<ByteArray>()
    private val reason = Component.text("Bye", NamedTextColor.RED)

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin()
    }

    @AfterEach
    fun tearDown() {
        NetworkKick.start(null)
        MockBukkit.unmock()
    }

    /** A real mock player whose channels and plugin messages are ours. */
    private fun player(channels: Set<String> = setOf(NetworkKick.CHANNEL), broken: Boolean = false): Player {
        val real = server.addPlayer("Dvil")
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, args ->
            when (method.name) {
                "getListeningPluginChannels" -> channels
                "sendPluginMessage" -> {
                    if (broken) throw IllegalStateException("lost")
                    assertEquals(NetworkKick.CHANNEL, args[1])
                    sent += args[2] as ByteArray
                    null
                }
                else -> try {
                    method.invoke(real, *(args ?: emptyArray()))
                } catch (error: InvocationTargetException) {
                    throw error.targetException
                }
            }
        } as Player
    }

    private fun kick(player: Player, cause: Cause, serverId: String? = "dev-main", stopping: Boolean = false): PlayerKickEvent {
        val kicks = NetworkKicks(plugin, serverId) { stopping }
        kicks.start()
        val event = PlayerKickEvent(player, reason, Component.empty(), cause)
        kicks.onKick(event)
        return event
    }

    @Test
    fun `deliberate kicks ask the proxy and still kick`() {
        for (cause in listOf(Cause.KICK_COMMAND, Cause.BANNED, Cause.IP_BANNED, Cause.PLUGIN)) {
            sent.clear()
            assertFalse(kick(player(), cause).isCancelled)
            assertEquals(1, sent.size, cause.name)
        }
    }

    @Test
    fun `every other kick keeps the fallback`() {
        val player = player()
        (Cause.entries - setOf(Cause.KICK_COMMAND, Cause.BANNED, Cause.IP_BANNED, Cause.PLUGIN)).forEach { kick(player, it) }
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a stopping server keeps the fallback`() {
        kick(player(), Cause.PLUGIN, stopping = true)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `only the dev server does it`() {
        for (id in listOf("live", "dev-main-2", "staging", null)) {
            kick(player(), Cause.KICK_COMMAND, serverId = id)
        }
        assertTrue(sent.isEmpty())
        assertFalse(NetworkKick.appliesOn(null))
    }

    @Test
    fun `without the channel or with a failing connection the ordinary kick goes on`() {
        assertFalse(kick(player(channels = emptySet()), Cause.KICK_COMMAND).isCancelled)
        assertFalse(kick(player(broken = true), Cause.KICK_COMMAND).isCancelled)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `a reason too long for the message is not an error`() {
        NetworkKicks(plugin, "dev-main").start()
        assertFalse(NetworkKick.ask(player(), "Dvil", Component.text("x".repeat(70_000))))
    }

    @Test
    fun `the message is the proxy's own format`() {
        val input = DataInputStream(NetworkKick.message("Dvil", reason).inputStream())
        assertEquals("KickPlayerRaw", input.readUTF())
        assertEquals("Dvil", input.readUTF())
        assertEquals(reason, GsonComponentSerializer.gson().deserialize(input.readUTF()))
        assertEquals(0, input.available())
    }

    @Test
    fun `asking with nobody to carry it says so`() {
        NetworkKicks(plugin, "dev-main").start()
        assertFalse(NetworkKick.ask("Dvil", reason))
    }
}
