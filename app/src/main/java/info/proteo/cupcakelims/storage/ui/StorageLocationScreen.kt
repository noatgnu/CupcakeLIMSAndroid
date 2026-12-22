package info.proteo.cupcakelims.storage.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Nfc
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.storage.data.CupcakeNDEFCodec
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelSpec
import info.proteo.cupcakelims.storage.data.CupcakeScanPayloadParser
import info.proteo.cupcakelims.storage.data.StorageLocationEntity
import info.proteo.cupcakelims.storage.data.StoredReagentEntity
import info.proteo.cupcakelims.ui.restored.isEditableInContext
import info.proteo.cupcakelims.tutorial.ui.TutorialScreenEffect
import info.proteo.cupcakelims.tutorial.ui.TutorialSimulatedLabel
import info.proteo.cupcakelims.tutorial.ui.TutorialSimulatedScannerDialog
import info.proteo.cupcakelims.tutorial.ui.tutorialAnchor
import info.proteo.cupcakelims.ui.search.ListSearchField
import info.proteo.cupcakelims.ui.search.filterBySearch
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageLocationScreen(
    parentServerId: Long?,
    onBack: (() -> Unit)?,
    onOpenLocation: (Long) -> Unit,
    onCreateLocation: (Long?) -> Unit,
    onEditLocation: (Long?, Long) -> Unit,
    onOpenReagent: (String) -> Unit,
    onCreateReagent: (Long, String?) -> Unit,
    onOpenInstrument: ((Long) -> Unit)? = null,
    viewModel: StorageLocationViewModel = hiltViewModel<StorageLocationViewModel, StorageLocationViewModel.Factory>(
        key = "storage_${parentServerId ?: "root"}",
        creationCallback = { factory -> factory.create(parentServerId) }
    )
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val children by viewModel.children.collectAsState()
    val allLocations by viewModel.allLocations.collectAsState()
    val reagents by viewModel.reagents.collectAsState()
    val allReagents by viewModel.allReagents.collectAsState()
    val labGroups by viewModel.labGroups.collectAsState()

    LaunchedEffect(viewModel.accessErrorMessage) {
        val message = viewModel.accessErrorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissAccessError()
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var includeSubStorage by rememberSaveable { mutableStateOf(false) }
    var showScanMenu by remember { mutableStateOf(false) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var showSimulatedScanner by remember { mutableStateOf(false) }
    var showScanStand by remember { mutableStateOf(false) }
    var scanStandStatus by remember { mutableStateOf<String?>(null) }
    var scanStandUnmatched by remember { mutableStateOf<String?>(null) }
    var bindBarcodeTarget by remember { mutableStateOf<String?>(null) }
    var showQrLabelDialog by remember { mutableStateOf(false) }
    var showNfcWriteDialog by remember { mutableStateOf(false) }
    var rowQrLocationTarget by remember { mutableStateOf<StorageLocationEntity?>(null) }
    var rowNfcLocationTarget by remember { mutableStateOf<StorageLocationEntity?>(null) }
    var rowQrReagentTarget by remember { mutableStateOf<StoredReagentEntity?>(null) }
    var rowNfcReagentTarget by remember { mutableStateOf<StoredReagentEntity?>(null) }
    var showLocationMoreMenu by remember { mutableStateOf(false) }
    var unmatchedBarcode by remember { mutableStateOf<String?>(null) }

    val locationBreadcrumbs = remember(allLocations) {
        buildLocationLabels(allLocations).toMap()
    }

    val descendantLocationIds = remember(parentServerId, includeSubStorage, allLocations) {
        if (parentServerId == null) {
            allLocations.map { it.serverId }.toSet()
        } else if (!includeSubStorage) {
            setOf(parentServerId)
        } else {
            val visited = mutableSetOf(parentServerId)
            val queue = ArrayDeque<Long>()
            queue.add(parentServerId)
            while (queue.isNotEmpty()) {
                val next = queue.removeFirst()
                allLocations.filter { it.parentId == next }.forEach { child ->
                    if (visited.add(child.serverId)) queue.add(child.serverId)
                }
            }
            visited
        }
    }

    val scopedReagents = remember(parentServerId, includeSubStorage, searchQuery, reagents, allReagents, descendantLocationIds) {
        when {
            parentServerId == null && searchQuery.isBlank() -> emptyList()
            parentServerId == null -> allReagents
            includeSubStorage -> allReagents.filter { it.storageLocationServerId in descendantLocationIds }
            else -> reagents
        }
    }

    val visibleChildren = filterBySearch(children, searchQuery) { listOf(it.name, it.description, it.objectType) }
    val visibleReagents = filterBySearch(scopedReagents, searchQuery) {
        listOf(it.reagentName, it.reagentUnit, it.barcode, it.notes)
    }
    val current = viewModel.currentLocation

    TutorialScreenEffect(if (parentServerId == null) "storageList" else "storageLocation:$parentServerId")

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(current?.name ?: "Storage", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    onBack?.let {
                        IconButton(onClick = it) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(
                            onClick = { showScanMenu = true },
                            modifier = Modifier.tutorialAnchor("storage.scanBarcode")
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan barcode")
                        }
                        DropdownMenu(expanded = showScanMenu, onDismissRequest = { showScanMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Scan Single Barcode") },
                                onClick = {
                                    showScanMenu = false
                                    if (viewModel.isTutorialNotebook) {
                                        showSimulatedScanner = true
                                    } else {
                                        showBarcodeScanner = true
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Continuous Scan Stand") },
                                onClick = {
                                    showScanMenu = false
                                    scanStandStatus = null
                                    scanStandUnmatched = null
                                    showScanStand = true
                                }
                            )
                        }
                    }
                    IconButton(onClick = { onCreateLocation(viewModel.parentServerId) }) {
                        Icon(Icons.Outlined.CreateNewFolder, contentDescription = "New location")
                    }
                    viewModel.parentServerId?.let { parent ->
                        IconButton(
                            onClick = { onCreateReagent(parent, null) },
                            modifier = Modifier.tutorialAnchor("storage.addReagent")
                        ) {
                            Icon(Icons.Outlined.Science, contentDescription = "Add reagent")
                        }
                        Box {
                            IconButton(onClick = { showLocationMoreMenu = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Location options")
                            }
                            DropdownMenu(
                                expanded = showLocationMoreMenu,
                                onDismissRequest = { showLocationMoreMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Edit Location") },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = {
                                        showLocationMoreMenu = false
                                        onEditLocation(current?.parentId, parent)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Manage Access") },
                                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
                                    onClick = {
                                        showLocationMoreMenu = false
                                        viewModel.openAccessDialog()
                                    }
                                )
                                viewModel.shareUrl?.let { link ->
                                    DropdownMenuItem(
                                        text = { Text("Copy Share Link") },
                                        leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                                        onClick = {
                                            showLocationMoreMenu = false
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Storage Link", link))
                                            scope.launch { snackbarHostState.showSnackbar("Share link copied to clipboard") }
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Print / Export QR Label") },
                                    leadingIcon = { Icon(Icons.Outlined.QrCode2, contentDescription = null) },
                                    onClick = {
                                        showLocationMoreMenu = false
                                        showQrLabelDialog = true
                                    }
                                )
                                if (viewModel.nfcController.isNfcAvailable) {
                                    DropdownMenuItem(
                                        text = { Text("Write NFC Tag") },
                                        leadingIcon = { Icon(Icons.Outlined.Nfc, contentDescription = null) },
                                        onClick = {
                                            showLocationMoreMenu = false
                                            showNfcWriteDialog = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            current?.description?.takeIf { it.isNotBlank() }?.let {
                Text(it, modifier = Modifier.padding(16.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    ListSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = if (parentServerId == null) "Search locations, reagents, barcodes" else "Search reagents or barcodes",
                        testTag = "storageSearchField"
                    )
                }
                if (parentServerId != null) {
                    FilterChip(
                        selected = includeSubStorage,
                        onClick = { includeSubStorage = !includeSubStorage },
                        label = { Text("Nested") }
                    )
                }
            }
            if (searchQuery.isNotBlank() && visibleChildren.isEmpty() && visibleReagents.isEmpty()) {
                Text(
                    "No matches for \"${searchQuery.trim()}\".",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(visibleChildren, key = { "loc-${it.serverId}" }) { location ->
                    val locationEditable = isEditableInContext(location.serverId)
                    val shareLink = viewModel.serverBaseUrl?.let { base ->
                        CupcakeScanPayloadParser.shareUrlForStorageObject(base, location.serverId)
                    }
                    StorageLocationRow(
                        location = location,
                        onClick = { onOpenLocation(location.serverId) },
                        onEdit = if (locationEditable) ({ onEditLocation(location.parentId, location.serverId) }) else null,
                        onCopyShareLink = shareLink?.let { link ->
                            {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Storage Link", link))
                                scope.launch { snackbarHostState.showSnackbar("Share link copied to clipboard") }
                            }
                        },
                        onExportQrLabel = { rowQrLocationTarget = location },
                        onWriteNfc = if (viewModel.nfcController.isNfcAvailable) ({ rowNfcLocationTarget = location }) else null
                    )
                    HorizontalDivider()
                }
                if (viewModel.parentServerId != null || searchQuery.isNotBlank()) {
                    item(key = "reagents-header") {
                        Text(
                            if (includeSubStorage || viewModel.parentServerId == null) "Reagents (including nested)" else "Reagents",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                    if (visibleReagents.isEmpty()) {
                        item(key = "reagents-empty") {
                            Text(
                                "No reagents.",
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                    items(visibleReagents, key = { "reagent-${it.clientId}" }) { reagent ->
                        val path = if ((includeSubStorage || viewModel.parentServerId == null) &&
                            reagent.storageLocationServerId != viewModel.parentServerId
                        ) {
                            locationBreadcrumbs[reagent.storageLocationServerId]
                        } else null
                        val reagentServerId = reagent.serverId
                        val shareLink = if (reagentServerId != null && viewModel.serverBaseUrl != null) {
                            CupcakeScanPayloadParser.shareUrlForStoredReagent(
                                viewModel.serverBaseUrl,
                                reagentServerId,
                                reagent.storageLocationServerId
                            )
                        } else null
                        StoredReagentRow(
                            reagent = reagent,
                            storagePath = path,
                            onClick = { onOpenReagent(reagent.clientId) },
                            onCopyShareLink = shareLink?.let { link ->
                                {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Reagent Link", link))
                                    scope.launch { snackbarHostState.showSnackbar("Share link copied to clipboard") }
                                }
                            },
                            onExportQrLabel = if (reagentServerId != null) ({ rowQrReagentTarget = reagent }) else null,
                            onWriteNfc = if (reagentServerId != null && viewModel.nfcController.isNfcAvailable) ({ rowNfcReagentTarget = reagent }) else null
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    val handleSingleScan: (String) -> Unit = { raw ->
        viewModel.resolveScannedPayload(raw) { result ->
            when (result) {
                is StorageScanResult.OpenReagent -> onOpenReagent(result.clientId)
                is StorageScanResult.OpenLocation -> onOpenLocation(result.serverId)
                is StorageScanResult.OpenInstrument -> onOpenInstrument?.invoke(result.serverId)
                is StorageScanResult.FilterByBarcode -> {
                    searchQuery = result.barcode
                    includeSubStorage = true
                    if (result.unmatched) {
                        unmatchedBarcode = result.barcode
                    }
                }
            }
        }
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            title = "Scan Barcode or QR Label",
            onDetected = handleSingleScan,
            onDismiss = { showBarcodeScanner = false }
        )
    }

    if (showSimulatedScanner) {
        TutorialSimulatedScannerDialog(
            labels = TutorialSimulatedLabel.labelsFor(allReagents),
            onScan = { code ->
                showSimulatedScanner = false
                TutorialNotebook.reportSimulatedAction("scanned barcode $code")
                handleSingleScan(code)
            },
            onDismiss = { showSimulatedScanner = false }
        )
    }

    if (showScanStand) {
        ContinuousScanStandDialog(
            title = "Inventory Scan Stand",
            statusText = scanStandStatus,
            unmatchedBarcode = scanStandUnmatched,
            onDetected = { raw ->
                scanStandUnmatched = null
                viewModel.resolveScannedPayload(raw) { result ->
                    when (result) {
                        is StorageScanResult.OpenReagent -> {
                            showScanStand = false
                            onOpenReagent(result.clientId)
                        }
                        is StorageScanResult.OpenLocation -> {
                            showScanStand = false
                            onOpenLocation(result.serverId)
                        }
                        is StorageScanResult.OpenInstrument -> {
                            showScanStand = false
                            onOpenInstrument?.invoke(result.serverId)
                        }
                        is StorageScanResult.FilterByBarcode -> {
                            if (result.unmatched) {
                                scanStandStatus = "No reagent matched ${result.barcode}"
                                scanStandUnmatched = result.barcode
                            } else {
                                showScanStand = false
                                searchQuery = result.barcode
                                includeSubStorage = true
                            }
                        }
                    }
                }
            },
            onRegisterNewReagent = parentServerId?.let { parent ->
                { code ->
                    showScanStand = false
                    scanStandUnmatched = null
                    onCreateReagent(parent, code)
                }
            },
            onBindExistingReagent = { code ->
                showScanStand = false
                scanStandUnmatched = null
                bindBarcodeTarget = code
            },
            onDismiss = { showScanStand = false }
        )
    }

    bindBarcodeTarget?.let { code ->
        BindBarcodeDialog(
            barcode = code,
            reagents = allReagents,
            onSelect = { reagent ->
                bindBarcodeTarget = null
                viewModel.bindBarcodeToReagent(reagent, code) { result ->
                    val message = if (result.isSuccess) {
                        "Bound $code to ${reagent.reagentName}"
                    } else {
                        "Saved locally; failed to sync barcode binding"
                    }
                    scope.launch { snackbarHostState.showSnackbar(message) }
                }
            },
            onDismiss = { bindBarcodeTarget = null }
        )
    }

    if (showQrLabelDialog && current != null) {
        QRLabelExportDialog(
            documentTitle = "QR Label: ${current.name}",
            filenameBase = "storage_${current.serverId}_${current.name}",
            specsBuilder = { mode ->
                listOf(
                    CupcakeQRLabelSpec.forStorageLocation(
                        name = current.name,
                        objectType = current.objectType,
                        serverId = current.serverId,
                        breadcrumb = locationBreadcrumbs[current.serverId],
                        serverBaseUrl = viewModel.serverBaseUrl,
                        mode = mode
                    )
                )
            },
            onDismiss = { showQrLabelDialog = false }
        )
    }

    if (showNfcWriteDialog && current != null) {
        BindNFCTagDialog(
            entityDescription = current.name,
            nfcController = viewModel.nfcController,
            uriBuilder = { mode ->
                CupcakeNDEFCodec.uriForStorageObject(
                    serverId = current.serverId,
                    serverBaseUrl = viewModel.serverBaseUrl,
                    mode = mode
                )
            },
            onDismiss = { showNfcWriteDialog = false }
        )
    }

    rowQrLocationTarget?.let { target ->
        QRLabelExportDialog(
            documentTitle = "QR Label: ${target.name}",
            filenameBase = "storage_${target.serverId}_${target.name}",
            specsBuilder = { mode ->
                listOf(
                    CupcakeQRLabelSpec.forStorageLocation(
                        name = target.name,
                        objectType = target.objectType,
                        serverId = target.serverId,
                        breadcrumb = locationBreadcrumbs[target.serverId],
                        serverBaseUrl = viewModel.serverBaseUrl,
                        mode = mode
                    )
                )
            },
            onDismiss = { rowQrLocationTarget = null }
        )
    }

    rowNfcLocationTarget?.let { target ->
        BindNFCTagDialog(
            entityDescription = target.name,
            nfcController = viewModel.nfcController,
            uriBuilder = { mode ->
                CupcakeNDEFCodec.uriForStorageObject(
                    serverId = target.serverId,
                    serverBaseUrl = viewModel.serverBaseUrl,
                    mode = mode
                )
            },
            onDismiss = { rowNfcLocationTarget = null }
        )
    }

    rowQrReagentTarget?.let { target ->
        val serverId = target.serverId
        if (serverId != null) {
            val qtySummary = "${target.currentQuantity ?: target.quantity} ${target.reagentUnit}".trim()
            QRLabelExportDialog(
                documentTitle = "QR Label: ${target.reagentName}",
                filenameBase = "reagent_${serverId}_${target.reagentName}",
                specsBuilder = { mode ->
                    listOf(
                        CupcakeQRLabelSpec.forStoredReagent(
                            name = target.reagentName,
                            serverId = serverId,
                            storageObjectServerId = target.storageLocationServerId,
                            storageLocationName = locationBreadcrumbs[target.storageLocationServerId],
                            barcode = target.barcode,
                            quantitySummary = qtySummary,
                            serverBaseUrl = viewModel.serverBaseUrl,
                            mode = mode
                        )
                    )
                },
                onDismiss = { rowQrReagentTarget = null }
            )
        }
    }

    rowNfcReagentTarget?.let { target ->
        val serverId = target.serverId
        if (serverId != null) {
            BindNFCTagDialog(
                entityDescription = target.reagentName,
                nfcController = viewModel.nfcController,
                uriBuilder = { mode ->
                    CupcakeNDEFCodec.uriForStoredReagent(
                        serverId = serverId,
                        storageObjectServerId = target.storageLocationServerId,
                        serverBaseUrl = viewModel.serverBaseUrl,
                        mode = mode
                    )
                },
                onDismiss = { rowNfcReagentTarget = null }
            )
        }
    }

    if (viewModel.showAccessDialog && current != null) {
        StorageAccessDialog(
            location = current,
            labGroups = labGroups,
            isSaving = viewModel.isSavingAccess,
            onSave = viewModel::saveLocationAccess,
            onDismiss = viewModel::dismissAccessDialog
        )
    }

    unmatchedBarcode?.let { code ->
        AlertDialog(
            onDismissRequest = { unmatchedBarcode = null },
            title = { Text("No Reagent Found") },
            text = {
                Text(
                    if (parentServerId != null) {
                        "No cached reagent matched barcode \"$code\". Register a new reagent in ${current?.name ?: "this location"}?"
                    } else {
                        "No cached reagent matched barcode \"$code\". Open a storage location to register a new reagent with this barcode."
                    }
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        unmatchedBarcode = null
                        bindBarcodeTarget = code
                    }) {
                        Text("Bind Existing")
                    }
                    if (parentServerId != null) {
                        TextButton(onClick = {
                            unmatchedBarcode = null
                            onCreateReagent(parentServerId, code)
                        }) {
                            Text("Add Reagent")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { unmatchedBarcode = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StorageLocationRow(
    location: StorageLocationEntity,
    onClick: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onCopyShareLink: (() -> Unit)? = null,
    onExportQrLabel: (() -> Unit)? = null,
    onWriteNfc: (() -> Unit)? = null
) {
    val rowActions = buildList {
        onEdit?.let { action ->
            add(CustomAccessibilityAction("Edit location") { action(); true })
        }
        onCopyShareLink?.let { action ->
            add(CustomAccessibilityAction("Copy share link") { action(); true })
        }
        onExportQrLabel?.let { action ->
            add(CustomAccessibilityAction("Print / Export QR label") { action(); true })
        }
        onWriteNfc?.let { action ->
            add(CustomAccessibilityAction("Write NFC tag") { action(); true })
        }
    }
    ListItem(
        headlineContent = { Text(location.name) },
        leadingContent = { Icon(Icons.Outlined.Inventory2, contentDescription = null) },
        supportingContent = { Text(location.objectType.replaceFirstChar { it.uppercase() }, color = MaterialTheme.colorScheme.secondary) },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics {
                if (rowActions.isNotEmpty()) {
                    customActions = rowActions
                }
            }
            .tutorialAnchor("storage.location.${location.serverId}")
    )
}

@Composable
private fun StoredReagentRow(
    reagent: StoredReagentEntity,
    storagePath: String?,
    onClick: () -> Unit,
    onCopyShareLink: (() -> Unit)? = null,
    onExportQrLabel: (() -> Unit)? = null,
    onWriteNfc: (() -> Unit)? = null
) {
    val subtitle = buildString {
        append("${reagent.quantity} ${reagent.reagentUnit}")
        if (reagent.currentQuantity != null && reagent.currentQuantity != reagent.quantity) {
            append(" (Current: ${reagent.currentQuantity} ${reagent.reagentUnit})")
        }
    }
    val subtitleColor = if (reagent.currentQuantity != null && reagent.currentQuantity != reagent.quantity) {
        MaterialTheme.colorScheme.tertiary
    } else {
        MaterialTheme.colorScheme.secondary
    }
    val rowActions = buildList {
        onCopyShareLink?.let { action ->
            add(CustomAccessibilityAction("Copy share link") { action(); true })
        }
        onExportQrLabel?.let { action ->
            add(CustomAccessibilityAction("Print / Export QR label") { action(); true })
        }
        onWriteNfc?.let { action ->
            add(CustomAccessibilityAction("Write NFC tag") { action(); true })
        }
    }
    ListItem(
        headlineContent = { Text(reagent.reagentName) },
        leadingContent = { Icon(Icons.Outlined.Science, contentDescription = null) },
        supportingContent = {
            Column {
                storagePath?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(subtitle, color = subtitleColor)
                reagent.barcode?.takeIf { it.isNotBlank() }?.let { code ->
                    Text(code, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics {
                if (rowActions.isNotEmpty()) {
                    customActions = rowActions
                }
            }
            .tutorialAnchor("storage.reagent.${reagent.clientId.lowercase()}")
    )
}
