package app.absentmotion

import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.applyCameraOrbit
import app.absentmotion.model.cameraOrbit
import app.absentmotion.model.localMoveStep
import app.absentmotion.model.orbitEffectiveCamera
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraOrbitTest {
    private fun makeScene(targetRotY: Float = 0f, camPos: String = "360,360,-600"): Scene {
        val cam = XmlNode(
            "camera",
            linkedMapOf("id" to "1", "label" to "Camera 1", "startTime" to "0", "endTime" to "4000"),
            listOf(
                XmlNode("transform", children = listOf(XmlNode("location", linkedMapOf("value" to camPos)))),
                XmlNode("fov", linkedMapOf("value" to "60")),
            ),
        )
        val target = XmlNode(
            "shape",
            linkedMapOf("id" to "2", "label" to "Target", "startTime" to "0", "endTime" to "4000", "s" to ".rect"),
            listOf(
                XmlNode(
                    "transform",
                    children = listOf(
                        XmlNode("location", linkedMapOf("value" to "360,360,0")),
                        XmlNode("tilt", linkedMapOf("value" to "0,$targetRotY")),
                    ),
                ),
            ),
        )
        return Scene(XmlNode("scene", linkedMapOf("width" to "720", "height" to "720", "fps" to "30", "totalTime" to "4000"), listOf(cam, target)))
    }

    @Test
    fun localMoveStepTransformsCameraAndLayerAxes() {
        val camZ = localMoveStep(isCamera = true, tiltX = 0f, tiltY = 90f, rawRotZ = 0f, dx = 0f, dy = 0f, dz = 100f)
        assertEquals(-100f, camZ[0], 0.01f)
        assertEquals(0f, camZ[1], 0.01f)
        assertEquals(0f, camZ[2], 0.01f)

        val camX = localMoveStep(isCamera = true, tiltX = 0f, tiltY = 90f, rawRotZ = 0f, dx = 100f, dy = 0f, dz = 0f)
        assertEquals(0f, camX[0], 0.01f)
        assertEquals(0f, camX[1], 0.01f)
        assertEquals(100f, camX[2], 0.01f)

        val layerX = localMoveStep(isCamera = false, tiltX = 0f, tiltY = 0f, rawRotZ = 90f, dx = 50f, dy = 0f, dz = 0f)
        assertEquals(0f, layerX[0], 0.01f)
        assertEquals(50f, layerX[1], 0.01f)
        assertEquals(0f, layerX[2], 0.01f)
    }

    @Test
    fun orbitBindFollowsRelativeTarget360AndUnbindsWithoutJump() {
        val s0 = makeScene(targetRotY = 0f)
        val bound = s0.applyCameraOrbit(
            cameraId = 1L,
            timeMs = 0,
            enabled = true,
            targetId = 2L,
            px = true,
            py = false,
            pz = true,
            rx = false,
            ry = true,
            rz = false,
        )
        assertTrue(bound.depthOrder)
        assertNotNull(bound.layer(1L)!!.cameraOrbit())

        val (bindPos, bindRot) = bound.orbitEffectiveCamera(bound.layer(1L)!!, 0)
        assertEquals(360f, bindPos[0], 0.01f)
        assertEquals(360f, bindPos[1], 0.01f)
        assertEquals(-600f, bindPos[2], 0.01f)
        assertEquals(0f, bindRot[1], 0.01f)

        val movedTarget = bound.update(2L) { l ->
            l.withTransform("location", 460f, 500f, 100f).withTilt(0f, 90f)
        }
        val (p90, r90) = movedTarget.orbitEffectiveCamera(movedTarget.layer(1L)!!, 0)
        assertEquals(1060f, p90[0], 0.05f)
        assertEquals(360f, p90[1], 0.05f)
        assertEquals(100f, p90[2], 0.05f)
        assertEquals(90f, r90[1], 0.05f)

        val rotated180 = movedTarget.update(2L) { l ->
            l.withTransform("location", 360f, 360f, 0f).withTilt(0f, 180f)
        }
        val (p180, r180) = rotated180.orbitEffectiveCamera(rotated180.layer(1L)!!, 0)
        assertEquals(360f, p180[0], 0.05f)
        assertEquals(360f, p180[1], 0.05f)
        assertEquals(600f, p180[2], 0.05f)
        assertEquals(180f, kotlin.math.abs(r180[1]), 0.05f)

        val rotated360 = movedTarget.update(2L) { l ->
            l.withTransform("location", 360f, 360f, 0f).withTilt(0f, 360f)
        }
        val (p360, r360) = rotated360.orbitEffectiveCamera(rotated360.layer(1L)!!, 0)
        assertEquals(360f, p360[0], 0.05f)
        assertEquals(360f, p360[1], 0.05f)
        assertEquals(-600f, p360[2], 0.05f)
        assertEquals(0f, r360[1], 0.05f)

        val unbound = movedTarget.applyCameraOrbit(
            cameraId = 1L,
            timeMs = 0,
            enabled = false,
            targetId = 2L,
            px = true,
            py = false,
            pz = true,
            rx = false,
            ry = true,
            rz = false,
        )
        val camAfter = unbound.layer(1L)!!
        assertNull(camAfter.cameraOrbit())
        assertEquals(1060f, camAfter.location[0], 0.05f)
        assertEquals(360f, camAfter.location[1], 0.05f)
        assertEquals(100f, camAfter.location[2], 0.05f)
        assertEquals(90f, camAfter.tilt[1], 0.05f)
    }
}
