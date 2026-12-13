package app.absentmotion.ui.editor.panels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.XmlNode
import app.absentmotion.model.finiteFloat
import app.absentmotion.model.floats
import app.absentmotion.model.formatFloats
import app.absentmotion.model.keyframes
import app.absentmotion.model.valueAt
import app.absentmotion.model.withKeyframes
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private val CurveChannels = listOf(
    PropRef.LocationX to "X",
    PropRef.LocationY to "Y",
    PropRef.LocationZ to "Z",
    PropRef.TiltX to "ROT X",
    PropRef.TiltY to "ROT Y",
    PropRef.Rotation to "ROT Z",
)

private fun PropRef.sign(): Float = if (this == PropRef.Rotation) -1f else 1f

private fun PropRef.indexInLayer(): Int = when (this) {
    PropRef.LocationX, PropRef.TiltX -> 0
    PropRef.LocationY, PropRef.TiltY -> 1
    PropRef.LocationZ -> 2
    else -> 0
}

private fun Layer.channelScalarAt(ref: PropRef, time: Float): Float {
    val el = effectiveElement(ref) ?: return 0f
    val arr = floats(el.valueAt(time), floatArrayOf(0f, 0f, 0f))
    val idx = if (el.name == ref.name) 0 else ref.indexInLayer()
    return (arr.getOrElse(idx) { 0f }) * ref.sign()
}

private fun Layer.channelKeys(ref: PropRef): List<Pair<Float, Float>> {
    val el = effectiveElement(ref) ?: return emptyList()
    val split = el.name == ref.name
    val idx = if (split) 0 else ref.indexInLayer()
    val sign = ref.sign()
    return el.keyframes.mapNotNull { k ->
        val num = floats(k.v, FloatArray(idx + 1)).getOrNull(idx) ?: return@mapNotNull null
        k.t to (num * sign)
    }
}

private fun Layer.withCurveKeyframeMoved(ref: PropRef, index: Int, newT: Float, newVal: Float): Layer {
    val base = when {
        ref in PropRef.LocationAxes && !hasSplitLocation -> splitLocation()
        ref in PropRef.TiltAxes && !hasSplitTilt -> splitTilt()
        else -> this
    }
    val el = base.element(ref) ?: return base
    val keys = el.keyframes.toMutableList()
    if (index !in keys.indices) return base
    val clampedT = newT.coerceIn(0f, 1f)
    val stored = newVal * ref.sign()
    val updated = keys[index].copy(t = clampedT, v = formatFloats(floatArrayOf(stored)))
    keys[index] = updated
    return base.withElement(ref, el.withKeyframes(keys.sortedBy { it.t }))
}

private fun Layer.withCurveKeyframeAdded(ref: PropRef): Layer {
    val base = when {
        ref in PropRef.LocationAxes && !hasSplitLocation -> splitLocation()
        ref in PropRef.TiltAxes && !hasSplitTilt -> splitTilt()
        else -> this
    }
    val existing = base.element(ref) ?: XmlNode(ref.name, linkedMapOf("value" to "0.000000"))
    val curVal = existing.valueAt(t) ?: "0.000000"
    val keys = existing.keyframes
    val next = if (keys.any { kotlin.math.abs(it.t - t) < 1e-4f }) existing
    else existing.withKeyframes(keys + Keyframe(t.coerceIn(0f, 1f), curVal))
    return base.withElement(ref, next)
}

@Composable
internal fun ValueCurveDialog(state: EditorState, layer: Layer, initialRef: PropRef?, onDismiss: () -> Unit) {
    var channel by remember(layer.id) {
        mutableStateOf(
            initialRef?.takeIf { r -> CurveChannels.any { it.first == r } }
                ?: CurveChannels.firstOrNull { layer.channelKeys(it.first).isNotEmpty() }?.first
                ?: PropRef.LocationX,
        )
    }
    val keys = layer.channelKeys(channel)
    val samples = remember(layer.node, channel) {
        FloatArray(96) { i -> layer.channelScalarAt(channel, i / 95f) }
    }
    val rawMin = min(samples.minOrNull() ?: 0f, keys.minOfOrNull { it.second } ?: 0f)
    val rawMax = max(samples.maxOrNull() ?: 0f, keys.maxOfOrNull { it.second } ?: 0f)
    val span = (rawMax - rawMin).let { if (it < 10f) 20f else it * 1.25f }
    val center = (rawMin + rawMax) * 0.5f
    val vMin = center - span * 0.5f
    val vMax = center + span * 0.5f

    val liveLayer by rememberUpdatedState(layer)
    val liveChannel by rememberUpdatedState(channel)
    val liveVMin by rememberUpdatedState(vMin)
    val liveVMax by rememberUpdatedState(vMax)

    AppDialog(
        onDismissRequest = onDismiss,
        onClose = onDismiss,
        title = { Text(stringResource(R.string.curve_editor_title)) },
        containerColor = Am.Field,
        titleContentColor = Am.OnDark,
        textContentColor = Am.OnDark,
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((ref, label) in CurveChannels) {
                        val active = ref == channel
                        val count = layer.channelKeys(ref).size
                        val text = if (count > 0) "$label ($count)" else label
                        Box(
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .background(if (active) Am.Accent.copy(alpha = 0.2f) else Am.PanelInset)
                                .border(1.dp, if (active) Am.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable { channel = ref }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(text, color = if (active) Am.Accent else Am.OnDark, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(String.format(Locale.US, "%.1f", vMax), color = Am.Caption, fontSize = 10.sp)
                    Text(stringResource(R.string.curve_editor_hint), color = Am.Caption, fontSize = 10.sp)
                    Text(String.format(Locale.US, "%.1f", vMin), color = Am.Caption, fontSize = 10.sp)
                }
                Canvas(
                    Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(10.dp))
                        .background(Am.Chosen).clipToBounds()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val pad = 14.dp.toPx()
                                val w = (size.width - 2f * pad).coerceAtLeast(1f)
                                val h = (size.height - 2f * pad).coerceAtLeast(1f)
                                val ch = liveChannel
                                val curKeys = liveLayer.channelKeys(ch)
                                val lo = liveVMin
                                val hi = liveVMax
                                fun ptOf(kt: Float, kv: Float): Offset {
                                    val px = pad + kt.coerceIn(0f, 1f) * w
                                    val py = pad + (1f - ((kv - lo) / (hi - lo).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)) * h
                                    return Offset(px, py)
                                }
                                val hit = curKeys.indices.minByOrNull { i ->
                                    val pt = ptOf(curKeys[i].first, curKeys[i].second)
                                    hypot(down.position.x - pt.x, down.position.y - pt.y)
                                }?.takeIf { i ->
                                    val pt = ptOf(curKeys[i].first, curKeys[i].second)
                                    hypot(down.position.x - pt.x, down.position.y - pt.y) <= 26.dp.toPx()
                                } ?: return@awaitEachGesture
                                down.consume()
                                drag(down.id) { change ->
                                    change.consume()
                                    val nt = ((change.position.x - pad) / w).coerceIn(0f, 1f)
                                    val nv = lo + (1f - ((change.position.y - pad) / h).coerceIn(0f, 1f)) * (hi - lo)
                                    state.editSelected(key = "value-curve") { l -> l.withCurveKeyframeMoved(ch, hit, nt, nv) }
                                }
                                state.endGesture()
                            }
                        },
                ) {
                    val pad = 14.dp.toPx()
                    val w = (size.width - 2f * pad).coerceAtLeast(1f)
                    val h = (size.height - 2f * pad).coerceAtLeast(1f)
                    for (step in 0..4) {
                        val y = pad + h * step / 4f
                        drawLine(Am.OnDark.copy(alpha = 0.08f), Offset(pad, y), Offset(pad + w, y), 1.dp.toPx())
                    }
                    val playX = pad + layer.t.coerceIn(0f, 1f) * w
                    drawLine(
                        Am.OnDark.copy(alpha = 0.45f),
                        Offset(playX, pad),
                        Offset(playX, pad + h),
                        1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)),
                    )
                    val path = Path()
                    val range = (vMax - vMin).coerceAtLeast(1e-4f)
                    for (i in samples.indices) {
                        val x = pad + (i / (samples.size - 1f)) * w
                        val y = pad + (1f - ((samples[i] - vMin) / range)) * h
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, Am.Accent, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    for ((kt, kv) in keys) {
                        val cx = pad + kt.coerceIn(0f, 1f) * w
                        val cy = pad + (1f - ((kv - vMin) / range)) * h
                        drawCircle(Am.Field, 6.dp.toPx(), Offset(cx, cy))
                        drawCircle(Am.Accent, 4.5.dp.toPx(), Offset(cx, cy))
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        String.format(Locale.US, "%s: %.1f", stringResource(R.string.curve_editor_now), layer.channelScalarAt(channel, layer.t)),
                        color = Am.OnDark,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(Am.Accent.copy(alpha = 0.18f))
                            .border(1.dp, Am.Accent, RoundedCornerShape(8.dp))
                            .clickable { state.editSelected { it.withCurveKeyframeAdded(channel) } }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.curve_editor_add_key), color = Am.Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = { DialogPill(stringResource(R.string.action_close), editor = true) { onDismiss() } },
    )
}
