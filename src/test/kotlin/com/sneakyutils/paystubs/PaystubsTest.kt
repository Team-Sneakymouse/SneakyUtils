package com.sneakyutils.paystubs

import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

class PaystubsTest {
    @TempDir
    lateinit var dir: Path
    private val file get() = dir.resolve("data/paystubs.txt")
    private val player = player()
    private var stubs = 0

    private fun player(): Player = Mockito.mock(Player::class.java).also {
        val id = UUID.randomUUID()
        Mockito.`when`(it.uniqueId).thenReturn(id)
    }

    private fun plugin(): Plugin = Mockito.mock(Plugin::class.java).also { Mockito.`when`(it.isEnabled).thenReturn(true) }

    private fun at(time: String) {
        Paystubs.clock = Clock.fixed(Instant.parse(time), ZoneId.of("UTC"))
    }

    private fun handOut(p: Player = player, job: String = "surfing") = Paystubs.handOut(p, job) { stubs++; true }

    @BeforeEach
    fun open() {
        // PlayerUtil asks for the server's plugins; without SneakyCharacterManager the account stands in
        org.mockbukkit.mockbukkit.MockBukkit.mock()
        at("2026-12-27T12:00:00Z")
        Paystubs.open(file) { error(it) }
    }

    @AfterEach
    fun close() {
        Paystubs.close()
        Paystubs.clock = Clock.systemDefaultZone()
        org.mockbukkit.mockbukkit.MockBukkit.unmock()
    }

    @Test
    fun `one a day for each job and account, and the next at midnight`() {
        assertTrue(handOut())
        assertFalse(handOut())
        assertTrue(handOut(job = "casino"))
        assertTrue(handOut(player()))
        at("2026-12-27T23:59:59Z")
        assertFalse(handOut())
        at("2026-12-28T00:00:00Z")
        assertTrue(handOut())
        assertEquals(4, stubs)
    }

    @Test
    fun `a stub that couldn't be handed over doesn't count`() {
        assertFalse(Paystubs.handOut(player, "surfing") { false })
        assertTrue(handOut())
    }

    @Test
    fun `the day and what waits are kept over a restart`() {
        handOut()
        handOut()
        Paystubs.open(file) { error(it) }
        assertFalse(handOut())
        at("2026-12-28T06:00:00Z")
        var offered = 0
        Paystubs.due(plugin(), "surfing") { offered++; handOut(it) }
        Paystubs.offer(player)
        Paystubs.offer(player)
        assertEquals(1, offered)
        assertEquals(2, stubs)
        assertFalse(Files.readString(file).contains("owed"))
    }

    @Test
    fun `nobody is offered a stub before the next day or without having been refused`() {
        var offered = 0
        Paystubs.due(plugin(), "surfing") { offered++ }
        Paystubs.offer(player)
        handOut()
        handOut()
        Paystubs.offer(player)
        assertEquals(0, offered)
        at("2026-12-28T00:00:01Z")
        Paystubs.offer(player())
        assertEquals(0, offered)
        Paystubs.offer(player)
        assertEquals(1, offered)
    }

    @Test
    fun `a refusal starts one midnight task, which hands the stub out`() {
        val server = org.mockbukkit.mockbukkit.MockBukkit.getMock()!!
        val owner = org.mockbukkit.mockbukkit.MockBukkit.createMockPlugin("Owner")
        val days = PaystubDays(owner)
        days.start()
        val p = server.addPlayer()
        Paystubs.due(owner, "surfing") { handOut(it) }
        at("2026-12-27T23:59:50Z")
        handOut(p)
        assertEquals(0, server.scheduler.pendingTasks.size)
        handOut(p)
        handOut(p, "casino")
        handOut(p, "casino")
        assertEquals(1, server.scheduler.pendingTasks.size)
        at("2026-12-28T00:00:01Z")
        server.scheduler.performTicks(300)
        assertEquals(3, stubs)
        assertEquals(1, server.scheduler.pendingTasks.size, "nobody hands the casino's out here, so it still waits")
        days.shutdown()
        assertEquals(0, server.scheduler.pendingTasks.size)
    }

    @Test
    fun `many handed out together are written once, also when one fails`() {
        var early = true
        runCatching {
            Paystubs.savingOnce {
                handOut()
                handOut(player())
                early = Files.exists(file)
                error("a handler broke")
            }
        }
        assertFalse(early, "nothing is written before the end")
        assertEquals(2, Files.readAllLines(file).size)
        handOut(player())
        assertEquals(3, Files.readAllLines(file).size, "written at once again")
    }

    @Test
    fun `broken lines are skipped`() {
        Files.writeString(file.also { Files.createDirectories(it.parent) }, "given nobody surfing 2026-12-27\nnonsense\ngiven ${player.uniqueId} surfing 2026-12-27\n")
        Paystubs.open(file) { error(it) }
        assertFalse(handOut())
        assertTrue(handOut(player()))
    }

    @Test
    fun `daily limits count from the same midnight`() {
        Paystubs.clock = Clock.fixed(Instant.parse("2026-12-28T03:00:00Z"), ZoneId.of("America/New_York"))
        assertEquals("2026-12-27", Paystubs.today().toString())
        assertEquals(Instant.parse("2026-12-27T05:00:00Z"), Paystubs.dayStart())
        assertEquals(Duration.ofHours(2), Paystubs.untilTomorrow())
    }
}
