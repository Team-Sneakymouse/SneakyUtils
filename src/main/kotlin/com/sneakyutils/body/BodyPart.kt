package com.sneakyutils.body

import org.bukkit.entity.ItemDisplay.ItemDisplayTransform
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * The item displays that together look like a standing player: six [limbs], and what the player wears on the head and
 * holds, which move with a limb. [display] is the item transform each one needs.
 */
enum class BodyPart(
    /** Where the limb's joint is, in the player model's pixels from between the feet: x to the player's left, y up. */
    private val x: Float,
    private val y: Float,
    val display: ItemDisplayTransform = ItemDisplayTransform.NONE,
    private val carrier: BodyPart? = null,
) {
    HEAD(0f, 24f),
    TORSO(0f, 24f),
    ARM_RIGHT(-5f, 22f),
    ARM_LEFT(5f, 22f),
    LEG_RIGHT(-1.9f, 12f),
    LEG_LEFT(1.9f, 12f),
    HAT(0f, 24f, ItemDisplayTransform.HEAD, HEAD),
    HAND_RIGHT(-5f, 22f, ItemDisplayTransform.THIRDPERSON_RIGHTHAND, ARM_RIGHT),
    HAND_LEFT(5f, 22f, ItemDisplayTransform.THIRDPERSON_LEFTHAND, ARM_LEFT);

    /** The limb this part moves with: itself, the head for a hat, the arm for a held item. */
    val limb: BodyPart get() = carrier ?: this

    /**
     * How this part's display stands when its [limb] is moved by [offset] and turned by [turn], both as the vanilla
     * player model has them (pixels and axes: x to the player's left, y down, z to their back), which is what our clips
     * hold. For a display at the player's feet that has the body's yaw and no pitch. [skull]: this is a hat that is a
     * head ([BodyLook.skull]).
     */
    fun place(offset: Vector3f, turn: Quaternionf, skull: Boolean = false): Transformation {
        val q = Quaternionf(turn.x, -turn.y, -turn.z, turn.w)
        val at = Vector3f(x + offset.x, y - offset.y, -offset.z)
        var scale = SIZE
        when (this) {
            HEAD -> {
                at.add(Vector3f(0f, 8f, 0f).rotate(q))
                q.rotateY(HALF_TURN)
            }
            HAT -> if (skull) {
                scale = SKULL_SIZE
                at.add(Vector3f(0f, 8f * SKULL_SIZE / SIZE, 0f).rotate(q))
                q.rotateY(HALF_TURN)
            } else {
                scale = HAT_SIZE
                at.add(Vector3f(0f, 4f, 0f).rotate(q))
            }
            HAND_RIGHT, HAND_LEFT -> {
                at.add(Vector3f(if (this == HAND_RIGHT) -1f else 1f, -10f, 2f).rotate(q))
                q.rotateX(HALF_TURN / 2)
            }
            else -> scale = 1f // the skin models have the player's size already
        }
        return Transformation(at.mul(SIZE / 16f), q, Vector3f(scale), Quaternionf())
    }

    companion object {
        /**
         * Every part. Other plugins use this, not `entries`: that is Kotlin's own type, and each plugin has a Kotlin of
         * its own, which Paper won't mix (LinkageError).
         */
        val all: List<BodyPart> = values().toList()

        /** The six parts that wear the skin; the others only show something when the player does. */
        val limbs: List<BodyPart> = all.filter { it.carrier == null }

        /** The size vanilla draws players at, and on them an item worn as a hat and a worn head. */
        private const val SIZE = 0.9375f
        private const val HAT_SIZE = 0.625f * SIZE
        private const val SKULL_SIZE = 1.1875f * SIZE
        private const val HALF_TURN = Math.PI.toFloat()
    }
}
