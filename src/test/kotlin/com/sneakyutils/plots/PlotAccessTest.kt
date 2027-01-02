package com.sneakyutils.plots

import org.bukkit.Location
import org.bukkit.entity.Player
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito

class PlotAccessTest {
    private val onPlot = Location(null, 10.0, 64.0, 10.0)
    private val offPlot = Location(null, 500.0, 64.0, 500.0)
    private val member = player()
    private val stranger = player()

    private fun player(staff: Boolean = false): Player = Mockito.mock(Player::class.java).also {
        Mockito.`when`(it.hasPermission(STAFF)).thenReturn(staff)
        // the player stands on the plot: only where the thing stands may count
        Mockito.`when`(it.location).thenReturn(onPlot)
    }

    private fun plots() = PlotAccess.source { player, at -> player === member && at == onPlot }

    @AfterEach
    fun reset() = PlotAccess.source(null)

    @Test
    fun `whoever placed it picks it up anywhere`() {
        plots()
        assertTrue(PlotAccess.mayPickUp(stranger, onPlot, placedIt = true))
        assertTrue(PlotAccess.mayPickUp(stranger, offPlot, placedIt = true))
    }

    @Test
    fun `someone with access picks up what others placed on the plot, and only there`() {
        plots()
        assertTrue(PlotAccess.mayPickUp(member, onPlot, placedIt = false))
        assertFalse(PlotAccess.mayPickUp(member, offPlot, placedIt = false))
    }

    @Test
    fun `a stranger doesn't, not even standing on the plot`() {
        plots()
        assertFalse(PlotAccess.mayPickUp(stranger, onPlot, placedIt = false, staff = STAFF))
    }

    @Test
    fun `staff keep their permission`() {
        plots()
        assertTrue(PlotAccess.mayPickUp(player(staff = true), offPlot, placedIt = false, staff = STAFF))
        assertFalse(PlotAccess.mayPickUp(player(staff = true), offPlot, placedIt = false))
    }

    @Test
    fun `without SneakyPlots only the placer and staff do`() {
        assertFalse(PlotAccess.has(member, onPlot))
        assertFalse(PlotAccess.mayPickUp(member, onPlot, placedIt = false, staff = STAFF))
        assertTrue(PlotAccess.mayPickUp(member, onPlot, placedIt = true))
        assertTrue(PlotAccess.mayPickUp(player(staff = true), onPlot, placedIt = false, staff = STAFF))
    }

    @Test
    fun `a failing source answers no`() {
        var asked = 0
        PlotAccess.source { _, _ -> asked++; throw NoSuchMethodError("old jar") }
        assertFalse(PlotAccess.mayPickUp(member, onPlot, placedIt = false))
        assertTrue(PlotAccess.mayPickUp(member, onPlot, placedIt = true))
        assertEquals(1, asked)
    }

    private companion object {
        const val STAFF = "someplugin.admin"
    }
}
