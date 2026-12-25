package com.sneakyutils.body

import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class BodyPartTest {

    private fun near(x: Double, y: Double, z: Double, v: Vector3f) {
        assertEquals(x, v.x * 16 / 0.9375, 1e-3)
        assertEquals(y, v.y * 16 / 0.9375, 1e-3)
        assertEquals(z, v.z * 16 / 0.9375, 1e-3)
    }

    @Test
    fun `standing still every part is where the player model has it`() {
        fun at(p: BodyPart) = p.place(Vector3f(), Quaternionf()).translation
        near(0.0, 24.0, 0.0, at(BodyPart.TORSO))
        near(0.0, 32.0, 0.0, at(BodyPart.HEAD))         // a head item hangs from its top
        near(0.0, 28.0, 0.0, at(BodyPart.HAT))
        near(-5.0, 22.0, 0.0, at(BodyPart.ARM_RIGHT))
        near(-6.0, 12.0, 2.0, at(BodyPart.HAND_RIGHT))
        near(6.0, 12.0, 2.0, at(BodyPart.HAND_LEFT))
        near(1.9, 12.0, 0.0, at(BodyPart.LEG_LEFT))
    }

    @Test
    fun `hats and hands follow their limb`() {
        // the vanilla model lifts an arm straight ahead by turning it -90 degrees about x
        val ahead = Quaternionf().rotateX(Math.toRadians(-90.0).toFloat())
        near(-6.0, 24.0, 10.0, BodyPart.HAND_RIGHT.place(Vector3f(), ahead).translation)
        // and y counts down, z to the back
        near(1.0, 26.0, -3.0, BodyPart.HAT.place(Vector3f(1f, 2f, 3f), Quaternionf()).translation)
        assertEquals(BodyPart.HEAD, BodyPart.HAT.limb)
        assertEquals(6, BodyPart.limbs.size)
    }
}
