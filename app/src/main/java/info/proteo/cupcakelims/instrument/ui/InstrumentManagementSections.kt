package info.proteo.cupcakelims.instrument.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import info.proteo.cupcakelims.instrument.data.AttachmentFile
import info.proteo.cupcakelims.instrument.data.ExternalContactDto
import info.proteo.cupcakelims.instrument.data.InstrumentFileDto
import info.proteo.cupcakelims.instrument.data.InstrumentPermissionDto
import info.proteo.cupcakelims.instrument.data.MaintenanceLogAnnotationDto
import info.proteo.cupcakelims.instrument.data.SupportInformationDto
import info.proteo.cupcakelims.instrument.data.WarrantyState
import info.proteo.cupcakelims.instrument.data.warrantyState
import java.time.LocalDate

@Composable
fun SupportInformationSection(viewModel: InstrumentManagementViewModel) {
    val today = remember { LocalDate.now().toString() }
    Text("Support", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
    if (viewModel.supportDraft == null && viewModel.contactDraft == null && viewModel.openLogId == null) {
        viewModel.errorMessage?.let { message ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("instrumentManagementError")) {
                Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                TextButton(onClick = viewModel::dismissError) { Text("Dismiss") }
            }
        }
    }
    if (viewModel.supportInformation.isEmpty()) {
        Text("No support information.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(bottom = 8.dp))
    }
    viewModel.supportInformation.forEach { info ->
        SupportInformationCard(info, today, viewModel)
        HorizontalDivider()
    }
    if (viewModel.isStaff) {
        OutlinedButton(
            onClick = viewModel::newSupport,
            modifier = Modifier.padding(top = 8.dp).testTag("addSupportInformationButton")
        ) { Text("Add Support Information…") }
    }
}

@Composable
private fun SupportInformationCard(info: SupportInformationDto, today: String, viewModel: InstrumentManagementViewModel) {
    val tag = info.id.toString()
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("supportInformation_$tag")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                info.vendorName?.takeIf { it.isNotBlank() }?.let { Text("Vendor: $it") }
                info.manufacturerName?.takeIf { it.isNotBlank() }?.let { Text("Manufacturer: $it") }
                info.serialNumber?.takeIf { it.isNotBlank() }?.let { Text("Serial number: $it") }
                info.maintenanceFrequencyDays?.let { Text("Maintenance every $it days") }
                info.locationName?.takeIf { it.isNotBlank() }?.let { Text("Location: $it") }
                WarrantyLine(info, today)
            }
            if (viewModel.isStaff) {
                IconButton(onClick = { viewModel.editSupport(info) }, modifier = Modifier.testTag("editSupportInformation_$tag")) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit support information")
                }
                IconButton(onClick = { viewModel.deleteSupport(info) }, modifier = Modifier.testTag("deleteSupportInformation_$tag")) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete support information")
                }
            }
        }
        ContactGroup("Vendor contacts", info.vendorContacts, viewModel)
        ContactGroup("Manufacturer contacts", info.manufacturerContacts, viewModel)
        if (viewModel.isStaff) {
            Row {
                TextButton(
                    onClick = { viewModel.newContact(info, asVendor = true) },
                    modifier = Modifier.testTag("addVendorContact_$tag")
                ) { Text("Add Vendor Contact") }
                TextButton(
                    onClick = { viewModel.newContact(info, asVendor = false) },
                    modifier = Modifier.testTag("addManufacturerContact_$tag")
                ) { Text("Add Manufacturer Contact") }
            }
        }
    }
}

@Composable
private fun WarrantyLine(info: SupportInformationDto, today: String) {
    val start = info.warrantyStartDate
    val end = info.warrantyEndDate
    if (start == null && end == null) return
    val range = listOfNotNull(start, end).joinToString(" to ")
    val (suffix, color) = when (warrantyState(end, today)) {
        WarrantyState.Expired -> " (expired)" to MaterialTheme.colorScheme.error
        WarrantyState.EndingSoon -> " (ending soon)" to MaterialTheme.colorScheme.tertiary
        else -> "" to MaterialTheme.colorScheme.onSurface
    }
    Text("Warranty: $range$suffix", color = color)
}

@Composable
private fun ContactGroup(title: String, contacts: List<ExternalContactDto>, viewModel: InstrumentManagementViewModel) {
    if (contacts.isEmpty()) return
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    val context = LocalContext.current
    contacts.forEach { contact ->
        ListItem(
            modifier = Modifier.testTag("supportContact_${contact.contactName}"),
            headlineContent = { Text(contact.contactName) },
            supportingContent = {
                Column {
                    contact.contactDetails.forEach { detail ->
                        val uri = when (detail.contactType) {
                            "email" -> "mailto:${detail.contactValue}"
                            "phone" -> "tel:${detail.contactValue}"
                            else -> null
                        }
                        val label = "${detail.contactMethodAltName.ifBlank { detail.contactType }}: ${detail.contactValue}"
                        if (uri != null) {
                            TextButton(onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
                            }) { Text(label) }
                        } else {
                            Text(label)
                        }
                    }
                }
            },
            trailingContent = {
                if (viewModel.isStaff) {
                    IconButton(onClick = { viewModel.removeContact(contact.id) }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Remove ${contact.contactName}")
                    }
                }
            }
        )
    }
}

@Composable
fun SupportInformationDialog(viewModel: InstrumentManagementViewModel) {
    val draft = viewModel.supportDraft ?: return
    AlertDialog(
        onDismissRequest = viewModel::dismissSupportDraft,
        title = { Text(if (draft.id == null) "Add Support Information" else "Edit Support Information") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.vendorName,
                    onValueChange = { viewModel.updateSupportDraft(draft.copy(vendorName = it)) },
                    label = { Text("Vendor") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("supportVendorField")
                )
                OutlinedTextField(
                    value = draft.manufacturerName,
                    onValueChange = { viewModel.updateSupportDraft(draft.copy(manufacturerName = it)) },
                    label = { Text("Manufacturer") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("supportManufacturerField")
                )
                OutlinedTextField(
                    value = draft.serialNumber,
                    onValueChange = { viewModel.updateSupportDraft(draft.copy(serialNumber = it)) },
                    label = { Text("Serial number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("supportSerialField")
                )
                OutlinedTextField(
                    value = draft.maintenanceFrequencyDays,
                    onValueChange = { viewModel.updateSupportDraft(draft.copy(maintenanceFrequencyDays = it)) },
                    label = { Text("Maintenance every (days)") },
                    singleLine = true,
                    isError = draft.frequencyError != null,
                    supportingText = draft.frequencyError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("supportFrequencyField")
                )
                OutlinedTextField(
                    value = draft.warrantyStartDate,
                    onValueChange = { viewModel.updateSupportDraft(draft.copy(warrantyStartDate = it)) },
                    label = { Text("Warranty start (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("supportWarrantyStartField")
                )
                OutlinedTextField(
                    value = draft.warrantyEndDate,
                    onValueChange = { viewModel.updateSupportDraft(draft.copy(warrantyEndDate = it)) },
                    label = { Text("Warranty end (YYYY-MM-DD)") },
                    singleLine = true,
                    isError = draft.dateError != null,
                    supportingText = draft.dateError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth().testTag("supportWarrantyEndField")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = viewModel::saveSupport,
                enabled = draft.canSave && !viewModel.isBusy,
                modifier = Modifier.testTag("saveSupportInformationButton")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = viewModel::dismissSupportDraft) { Text("Cancel") } }
    )
}

@Composable
fun ContactDialog(viewModel: InstrumentManagementViewModel) {
    val draft = viewModel.contactDraft ?: return
    AlertDialog(
        onDismissRequest = viewModel::dismissContactDraft,
        title = { Text(if (draft.asVendor) "Add Vendor Contact" else "Add Manufacturer Contact") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { viewModel.updateContactDraft(draft.copy(name = it)) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("contactNameField")
                )
                OutlinedTextField(
                    value = draft.email,
                    onValueChange = { viewModel.updateContactDraft(draft.copy(email = it)) },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth().testTag("contactEmailField")
                )
                OutlinedTextField(
                    value = draft.phone,
                    onValueChange = { viewModel.updateContactDraft(draft.copy(phone = it)) },
                    label = { Text("Phone") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("contactPhoneField")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = viewModel::saveContact,
                enabled = draft.canSave && !viewModel.isBusy,
                modifier = Modifier.testTag("saveContactButton")
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = viewModel::dismissContactDraft) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstrumentAccessDialog(viewModel: InstrumentManagementViewModel, onDismiss: () -> Unit) {
    LaunchedEffect(viewModel.instrumentId) { viewModel.loadPermissions() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize().testTag("instrumentAccessDialog")) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Instrument Access") },
                        navigationIcon = {
                            IconButton(onClick = onDismiss, modifier = Modifier.testTag("closeInstrumentAccessButton")) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close")
                            }
                        }
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier.padding(padding).widthIn(max = 720.dp).fillMaxWidth()
                        .padding(horizontal = 16.dp).verticalScroll(rememberScrollState())
                ) {
                    if (viewModel.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    viewModel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
                    OutlinedTextField(
                        value = viewModel.userQuery,
                        onValueChange = viewModel::searchUsers,
                        label = { Text("Add a user…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("instrumentAccessUserSearch")
                    )
                    viewModel.userResults.forEach { user ->
                        ListItem(
                            modifier = Modifier.testTag("instrumentAccessCandidate_${user.username}"),
                            headlineContent = { Text(user.username) },
                            supportingContent = {
                                listOfNotNull(user.firstName, user.lastName).joinToString(" ").takeIf { it.isNotBlank() }?.let { Text(it) }
                            },
                            trailingContent = {
                                TextButton(onClick = { viewModel.grant(user) }, modifier = Modifier.testTag("grantInstrumentAccess_${user.username}")) {
                                    Text("Grant")
                                }
                            }
                        )
                    }
                    Text("People with access", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                    if (viewModel.permissions.isEmpty() && !viewModel.isBusy) {
                        Text("Only the owner and staff can use this instrument.", color = MaterialTheme.colorScheme.secondary)
                    }
                    viewModel.permissions.forEach { permission ->
                        PermissionRow(permission, viewModel)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(permission: InstrumentPermissionDto, viewModel: InstrumentManagementViewModel) {
    val name = permission.userUsername ?: "User ${permission.user}"
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("instrumentPermission_$name")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(name)
                permission.userDisplayName?.takeIf { it.isNotBlank() && it != name }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = { viewModel.revoke(permission) }, modifier = Modifier.testTag("revokeInstrumentAccess_$name")) {
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PermissionToggle("View", permission.canView, "permissionView_$name", enabled = !permission.canBook && !permission.canManage) {
                viewModel.setPermission(permission, it, permission.canBook, permission.canManage)
            }
            PermissionToggle("Book", permission.canBook, "permissionBook_$name") {
                viewModel.setPermission(permission, permission.canView, it, permission.canManage)
            }
            PermissionToggle("Manage", permission.canManage, "permissionManage_$name") {
                viewModel.setPermission(permission, permission.canView, permission.canBook, it)
            }
        }
    }
}

@Composable
private fun PermissionToggle(label: String, checked: Boolean, tag: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.testTag(tag))
        Text(label)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaintenanceAttachmentsDialog(viewModel: InstrumentManagementViewModel, title: String) {
    if (viewModel.openLogId == null) return
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.attachFile {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "attachment"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@attachFile null
                AttachmentFile(name, context.contentResolver.getType(uri), bytes)
            }
        }
    }
    Dialog(onDismissRequest = viewModel::closeAttachments, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize().testTag("maintenanceAttachmentsDialog")) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(title) },
                        navigationIcon = {
                            IconButton(onClick = viewModel::closeAttachments, modifier = Modifier.testTag("closeMaintenanceAttachmentsButton")) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close")
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { picker.launch(arrayOf("*/*")) },
                                enabled = !viewModel.isBusy,
                                modifier = Modifier.testTag("attachMaintenanceFileButton")
                            ) { Icon(Icons.Outlined.AttachFile, contentDescription = "Attach file") }
                        }
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier.padding(padding).widthIn(max = 720.dp).fillMaxWidth()
                        .padding(horizontal = 16.dp).verticalScroll(rememberScrollState())
                ) {
                    if (viewModel.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    viewModel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
                    if (viewModel.attachments.isEmpty() && !viewModel.isBusy) {
                        Text("No notes or files yet.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(vertical = 8.dp))
                    }
                    viewModel.attachments.forEach { attachment ->
                        AttachmentRow(attachment, viewModel)
                        HorizontalDivider()
                    }
                    OutlinedTextField(
                        value = viewModel.noteText,
                        onValueChange = viewModel::updateNoteText,
                        label = { Text("Add a note") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("maintenanceNoteField")
                    )
                    OutlinedButton(
                        onClick = viewModel::addNote,
                        enabled = viewModel.noteText.isNotBlank() && !viewModel.isBusy,
                        modifier = Modifier.padding(vertical = 8.dp).testTag("addMaintenanceNoteButton")
                    ) { Text("Add Note") }
                }
            }
        }
    }
}

@Composable
private fun AttachmentRow(attachment: MaintenanceLogAnnotationDto, viewModel: InstrumentManagementViewModel) {
    val context = LocalContext.current
    val isText = attachment.annotationType == null || attachment.annotationType == "text"
    val label = if (isText) attachment.annotationText.orEmpty() else attachment.annotationName ?: attachment.annotationText ?: "File"
    ListItem(
        modifier = Modifier.testTag("maintenanceAttachment_${attachment.id}"),
        leadingContent = { Icon(if (isText) Icons.Outlined.Notes else Icons.Outlined.Description, contentDescription = null) },
        headlineContent = { Text(label) },
        supportingContent = attachment.createdAt?.let { { Text(it.take(10)) } },
        trailingContent = {
            Row {
                attachment.fileUrl?.let { url ->
                    TextButton(
                        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                        modifier = Modifier.testTag("openMaintenanceAttachment_${attachment.id}")
                    ) { Text("Open") }
                }
                IconButton(onClick = { viewModel.deleteAttachment(attachment) }) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete attachment")
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstrumentFilesDialog(viewModel: InstrumentManagementViewModel, instrumentName: String) {
    if (!viewModel.isShowingFiles) return
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<InstrumentFileDto?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.uploadFile {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    ?: uri.lastPathSegment?.substringAfterLast('/')
                    ?: "document"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@uploadFile null
                AttachmentFile(name, context.contentResolver.getType(uri), bytes)
            }
        }
    }
    val folders = viewModel.fileFolders
    val selected = folders.firstOrNull { it.id == viewModel.selectedFolderId }
    val folderFiles = viewModel.instrumentFiles.filter { it.folder == viewModel.selectedFolderId }
    Dialog(onDismissRequest = viewModel::closeFiles, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize().testTag("instrumentFilesDialog")) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("$instrumentName Files") },
                        navigationIcon = {
                            IconButton(onClick = viewModel::closeFiles, modifier = Modifier.testTag("closeInstrumentFilesButton")) {
                                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close")
                            }
                        }
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier.padding(padding).widthIn(max = 720.dp).fillMaxWidth()
                        .padding(horizontal = 16.dp).verticalScroll(rememberScrollState())
                ) {
                    if (viewModel.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    viewModel.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
                    if (folders.isEmpty()) {
                        if (viewModel.hasLoadedFolders && !viewModel.isBusy) {
                            Text(
                                "This instrument has no document folders. Ask an administrator to set up Manuals, Certificates and Maintenance folders.",
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(vertical = 8.dp).testTag("instrumentFilesNoFolders")
                            )
                        }
                        return@Column
                    }
                    TabRow(selectedTabIndex = folders.indexOfFirst { it.id == viewModel.selectedFolderId }.coerceAtLeast(0)) {
                        folders.forEach { folder ->
                            Tab(
                                selected = folder.id == viewModel.selectedFolderId,
                                onClick = { viewModel.selectFolder(folder.id) },
                                text = { Text(folder.folderName) },
                                modifier = Modifier.testTag("instrumentFilesFolder_${folder.folderName}")
                            )
                        }
                    }
                    if (folderFiles.isEmpty() && !viewModel.isBusy) {
                        Text("No documents in this folder.", color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    folderFiles.forEach { file ->
                        InstrumentFileRow(file, canDelete = viewModel.canManageAccess, onDelete = { pendingDelete = file })
                        HorizontalDivider()
                    }
                    if (viewModel.canUploadToSelectedFolder) {
                        OutlinedTextField(
                            value = viewModel.fileDescription,
                            onValueChange = viewModel::updateFileDescription,
                            label = { Text("Description (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag("instrumentFileDescriptionField")
                        )
                        OutlinedButton(
                            onClick = { picker.launch(arrayOf("*/*")) },
                            enabled = !viewModel.isBusy,
                            modifier = Modifier.padding(vertical = 8.dp).testTag("uploadInstrumentFileButton")
                        ) {
                            Icon(Icons.Outlined.UploadFile, contentDescription = null)
                            Text("Upload to ${selected?.folderName ?: "Folder"}", modifier = Modifier.padding(start = 8.dp))
                        }
                    } else if (viewModel.canManageAccess && selected?.folderName == "Maintenance") {
                        Text(
                            "Only staff can upload to the Maintenance folder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                }
            }
        }
    }
    pendingDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${file.displayName}?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        viewModel.deleteFile(file)
                    },
                    modifier = Modifier.testTag("confirmDeleteInstrumentFileButton")
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun InstrumentFileRow(file: InstrumentFileDto, canDelete: Boolean, onDelete: () -> Unit) {
    val context = LocalContext.current
    val details = listOfNotNull(
        file.annotationText?.takeIf { it.isNotBlank() && it != file.displayName },
        file.createdAt?.take(10)
    )
    ListItem(
        modifier = Modifier.testTag("instrumentFile_${file.id}"),
        leadingContent = { Icon(if (file.annotationType == "image") Icons.Outlined.Image else Icons.Outlined.Description, contentDescription = null) },
        headlineContent = { Text(file.displayName) },
        supportingContent = details.takeIf { it.isNotEmpty() }?.let { { Text(it.joinToString("\n")) } },
        trailingContent = {
            Row {
                file.fileUrl?.let { url ->
                    TextButton(
                        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                        modifier = Modifier.testTag("openInstrumentFile_${file.id}")
                    ) { Text("Open") }
                }
                if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.testTag("deleteInstrumentFile_${file.id}")) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete document")
                    }
                }
            }
        }
    )
}

