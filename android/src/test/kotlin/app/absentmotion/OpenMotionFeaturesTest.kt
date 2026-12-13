package app.absentmotion

import app.absentmotion.library.encodeSavedEasingPresets
import app.absentmotion.library.parseSavedEasingPresets
import app.absentmotion.model.Easing
import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.PropRef
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.applyCameraLookAt
import app.absentmotion.model.applyEasingToSelectedKeyframes
import app.absentmotion.model.batchKeyframes
import app.absentmotion.model.cameraLookAt
import app.absentmotion.model.cameraOrbit
import app.absentmotion.model.deleteSelectedKeyframes
import app.absentmotion.model.duplicateSelectedKeyframes
import app.absentmotion.model.orbitEffectiveCamera
import app.absentmotion.model.projectMediaSlots
import app.absentmotion.model.replaceMediaSlot
import app.absentmotion.model.shiftSelectedKeyframes
import app.absentmotion.ui.editor.panels.channelSpeedSamples
import app.absentmotion.ui.editor.panels.withCurveSegmentEasing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMotionFeaturesTest {
    @Test
    fun cameraLookAtAimsAtTargetAcrossFreeMovementAndUnbindsCleanly() {
        val cam = XmlNode(
            "camera",
            linkedMapOf("id" to "1", "label" to "Camera 1", "startTime" to "0", "endTime" to "2000"),
            listOf(
                XmlNode("transform", children = listOf(XmlNode("location", linkedMapOf("value" to "960,360,0")))),
                XmlNode("fov", linkedMapOf("value" to "60")),
            ),
        )
        val target = XmlNode(
            "shape",
            linkedMapOf("id" to "2", "label" to "Target", "startTime" to "0", "endTime" to "2000", "s" to ".rect"),
            listOf(XmlNode("transform", children = listOf(XmlNode("location", linkedMapOf("value" to "360,360,0"))))),
        )
        val scene = Scene(XmlNode("scene", linkedMapOf("width" to "720", "height" to "720", "fps" to "30", "totalTime" to "2000"), listOf(cam, target)))
        val aimed = scene.applyCameraLookAt(1L, 0, 2L)
        assertTrue(aimed.depthOrder)
        assertEquals(2L, aimed.layer(1L)!!.cameraLookAt())
        assertNull(aimed.layer(1L)!!.cameraOrbit())

        val (pos0, rot0) = aimed.orbitEffectiveCamera(aimed.layer(1L)!!, 0)
        assertEquals(960f, pos0[0], 0.01f)
        assertEquals(90f, rot0[1], 0.05f)
        assertEquals(0f, rot0[0], 0.05f)

        val moved = aimed.update(1L) { it.withTransform("location", 360f, -240f, -600f) }
        val (_, rot1) = moved.orbitEffectiveCamera(moved.layer(1L)!!, 0)
        assertEquals(0f, rot1[1], 0.05f)
        assertEquals(45f, rot1[0], 0.05f)

        val unbound = moved.applyCameraLookAt(1L, 0, null)
        val after = unbound.layer(1L)!!
        assertNull(after.cameraLookAt())
        assertEquals(45f, after.tilt[0], 0.05f)
        assertEquals(0f, after.tilt[1], 0.05f)
    }

    @Test
    fun batchKeyframeShiftDuplicateEasingAndDeleteWorkOnSingleAxis() {
        val base = shapeLayer(end = 2000)
            .withTransform("location", 0f, 50f, 0f)
            .at(0, 30)
            .withKeyframeToggled(PropRef.LocationX, "0.000000")
            .at(500, 30)
            .withLocationAxis(0, 100f)
            .at(1000, 30)
            .withLocationAxis(0, 200f)

        assertEquals(3, base.batchKeyframes(PropRef.LocationX).size)

        val shifted = base.shiftSelectedKeyframes(PropRef.LocationX, setOf(1, 2), 3, 30)
        val keysAfterShift = shifted.batchKeyframes(PropRef.LocationX)
        assertEquals(3, keysAfterShift.size)
        assertEquals(0f, keysAfterShift[0].t, 1e-4f)
        assertEquals(0.3f, keysAfterShift[1].t, 1e-4f)
        assertEquals(0.55f, keysAfterShift[2].t, 1e-4f)

        val duplicated = shifted.duplicateSelectedKeyframes(PropRef.LocationX, setOf(0, 1), 1500)
        assertEquals(5, duplicated.batchKeyframes(PropRef.LocationX).size)

        val ease = Easing("cubicBezier", listOf(0.42f, 0f, 0.58f, 1f))
        val eased = duplicated.applyEasingToSelectedKeyframes(PropRef.LocationX, setOf(1, 3), ease)
        assertEquals(ease.toString(), eased.batchKeyframes(PropRef.LocationX)[1].e)
        assertNull(eased.batchKeyframes(PropRef.LocationX)[2].e)

        val deletedAll = base.at(0, 30).deleteSelectedKeyframes(PropRef.LocationX, setOf(0, 1, 2))
        assertTrue(deletedAll.batchKeyframes(PropRef.LocationX).isEmpty())
        assertEquals(0f, deletedAll.at(0, 30).location[0], 1e-3f)
    }

    @Test
    fun customEasingPresetsEncodeAndDecodeRoundTrip() {
        val saved = listOf(
            app.absentmotion.library.SavedEasingPreset("Snappy", "cubicBezier 0.2 0.9 0.1 1.0"),
            app.absentmotion.library.SavedEasingPreset("BounceOut", "bounce 0.3 0.8"),
        )
        val encoded = encodeSavedEasingPresets(saved)
        val decoded = parseSavedEasingPresets(encoded)
        assertEquals(saved, decoded)
    }

    @Test
    fun projectMediaSlotsGroupsAndReplacesAcrossMainAndNestedScenes() {
        val imgA = MediaDeclaration(XmlNode("media", mapOf("uri" to "content://old/a.png", "type" to "image/png", "width" to "1080", "height" to "1080")))
        val imgB = MediaDeclaration(XmlNode("media", mapOf("uri" to "content://old/b.png", "type" to "image/png", "width" to "1080", "height" to "1080")))
        val replacement = MediaDeclaration(XmlNode("media", mapOf("uri" to "content://new/replaced.png", "type" to "image/png", "width" to "1080", "height" to "1080")))

        val clip1 = XmlNode("shape", linkedMapOf("id" to "10", "label" to "Hero 1", "startTime" to "0", "endTime" to "1000", "fillType" to "media", "fillImage" to "content://old/a.png", "s" to ".rect"))
        val nestedClip2 = XmlNode("shape", linkedMapOf("id" to "11", "label" to "Hero Nested", "startTime" to "500", "endTime" to "1500", "fillType" to "media", "fillImage" to "content://old/a.png", "s" to ".rect"))
        val nestedGroup = XmlNode("embedScene", linkedMapOf("id" to "12", "label" to "Precomp", "startTime" to "0", "endTime" to "2000"), listOf(XmlNode("scene", emptyMap(), listOf(nestedClip2))))
        val otherClip = XmlNode("shape", linkedMapOf("id" to "13", "label" to "Bg", "startTime" to "0", "endTime" to "2000", "fillType" to "media", "fillImage" to "content://old/b.png", "s" to ".rect"))

        val scene = Scene(XmlNode("scene", linkedMapOf("width" to "1080", "height" to "1080", "fps" to "30", "totalTime" to "2000"), listOf(imgA.node, imgB.node, clip1, nestedGroup, otherClip)))
        val slots = scene.projectMediaSlots()
        assertEquals(2, slots.size)
        assertEquals("content://old/a.png", slots[0].uri)
        assertEquals(2, slots[0].clipCount)
        assertEquals("content://old/b.png", slots[1].uri)
        assertEquals(1, slots[1].clipCount)

        val updated = scene.replaceMediaSlot("content://old/a.png", replacement)
        val afterSlots = updated.projectMediaSlots()
        assertEquals(2, afterSlots.size)
        assertEquals("content://new/replaced.png", afterSlots[0].uri)
        assertEquals(2, afterSlots[0].clipCount)
        assertEquals("content://old/b.png", afterSlots[1].uri)
        assertNull(updated.media("content://old/a.png"))
        assertNotNull(updated.media("content://new/replaced.png"))
    }

    @Test
    fun dockedValueCurveUpdatesSegmentBezierAndSpeedSamples() {
        val base = shapeLayer(end = 2000)
            .withTransform("location", 0f, 0f, 0f)
            .at(0, 30)
            .withKeyframeToggled(PropRef.LocationX, "0.000000")
            .at(1000, 30)
            .withLocationAxis(0, 400f)
            .at(2000, 30)
            .withLocationAxis(0, 400f)

        val bezier = Easing("cubicBezier", listOf(0.8f, 0f, 0.2f, 1f))
        val curved = base.withCurveSegmentEasing(PropRef.LocationX, 1, bezier)
        assertEquals(bezier.toString(), curved.element(PropRef.LocationX)!!.children.filter { it.name == "kf" }[1]["e"])

        val speeds = curved.channelSpeedSamples(PropRef.LocationX, 41)
        assertEquals(41, speeds.size)
        assertTrue(speeds[10] > speeds[35])
    }
}
