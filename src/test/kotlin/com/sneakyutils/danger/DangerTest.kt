package com.sneakyutils.danger

import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito

class DangerTest {
    private class Fake(var on: Boolean) : Danger.Source {
        val refused = ArrayList<String>()
        override fun isOn(player: Player) = on
        override fun refuse(player: Player, action: String) { refused += action }
    }

    private fun player(bypass: Boolean = false): Player = Mockito.mock(Player::class.java).also {
        Mockito.`when`(it.hasPermission(Danger.BYPASS)).thenReturn(bypass)
    }

    @AfterEach
    fun reset() {
        Danger.source(null)
        Danger.clock = System::currentTimeMillis
    }

    @Test
    fun `without an owner nothing is gated and nobody is in danger mode`() {
        val p = player()
        assertFalse(Danger.isOn(p))
        assertTrue(Danger.allow(p, "shoot guns"))
    }

    @Test
    fun `a character out of danger mode is refused and told once per gap`() {
        val fake = Fake(false)
        Danger.source(fake)
        var now = 10_000L
        Danger.clock = { now }
        val p = player()
        assertFalse(Danger.allow(p, "shoot guns"))
        assertFalse(Danger.allow(p, "shoot guns"))
        assertEquals(listOf("shoot guns"), fake.refused)
        now += Danger.NOTICE_GAP_MS
        assertFalse(Danger.allow(p, "throw dynamite"))
        assertEquals(listOf("shoot guns", "throw dynamite"), fake.refused)
    }

    @Test
    fun `danger mode allows without a notice`() {
        val fake = Fake(true)
        Danger.source(fake)
        val p = player()
        assertTrue(Danger.isOn(p))
        assertTrue(Danger.allow(p, "shoot guns"))
        assertTrue(fake.refused.isEmpty())
    }

    @Test
    fun `the bypass node allows without danger mode and doesn't turn it on`() {
        val fake = Fake(false)
        Danger.source(fake)
        val p = player(bypass = true)
        assertTrue(Danger.allow(p, "shoot guns"))
        assertFalse(Danger.isOn(p))
        assertTrue(fake.refused.isEmpty())
    }

    @Test
    fun `an owner that throws reads as off`() {
        Danger.source(object : Danger.Source {
            override fun isOn(player: Player): Boolean = error("boom")
        })
        val p = player()
        assertFalse(Danger.isOn(p))
        assertFalse(Danger.allow(p, "shoot guns"))
    }
}
