package com.sneakyutils.build

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextColor

/**
 * The menu's picture, drawn in the title of a 6-row chest with the fonts of tools/build-mode/build.py. Positions are GUI
 * pixels from the window's upper left corner; the characters must match build.py.
 */
internal class BuildSheet(private val theme: BuildTheme) {
    private val parts = ArrayList<Component>()

    /** Where the client's pen is; a title starts at x 8. */
    private var pen = 8

    private fun space(by: Int): String = buildString {
        var left = kotlin.math.abs(by)
        val base = if (by >= 0) 0xE100 else 0xE120
        for (bit in 8 downTo 0) while (left >= 1 shl bit) {
            append((base + bit).toChar())
            left -= 1 shl bit
        }
    }

    private fun glyph(code: Int, x: Int, width: Int) {
        // white, or the title's dark grey tints the picture
        parts += Component.text(space(x - pen) + code.toChar(), NamedTextColor.WHITE).font(WINDOW)
        pen = x + width + 1
    }

    private fun themed(code: Int, x: Int, width: Int) = glyph(0xE200 + 0x20 * theme.index + code, x, width)

    fun window() = themed(0, -SIDE, WIDTH)

    /** The window with a card for every district. */
    fun districts() = glyph(0xE00F, -SIDE, WIDTH)

    fun tab(tab: BuildTab) = themed(1 + tab.ordinal, 5 + 18 * tab.ordinal, 22)

    fun left() = themed(6, 7, 18)

    fun right() = themed(7, 25, 18)

    /** The hatched ground under block [n] of the page, which the district isn't built of. */
    fun foreign(n: Int) = themed(8 + n / 9, 7 + 18 * (n % 9), 18)

    /** The star of a favourite, over the corner of block [n]. */
    fun star(n: Int) = glyph(0xE011 + n / 9, 16 + 18 * (n % 9), 9)

    /** The bright line around card [n] of the district screen. */
    fun card(n: Int) = glyph(0xE020 + n % 6, cardX(n) - 1, 84)

    fun heading(text: String, right: String = "") {
        val room = 131 - if (right.isEmpty()) 0 else wide(right) + 6
        text(37, 6, cut(text, room), SHADOW)
        text(36, 5, cut(text, room), theme.heading)
        if (right.isNotEmpty()) text(167 - wide(right), 5, right, theme.dull)
    }

    fun search(query: String?) = text(119, 23, cut(query ?: "Search", 47), if (query == null) theme.dull else 0xFFFFFF)

    fun districtsLabel() = text(64, 113, "Districts", theme.label)

    fun cardLabel(n: Int, name: String, color: Int) = text(cardX(n) + 22, 23 + 18 * (n % 6), cut(name, 56), color)

    /** The line over the player's own slots. */
    fun footer(text: String) = text(88 - wide(text) / 2, 129, text, theme.dull)

    private fun text(x: Int, top: Int, text: String, color: Int) {
        parts += Component.text(space(x - pen)).font(WINDOW)
        parts += Component.text(text, TextColor.color(color)).font(Key.key("lom", "build/text_$top"))
        pen = x + wide(text)
    }

    fun build(): Component = Component.empty().children(parts)

    companion object {
        /** How far the picture reaches past the window at the sides. */
        private const val SIDE = 12
        private const val WIDTH = 176 + 2 * SIDE
        private const val SHADOW = 0x0A0808
        private val WINDOW = Key.key("lom", "build/window")

        fun cardX(n: Int) = 6 + n / 6 * 82

        /** How wide the client draws [text]. */
        fun wide(text: String): Int = text.sumOf { if (it == ' ') 4 else (BuildThemes.WIDTHS.getOrNull(it - '!') ?: '5').digitToInt() + 1 }

        /** [text] without letters the fonts might not have, cut to [room] pixels. */
        fun cut(text: String, room: Int): String {
            val known = text.map { if (it in ' '..'~') it else '?' }.joinToString("")
            if (wide(known) <= room) return known
            var end = known.length
            while (end > 0 && wide(known.take(end).trimEnd() + "...") > room) end--
            return known.take(end).trimEnd() + "..."
        }
    }
}

/** The menu's tabs, from the left. */
internal enum class BuildTab(val label: String, val says: String) {
    DISTRICT("This district", "The blocks this district is built of"),
    PIECES("Every district", "Workbenches, redstone and other pieces for every district"),
    FAVOURITES("Favourites", "Right click a block to put it here"),
    RECENT("Last used", "The blocks you took last"),
    EVERYTHING("Every block", "All blocks there are"),
}
