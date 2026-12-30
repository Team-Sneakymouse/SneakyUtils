package com.sneakyutils.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class FarSharingTest {

    /** The parts of LodServerSupport 0.22.0's far player service this uses, by the same names. */
    @JvmRecord
    data class Prefs(
        val enabled: Boolean, val maxDistanceBlocks: Int, val minDistanceBlocks: Int,
        val shareSelf: Boolean, val shareDistanceBlocks: Int,
    )

    class Service {
        private val retainedPrefs = HashMap<UUID, Prefs>()
        fun onPrefs(id: UUID, prefs: Prefs) { retainedPrefs[id] = prefs }
        fun onDisconnect(id: UUID) { retainedPrefs.remove(id) }
        fun chosen(id: UUID): Prefs? = retainedPrefs[id]
        /** As LSS decides in mode "on": shared unless they said no. */
        fun shared(id: UUID) = retainedPrefs[id]?.shareSelf != false
    }

    class Changed { fun other() = Unit }

    private val id = UUID.randomUUID()
    private val lss = Service()
    private val warnings = mutableListOf<String>()
    private val far = FarSharing({ lss }, warnings::add)
    private val own = Prefs(true, 512, 16, true, 300)

    @Test
    fun `hidden while held, and their own choice comes back`() {
        lss.onPrefs(id, own)
        val hold = far.hide("A", id)
        assertEquals(own.copy(shareSelf = false), lss.chosen(id))
        hold.close()
        assertEquals(own, lss.chosen(id))
        assertTrue(far.isEmpty())
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun `only the last to let go gives the choice back`() {
        lss.onPrefs(id, own)
        val first = far.hide("A", id)
        val second = far.hide("A", id) // the next form of the same plugin, before the last one is off
        val other = far.hide("B", id)
        first.close()
        first.close()
        other.close()
        assertFalse(lss.shared(id))
        second.close()
        assertEquals(own, lss.chosen(id))
    }

    @Test
    fun `a plugin that stops lets go of its own only`() {
        lss.onPrefs(id, own)
        far.hide("A", id)
        val other = far.hide("B", id)
        far.release("A")
        assertFalse(lss.shared(id))
        other.close()
        assertEquals(own, lss.chosen(id))
    }

    @Test
    fun `a choice their client sends meanwhile waits for the end`() {
        val hold = far.hide("A", id)
        lss.onPrefs(id, own)
        far.keep()
        assertFalse(lss.shared(id))
        hold.close()
        assertEquals(own, lss.chosen(id))
    }

    @Test
    fun `someone without the mod is hidden too and leaves nothing behind`() {
        val hold = far.hide("A", id)
        assertFalse(lss.shared(id))
        hold.close()
        assertNull(lss.chosen(id))
    }

    @Test
    fun `leaving ends it, whoever hears of it first`() {
        lss.onPrefs(id, own)
        val hold = far.hide("A", id)
        lss.onDisconnect(id)
        far.forget(id)
        assertNull(lss.chosen(id))
        lss.onPrefs(id, own) // back again
        far.keep()
        hold.close()
        assertEquals(own, lss.chosen(id))
    }

    @Test
    fun `everybody's choice is back when this stops`() {
        lss.onPrefs(id, own)
        far.hide("A", id)
        far.hide("B", id)
        far.clear()
        assertEquals(own, lss.chosen(id))
    }

    @Test
    fun `without LSS nothing happens, and a changed LSS is told once`() {
        FarSharing({ null }, warnings::add).run { hide("A", id).close() }
        assertTrue(warnings.isEmpty())
        FarSharing({ Changed() }, warnings::add).run { hide("A", id); keep(); clear() }
        assertEquals(1, warnings.size)
    }
}
