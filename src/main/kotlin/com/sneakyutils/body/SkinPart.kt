package com.sneakyutils.body

import org.bukkit.Color
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import java.awt.image.BufferedImage

/**
 * A part of a player's body as an item that wears any skin: one tinted square per skin pixel (`lom:mermaid_skin_<id>`,
 * made by craftengine-resources `modelengine/generators/sneakytails_mermaid_v2.py`). [u]/[v] is where the part starts on
 * a skin, [outerU]/[outerV] its outer layer, [w] its width in pixels. The head isn't here: a player head does that.
 *
 * Works without shaders. Bodies drawn by a core shader (ModelEngine's player limbs, stable_player_display) are sent over
 * a thousand blocks too low for the shader to bring back, which it doesn't on clients without distance fog (Voxy).
 */
enum class SkinPart(
    val id: String,
    private val u: Int,
    private val v: Int,
    private val outerU: Int,
    private val outerV: Int,
    val w: Int,
    /** On skins from before 1.8: the right limb's start, which a left limb wears mirrored. */
    private val mirrorU: Int? = null,
) {
    TORSO("torso", 16, 16, 16, 32, 8),
    ARM_RIGHT("arm_right", 40, 16, 40, 32, 4),
    ARM_RIGHT_SLIM("arm_right_slim", 40, 16, 40, 32, 3),
    ARM_LEFT("arm_left", 32, 48, 48, 48, 4, mirrorU = 40),
    ARM_LEFT_SLIM("arm_left_slim", 32, 48, 48, 48, 3, mirrorU = 40),
    LEG_RIGHT("leg_right", 0, 16, 0, 32, 4),
    LEG_LEFT("leg_left", 16, 48, 0, 48, 4, mirrorU = 0);

    /** This part in [skin]'s colours, or plain grey without one. */
    fun item(skin: BufferedImage?): ItemStack = ItemStack(Material.PAPER).apply {
        itemMeta = itemMeta.apply {
            itemModel = NamespacedKey("lom", "mermaid_skin_$id")
            if (skin != null) {
                setCustomModelDataComponent(customModelDataComponent.apply { colors = colours(skin).map(Color::fromRGB) })
            }
        }
    }

    /**
     * The colour of every square, in the order of the model's tints: faces up, down, right, front, left, back, each row
     * by row as on the skin. The outer layer lies flat on the skin under it.
     */
    fun colours(skin: BufferedImage): List<Int> {
        val old = skin.height * 2 == skin.width // no left limbs of its own, no outer layers here
        val s = skin.width / 64
        fun at(x: Int, y: Int) = skin.getRGB(x * s, y * s)
        fun pixel(x: Int, y: Int): Int {
            if (old) return at(if (mirrorU != null) mirrorU + mirrored(x, y) else u + x, 16 + y) and 0xFFFFFF
            return over(at(outerU + x, outerV + y), at(u + x, v + y))
        }
        val out = ArrayList<Int>(2 * w * D + 2 * (w + D) * H)
        fun face(x0: Int, y0: Int, width: Int, height: Int) {
            for (y in y0 until y0 + height) for (x in x0 until x0 + width) out += pixel(x, y)
        }
        face(D, 0, w, D)
        face(D + w, 0, w, D)
        face(0, D, D, H)
        face(D, D, w, H)
        face(D + w, D, D, H)
        face(2 * D + w, D, w, H)
        return out
    }

    /** Where a left limb's column [x] is on the right limb of an old skin: mirrored, its outer side still outside. */
    private fun mirrored(x: Int, y: Int): Int = when {
        y < D && x >= D + w -> 2 * D + 3 * w - 1 - x    // the far end
        x >= 2 * D + w -> 4 * D + 3 * w - 1 - x         // back
        else -> 2 * D + w - 1 - x                       // the front and the top, and each side from the other one
    }

    companion object {
        /** Depth and height of every part. */
        private const val D = 4
        private const val H = 12

        /** Whether [skin] is laid out like a player skin (any whole multiple of 64 wide). */
        fun fits(skin: BufferedImage): Boolean = skin.width >= 64 && skin.width % 64 == 0 &&
            (skin.height == skin.width || skin.height * 2 == skin.width)

        /** [top] (ARGB) lying on [under], whose own alpha the game ignores as well. */
        private fun over(top: Int, under: Int): Int {
            val a = top ushr 24
            fun part(shift: Int): Int {
                val t = top shr shift and 0xFF
                val b = under shr shift and 0xFF
                return (t * a + b * (255 - a) + 127) / 255 shl shift
            }
            return part(16) or part(8) or part(0)
        }
    }
}
