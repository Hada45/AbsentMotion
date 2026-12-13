package app.absentmotion.ui.editor.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.model.Easing
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.applyEasingToSelectedKeyframes
import app.absentmotion.model.batchKeyframes
import app.absentmotion.model.deleteSelectedKeyframes
import app.absentmotion.model.duplicateSelectedKeyframes
import app.absentmotion.model.floats
import app.absentmotion.model.shiftSelectedKeyframes
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.editor.PanelIcons
import app.absentmotion.ui.editor.TimelineMath
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am
import java.util.Locale

private val BatchTransformChannels = listOf(
    PropRef.LocationX to "X",
    PropRef.LocationY to "Y",
    PropRef.LocationZ to "Z",
    PropRef.TiltX to "ROT X",
    PropRef.TiltY to "ROT Y",
    PropRef.Rotation to "ROT Z",
)

private val BatchEasingChoices = listOf(
    R.string.easing_linear to Easing.Linear,
    R.string.easing_ease_in to Easing("cubicBezier", listOf(0.42f, 0f, 1f, 1f)),
    R.string.easing_ease_out to Easing("cubicBezier", listOf(0f, 0f, 0.58f, 1f)),
    R.string.easing_ease_in_out to Easing("cubicBezier", listOf(0.42f, 0f, 0.58f, 1f)),
)

private fun formatBatchValue(ref: PropRef, raw: String): String {
    val nums = floats(raw, FloatArray(0))
    if (nums.isEmpty()) return raw
    return if (ref == PropRef.Rotation) {
        String.format(Locale.US, "%.1f\u00B0", -nums[0])
    } else if (ref in PropRef.TiltAxes || ref == PropRef.Tilt) {
        nums.joinToString(", ") { String.format(Locale.US, "%.1f\u00B0", it) }
    } else {
        nums.joinToString(", ") { String.format(Locale.US, "%.1f", it) }
    }
}

@Composable
internal fun KeyframeBatchDialog(state: EditorState, layer: Layer, initialRef: PropRef?, onDismiss: () -> Unit) {
    val channels = remember(layer.id, initialRef) {
        val base = BatchTransformChannels.toMutableList()
        if (initialRef != null && base.none { it.first == initialRef }) {
            base.add(0, initialRef to initialRef.name.uppercase(Locale.US))
        }
        base
    }
    var channel by remember(layer.id) {
        mutableStateOf(
            initialRef?.takeIf { ref -> channels.any { it.first == ref } }
                ?: channels.firstOrNull { layer.batchKeyframes(it.first).isNotEmpty() }?.first
                ?: channels.first().first,
        )
    }
    val keys = layer.batchKeyframes(channel)
    var selected by remember(layer.id, channel, keys.size) { mutableStateOf(emptySet<Int>()) }
    val validSelected = selected.filter { it in keys.indices }.toSet()
    val hasSelection = validSelected.isNotEmpty()

    AppDialog(
        onDismissRequest = onDismiss,
        onClose = onDismiss,
        title = { Text(stringResource(R.string.keyframe_batch_title)) },
        containerColor = Am.Field,
        titleContentColor = Am.OnDark,
        textContentColor = Am.OnDark,
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((ref, label) in channels) {
                        val active = ref == channel
                        val count = layer.batchKeyframes(ref).size
                        BatchPill(
                            if (count > 0) "$label ($count)" else label,
                            active = active,
                            enabled = true,
                        ) {
                            channel = ref
                            selected = emptySet()
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.keyframe_batch_selected, validSelected.size, keys.size),
                        color = Am.Caption,
                        fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BatchPill(stringResource(R.string.keyframe_batch_select_all), active = false, enabled = keys.isNotEmpty()) {
                            selected = keys.indices.toSet()
                        }
                        BatchPill(stringResource(R.string.keyframe_batch_clear), active = false, enabled = hasSelection) {
                            selected = emptySet()
                        }
                    }
                }
                if (keys.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.PanelInset).padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.keyframe_batch_empty), color = Am.Caption, fontSize = 13.sp)
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(10.dp))
                            .background(Am.PanelInset).verticalScroll(rememberScrollState()).padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        keys.forEachIndexed { idx, kf ->
                            val isChecked = idx in validSelected
                            val frame = state.scene.frameAt(layer.timeOf(kf.t))
                            val tc = TimelineMath.timecode(frame, state.scene.fps)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                    .background(if (isChecked) Am.Accent.copy(alpha = 0.16f) else Am.Panel)
                                    .border(1.dp, if (isChecked) Am.Accent else Color.Transparent, RoundedCornerShape(8.dp))
                                    .clickable { selected = if (isChecked) validSelected - idx else validSelected + idx }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    Modifier.size(16.dp).clip(RoundedCornerShape(4.dp))
                                        .background(if (isChecked) Am.Accent else Am.Field),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isChecked) Icon(PanelIcons.Check, null, Modifier.size(12.dp), tint = Am.OnAccent)
                                }
                                Text(tc, color = if (isChecked) Am.Accent else Am.OnDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    formatBatchValue(channel, kf.v),
                                    Modifier.weight(1f),
                                    color = Am.Caption,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                Text(stringResource(R.string.keyframe_batch_nudge), color = Am.Caption, fontSize = 11.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (delta in listOf(-5, -1, 1, 5)) {
                        val tag = if (delta > 0) "+${delta}f" else "${delta}f"
                        BatchPill(tag, active = false, enabled = hasSelection, Modifier.weight(1f)) {
                            state.editSelected { it.shiftSelectedKeyframes(channel, validSelected, delta, state.scene.fps) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BatchPill(stringResource(R.string.keyframe_batch_duplicate), active = false, enabled = hasSelection, Modifier.weight(1f)) {
                        state.editSelected { it.duplicateSelectedKeyframes(channel, validSelected, state.sampleMs) }
                    }
                    BatchPill(stringResource(R.string.topbar_delete_layer), active = false, enabled = hasSelection, Modifier.weight(1f)) {
                        state.editSelected { it.deleteSelectedKeyframes(channel, validSelected) }
                        selected = emptySet()
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((labelRes, curve) in BatchEasingChoices) {
                        BatchPill(stringResource(labelRes), active = false, enabled = hasSelection && validSelected.any { it > 0 }) {
                            state.editSelected { it.applyEasingToSelectedKeyframes(channel, validSelected, curve) }
                        }
                    }
                }
            }
        },
        confirmButton = { DialogPill(stringResource(R.string.action_close), editor = true) { onDismiss() } },
    )
}

@Composable
private fun BatchPill(
    label: String,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        active -> Am.Accent.copy(alpha = 0.2f)
        else -> Am.PanelInset
    }
    val borderColor = if (active) Am.Accent else Color.Transparent
    Box(
        modifier.alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) Am.Accent else Am.OnDark,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
        )
    }
}
