package app.absentmotion.ui.editor

import app.absentmotion.model.Easing
import app.absentmotion.model.KeyScope
import app.absentmotion.model.PropRef
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.applyCameraOrbit
import app.absentmotion.model.cameraOrbit
import app.absentmotion.model.orbitEffectiveCamera
import app.absentmotion.shapeLayer
import app.absentmotion.ui.editor.panels.MovePadAxisGuide
import app.absentmotion.ui.editor.panels.MovePadGroup
import app.absentmotion.ui.editor.panels.MovePadState
import app.absentmotion.ui.editor.panels.TURN_PER_DP
import app.absentmotion.ui.editor.panels.Turn
import app.absentmotion.ui.editor.panels.movePadAxisGuide
import app.absentmotion.ui.editor.panels.movePadKeyTarget
import app.absentmotion.ui.editor.panels.movePadRotationDelta
import app.absentmotion.ui.editor.panels.toggleMovePadAxis
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MovePadAxesTest {
    @Test fun initialStateDefaultsToPositionXY() {
        val state = MovePadState()
        assertEquals(MovePadGroup.Position, state.group)
        assertTrue(state.x)
        assertTrue(state.y)
        assertFalse(state.z)
    }

    @Test fun tappingXYInSameGroupIsolatesAndReEnablesWithoutEverBeingEmpty() {
        val initial = MovePadState()
        val onlyY = toggleMovePadAxis(initial, MovePadGroup.Position, 0)
        assertEquals(MovePadState(MovePadGroup.Position, false, true, false), onlyY)

        val stillY = toggleMovePadAxis(onlyY, MovePadGroup.Position, 1)
        assertEquals(onlyY, stillY)

        val backToXY = toggleMovePadAxis(onlyY, MovePadGroup.Position, 0)
        assertEquals(MovePadState(MovePadGroup.Position, true, true, false), backToXY)

        val onlyX = toggleMovePadAxis(backToXY, MovePadGroup.Position, 1)
        assertEquals(MovePadState(MovePadGroup.Position, true, false, false), onlyX)
    }

    @Test fun tappingZSelectsZExclusivelyAndTappingXFromZIsolatesX() {
        val zOnly = toggleMovePadAxis(MovePadState(), MovePadGroup.Position, 2)
        assertEquals(MovePadState(MovePadGroup.Position, false, false, true), zOnly)

        val stillZ = toggleMovePadAxis(zOnly, MovePadGroup.Position, 2)
        assertEquals(zOnly, stillZ)

        val xFromZ = toggleMovePadAxis(zOnly, MovePadGroup.Position, 0)
        assertEquals(MovePadState(MovePadGroup.Position, true, false, false), xFromZ)
    }

    @Test fun crossingGroupsIsolatesOnlyTheTappedAxis() {
        val rotX = toggleMovePadAxis(MovePadState(), MovePadGroup.Rotation, 0)
        assertEquals(MovePadState(MovePadGroup.Rotation, true, false, false), rotX)

        val rotXY = toggleMovePadAxis(rotX, MovePadGroup.Rotation, 1)
        assertEquals(MovePadState(MovePadGroup.Rotation, true, true, false), rotXY)

        val rotZ = toggleMovePadAxis(rotXY, MovePadGroup.Rotation, 2)
        assertEquals(MovePadState(MovePadGroup.Rotation, false, false, true), rotZ)

        val posY = toggleMovePadAxis(rotZ, MovePadGroup.Position, 1)
        assertEquals(MovePadState(MovePadGroup.Position, false, true, false), posY)
    }

    @Test fun movePadRotationDeltaMapsAxesAndRespectsCanTilt() {
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), movePadRotationDelta(MovePadState(), 12f, -8f), 1e-5f)

        val rotX = MovePadState(MovePadGroup.Rotation, true, false, false)
        assertArrayEquals(floatArrayOf(10f * TURN_PER_DP, 0f, 0f), movePadRotationDelta(rotX, 6f, -10f), 1e-5f)

        val rotY = MovePadState(MovePadGroup.Rotation, false, true, false)
        assertArrayEquals(floatArrayOf(0f, 8f * TURN_PER_DP, 0f), movePadRotationDelta(rotY, 8f, -10f), 1e-5f)

        val rotXY = MovePadState(MovePadGroup.Rotation, true, true, false)
        assertArrayEquals(floatArrayOf(-4f * TURN_PER_DP, 6f * TURN_PER_DP, 0f), movePadRotationDelta(rotXY, 6f, 4f), 1e-5f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), movePadRotationDelta(rotXY, 6f, 4f, canTilt = false), 1e-5f)

        val rotZ = MovePadState(MovePadGroup.Rotation, false, false, true)
        assertArrayEquals(floatArrayOf(0f, 0f, -12f * TURN_PER_DP), movePadRotationDelta(rotZ, -12f, 9f, canTilt = false), 1e-5f)
    }

    @Test fun movePadAxisGuideMatchesActiveDragDirection() {
        assertEquals(MovePadAxisGuide.None, movePadAxisGuide(MovePadState()))
        assertEquals(MovePadAxisGuide.Horizontal, movePadAxisGuide(MovePadState(MovePadGroup.Position, true, false, false)))
        assertEquals(MovePadAxisGuide.Vertical, movePadAxisGuide(MovePadState(MovePadGroup.Position, false, true, false)))
        assertEquals(MovePadAxisGuide.Vertical, movePadAxisGuide(MovePadState(MovePadGroup.Position, false, false, true)))
        assertEquals(MovePadAxisGuide.Vertical, movePadAxisGuide(MovePadState(MovePadGroup.Rotation, true, false, false)))
        assertEquals(MovePadAxisGuide.Horizontal, movePadAxisGuide(MovePadState(MovePadGroup.Rotation, false, true, false)))
        assertEquals(MovePadAxisGuide.Horizontal, movePadAxisGuide(MovePadState(MovePadGroup.Rotation, false, false, true)))
        assertEquals(MovePadAxisGuide.None, movePadAxisGuide(MovePadState(MovePadGroup.Rotation, true, true, false)))
    }

    @Test fun movePadKeyTargetSeparatesLocationTiltAndRotation() {
        val turn = Turn()
        val locXRef = movePadKeyTarget(MovePadState(MovePadGroup.Position, true, false, false), turn).ref
        val locYRef = movePadKeyTarget(MovePadState(MovePadGroup.Position, false, true, false), turn).ref
        val locXYRef = movePadKeyTarget(MovePadState(MovePadGroup.Position, true, true, false), turn).ref
        val locZRef = movePadKeyTarget(MovePadState(MovePadGroup.Position, false, false, true), turn).ref
        val tiltXRef = movePadKeyTarget(MovePadState(MovePadGroup.Rotation, true, false, false), turn).ref
        val tiltYRef = movePadKeyTarget(MovePadState(MovePadGroup.Rotation, false, true, false), turn).ref
        val tiltXYRef = movePadKeyTarget(MovePadState(MovePadGroup.Rotation, true, true, false), turn).ref
        val rotZRef = movePadKeyTarget(MovePadState(MovePadGroup.Rotation, false, false, true), turn).ref

        assertEquals(PropRef.LocationX, locXRef)
        assertEquals(PropRef.LocationY, locYRef)
        assertEquals(PropRef.Location, locXYRef)
        assertEquals(PropRef.LocationZ, locZRef)
        assertEquals(PropRef.TiltX, tiltXRef)
        assertEquals(PropRef.TiltY, tiltYRef)
        assertEquals(PropRef.Tilt, tiltXYRef)
        assertEquals(PropRef.Rotation, rotZRef)
        assertNotEquals(locXRef, locYRef)
        assertNotEquals(locXRef, locZRef)
        assertNotEquals(tiltXRef, tiltYRef)
        assertNotEquals(tiltXRef, rotZRef)
    }

    @Test fun locationAxesHaveIndependentKeyframesAndEasingCurves() {
        val s = Scene.create("test", 1080, 1080, 30, 0)
        val easeOut = Easing("cubicBezier", listOf(0f, 0f, 0.58f, 1f))
        val easeIn = Easing("cubicBezier", listOf(0.42f, 0f, 1f, 1f))

        val base = shapeLayer(end = 2000)
            .withTransform("location", 100f, 200f, 0f)
            .at(0, 30)
            .withKeyframeToggled(PropRef.LocationX, "0.000000")
            .at(1000, 30)
            .withLocationAxis(0, 500f)
            .withKeyframeToggled(PropRef.LocationZ, "0.000000")
            .at(2000, 30)
            .withLocationAxis(2, -400f)

        assertTrue(base.hasSplitLocation)
        assertEquals(2, base.keyframes(PropRef.LocationX).size)
        assertEquals(0, base.keyframes(PropRef.LocationY).size)
        assertEquals(2, base.keyframes(PropRef.LocationZ).size)

        assertFalse(base.at(1000, 30).onKeyframe(PropRef.LocationY))
        assertTrue(base.at(1000, 30).onKeyframe(PropRef.LocationZ))
        assertEquals(listOf(0, 1000), base.keyframeTimes(KeyScope(PropRef.LocationX)))
        assertEquals(listOf(1000, 2000), base.keyframeTimes(KeyScope(PropRef.LocationZ)))

        val curved = base
            .at(500, 30).withEasing(PropRef.LocationX, easeOut)
            .at(1500, 30).withEasing(PropRef.LocationZ, easeIn)
        assertEquals(easeOut, curved.at(500, 30).easing(PropRef.LocationX))
        assertNull(curved.at(1500, 30).easing(PropRef.LocationX))
        assertEquals(easeIn, curved.at(1500, 30).easing(PropRef.LocationZ))

        val mid500 = curved.at(500, 30)
        assertTrue(mid500.location[0] > 300f)
        assertEquals(200f, mid500.location[1], 1e-4f)
        assertEquals(0f, mid500.location[2], 1e-4f)
    }

    @Test fun tiltAxesHaveIndependentKeyframesWithoutTouchingOtherAxis() {
        val turn = Turn()
        val l0 = shapeLayer(end = 2000)
            .at(0, 30)
            .withKeyframeToggled(PropRef.TiltX, "0.000000")
            .at(1000, 30)
            .let { turn.withValues(it, floatArrayOf(45f, 0f, 0f)) }

        assertTrue(l0.hasSplitTilt)
        assertEquals(2, l0.keyframes(PropRef.TiltX).size)
        assertEquals(0, l0.keyframes(PropRef.TiltY).size)

        val l1 = l0.at(500, 30).let { turn.withValues(it, floatArrayOf(l0.at(500, 30).tilt[0], 30f, 0f)) }
        assertEquals(2, l1.keyframes(PropRef.TiltX).size)
        assertEquals(0, l1.keyframes(PropRef.TiltY).size)
        assertEquals(30f, l1.tilt[1], 1e-3f)
        assertEquals(listOf(0, 1000), l1.keyframeTimes(KeyScope(PropRef.TiltX)))
    }

    @Test fun lazySplitPreservesCombinedLocationKeyframesAndEasing() {
        val ease = Easing("cubicBezier", listOf(0.42f, 0f, 0.58f, 1f))
        val legacy = shapeLayer(end = 1000)
            .withTransform("location", 0f, 100f, 0f)
            .at(0, 30)
            .withKeyframeToggled(PropRef.Location, "0,0,0")
            .at(1000, 30)
            .withTransform("location", 200f, 300f, -500f)
            .at(500, 30)
            .withEasing(PropRef.Location, ease)

        val split = legacy.at(500, 30).withLocationAxis(0, 80f)
        assertTrue(split.hasSplitLocation)
        assertEquals(3, split.keyframes(PropRef.LocationX).size)
        assertEquals(2, split.keyframes(PropRef.LocationY).size)
        assertEquals(2, split.keyframes(PropRef.LocationZ).size)
        assertEquals(ease, split.at(750, 30).easing(PropRef.LocationY))
        assertEquals(80f, split.at(500, 30).location[0], 1e-3f)
        assertEquals(200f, split.at(500, 30).location[1], 1e-3f)
        assertEquals(-250f, split.at(500, 30).location[2], 1e-3f)
    }

    @Test fun cameraOrbitWorksWithSplitLocationAxisKeyframes() {
        val cam = XmlNode(
            "camera",
            linkedMapOf("id" to "1", "label" to "Camera 1", "startTime" to "0", "endTime" to "2000"),
            listOf(
                XmlNode("transform", children = listOf(XmlNode("location", linkedMapOf("value" to "360,360,-600")))),
                XmlNode("fov", linkedMapOf("value" to "60")),
            ),
        )
        val target = XmlNode(
            "shape",
            linkedMapOf("id" to "2", "label" to "Target", "startTime" to "0", "endTime" to "2000", "s" to ".rect"),
            listOf(XmlNode("transform", children = listOf(XmlNode("location", linkedMapOf("value" to "360,360,0"))))),
        )
        val scene = Scene(XmlNode("scene", linkedMapOf("width" to "720", "height" to "720", "fps" to "30", "totalTime" to "2000"), listOf(cam, target)))
        val bound = scene.applyCameraOrbit(1L, 0, true, 2L, true, true, true, false, false, false)

        val animated = bound.update(1L) { l ->
            l.at(0, 30)
                .withKeyframeToggled(PropRef.LocationX, "0.000000")
                .at(2000, 30)
                .withLocationAxis(0, 360f)
                .at(1000, 30)
                .withKeyframeToggled(PropRef.LocationZ, "600.000000")
                .at(2000, 30)
                .withLocationAxis(2, 1200f)
        }

        val c = animated.layer(1L)!!
        assertEquals(2, c.keyframes(PropRef.LocationX).size)
        assertEquals(2, c.keyframes(PropRef.LocationZ).size)
        assertEquals(0, c.keyframes(PropRef.LocationY).size)

        val (pos180, rot180) = animated.orbitEffectiveCamera(c, 1000)
        assertEquals(360f, pos180[0], 0.5f)
        assertEquals(360f, pos180[1], 0.5f)
        assertEquals(600f, pos180[2], 0.5f)
        assertEquals(180f, rot180[1], 0.5f)

        val (pos360, rot360) = animated.orbitEffectiveCamera(c, 2000)
        assertEquals(360f, pos360[0], 0.5f)
        assertEquals(360f, pos360[1], 0.5f)
        assertEquals(-1200f, pos360[2], 0.5f)
        assertEquals(360f, rot360[1], 0.5f)

        val unbound = animated.applyCameraOrbit(1L, 2000, false, 2L, true, true, true, false, false, false)
        val after = unbound.layer(1L)!!
        assertNull(after.cameraOrbit())
        assertEquals(-1200f, after.location[2], 0.5f)
    }
}
