package info.proteo.cupcakelims.storage.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.access.data.UserDto
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import java.io.ByteArrayOutputStream
import kotlin.math.min

fun encodeImageUriToPngBase64(context: Context, uri: Uri, maxDimension: Int = 800): String? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    val original = input.use { BitmapFactory.decodeStream(it) } ?: return null
    val scale = min(1f, maxDimension.toFloat() / maxOf(original.width, original.height).coerceAtLeast(1))
    val scaled = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            original,
            (original.width * scale).toInt().coerceAtLeast(1),
            (original.height * scale).toInt().coerceAtLeast(1),
            true
        )
    } else {
        original
    }
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
    if (scaled !== original) scaled.recycle()
    original.recycle()
    return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

@Composable
fun Base64ImagePreview(
    pngBase64: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(pngBase64) {
        val raw = pngBase64.substringAfter(",", pngBase64)
        runCatching {
            val bytes = Base64.decode(raw, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = modifier
                .fillMaxWidth()
                .heightIn(max = 180.dp)
        )
    }
}

fun buildLocationLabels(locations: List<StorageLocationEntity>): List<Pair<Long, String>> {
    val byId = locations.associateBy { it.serverId }
    return locations.map { loc ->
        val parts = mutableListOf(loc.name)
        val visited = mutableSetOf(loc.serverId)
        var cursor = loc.parentId
        while (cursor != null && visited.add(cursor)) {
            val parent = byId[cursor] ?: break
            parts.add(parent.name)
            cursor = parent.parentId
        }
        loc.serverId to parts.asReversed().joinToString(" > ")
    }.sortedBy { it.second.lowercase() }
}

@Composable
fun EditStoredReagentDialog(
    reagent: StoredReagentEntity,
    allLocations: List<StorageLocationEntity>,
    isSaving: Boolean,
    errorMessage: String?,
    onSave: (
        storageLocationServerId: Long,
        molecularWeight: Double?,
        notes: String?,
        barcode: String?,
        shareable: Boolean,
        accessAll: Boolean,
        pngBase64: String?,
        expirationDate: String?,
        lowStockThreshold: Double?,
        notifyOnLowStock: Boolean
    ) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedLocationId by remember(reagent) { mutableStateOf(reagent.storageLocationServerId) }
    var locationMenuExpanded by remember { mutableStateOf(false) }
    var molecularWeight by remember(reagent) { mutableStateOf(reagent.molecularWeight?.toString().orEmpty()) }
    var barcode by remember(reagent) { mutableStateOf(reagent.barcode.orEmpty()) }
    var hasExpiration by remember(reagent) { mutableStateOf(!reagent.expirationDate.isNullOrBlank()) }
    var expirationDate by remember(reagent) { mutableStateOf(reagent.expirationDate.orEmpty()) }
    var lowStockThreshold by remember(reagent) { mutableStateOf(reagent.lowStockThreshold?.toString().orEmpty()) }
    var notes by remember(reagent) { mutableStateOf(reagent.notes.orEmpty()) }
    var notifyOnLowStock by remember(reagent) { mutableStateOf(reagent.notifyOnLowStock) }
    var shareable by remember(reagent) { mutableStateOf(reagent.shareable) }
    var accessAll by remember(reagent) { mutableStateOf(reagent.accessAll) }
    var pngBase64 by remember(reagent) { mutableStateOf(reagent.pngBase64) }
    var showScanner by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val locationLabels = remember(allLocations) { buildLocationLabels(allLocations) }
    val selectedLocationLabel = locationLabels.firstOrNull { it.first == selectedLocationId }?.second
        ?: "Location #$selectedLocationId"

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            encodeImageUriToPngBase64(context, uri)?.let { pngBase64 = it }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit ${reagent.reagentName}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Storage Location", style = MaterialTheme.typography.labelMedium)
                OutlinedButton(
                    onClick = { locationMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(selectedLocationLabel)
                }
                DropdownMenu(
                    expanded = locationMenuExpanded,
                    onDismissRequest = { locationMenuExpanded = false }
                ) {
                    locationLabels.forEach { (id, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                selectedLocationId = id
                                locationMenuExpanded = false
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = molecularWeight,
                    onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d*$"))) molecularWeight = it },
                    label = { Text("Molecular Weight (g/mol)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = barcode,
                    onValueChange = { barcode = it },
                    label = { Text("Barcode") },
                    singleLine = true,
                    trailingIcon = {
                        Row {
                            if (barcode.isNotEmpty()) {
                                IconButton(onClick = { barcode = "" }) {
                                    Icon(Icons.Outlined.Clear, contentDescription = "Clear barcode")
                                }
                            }
                            IconButton(onClick = { showScanner = true }) {
                                Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Has expiration date")
                    Switch(checked = hasExpiration, onCheckedChange = { hasExpiration = it })
                }
                if (hasExpiration) {
                    DatePickerButton(
                        label = "Expires",
                        valueDate = expirationDate,
                        onValueChange = { expirationDate = it }
                    )
                }

                OutlinedTextField(
                    value = lowStockThreshold,
                    onValueChange = { if (it.isEmpty() || it.matches(Regex("^\\d*\\.?\\d*$"))) lowStockThreshold = it },
                    label = { Text("Low Stock Threshold") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notify on Low Stock")
                    Switch(checked = notifyOnLowStock, onCheckedChange = { notifyOnLowStock = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Shareable")
                    Switch(
                        checked = shareable,
                        onCheckedChange = {
                            shareable = it
                            if (!it) accessAll = false
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Allow Everyone")
                    Switch(
                        checked = accessAll,
                        enabled = shareable,
                        onCheckedChange = { accessAll = it }
                    )
                }

                HorizontalDivider()
                Text("Photo", style = MaterialTheme.typography.labelMedium)
                pngBase64?.takeIf { it.isNotBlank() }?.let { encoded ->
                    Base64ImagePreview(encoded, contentDescription = reagent.reagentName)
                    TextButton(onClick = { pngBase64 = null }) {
                        Text("Remove Photo", color = MaterialTheme.colorScheme.error)
                    }
                } ?: OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Choose Photo")
                }

                HorizontalDivider()
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Delete Stored Reagent", color = MaterialTheme.colorScheme.error)
                }

                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    onSave(
                        selectedLocationId,
                        molecularWeight.toDoubleOrNull(),
                        notes.trim().ifBlank { null },
                        barcode.trim().ifBlank { null },
                        shareable,
                        if (shareable) accessAll else false,
                        pngBase64,
                        if (hasExpiration) expirationDate.ifBlank { null } else null,
                        lowStockThreshold.toDoubleOrNull(),
                        notifyOnLowStock
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showScanner) {
        BarcodeScannerDialog(
            title = "Scan Reagent Barcode",
            onDetected = { barcode = it },
            onDismiss = { showScanner = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${reagent.reagentName}?") },
            text = { Text("This permanently removes this stored reagent and its action history.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun StoredReagentAccessDialog(
    reagent: StoredReagentEntity,
    labGroups: List<LabGroupEntity>,
    searchedUsers: List<UserDto>,
    isSaving: Boolean,
    onSearchUsers: (String) -> Unit,
    onSave: (shareable: Boolean, accessAll: Boolean, accessLabGroups: List<Long>, accessUsers: List<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var shareable by remember(reagent) { mutableStateOf(reagent.shareable) }
    var accessAll by remember(reagent) { mutableStateOf(reagent.accessAll) }
    var selectedGroups by remember(reagent) {
        mutableStateOf(CupcakeScanPayloadParser.parseIdCsv(reagent.accessLabGroupsCsv).toSet())
    }
    var selectedUsers by remember(reagent) {
        mutableStateOf(CupcakeScanPayloadParser.parseIdCsv(reagent.accessUsersCsv).toSet())
    }
    var userQuery by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage Access") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Shareable")
                    Switch(
                        checked = shareable,
                        onCheckedChange = {
                            shareable = it
                            if (!it) {
                                accessAll = false
                                selectedGroups = emptySet()
                                selectedUsers = emptySet()
                            }
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Allow Everyone")
                    Switch(
                        checked = accessAll,
                        enabled = shareable,
                        onCheckedChange = {
                            accessAll = it
                            if (it) {
                                selectedGroups = emptySet()
                                selectedUsers = emptySet()
                            }
                        }
                    )
                }

                if (shareable && !accessAll) {
                    HorizontalDivider()
                    Text("Lab Groups", style = MaterialTheme.typography.labelLarge)
                    if (labGroups.isEmpty()) {
                        Text("No lab groups cached yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        labGroups.forEach { group ->
                            val checked = group.serverId in selectedGroups
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedGroups = if (checked) selectedGroups - group.serverId else selectedGroups + group.serverId
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Text(group.name, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }

                    HorizontalDivider()
                    Text("Specific Users", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = userQuery,
                            onValueChange = { userQuery = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onSearchUsers(userQuery) }) {
                            Text("Search")
                        }
                    }
                    if (selectedUsers.isNotEmpty()) {
                        Text(
                            "Selected user IDs: ${selectedUsers.sorted().joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    searchedUsers.forEach { user ->
                        val checked = user.id in selectedUsers
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedUsers = if (checked) selectedUsers - user.id else selectedUsers + user.id
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(user.username, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    onSave(
                        shareable,
                        if (shareable) accessAll else false,
                        if (shareable && !accessAll) selectedGroups.sorted() else emptyList(),
                        if (shareable && !accessAll) selectedUsers.sorted() else emptyList()
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun StorageAccessDialog(
    location: StorageLocationEntity,
    labGroups: List<LabGroupEntity>,
    isSaving: Boolean,
    onSave: (List<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedGroups by remember(location) {
        mutableStateOf(CupcakeScanPayloadParser.parseIdCsv(location.accessLabGroupsCsv).toSet())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Storage Access: ${location.name}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (labGroups.isEmpty()) {
                    Text("No lab groups cached yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    labGroups.forEach { group ->
                        val checked = group.serverId in selectedGroups
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedGroups = if (checked) selectedGroups - group.serverId else selectedGroups + group.serverId
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(group.name, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !isSaving, onClick = { onSave(selectedGroups.sorted()) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
