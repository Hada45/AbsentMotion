package app.absentmotion.model

import app.absentmotion.editor.place
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

data class CameraOrbitConfig(
    val targetId: Long,
    val px: Boolean = true,
    val py: Boolean = true,
    val pz: Boolean = true,
    val rx: Boolean = false,
    val ry: Boolean = false,
    val rz: Boolean = false,
    val anchorPos: FloatArray = floatArrayOf(0f, 0f, 0f),
    val anchorRot: FloatArray = floatArrayOf(0f, 0f, 0f),
)

private val OrbitIdentity = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)

private fun orbitSpin(axis: Int, degrees: Double): DoubleArray {
    val r = Math.toRadians(degrees)
    val c = cos(r)
    val s = sin(r)
    return when (axis) {
        0 -> doubleArrayOf(1.0, 0.0, 0.0, 0.0, c, -s, 0.0, s, c)
        1 -> doubleArrayOf(c, 0.0, s, 0.0, 1.0, 0.0, -s, 0.0, c)
        else -> doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, 1.0)
    }
}

private fun orbitMul(a: DoubleArray, b: DoubleArray) =
    DoubleArray(9) { i -> (0..2).sumOf { k -> a[i / 3 * 3 + k] * b[k * 3 + i % 3] } }

private fun DoubleArray.orbitOn(x: Double, y: Double, z: Double) =
    DoubleArray(3) { i -> this[3 * i] * x + this[3 * i + 1] * y + this[3 * i + 2] * z }

fun cameraBasis(tiltX: Float, tiltY: Float, rawRotZ: Float): DoubleArray =
    orbitMul(orbitMul(orbitSpin(1, -tiltY.toDouble()), orbitSpin(0, -tiltX.toDouble())), orbitSpin(2, rawRotZ.toDouble()))

fun layerBasis(tiltX: Float, tiltY: Float, rawRotZ: Float): DoubleArray =
    orbitMul(orbitSpin(2, rawRotZ.toDouble()), orbitMul(orbitSpin(1, -tiltY.toDouble()), orbitSpin(0, -tiltX.toDouble())))

fun localMoveStep(
    isCamera: Boolean,
    tiltX: Float,
    tiltY: Float,
    rawRotZ: Float,
    dx: Float,
    dy: Float,
    dz: Float,
): FloatArray {
    val basis = if (isCamera) cameraBasis(tiltX, tiltY, rawRotZ) else layerBasis(tiltX, tiltY, rawRotZ)
    val out = basis.orbitOn(dx.toDouble(), dy.toDouble(), dz.toDouble())
    return floatArrayOf(out[0].toFloat(), out[1].toFloat(), out[2].toFloat())
}

fun decomposeCameraBasis(m: DoubleArray, nearRotZ: Float, nearTiltY: Float): FloatArray {
    val sX = (-m[5]).coerceIn(-1.0, 1.0)
    val pitch = asin(sX)
    val cX = cos(pitch)
    val yaw: Double
    val roll: Double
    if (abs(cX) > 1e-6) {
        yaw = atan2(m[2], m[8])
        roll = atan2(m[3], m[4])
    } else {
        yaw = atan2(-m[6], m[0])
        roll = 0.0
    }
    val tx = (-Math.toDegrees(pitch)).toFloat()
    val rawTy = (-Math.toDegrees(yaw)).toFloat()
    val rawRz = Math.toDegrees(roll).toFloat()
    val ty = rawTy + (360f * round(((nearTiltY - rawTy) / 360f).toDouble())).toFloat()
    val rz = rawRz + (360f * round(((nearRotZ - rawRz) / 360f).toDouble())).toFloat()
    return floatArrayOf(tx, ty, rz)
}

fun Layer.cameraOrbit(): CameraOrbitConfig? {
    val child = node.child("orbit") ?: return null
    val targetId = child["target"]?.toLongOrNull()?.takeIf { it > 0L } ?: return null
    return CameraOrbitConfig(
        targetId = targetId,
        px = child["px"] != "0",
        py = child["py"] != "0",
        pz = child["pz"] != "0",
        rx = child["rx"] == "1",
        ry = child["ry"] == "1",
        rz = child["rz"] == "1",
        anchorPos = floats(child["anchorPos"], floatArrayOf(0f, 0f, 0f)),
        anchorRot = floats(child["anchorRot"], floatArrayOf(0f, 0f, 0f)),
    )
}

fun Layer.withCameraOrbit(config: CameraOrbitConfig?): Layer {
    if (config == null) return copy(node = node.withChild("orbit", null))
    val attrs = linkedMapOf(
        "target" to config.targetId.toString(),
        "px" to if (config.px) "1" else "0",
        "py" to if (config.py) "1" else "0",
        "pz" to if (config.pz) "1" else "0",
        "rx" to if (config.rx) "1" else "0",
        "ry" to if (config.ry) "1" else "0",
        "rz" to if (config.rz) "1" else "0",
        "anchorPos" to formatFloats(config.anchorPos),
        "anchorRot" to formatFloats(config.anchorRot),
    )
    return copy(node = node.withChild("orbit", XmlNode("orbit", attrs)))
}

fun Scene.orbitTargets(cameraId: Long): List<Layer> =
    layers.filter { it.id != cameraId && it.kind != "camera" && it.kind != "audio" }

fun Scene.effectiveEuler(layer: Layer, timeMs: Int, depth: Int = 0): FloatArray {
    val at = layer.at(timeMs, fps)
    val tilt = at.tilt
    val rotZ = at.transform("rotation", 0f)[0]
    if (depth >= 16) return floatArrayOf(tilt[0], tilt[1], rotZ)
    val parent = layer.node["parent"]?.toLongOrNull()?.takeIf { it != layer.id }?.let { id -> layers.firstOrNull { it.id == id } }
        ?: return floatArrayOf(tilt[0], tilt[1], rotZ)
    val pe = effectiveEuler(parent, timeMs, depth + 1)
    return floatArrayOf(tilt[0] + pe[0], tilt[1] + pe[1], rotZ + pe[2])
}

fun Scene.orbitEffectiveCamera(camera: Layer, timeMs: Int): Pair<FloatArray, FloatArray> {
    val at = camera.at(timeMs, fps)
    val loc = at.location
    val tilt = at.tilt
    val rotZ = at.transform("rotation", 0f)[0]
    val ownPos = floatArrayOf(loc[0], loc[1], loc[2])
    val ownEuler = floatArrayOf(tilt[0], tilt[1], rotZ)
    val orb = camera.cameraOrbit() ?: return ownPos to ownEuler
    val target = layer(orb.targetId)?.takeIf { it.id != camera.id } ?: return ownPos to ownEuler
    val tp = place(target, timeMs)
    val te = effectiveEuler(target, timeMs)
    val dpx = if (orb.px) tp.x - orb.anchorPos[0] else 0f
    val dpy = if (orb.py) tp.y - orb.anchorPos[1] else 0f
    val dpz = if (orb.pz) tp.z - orb.anchorPos[2] else 0f
    val drx = if (orb.rx) te[0] - orb.anchorRot[0] else 0f
    val dry = if (orb.ry) te[1] - orb.anchorRot[1] else 0f
    val drz = if (orb.rz) te[2] - orb.anchorRot[2] else 0f
    val orbitRot = cameraBasis(drx, dry, drz)
    val off = orbitRot.orbitOn(
        (ownPos[0] - orb.anchorPos[0]).toDouble(),
        (ownPos[1] - orb.anchorPos[1]).toDouble(),
        (ownPos[2] - orb.anchorPos[2]).toDouble(),
    )
    val effPos = floatArrayOf(
        orb.anchorPos[0] + dpx + off[0].toFloat(),
        orb.anchorPos[1] + dpy + off[1].toFloat(),
        orb.anchorPos[2] + dpz + off[2].toFloat(),
    )
    val effBasis = if (drx != 0f || dry != 0f || drz != 0f) orbitMul(orbitRot, cameraBasis(tilt[0], tilt[1], rotZ)) else OrbitIdentity
    val effEuler = if (drx != 0f || dry != 0f || drz != 0f) decomposeCameraBasis(effBasis, rotZ, tilt[1]) else ownEuler
    return effPos to effEuler
}

fun Scene.applyCameraOrbit(
    cameraId: Long,
    timeMs: Int,
    enabled: Boolean,
    targetId: Long?,
    px: Boolean,
    py: Boolean,
    pz: Boolean,
    rx: Boolean,
    ry: Boolean,
    rz: Boolean,
): Scene {
    val camera = layer(cameraId)?.takeIf { it.kind == "camera" } ?: return this
    val hadOrbit = camera.cameraOrbit() != null
    val (effPos, effEuler) = orbitEffectiveCamera(camera, timeMs)
    fun baked(base: Layer): Layer = base.at(timeMs, fps)
        .withTransform("location", effPos[0], effPos[1], effPos[2])
        .withTilt(effEuler[0], effEuler[1])
        .withTransform("rotation", effEuler[2])
    if (!enabled || targetId == null) {
        return update(cameraId) { l -> (if (hadOrbit) baked(l) else l).withCameraOrbit(null) }
    }
    val target = layer(targetId)?.takeIf { it.id != cameraId } ?: return this
    val tp = place(target, timeMs)
    val te = effectiveEuler(target, timeMs)
    val config = CameraOrbitConfig(
        targetId = targetId,
        px = px,
        py = py,
        pz = pz,
        rx = rx,
        ry = ry,
        rz = rz,
        anchorPos = floatArrayOf(tp.x, tp.y, tp.z),
        anchorRot = floatArrayOf(te[0], te[1], te[2]),
    )
    val withDepth = if ((rx || ry || rz) && !depthOrder) withDepthOrder(true) else this
    return withDepth.update(cameraId) { l -> (if (hadOrbit) baked(l) else l).withCameraOrbit(config) }
}
