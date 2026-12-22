package info.proteo.cupcakelims.wear

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothConnected
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FiberManualRecord
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Card
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.ToggleChipDefaults
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import info.proteo.cupcakelims.wear.shared.BenchBLESessionFormatter

@Composable
internal fun WearLiveBLEBanner(
    bleController: WearBLEController,
    onLog: () -> Unit,
    onOpenSensors: () -> Unit
) {
    val connectionState by bleController.connectionState.collectAsState()
    val latestReadings by bleController.latestReadings.collectAsState()
    val deviceName = connectionState.connectedDeviceName ?: return
    val primary = latestReadings.firstOrNull()

    Card(
        onClick = onOpenSensors,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.BluetoothConnected,
                    contentDescription = null,
                    tint = Color(0xFF34C759),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = deviceName,
                    style = MaterialTheme.typography.caption2,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
            if (primary != null) {
                val stackReading = LocalDensity.current.fontScale >= 1.3f
                if (stackReading) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = primary.formattedValue,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF34C759)
                        )
                        CompactChip(
                            onClick = onLog,
                            colors = ChipDefaults.chipColors(
                                backgroundColor = Color(0xFF34C759),
                                contentColor = Color.Black
                            ),
                            label = { Text("Log") }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = primary.formattedValue,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF34C759),
                            modifier = Modifier.weight(1f)
                        )
                        CompactChip(
                            onClick = onLog,
                            colors = ChipDefaults.chipColors(
                                backgroundColor = Color(0xFF34C759),
                                contentColor = Color.Black
                            ),
                            label = { Text("Log") }
                        )
                    }
                }
            } else {
                Text(
                    text = "Waiting for reading…",
                    style = MaterialTheme.typography.caption3,
                    color = Color(0xFFB0B0B0)
                )
            }
        }
    }
}

@Composable
internal fun WearBLESensorScreen(
    bleController: WearBLEController,
    stepNumber: Int,
    onLogNote: (String) -> Unit
) {
    val context = LocalContext.current
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val connectionState by bleController.connectionState.collectAsState()
    val isScanning by bleController.isScanning.collectAsState()
    val showAllDevices by bleController.showAllDevices.collectAsState()
    val discoveredDevices by bleController.discoveredDevices.collectAsState()
    val latestReadings by bleController.latestReadings.collectAsState()
    val isRecording by bleController.isRecording.collectAsState()
    val recordedLog by bleController.recordedLog.collectAsState()
    val supportsPoll by bleController.supportsPollCommand.collectAsState()
    val lastError by bleController.lastError.collectAsState()

    var confirmationMessage by remember { mutableStateOf<String?>(null) }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            bleController.startScan()
        }
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            autoCentering = null,
            contentPadding = PaddingValues(top = 28.dp, bottom = 32.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                ListHeader {
                    Text("BLE Sensor")
                }
            }

            if (connectionState.isConnected) {
                item {
                    Card(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.BluetoothConnected,
                                    contentDescription = null,
                                    tint = Color(0xFF34C759),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = connectionState.connectedDeviceName ?: "BLE Lab Sensor",
                                    style = MaterialTheme.typography.caption2,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (latestReadings.isNotEmpty()) {
                                val primary = latestReadings.first()
                                Text(
                                    text = primary.formattedValue + if (primary.isStable) "" else " (unstable)",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (primary.isStable) Color(0xFF34C759) else Color(0xFFFF9F0A)
                                )
                                if (latestReadings.size > 1) {
                                    val secondary = latestReadings.drop(1).joinToString(" · ") { it.formattedValue }
                                    Text(
                                        text = secondary,
                                        style = MaterialTheme.typography.caption2,
                                        color = Color(0xFF81C784)
                                    )
                                }
                            } else {
                                Text(
                                    text = "Waiting for reading…",
                                    style = MaterialTheme.typography.caption2,
                                    color = Color(0xFFB0B0B0)
                                )
                            }
                            if (!confirmationMessage.isNullOrBlank()) {
                                Text(
                                    text = confirmationMessage!!,
                                    style = MaterialTheme.typography.caption3,
                                    color = Color(0xFF34C759)
                                )
                            }
                            if (!lastError.isNullOrBlank()) {
                                Text(
                                    text = lastError!!,
                                    style = MaterialTheme.typography.caption3,
                                    color = Color(0xFFFF6961)
                                )
                            }
                        }
                    }
                }

                if (latestReadings.isNotEmpty()) {
                    item {
                        Chip(
                            onClick = {
                                val note = BenchBLESessionFormatter.formatSnapshotNote(latestReadings)
                                if (note.isNotBlank()) {
                                    onLogNote(note)
                                    confirmationMessage = "Logged to Step $stepNumber"
                                    WearTimerAlertScheduler.vibratePulse(context, 70L)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ChipDefaults.chipColors(
                                backgroundColor = Color(0xFF34C759),
                                contentColor = Color.Black
                            ),
                            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            label = { Text("Log Reading") }
                        )
                    }
                }

                item {
                    if (isRecording) {
                        Chip(
                            onClick = {
                                val logged = bleController.stopRecording()
                                val device = connectionState.connectedDeviceName ?: "BLE Lab Sensor"
                                val note = BenchBLESessionFormatter.formatContinuousLogNote(device, logged)
                                if (note.isNotBlank()) {
                                    onLogNote(note)
                                    confirmationMessage = "Stream saved (${logged.size})"
                                    WearTimerAlertScheduler.vibratePulse(context, 80L)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ChipDefaults.chipColors(
                                backgroundColor = Color(0xFFFF453A),
                                contentColor = Color.White
                            ),
                            icon = { Icon(Icons.Outlined.Stop, contentDescription = null) },
                            label = { Text("Stop Stream (${recordedLog.size})") }
                        )
                    } else {
                        Chip(
                            onClick = {
                                bleController.startRecording()
                                WearTimerAlertScheduler.vibratePulse(context, 50L)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ChipDefaults.secondaryChipColors(),
                            icon = { Icon(Icons.Outlined.FiberManualRecord, contentDescription = null) },
                            label = { Text("Record Stream") }
                        )
                    }
                }

                if (supportsPoll) {
                    item {
                        Chip(
                            onClick = {
                                bleController.sendPollCommand()
                                WearTimerAlertScheduler.vibratePulse(context, 40L)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ChipDefaults.secondaryChipColors(),
                            icon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                            label = { Text("Poll Sensor") }
                        )
                    }
                }

                item {
                    Chip(
                        onClick = {
                            bleController.disconnect()
                            WearTimerAlertScheduler.vibratePulse(context, 40L)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ChipDefaults.secondaryChipColors(),
                        icon = { Icon(Icons.Outlined.Close, contentDescription = null) },
                        label = { Text("Disconnect") }
                    )
                }
            } else {
                if (!lastError.isNullOrBlank()) {
                    item {
                        Text(
                            text = lastError!!,
                            style = MaterialTheme.typography.caption3,
                            color = Color(0xFFFF6961)
                        )
                    }
                }
                item {
                    Chip(
                        onClick = {
                            if (isScanning) {
                                bleController.stopScan()
                            } else if (bleController.hasScanPermission() && bleController.hasConnectPermission()) {
                                bleController.startScan()
                            } else {
                                blePermissionLauncher.launch(bleController.requiredPermissions())
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = if (isScanning) {
                            ChipDefaults.chipColors(
                                backgroundColor = Color(0xFFFF9F0A),
                                contentColor = Color.Black
                            )
                        } else {
                            ChipDefaults.primaryChipColors()
                        },
                        icon = {
                            Icon(
                                imageVector = if (isScanning) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.BluetoothSearching,
                                contentDescription = null
                            )
                        },
                        label = { Text(if (isScanning) "Stop Scan" else "Scan BLE Sensors") }
                    )
                }

                item {
                    ToggleChip(
                        checked = showAllDevices,
                        onCheckedChange = { bleController.toggleShowAllDevices(it) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Show All BLE") },
                        toggleControl = {
                            Icon(
                                imageVector = ToggleChipDefaults.switchIcon(checked = showAllDevices),
                                contentDescription = null
                            )
                        }
                    )
                }

                if (discoveredDevices.isNotEmpty()) {
                    item {
                        ListHeader { Text("Nearby Sensors") }
                    }
                    items(discoveredDevices, key = { it.address }) { device ->
                        Chip(
                            onClick = { bleController.connect(device.address) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ChipDefaults.secondaryChipColors(),
                            label = {
                                Text(
                                    text = device.name,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            secondaryLabel = {
                                Text(
                                    text = "${device.profileHint ?: "BLE Device"} · ${device.rssi} dBm",
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }

            item {
                ListHeader { Text("Simulated Sensor") }
            }

            item {
                Chip(
                    onClick = {
                        confirmationMessage = null
                        bleController.simulateGenericBalance()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.secondaryChipColors(),
                    icon = { Icon(Icons.Outlined.Scale, contentDescription = null) },
                    label = { Text("Balance (1.2485 g)") }
                )
            }

            item {
                Chip(
                    onClick = {
                        confirmationMessage = null
                        bleController.simulateGenericPHMeter()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.secondaryChipColors(),
                    icon = { Icon(Icons.Outlined.Science, contentDescription = null) },
                    label = { Text("pH Meter (7.42)") }
                )
            }

            item {
                Chip(
                    onClick = {
                        confirmationMessage = null
                        bleController.simulateGenericThermometer()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ChipDefaults.secondaryChipColors(),
                    icon = { Icon(Icons.Outlined.Thermostat, contentDescription = null) },
                    label = { Text("Thermometer (37.0 °C)") }
                )
            }
        }
    }
}
