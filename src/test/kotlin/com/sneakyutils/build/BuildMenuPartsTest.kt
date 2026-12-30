package com.sneakyutils.build

import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer
import org.bukkit.Material
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import java.io.File

class BuildMenuPartsTest {
    @BeforeEach
    fun setUp() {
        MockBukkit.mock()
    }

    @AfterEach
    fun tearDown() = MockBukkit.unmock()

    @Test
    fun nothingThatRunsCommandsOrMakesMonsters() {
        val names = BuildBlocks.ALL.map { it.key.key }
        for (never in listOf("command_block", "structure_block", "jigsaw", "spawner", "trial_spawner", "vault", "air", "potato", "carrot")) {
            assertFalse(never in names, never)
        }
        for (there in listOf("stone", "barrel", "water_bucket", "item_frame", "oak_sign", "barrier")) assertTrue(there in names, there)
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun familiesStandTogether() {
        val sorted = BuildBlocks.sorted(listOf(Material.STONE_BRICK_SLAB, Material.OAK_STAIRS, Material.STONE_BRICKS, Material.OAK_PLANKS, Material.STONE_BRICK_STAIRS))
        fun together(vararg of: Material) = of.map(sorted::indexOf).sorted().let { it.last() - it.first() == it.size - 1 }
        assertTrue(together(Material.STONE_BRICKS, Material.STONE_BRICK_SLAB, Material.STONE_BRICK_STAIRS)) { "$sorted" }
        assertTrue(together(Material.OAK_PLANKS, Material.OAK_STAIRS)) { "$sorted" }
    }

    @Test
    fun searchTakesEveryWord() {
        val found = BuildBlocks.search(" Brick stair", BuildBlocks.ALL)
        assertTrue(Material.STONE_BRICK_STAIRS in found && Material.BRICK_STAIRS in found)
        assertEquals("brick_stairs", found.first().key.key)
        assertTrue(found.all { "brick" in it.key.key && "stair" in it.key.key })
        assertTrue(BuildBlocks.search("  ", BuildBlocks.ALL).isEmpty())
    }

    @Test
    fun longTextIsCut() {
        assertEquals("Stone", BuildSheet.cut("Stone", 50))
        val cut = BuildSheet.cut("polished blackstone brick stairs", 50)
        assertTrue(cut.endsWith("...") && BuildSheet.wide(cut) <= 50)
        assertEquals("caf?", BuildSheet.cut("café", 90))
    }

    /** Writes the titles the menu sends, for `tools/build-mode/preview.py --titles` to draw with the pack's fonts. */
    @Test
    fun titlesForThePreview() {
        val out = File("build/build-mode").apply { mkdirs() }
        for (id in listOf("default", "darkvale", "sticky")) {
            val sheet = BuildSheet(BuildThemes.of(id))
            sheet.window()
            sheet.tab(BuildTab.FAVOURITES)
            sheet.left()
            sheet.right()
            for (n in 0 until 36) if (n % 5 == 0) sheet.foreign(n)
            for (n in 0 until 36) if (n % 7 == 0) sheet.star(n)
            sheet.heading("Sticky District", "12/31")
            sheet.search(if (id == "sticky") "blackstone stairs" else null)
            sheet.districtsLabel()
            sheet.footer("Press F to open this menu")
            File(out, "$id.json").writeText(GsonComponentSerializer.gson().serialize(sheet.build()))
        }
        val cards = BuildSheet(BuildThemes.DEFAULT)
        cards.districts()
        for ((n, card) in BuildThemes.CARDS.withIndex()) {
            if (n == 3 || n == 11) cards.card(n)
            cards.cardLabel(n, card.replaceFirstChar(Char::uppercase), BuildThemes.of(card).label)
        }
        cards.heading("Which district?")
        cards.footer("Press F to open this menu")
        File(out, "districts.json").writeText(GsonComponentSerializer.gson().serialize(cards.build()))
    }
}
