package app.absentmotion.model

import kotlin.math.abs
import kotlin.math.roundToInt

private fun Layer.preparedForAxis(ref: PropRef): Layer = when {
    ref in PropRef.LocationAxes && !hasSplitLocation -> splitLocation()
    ref in PropRef.TiltAxes && !hasSplitTilt -> splitTilt()
    else -> this
}

fun Layer.batchKeyframes(ref: PropRef): List<Keyframe> = effectiveElement(ref)?.keyframes ?: emptyList()

fun Layer.shiftSelectedKeyframes(ref: PropRef, indices: Set<Int>, deltaFrames: Int, fps: Int): Layer {
    if (indices.isEmpty() || deltaFrames == 0) return this
    val base = preparedForAxis(ref)
    val el = base.element(ref) ?: return base
    val keys = el.keyframes
    if (keys.isEmpty()) return base
    val length = (endTime - startTime).coerceAtLeast(1).toFloat()
    val dt = deltaFrames * (1000f / fps.coerceAtLeast(1)) / length
    val kept = keys.filterIndexed { i, _ -> i !in indices }
    val shifted = keys.filterIndexed { i, _ -> i in indices }.map { it.copy(t = (it.t + dt).coerceIn(0f, 1f)) }
    val untouched = kept.filter { k -> shifted.none { abs(it.t - k.t) < 1e-4f } }
    val merged = (untouched + shifted).sortedBy { it.t }.distinctBy { (it.t * 100000f).roundToInt() }
    return base.withElement(ref, el.withKeyframes(merged))
}

fun Layer.duplicateSelectedKeyframes(ref: PropRef, indices: Set<Int>, targetTimeMs: Int): Layer {
    if (indices.isEmpty()) return this
    val base = preparedForAxis(ref)
    val el = base.element(ref) ?: return base
    val keys = el.keyframes
    val picked = keys.filterIndexed { i, _ -> i in indices }
    if (picked.isEmpty()) return base
    val length = (endTime - startTime).coerceAtLeast(1).toFloat()
    val anchorT = ((targetTimeMs - startTime) / length).coerceIn(0f, 1f)
    val firstT = picked.first().t
    val clones = picked.map { it.copy(t = (anchorT + (it.t - firstT)).coerceIn(0f, 1f)) }
    val untouched = keys.filter { k -> clones.none { abs(it.t - k.t) < 1e-4f } }
    val merged = (untouched + clones).sortedBy { it.t }.distinctBy { (it.t * 100000f).roundToInt() }
    return base.withElement(ref, el.withKeyframes(merged))
}

fun Layer.deleteSelectedKeyframes(ref: PropRef, indices: Set<Int>): Layer {
    if (indices.isEmpty()) return this
    val base = preparedForAxis(ref)
    val el = base.element(ref) ?: return base
    val keys = el.keyframes
    if (keys.isEmpty()) return base
    val remaining = keys.filterIndexed { i, _ -> i !in indices }
    val nextNode = if (remaining.isEmpty()) {
        val static = el.valueAt(t) ?: keys.first().v
        el.copy(children = el.children.filterNot { it.name == "kf" }).with("value", static)
    } else {
        el.withKeyframes(remaining)
    }
    return base.withElement(ref, nextNode)
}

fun Layer.applyEasingToSelectedKeyframes(ref: PropRef, indices: Set<Int>, easing: Easing): Layer {
    if (indices.isEmpty()) return this
    val base = preparedForAxis(ref)
    val el = base.element(ref) ?: return base
    val keys = el.keyframes
    if (keys.size < 2) return base
    val text = easing.takeUnless { it.isLinear }?.toString()
    val next = keys.mapIndexed { i, k -> if (i > 0 && i in indices) k.copy(e = text) else k }
    return base.withElement(ref, el.withKeyframes(next))
}
