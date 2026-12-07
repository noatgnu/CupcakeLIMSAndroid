package info.proteo.cupcakelims.storage.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateStoredReagentScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: CreateStoredReagentViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    var unitMenuExpanded by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            encodeImageUriToPngBase64(context, uri)?.let(viewModel::onPngBase64Change)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add Reagent") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = viewModel.name,
                    onValueChange = viewModel::onNameChange,
                    label = { Text("Reagent Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (viewModel.nameSuggestions.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        viewModel.nameSuggestions.take(5).forEach { suggestion ->
                            ListItem(
                                headlineContent = { Text("${suggestion.name} (${suggestion.unit})") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.selectReagentSuggestion(suggestion) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
                Column {
                    Text("Unit", style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = { unitMenuExpanded = true }) {
                        Text(viewModel.unit)
                    }
                    DropdownMenu(expanded = unitMenuExpanded, onDismissRequest = { unitMenuExpanded = false }) {
                        REAGENT_UNIT_OPTIONS.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = { viewModel.onUnitChange(option); unitMenuExpanded = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = viewModel.quantity,
                    onValueChange = viewModel::onQuantityChange,
                    label = { Text("Quantity") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = viewModel.molecularWeight,
                    onValueChange = viewModel::onMolecularWeightChange,
                    label = { Text("Molecular Weight (g/mol, optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = viewModel.barcode,
                    onValueChange = viewModel::onBarcodeChange,
                    label = { Text("Barcode (optional)") },
                    singleLine = true,
                    trailingIcon = {
                        Row {
                            if (viewModel.barcode.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onBarcodeChange("") }) {
                                    Icon(Icons.Outlined.Clear, contentDescription = "Clear barcode")
                                }
                            }
                            IconButton(onClick = { showBarcodeScanner = true }) {
                                Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Has expiration date")
                    Switch(checked = viewModel.hasExpirationDate, onCheckedChange = viewModel::onHasExpirationDateChange)
                }
                if (viewModel.hasExpirationDate) {
                    DatePickerButton(
                        label = "Expires",
                        valueDate = viewModel.expirationDate,
                        onValueChange = viewModel::onExpirationDateChange
                    )
                }
                OutlinedTextField(
                    value = viewModel.lowStockThreshold,
                    onValueChange = viewModel::onLowStockThresholdChange,
                    label = { Text("Low Stock Threshold (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = viewModel.notes,
                    onValueChange = viewModel::onNotesChange,
                    label = { Text("Notes") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Notify on Low Stock")
                    Switch(checked = viewModel.notifyOnLowStock, onCheckedChange = viewModel::onNotifyOnLowStockChange)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Shareable")
                    Switch(checked = viewModel.shareable, onCheckedChange = viewModel::onShareableChange)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Allow Everyone")
                    Switch(
                        checked = viewModel.accessAll,
                        enabled = viewModel.shareable,
                        onCheckedChange = viewModel::onAccessAllChange
                    )
                }

                Text("Photo (optional)", style = MaterialTheme.typography.labelMedium)
                viewModel.pngBase64?.takeIf { it.isNotBlank() }?.let { encoded ->
                    Base64ImagePreview(encoded, contentDescription = "Reagent photo")
                    TextButton(onClick = { viewModel.onPngBase64Change(null) }) {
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

                viewModel.errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = { viewModel.save(onSaved) },
                    enabled = viewModel.canSave && !viewModel.isSaving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Add")
                }
            }
        }
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            title = "Scan Reagent Barcode",
            onDetected = viewModel::onBarcodeChange,
            onDismiss = { showBarcodeScanner = false }
        )
    }
}
