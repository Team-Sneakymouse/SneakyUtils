package com.sneakyutils.slots

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextColor

/**
 * Writes a window through its title: a picture first, then text at any spot (container GUI px, the title's pen starts at 8).
 * The letters are SneakyRoamin's menu font in the pack, one `lom:sneakyroamin/line_<y>` per height, whose private-use spaces
 * move the pen; [WIDTHS] are its letters' advances (SneakyRoamin `roamin_font.txt`).
 */
internal class WindowText(
    /** The pack font with the picture's tiles. */
    private val art: Key,
) {
    private var title: Component = Component.empty()
    private var pen = 8

    /** Two tiles, left and right, each [TILE] wide. */
    fun picture(tiles: String): WindowText {
        for ((n, c) in tiles.withIndex()) {
            moveTo(n * TILE, FIRST_LINE)
            title = title.append(Component.text(c.toString()).font(art).color(TextColor.color(0xFFFFFF)))
            pen += TILE + 1
        }
        return this
    }

    fun text(x: Int, y: Int, text: String, color: Int): WindowText {
        moveTo(x, y)
        title = title.append(Component.text(text).font(font(y)).color(TextColor.color(color)))
        pen += width(text)
        return this
    }

    fun center(x: Int, y: Int, text: String, color: Int) = text(x - width(text) / 2, y, text, color)

    fun build(): Component = title

    private fun moveTo(x: Int, y: Int) {
        val shifts = StringBuilder()
        var delta = x - pen
        for (bit in 7 downTo 0) {
            val step = 1 shl bit
            while (delta >= step) { shifts.append((SHIFT + 8 + bit).toChar()); delta -= step }
            while (delta <= -step) { shifts.append((SHIFT + bit).toChar()); delta += step }
        }
        if (shifts.isNotEmpty()) title = title.append(Component.text(shifts.toString()).font(font(maxOf(y, FIRST_LINE))))
        pen = x
    }

    companion object {
        const val TILE = 88
        private const val FIRST_LINE = 5
        private const val SHIFT = 0xE110
        private const val WIDTHS = "33444652333423234444544444334445755555565245565656555557555333553554443452352655543434464443235"

        private fun font(y: Int) = Key.key("lom", "sneakyroamin/line_$y")

        fun width(text: String): Int = text.sumOf { WIDTHS.getOrNull(it.code - 32)?.digitToInt() ?: 5 }

        /** [text], cut to at most [max] px. Letters the font hasn't got are left out. */
        fun fit(text: String, max: Int): String {
            val plain = text.map { if (it.code in 32..126) it else plain(it) }.joinToString("").trim().ifEmpty { "somebody" }
            if (width(plain) <= max) return plain
            var cut = plain
            while (cut.isNotEmpty() && width("$cut...") > max) cut = cut.dropLast(1)
            return cut.trimEnd() + "..."
        }

        private fun plain(c: Char) = java.text.Normalizer.normalize(c.toString(), java.text.Normalizer.Form.NFD).filter { it.code in 32..126 }
    }
}
