package app.absentmotion.ui.editor

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.media.mediaDeclaration
import app.absentmotion.model.ProjectMediaSlot
import app.absentmotion.model.projectMediaSlots
import app.absentmotion.model.replaceMediaSlot
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.launch

@Composable
internal fun MediaSlotsDialog(state: EditorState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val slots = remember(state.scene.node) { state.scene.projectMediaSlots() }
    var pendingSlot by remember { mutableStateOf<ProjectMediaSlot?>(null) }
    val currentPending by rememberUpdatedState(pendingSlot)

    val picker = app.absentmotion.platform.rememberMediaPicker { uri ->
        val slot = currentPending ?: return@rememberMediaPicker
        pendingSlot = null
        if (uri == null) return@rememberMediaPicker
        scope.launch {
            val media = mediaDeclaration(context, uri)
            if (media == null) {
                Toast.makeText(
                    context,
                    mediaTroubleOf(context, uri) ?: context.getString(R.string.library_err_unsupported_type),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                state.edit { it.replaceMediaSlot(slot.uri, media) }
            }
        }
    }

    AppDialog(
        onDismissRequest = onDismiss,
        onClose = onDismiss,
        title = { Text(stringResource(R.string.media_slots_title)) },
        containerColor = Am.Field,
        titleContentColor = Am.OnDark,
        textContentColor = Am.OnDark,
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.media_slots_subtitle), color = Am.Caption, fontSize = 12.sp, lineHeight = 16.sp)
                if (slots.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.PanelInset).padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(stringResource(R.string.media_slots_empty), color = Am.Caption, fontSize = 13.sp)
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (slot in slots) {
                            val picture by produceState<ImageBitmap?>(null, slot.uri, slot.isVideo) {
                                value = app.absentmotion.platform.slotPicture(context, slot.uri, slot.isVideo)
                            }
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.PanelInset)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Am.Panel),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (picture != null) {
                                        Image(picture!!, null, Modifier.size(44.dp), contentScale = ContentScale.Crop)
                                    } else {
                                        Text(
                                            if (slot.isVideo) "VID" else "IMG",
                                            color = Am.Caption,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        slot.firstLabel,
                                        color = Am.OnDark,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        stringResource(R.string.media_slots_clips, slot.clipCount),
                                        color = Am.Caption,
                                        fontSize = 11.sp,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier.clip(RoundedCornerShape(8.dp))
                                        .background(Am.Accent.copy(alpha = 0.18f))
                                        .clickable {
                                            pendingSlot = slot
                                            picker.launch()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.media_slots_replace),
                                        color = Am.Accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { DialogPill(stringResource(R.string.action_close), editor = true) { onDismiss() } },
    )
}
