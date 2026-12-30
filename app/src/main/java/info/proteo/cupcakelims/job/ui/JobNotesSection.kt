package info.proteo.cupcakelims.job.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StrikethroughS
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import info.proteo.cupcakelims.data.db.InstanceMetadataEntity
import info.proteo.cupcakelims.job.data.JobNoteEntity
import info.proteo.cupcakelims.job.data.JobNoteRole
import info.proteo.cupcakelims.session.data.WebVTTFormatter
import info.proteo.cupcakelims.session.ui.AddAnnotationSheet
import info.proteo.cupcakelims.session.ui.AnnotationKind
import info.proteo.cupcakelims.session.ui.AudioRecorderDialog
import info.proteo.cupcakelims.session.ui.SketchCanvasDialog
import info.proteo.cupcakelims.session.ui.SketchPreviewDialog
import info.proteo.cupcakelims.session.ui.VideoRecorderDialog
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobEntity
import info.proteo.cupcakelims.transcription.queue.TranscriptionJobState
import info.proteo.cupcakelims.ui.restored.LocalLocksServerRecords
import info.proteo.cupcakelims.ui.text.htmlToPlainText
import java.text.DateFormat
import java.util.Date

val JobNoteKinds = listOf(
    AnnotationKind.TEXT,
    AnnotationKind.PHOTO,
    AnnotationKind.VIDEO,
    AnnotationKind.RECORD_VIDEO,
    AnnotationKind.AUDIO,
    AnnotationKind.SKETCH
)

@Composable
fun JobNotesSection(
    jobClientId: String,
    viewModel: JobNotesViewModel = hiltViewModel<JobNotesViewModel, JobNotesViewModel.Factory>(
        key = "jobNotes:$jobClientId",
        creationCallback = { factory -> factory.create(jobClientId) }
    )
) {
    val job by viewModel.job.collectAsState()
    val notes by viewModel.notes.collectAsState()
    val account by viewModel.account.collectAsState()
    val transcriptionJobs by viewModel.transcriptionJobs.collectAsState()
    val transcribingIds by viewModel.transcribingAnnotationIds.collectAsState()
    val spokenLanguage by viewModel.spokenLanguage.collectAsState()
    val locked = LocalLocksServerRecords.current
    val current = job ?: return
    var showAddSheet by remember { mutableStateOf(false) }

    LaunchedEffect(current.serverId) {
        if (current.serverId != null && !locked) viewModel.refresh()
    }

    val visible = if (viewModel.showsCrossedOut) notes else notes.filterNot { it.scratched }
    val canAdd = !locked && viewModel.canAdd(current, account)
    val choosesRole = viewModel.isOwner(current, account) && viewModel.isAssignedStaff(current, account)

    Column(modifier = Modifier.fillMaxWidth().testTag("jobNotesSection")) {
        Text(
            "Notes",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() }
        )
        Text(
            "Requesters and the core staff working on this job can both see these notes.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(roleIndicatorColor(JobNoteRole.USER.wireValue), CircleShape)
                )
                Text("Requester", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(roleIndicatorColor(JobNoteRole.STAFF.wireValue), CircleShape)
                )
                Text("Core Staff", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (choosesRole && canAdd) {
            Text("Post as", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().testTag("jobNotePostingRolePicker")) {
                JobNoteRole.entries.forEachIndexed { index, role ->
                    SegmentedButton(
                        selected = viewModel.postingRole == role,
                        onClick = { viewModel.postingRole = role },
                        shape = SegmentedButtonDefaults.itemShape(index, JobNoteRole.entries.size),
                        modifier = Modifier.testTag("jobNoteRole_${role.wireValue}")
                    ) { Text(roleLabel(role.wireValue)) }
                }
            }
        }
        if (visible.isEmpty()) {
            Text(
                if (notes.isEmpty()) "No notes yet." else "All notes are crossed out.",
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(vertical = 8.dp).testTag("jobNotesEmpty")
            )
        }
        visible.forEach { note ->
            JobNoteRow(
                note = note,
                account = account,
                viewModel = viewModel,
                locked = locked,
                deviceJob = transcriptionJobs[note.clientId],
                isServerTranscribing = note.annotationServerId != null && transcribingIds.contains(note.annotationServerId)
            )
        }
        if (notes.any { it.scratched }) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Text("Show crossed-out notes", modifier = Modifier.weight(1f))
                Switch(
                    checked = viewModel.showsCrossedOut,
                    onCheckedChange = { viewModel.showsCrossedOut = it },
                    modifier = Modifier.testTag("jobNotesShowCrossedOut")
                )
            }
        }
        if (canAdd) {
            TextButton(onClick = { showAddSheet = true }, enabled = !viewModel.isSaving, modifier = Modifier.testTag("addJobNoteButton")) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text(" Add note")
            }
        }
    }

    if (showAddSheet) {
        AddAnnotationSheet(
            onDismiss = { showAddSheet = false },
            onPick = { kind ->
                showAddSheet = false
                when (kind) {
                    AnnotationKind.TEXT -> viewModel.openTextDialog()
                    AnnotationKind.AUDIO -> viewModel.openAudioDialog()
                    AnnotationKind.SKETCH -> viewModel.openSketchDialog()
                    AnnotationKind.RECORD_VIDEO -> viewModel.openVideoRecorder()
                    else -> Unit
                }
            },
            photoPicker = { bytes ->
                showAddSheet = false
                viewModel.savePhoto(bytes)
            },
            videoPicker = { bytes, ext ->
                showAddSheet = false
                viewModel.savePickedVideo(bytes, ext)
            },
            kinds = JobNoteKinds
        )
    }

    if (viewModel.isShowingTextDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissTextDialog,
            title = { Text("Add Note") },
            text = {
                OutlinedTextField(
                    value = viewModel.noteText,
                    onValueChange = { viewModel.noteText = it },
                    label = { Text("Note") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("jobNoteTextField")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::saveText,
                    enabled = viewModel.noteText.isNotBlank(),
                    modifier = Modifier.testTag("saveJobNoteButton")
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissTextDialog) { Text("Cancel") } }
        )
    }

    if (viewModel.isShowingAudioDialog) {
        AudioRecorderDialog(
            onSave = { file, duration, translate -> viewModel.saveAudio(file, duration, translate) },
            spokenLanguageCode = spokenLanguage,
            transcribesOnDevice = viewModel.audioTranscribesOnDevice,
            translationAvailable = viewModel.translationAvailable,
            onDismiss = viewModel::dismissAudioDialog
        )
    }

    if (viewModel.isShowingSketchDialog) {
        SketchCanvasDialog(onSave = viewModel::saveSketch, onDismiss = viewModel::dismissSketchDialog)
    }

    if (viewModel.isShowingVideoRecorder) {
        VideoRecorderDialog(onSave = viewModel::saveRecordedVideo, onDismiss = viewModel::dismissVideoRecorder)
    }

    if (viewModel.sketchPreview != null || viewModel.sketchPreviewErrorMessage != null) {
        SketchPreviewDialog(
            sketchJson = viewModel.sketchPreview,
            errorMessage = viewModel.sketchPreviewErrorMessage,
            onDismiss = viewModel::dismissSketchPreview
        )
    }

    viewModel.notePendingDelete?.let {
        AlertDialog(
            onDismissRequest = { viewModel.notePendingDelete = null },
            title = { Text("Delete Note?") },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete, modifier = Modifier.testTag("confirmDeleteJobNoteButton")) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { viewModel.notePendingDelete = null }) { Text("Cancel") } }
        )
    }

    viewModel.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.errorMessage = null },
            title = { Text("Notes") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { viewModel.errorMessage = null }) { Text("OK") } }
        )
    }
}

private fun roleLabel(role: String): String = if (role == JobNoteRole.STAFF.wireValue) "Core Staff" else "Requester"

@Composable
private fun roleIndicatorColor(role: String): Color =
    if (role == JobNoteRole.STAFF.wireValue) Color(0xFFEF6C00) else MaterialTheme.colorScheme.primary

private fun kindIcon(type: String): ImageVector = when (type) {
    "image" -> Icons.Outlined.Photo
    "video" -> Icons.Outlined.Videocam
    "audio" -> Icons.Outlined.Mic
    "sketch" -> Icons.Outlined.Brush
    else -> Icons.Outlined.Notes
}

private fun kindLabel(type: String): String = when (type) {
    "image" -> "Photo"
    "video" -> "Video"
    "audio" -> "Audio note"
    "sketch" -> "Sketch"
    "file" -> "File"
    else -> "Note"
}

@Composable
private fun JobNoteRow(
    note: JobNoteEntity,
    account: InstanceMetadataEntity?,
    viewModel: JobNotesViewModel,
    locked: Boolean,
    deviceJob: TranscriptionJobEntity?,
    isServerTranscribing: Boolean
) {
    val context = LocalContext.current
    val tag = note.clientId.lowercase()
    val isMediaType = note.annotationType in setOf("image", "video", "audio", "sketch", "file")
    val canChange = !locked && (note.serverId == null || note.canEdit)
    val canRemove = !locked && (note.serverId == null || note.canDelete)
    val canRetranscribe = !locked && viewModel.canRetranscribe(note, account)

    fun openExternally(mime: String) {
        val url = note.fileUrl ?: return
        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), mime)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    ListItem(
        modifier = Modifier.fillMaxWidth().alpha(if (note.scratched) 0.5f else 1f).testTag("jobNoteRow_$tag"),
        leadingContent = { Icon(kindIcon(note.annotationType), contentDescription = null) },
        headlineContent = {
            val headline = if (isMediaType) kindLabel(note.annotationType) else htmlToPlainText(note.annotationText).ifBlank { kindLabel(note.annotationType) }
            Text(headline, textDecoration = if (note.scratched) TextDecoration.LineThrough else null)
        },
        supportingContent = {
            Column {
                when (note.annotationType) {
                    "image" -> {
                        val model: Any? = note.fileUrl ?: viewModel.localFile(note)
                        if (model != null) {
                            AsyncImage(
                                model = model,
                                contentDescription = "Photo note",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(160.dp).padding(top = 6.dp)
                            )
                        }
                    }
                    "sketch" -> note.fileUrl?.let { url ->
                        TextButton(onClick = { viewModel.viewSketch(url) }, contentPadding = PaddingValues(0.dp)) {
                            Icon(Icons.Outlined.Visibility, contentDescription = null)
                            Text(" View sketch")
                        }
                    }
                    "audio", "video" -> {
                        if (note.fileUrl != null) {
                            TextButton(
                                onClick = { openExternally(if (note.annotationType == "audio") "audio/*" else "video/*") },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                Text(if (note.annotationType == "audio") " Play audio" else " Play video")
                            }
                        }
                        when {
                            deviceJob != null -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.testTag("deviceTranscriptionStatus_$tag")
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Text(
                                    if (deviceJob.state == TranscriptionJobState.RUNNING.name) "  Transcribing on this device…"
                                    else "  Waiting to transcribe on this device…",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                TextButton(onClick = { viewModel.cancelDeviceTranscription(note) }) { Text("Cancel") }
                            }
                            isServerTranscribing || viewModel.retranscribingClientId == note.clientId -> Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Text("  Transcribing…", style = MaterialTheme.typography.bodySmall)
                            }
                            else -> {
                                Text(
                                    note.transcription?.let { WebVTTFormatter.extractPlainText(it).ifBlank { "No captions yet" } }
                                        ?: "Not transcribed yet",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.testTag("jobNoteTranscript_$tag")
                                )
                                note.translation?.let { WebVTTFormatter.extractPlainText(it) }?.takeIf { it.isNotBlank() }?.let {
                                    Text("English: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    val label = roleLabel(note.role)
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(roleIndicatorColor(note.role), CircleShape)
                            .semantics { contentDescription = label }
                            .testTag("jobNoteRoleBadge_$tag")
                    )
                    val meta = buildList {
                        note.authorUsername?.let { add(it) }
                        add(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.createdAt)))
                        if (note.serverId == null) add("Not synced yet")
                    }.joinToString(" · ")
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        trailingContent = {
            if (canChange || canRemove || canRetranscribe) {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("jobNoteActions_$tag")) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Note actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (canRetranscribe) DropdownMenuItem(
                            text = { Text("Retranscribe") },
                            leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                            enabled = viewModel.retranscribingClientId == null,
                            onClick = { menuOpen = false; viewModel.retranscribe(note) },
                            modifier = Modifier.testTag("retranscribeJobNoteButton")
                        )
                        if (canChange && note.serverId != null) DropdownMenuItem(
                            text = { Text(if (note.scratched) "Restore" else "Cross Out") },
                            leadingIcon = { Icon(Icons.Outlined.StrikethroughS, contentDescription = null) },
                            onClick = { menuOpen = false; viewModel.toggleScratched(note) },
                            modifier = Modifier.testTag("crossOutJobNoteButton")
                        )
                        if (canRemove) DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menuOpen = false; viewModel.notePendingDelete = note },
                            modifier = Modifier.testTag("deleteJobNoteButton")
                        )
                    }
                }
            }
        }
    )
}
