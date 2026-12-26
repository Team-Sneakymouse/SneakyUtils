package com.sneakyutils.boards

import com.sneakyutils.SneakyUtils
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock

class BoardsTest {
    private lateinit var server: ServerMock
    private lateinit var owner: Plugin
    private lateinit var boards: Boards

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        MockBukkit.load(SneakyUtils::class.java)
        owner = MockBukkit.createMockPlugin("Runway")
        boards = SneakyUtils.getBoards()
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
        assertNull(SneakyUtils.boardsOrNull())
    }

    private fun board(id: String, title: String = "Show") = Board.builder("runway", id, title).build()

    @Test
    fun aSnapshotHasEverySourcesBoardsSortedAndTheFirstOfEachKey() {
        boards.register(owner) { listOf(board("b"), board("a", "first")) }
        boards.register(MockBukkit.createMockPlugin("Other")) { listOf(board("a", "second")) }

        assertEquals(listOf("runway:a" to "first", "runway:b" to "Show"), boards.snapshot().map { it.key to it.title })
    }

    @Test
    fun aSourceThatThrowsOrWhoseOwnerIsGoneIsLeftOut() {
        val other = MockBukkit.createMockPlugin("Other")
        boards.register(owner) { error("broken") }
        boards.register(other) { listOf(board("1")) }
        assertEquals(listOf("runway:1"), boards.snapshot().map { it.key })

        server.pluginManager.disablePlugin(other)
        assertEquals(emptyList<Board>(), boards.snapshot())
    }

    @Test
    fun changesInOneTickRunTheListenersOnce() {
        var runs = 0
        boards.onChanged(owner) { runs++ }
        boards.changed()
        boards.changed()
        server.scheduler.performOneTick()
        assertEquals(1, runs)
    }

    @Test
    fun theBuildersCheckTheRules() {
        val row = BoardRow.builder("r1", "Pryscylla").score(146).cells("140", "6").note("+3%").actions(listOf("up"))
        val board = Board.builder("runway", "1", "Show").state("walks").columns("Moves", "Claps")
            .row(row.build()).action("up", "Give 3%").log(5, "rawb gave Pryscylla 3%").build()
        assertEquals(BoardRow("r1", "Pryscylla", "on", 146, listOf("140", "6"), "+3%", listOf("up")), board.rows.single())
        assertEquals(BoardLogLine(5, "rawb gave Pryscylla 3%"), board.log.single())

        fun refused(build: () -> Any) { assertThrows(IllegalArgumentException::class.java) { build() } }
        refused { Board.builder("Runway", "1", "Show").build() }
        refused { Board.builder("runway", "a b", "Show").build() }
        refused { Board.builder("runway", "1", " ").build() }
        refused { Board.builder("runway", "1", "Show").columns("Moves").row(row.build()).action("up", "Up").build() }
        refused { Board.builder("runway", "1", "Show").columns("Moves", "Claps").row(row.build()).build() }
        refused { Board.builder("runway", "1", "Show").columns("Moves", "Claps").action("up", "Up").row(row.build()).row(row.build()).build() }
    }
}
