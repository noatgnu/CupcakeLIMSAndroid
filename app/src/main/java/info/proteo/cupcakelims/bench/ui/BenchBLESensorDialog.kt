package info.proteo.cupcakelims.bench.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import info.proteo.cupcakelims.bench.data.BenchBLEController
import info.proteo.cupcakelims.bench.data.BenchBLEReading
import info.proteo.cupcakelims.bench.data.BenchBLESessionFormatter
import java.io.File

@Composable
fun BenchBLESensorDialog(
    bleController: BenchBLEController,
    onLogSnapshot: (List<BenchBLEReading>) -> Unit,
    onLogContinuousStream: (String, List<BenchBLEReading>) -> Unit,
    onDismiss: () -> Unit
) {
    val connectionState by bleController.connectionState.collectAsState()
    val isScanning by bleController.isScanning.collectAsState()
    val showAllDevices by bleController.showAllDevices.collectAsState()
    val discoveredDevices by bleController.discoveredDevices.collectAsState()
    val latestReadings by bleController.latestReadings.collectAsState()
    val isRecording by bleController.isRecording.collectAsState()
    val recordedLog by bleController.recordedLog.collectAsState()
    val supportsPoll by bleController.supportsPollCommand.collectAsState()
    val lastError by bleController.lastError.collectAsState()
    val simulatedNotice by bleController.simulatedNotice.collectAsState()

    val context = LocalContext.current
    var exportedCsvFile by remember { mutableStateOf<File?>(null) }

    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            bleController.startScan()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            bleController.stopScan()
        }
    }

    fun exportCsv(readings: List<BenchBLEReading>) {
        if (readings.isEmpty()) return
        val dir = File(context.cacheDir, "ble_exports").apply { mkdirs() }
        val file = File(dir, "cupcake_ble_readings_${System.currentTimeMillis()}.csv")
        runCatching {
            file.writeText(BenchBLESessionFormatter.exportCSV(readings))
            exportedCsvFile = file
        }
    }

    fun shareCsv(file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export BLE Readings CSV"))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Bluetooth, contentDescription = null)
                Text("BLE Lab Sensors")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            simulatedNotice ?: bleController.stateSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("bleStatusText")
                        )
                        lastError?.let { err ->
                            Text(
                                err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (connectionState.isConnected) {
                        OutlinedButton(
                            onClick = { bleController.disconnect() },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("bleDisconnectButton")
                        ) {
                            Text("Disconnect")
                        }
                    } else if (isScanning) {
                        OutlinedButton(
                            onClick = { bleController.stopScan() },
                            modifier = Modifier.testTag("bleStopScanButton")
                        ) {
                            Text("Stop")
                        }
                    } else {
                        Button(
                            onClick = {
                                if (bleController.isTutorialMode || (bleController.hasScanPermission() && bleController.hasConnectPermission())) {
                                    bleController.startScan()
                                } else {
                                    blePermLauncher.launch(bleController.requiredPermissions())
                                }
                            },
                            modifier = Modifier.testTag("bleStartScanButton")
                        ) {
                            Text("Scan")
                        }
                    }
                }

                if (connectionState.isConnected) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "LIVE READING",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            if (latestReadings.isEmpty()) {
                                Text(
                                    "Waiting for readings from instrument…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            } else {
                                latestReadings.forEach { reading ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text(
                                                reading.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                            Text(
                                                reading.formattedValue,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (reading.isStable) {
                                                Color(0xFF2E7D32).copy(alpha = 0.16f)
                                            } else {
                                                Color(0xFFE65100).copy(alpha = 0.16f)
                                            }
                                        ) {
                                            Text(
                                                if (reading.isStable) "Stable" else "Unstable",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (reading.isStable) Color(0xFF2E7D32) else Color(0xFFE65100),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onLogSnapshot(latestReadings) },
                                    modifier = Modifier.fillMaxWidth().testTag("bleLogSnapshotButton")
                                ) {
                                    Text("Log Reading to Step")
                                }
                            }
                            if (supportsPoll) {
                                OutlinedButton(
                                    onClick = { bleController.sendPollCommand() },
                                    modifier = Modifier.fillMaxWidth().testTag("blePollButton")
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Request Reading (Serial Poll)")
                                }
                            }
                        }
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (isRecording) "Recording stream…" else "Continuous Stream",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "${recordedLog.size} sample${if (recordedLog.size == 1) "" else "s"} captured",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                if (isRecording) {
                                    Button(
                                        onClick = {
                                            val captured = bleController.stopRecording()
                                            val name = connectionState.connectedDeviceName ?: "BLE Sensor"
                                            exportCsv(captured)
                                            onLogContinuousStream(name, captured)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.testTag("bleStopRecordingButton")
                                    ) {
                                        Text("Stop & Save")
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = {
                                            exportedCsvFile = null
                                            bleController.startRecording()
                                        },
                                        modifier = Modifier.testTag("bleStartRecordingButton")
                                    ) {
                                        Text("Start Log")
                                    }
                                }
                            }
                            exportedCsvFile?.let { file ->
                                OutlinedButton(
                                    onClick = { shareCsv(file) },
                                    modifier = Modifier.fillMaxWidth().testTag("bleExportCSVButton")
                                ) {
                                    Icon(Icons.Outlined.Share, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export BLE Readings CSV")
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Show all nearby BLE devices", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = showAllDevices,
                            onCheckedChange = { bleController.toggleShowAllDevices(it) },
                            modifier = Modifier.testTag("bleShowAllToggle")
                        )
                    }

                    HorizontalDivider()

                    if (discoveredDevices.isEmpty()) {
                        Text(
                            if (isScanning) {
                                "Searching for Bluetooth SIG sensors and serial UART BLE adapters…"
                            } else {
                                "Tap Scan to discover Bluetooth Low Energy lab instruments."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f, fill = false).heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(discoveredDevices, key = { it.address }) { device ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    tonalElevation = 1.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (bleController.hasConnectPermission()) {
                                                bleController.connect(device.address)
                                            } else {
                                                blePermLauncher.launch(bleController.requiredPermissions())
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                device.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium
                                            )
                                            device.profileHint?.let { hint ->
                                                Text(
                                                    hint,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.secondary
                                                )
                                            }
                                        }
                                        Text(
                                            "${device.rssi} dBm",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        "Supports Bluetooth SIG Weight Scale (0x181D), Health Thermometer (0x1809), Environmental Sensing (0x181A), and generic ASCII serial instruments over Nordic UART, HM-10, and Microchip Transparent UART. Proprietary vendor-specific BLE protocols require a serial UART bridge or Display OCR.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}
