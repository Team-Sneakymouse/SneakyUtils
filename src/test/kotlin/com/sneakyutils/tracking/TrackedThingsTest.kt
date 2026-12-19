package com.sneakyutils.tracking

import com.sneakyutils.SneakyUtils
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.bukkit.Location
import org.bukkit.plugin.Plugin
import java.util.UUID

class TrackedThingsTest {
    private lateinit var server: ServerMock
    private lateinit var owner: Plugin
    private lateinit var tracked: TrackedThings

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        MockBukkit.load(SneakyUtils::class.java)
        owner = MockBukkit.createMockPlugin("Vehicles")
        tracked = SneakyUtils.getTrackedThings()
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun thing(category: String, kind: String, id: String, label: String = id) =
        TrackedThing.builder(category, kind, id).label(label).build()

    @Test
    fun aSnapshotHasEverySourcesThingsSortedAndTheFirstOfEachKey() {
        tracked.register(owner) { listOf(thing("vehicle", "vehicle", "b"), thing("legendary", "orb", "3", "first")) }
        tracked.register(MockBukkit.createMockPlugin("Other")) {
            listOf(thing("legendary", "orb", "3", "second"), thing("npc", "npc", "7"))
        }

        val keys = tracked.snapshot().map { it.key to it.label }

        assertEquals(listOf("orb:3" to "first", "npc:7" to "7", "vehicle:b" to "b"), keys)
    }

    @Test
    fun aSourceThatThrowsIsLeftOutAndTheOthersStay() {
        tracked.register(owner) { error("broken") }
        tracked.register(MockBukkit.createMockPlugin("Other")) { listOf(thing("npc", "npc", "1")) }

        assertEquals(listOf("npc:1"), tracked.snapshot().map { it.key })
    }

    @Test
    fun closingOrDisablingTheOwnerEndsARegistration() {
        val other = MockBukkit.createMockPlugin("Other")
        val registration = tracked.register(owner) { listOf(thing("npc", "npc", "1")) }
        tracked.register(other) { listOf(thing("npc", "npc", "2")) }

        registration.close()
        registration.close()
        assertEquals(listOf("npc:2"), tracked.snapshot().map { it.key })

        server.pluginManager.disablePlugin(other)
        assertEquals(emptyList<String>(), tracked.snapshot().map { it.key })
    }

    @Test
    fun changesInOneTickRunTheListenersOnceOnTheNextTick() {
        var runs = 0
        tracked.onChanged(owner) { runs++ }

        tracked.changed()
        tracked.changed()
        tracked.changed()
        assertEquals(0, runs)

        server.scheduler.performOneTick()
        assertEquals(1, runs)

        tracked.changed()
        server.scheduler.performOneTick()
        assertEquals(2, runs)
    }

    @Test
    fun theBuilderChecksTheRules() {
        assertThrows(IllegalArgumentException::class.java) { TrackedThing.builder("Vehicle", "vehicle", "1").build() }
        assertThrows(IllegalArgumentException::class.java) { TrackedThing.builder("vehicle", "vehicle", "a b").build() }
        assertThrows(IllegalArgumentException::class.java) {
            TrackedThing.builder("vehicle", "vehicle", "1").state("Driven").build()
        }
        assertThrows(IllegalArgumentException::class.java) {
            TrackedThing.builder("vehicle", "vehicle", "1").label(" ").build()
        }

        val world = server.addSimpleWorld("world")
        val holder = UUID.randomUUID()
        val built = TrackedThing.builder("vehicle", "vehicle", "1").state("driven").holder(holder)
            .attachedTo("vehicle", "2").place(Location(world, 1.0, 2.0, 3.0)).build()
        assertEquals("1", built.label)
        assertEquals("vehicle:2", built.attachedTo)
        assertEquals(TrackedPlace("world", 1.0, 2.0, 3.0), built.place)
        assertNull(TrackedPlace.of(Location(null, 0.0, 0.0, 0.0)))
        assertNull(built.skin)
    }

    @Test
    fun aSkinIsATextureHash() {
        assertThrows(IllegalArgumentException::class.java) {
            TrackedThing.builder("npc", "sleeper", "1").skin("http://textures.minecraft.net/texture/ab12").build()
        }
        assertEquals("ab12", TrackedThing.builder("npc", "sleeper", "1").skin("ab12").build().skin)
        val character = UUID.randomUUID()
        assertEquals(character, TrackedThing.builder("npc", "sleeper", "1").character(character).build().character)
    }
}
