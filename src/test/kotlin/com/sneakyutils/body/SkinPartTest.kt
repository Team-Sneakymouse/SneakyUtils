package com.sneakyutils.body

import java.awt.image.BufferedImage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkinPartTest {

    /** Every pixel says where it is: red its column, green its row. */
    private fun map(height: Int = 64, outer: Int = 0) = BufferedImage(64, height, BufferedImage.TYPE_INT_ARGB).apply {
        for (y in 0 until height) for (x in 0 until 64) {
            val isOuter = height == 64 && ((y in 32..47) || (y >= 48 && (x < 16 || x >= 48)))
            setRGB(x, y, (if (isOuter) outer shl 24 else 0xFF shl 24) or (x shl 16) or (y shl 8))
        }
    }

    private fun at(x: Int, y: Int) = (x shl 16) or (y shl 8)

    @Test
    fun `a part has one colour for every pixel of its six faces, in the model's order`() {
        assertEquals(listOf(352, 224, 192, 224, 192, 224, 224), SkinPart.entries.map { it.colours(map()).size })
        val torso = SkinPart.TORSO.colours(map())
        assertEquals(at(20, 16), torso.first())           // up, its left back corner
        assertEquals(at(28, 16), torso[32])               // down
        assertEquals(at(16, 20), torso[64])               // right side
        assertEquals(at(20, 20), torso[64 + 48])          // front
        assertEquals(at(28, 20), torso[64 + 48 + 96])     // left side
        assertEquals(at(39, 31), torso.last())            // back, its last row
        assertEquals(at(4, 20), SkinPart.LEG_RIGHT.colours(map())[32 + 48])   // each leg's front
        assertEquals(at(20, 52), SkinPart.LEG_LEFT.colours(map())[32 + 48])
        assertEquals(at(36, 52), SkinPart.ARM_LEFT_SLIM.colours(map())[24 + 48])
    }

    @Test
    fun `the outer layer lies on the skin, see-through where it is`() {
        assertEquals(at(20, 32), SkinPart.TORSO.colours(map(outer = 255)).first())
        val half = SkinPart.TORSO.colours(map(outer = 128)).first()
        assertEquals(20, half shr 16)
        assertEquals(24, half shr 8 and 0xFF)
    }

    @Test
    fun `an old skin's left limbs are its right ones mirrored`() {
        val left = SkinPart.ARM_LEFT.colours(map(32))
        val front = 32 + 48
        assertEquals(listOf(47, 46, 45, 44), left.subList(front, front + 4).map { it shr 16 })
        assertEquals(listOf(43, 42, 41, 40), left.subList(front + 48, front + 52).map { it shr 16 }) // outer side
        assertEquals(listOf(55, 54, 53, 52), left.subList(front + 96, front + 100).map { it shr 16 }) // back
        assertEquals(listOf(7, 6, 5, 4), SkinPart.LEG_LEFT.colours(map(32)).subList(front, front + 4).map { it shr 16 })
        assertEquals(listOf(51, 50, 49, 48), left.subList(16, 20).map { it shr 16 }) // the hand's end
    }

    @Test
    fun `only pictures laid out like a skin fit`() {
        fun size(w: Int, h: Int) = SkinPart.fits(BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB))
        assertTrue(size(64, 64) && size(64, 32) && size(128, 128))
        assertFalse(size(32, 32) || size(64, 48))
    }

    @Test
    fun `skins come from Mojang's texture server only, over https`() {
        assertEquals("https://textures.minecraft.net/texture/ab12",
            PlayerSkins.address("http://textures.minecraft.net/texture/ab12").toString())
        assertNull(PlayerSkins.address("http://example.com/texture/ab12"))
        assertNull(PlayerSkins.address("not an address"))
    }
}
