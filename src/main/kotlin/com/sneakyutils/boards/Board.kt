package com.sneakyutils.boards

/**
 * One score board as its plugin describes it right now ([BoardSource]); it doesn't change after it is built.
 *
 * ```java
 * Board.builder("runway", showId, "Project Runway").state("walks").columns("Moves", "Claps")
 *     .row(BoardRow.builder(characterId, "Pryscylla").state("walking").score(146).cells("140", "6").build())
 *     .build()
 * ```
 *
 * [actions], [log] and a row's [BoardRow.note] and [BoardRow.actions] are for the people who may use the actions; the
 * Dashboard shows everything else to every admin. Never put into the open part what only they should see.
 *
 * @property kind What sort of board it is, lower case; the Dashboard picks what a button calls by it: `runway`.
 * @property id This one show or contest: 1 to 64 characters of `[A-Za-z0-9_.:-]`.
 * @property title The heading, plain text.
 * @property state One lower-case word for where it stands: `walks`, `finale`.
 * @property columns Headings of the cells every row has besides name and score.
 * @property rows Best first.
 * @property actions The fixed buttons this board has at all; which of them a row allows now is in the row.
 * @property log What was done with the buttons, newest first.
 */
data class Board(
    val kind: String,
    val id: String,
    val title: String,
    val state: String,
    val columns: List<String>,
    val rows: List<BoardRow>,
    val actions: List<BoardAction>,
    val log: List<BoardLogLine>,
) {
    init {
        require(WORD.matches(kind)) { "kind must be lower case [a-z0-9_], 1 to 32 characters: $kind" }
        require(ID.matches(id)) { "id must be 1 to 64 characters of [A-Za-z0-9_.:-]: $id" }
        require(title.isNotBlank()) { "title must not be blank" }
        require(WORD.matches(state)) { "state must be lower case [a-z0-9_], 1 to 32 characters: $state" }
        require(rows.all { it.cells.size == columns.size }) { "every row needs ${columns.size} cells, one per column" }
        require(rows.distinctBy { it.id }.size == rows.size) { "two rows have the same id" }
        val known = actions.map { it.id }.toSet()
        require(known.size == actions.size) { "two actions have the same id" }
        require(rows.all { known.containsAll(it.actions) }) { "a row allows an action the board doesn't have" }
    }

    /** `kind:id`. */
    val key: String get() = "$kind:$id"

    /** Collects a [Board]; [build] checks it. Every setter returns this builder. */
    class Builder internal constructor(private val kind: String, private val id: String, private val title: String) {
        private var state = "on"
        private var columns: List<String> = emptyList()
        private val rows = ArrayList<BoardRow>()
        private val actions = ArrayList<BoardAction>()
        private val log = ArrayList<BoardLogLine>()

        /** Defaults to `on`. */
        fun state(state: String): Builder = apply { this.state = state }

        fun columns(vararg headings: String): Builder = apply { columns = java.util.List.of(*headings) }

        /** Rows show in the order they are added: best first. */
        fun row(row: BoardRow): Builder = apply { rows += row }

        fun action(id: String, label: String): Builder = apply { actions += BoardAction(id, label) }

        /** Newest first; [at] in epoch milliseconds. */
        fun log(at: Long, text: String): Builder = apply { log += BoardLogLine(at, text) }

        /** @throws IllegalArgumentException when a value breaks the rules on [Board]'s properties. */
        fun build(): Board = Board(
            kind, id, title, state, columns, java.util.List.copyOf(rows), java.util.List.copyOf(actions), java.util.List.copyOf(log),
        )
    }

    companion object {
        internal val WORD = Regex("[a-z0-9_]{1,32}")
        internal val ID = Regex("[A-Za-z0-9_.:-]{1,64}")

        @JvmStatic
        fun builder(kind: String, id: String, title: String): Builder = Builder(kind, id, title)
    }
}

/**
 * One line of a [Board]: somebody or something with a score.
 *
 * @property id What an action names it by, stable while the board is on (a character's uuid).
 * @property state One lower-case word: `walking`, `walked`.
 * @property cells Plain text, one per column of the board.
 * @property note A few words only the people who may use the actions see ("+3%"), or null.
 * @property actions The ids of the board's actions that would work on this row now.
 */
data class BoardRow(
    val id: String,
    val label: String,
    val state: String,
    val score: Int,
    val cells: List<String>,
    val note: String?,
    val actions: List<String>,
) {
    init {
        require(Board.ID.matches(id)) { "id must be 1 to 64 characters of [A-Za-z0-9_.:-]: $id" }
        require(label.isNotBlank()) { "label must not be blank" }
        require(Board.WORD.matches(state)) { "state must be lower case [a-z0-9_], 1 to 32 characters: $state" }
    }

    /** Collects a [BoardRow]; [build] checks it. Every setter returns this builder. */
    class Builder internal constructor(private val id: String, private val label: String) {
        private var state = "on"
        private var score = 0
        private var cells: List<String> = emptyList()
        private var note: String? = null
        private var actions: List<String> = emptyList()

        /** Defaults to `on`. */
        fun state(state: String): Builder = apply { this.state = state }

        fun score(score: Int): Builder = apply { this.score = score }

        fun cells(vararg cells: String): Builder = apply { this.cells = java.util.List.of(*cells) }

        fun note(note: String?): Builder = apply { this.note = note }

        fun actions(ids: Collection<String>): Builder = apply { actions = java.util.List.copyOf(ids) }

        /** @throws IllegalArgumentException when a value breaks the rules on [BoardRow]'s properties. */
        fun build(): BoardRow = BoardRow(id, label, state, score, cells, note, actions)
    }

    companion object {
        @JvmStatic
        fun builder(id: String, label: String): Builder = Builder(id, label)
    }
}

/** A fixed button of a [Board]. Never one that takes free text or a command. */
data class BoardAction(val id: String, val label: String) {
    init {
        require(Board.WORD.matches(id)) { "id must be lower case [a-z0-9_], 1 to 32 characters: $id" }
        require(label.isNotBlank()) { "label must not be blank" }
    }
}

/** Something that was done with a [BoardAction], [at] epoch milliseconds. */
data class BoardLogLine(val at: Long, val text: String)

/**
 * Describes one plugin's boards that are on now; none means an empty collection. Called on the server thread about
 * once a second and soon after [Boards.changed], so it must be cheap: read what the plugin keeps in memory.
 */
fun interface BoardSource {
    fun boards(): Collection<Board>
}
