package com.sneakyutils.util

import org.bukkit.command.Command
import org.bukkit.command.CommandException
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.command.TabExecutor
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock

class ExecutorCommandTest {
    private lateinit var server: ServerMock
    private lateinit var owner: Plugin
    private lateinit var player: PlayerMock
    private val runs = ArrayList<String>()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        owner = MockBukkit.createMockPlugin("Shops")
        player = server.addPlayer("Alex")
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    /** Runs, and suggests [own] (null: leaves it to the server) when asked itself. */
    private inner class Handler(private val done: Boolean = true, private val own: List<String>? = null) : TabExecutor {
        override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
            runs += "$label ${args.joinToString(",")}"
            return done
        }

        override fun onTabComplete(sender: CommandSender, command: Command, label: String, args: Array<String>) = own
    }

    private fun register(
        executor: CommandExecutor, completer: TabCompleter? = null, permission: String? = null, usage: String = "",
    ) = ExecutorCommand.register(owner, "shop", listOf("store"), permission, "Shops", usage, executor, completer)

    private fun command(label: String = "shop") = server.commandMap.getCommand(label)!!

    @Test
    fun runsUnderEveryLabelAndTellsTheHandlerWhichOne() {
        register(Handler())
        for (label in listOf("shop", "store", "shops:shop", "shops:store")) command(label).execute(player, label, arrayOf("a"))
        assertEquals(listOf("shop a", "store a", "shops:shop a", "shops:store a"), runs)
    }

    @Test
    fun eitherPermissionIsEnough() {
        register(Handler(), permission = "shops.admin;shops.reload")
        command().execute(player, "shop", emptyArray())
        assertTrue(runs.isEmpty())
        player.addAttachment(owner, "shops.reload", true)
        command().execute(player, "shop", emptyArray())
        assertEquals(1, runs.size)
    }

    @Test
    fun usageIsShownWithTheLabelOnlyWhenTheHandlerReturnsFalse() {
        register(Handler(done = false), usage = "/<command> open\n/<command> close")
        command("store").execute(player, "store", emptyArray())
        assertEquals("/store open", player.nextMessage())
        assertEquals("/store close", player.nextMessage())
        assertNull(player.nextMessage())
    }

    @Test
    fun noUsageShowsNothing() {
        register(Handler(done = false))
        command().execute(player, "shop", emptyArray())
        assertNull(player.nextMessage())
    }

    /** Without either, Bukkit suggests player names; MockBukkit can't. */
    @Test
    fun asksTheCompleterThenTheExecutor() {
        fun suggested(executor: CommandExecutor, completer: TabCompleter?): List<String> {
            server.commandMap.knownCommands.clear()
            register(executor, completer)
            return command().tabComplete(player, "shop", arrayOf(""))
        }
        val executor = Handler(own = listOf("executor"))
        assertEquals(listOf("completer"), suggested(executor, Handler(own = listOf("completer"))))
        assertEquals(listOf("executor"), suggested(executor, Handler(own = null)))
        assertEquals(listOf("executor"), suggested(executor, null))
    }

    @Test
    fun theFirstToRegisterANameKeepsIt() {
        register(Handler())
        register({ _, _, _, _ -> error("the second one") })
        command().execute(player, "shop", emptyArray())
        assertEquals(1, runs.size)
    }

    @Test
    fun failuresNameThePlugin() {
        register({ _, _, _, _ -> error("broken") }, { _, _, _, _ -> error("broken") })
        for (use in listOf({ command().execute(player, "shop", emptyArray()) }, { command().tabComplete(player, "shop", arrayOf("")) })) {
            val thrown = assertThrows(CommandException::class.java) { use() }
            assertTrue("Shops" in thrown.message!! && thrown.cause is IllegalStateException)
        }
    }

    @Test
    fun aHandlerThatDoesNotExistYetIsRefusedAtOnce() {
        assertThrows(NullPointerException::class.java) { register(notYet()) }
    }

    /** What a Java caller passes when its field isn't set yet. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> notYet(): T = null as T
}
