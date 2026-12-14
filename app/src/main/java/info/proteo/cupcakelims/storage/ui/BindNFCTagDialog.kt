package info.proteo.cupcakelims.storage.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import info.proteo.cupcakelims.storage.data.CupcakeNDEFCodec
import info.proteo.cupcakelims.storage.data.CupcakeNFCController
import info.proteo.cupcakelims.storage.data.CupcakeQRLabelEncodingMode
import info.proteo.cupcakelims.storage.data.NfcWriteState

@Composable
fun BindNFCTagDialog(
    entityDescription: String,
    nfcController: CupcakeNFCController,
    uriBuilder: (CupcakeQRLabelEncodingMode) -> String,
    onDismiss: () -> Unit
) {
    var encodingMode by remember { mutableStateOf(CupcakeQRLabelEncodingMode.WEB_SHARE_URL) }
    val writeState by nfcController.writeState.collectAsState()
    val currentUri = remember(encodingMode) { uriBuilder(encodingMode) }
    val estimatedBytes = remember(currentUri) { CupcakeNDEFCodec.estimatedNdefMessageByteSize(currentUri) }

    DisposableEffect(Unit) {
        onDispose {
            nfcController.cancelWrite()
        }
    }

    AlertDialog(
        onDismissRequest = {
            nfcController.cancelWrite()
            onDismiss()
        },
        title = { Text("Write NFC Tag") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(entityDescription, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CupcakeQRLabelEncodingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = encodingMode == mode,
                            onClick = {
                                encodingMode = mode
                                if (writeState is NfcWriteState.WaitingForTag) {
                                    nfcController.beginWrite(uriBuilder(mode))
                                }
                            },
                            label = { Text(mode.title) }
                        )
                    }
                }
                Text(
                    encodingMode.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    currentUri,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "Estimated NDEF size: $estimatedBytes bytes (${if (estimatedBytes <= 137) "fits NTAG213 144B" else "use NTAG215/216 or Compact URI"})",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (estimatedBytes <= 137) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                )

                when (val state = writeState) {
                    NfcWriteState.Idle -> {
                        Button(
                            onClick = { nfcController.beginWrite(currentUri) },
                            enabled = nfcController.isNfcAvailable || nfcController.isTutorialMode,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Ready to Write NFC Tag")
                        }
                    }
                    is NfcWriteState.WaitingForTag -> {
                        Text(
                            "Hold a passive NFC tag against the back of your device…",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    is NfcWriteState.Success -> {
                        Text(
                            "NFC tag written successfully.",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = { nfcController.beginWrite(currentUri) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Write Another NFC Tag")
                        }
                    }
                    is NfcWriteState.Simulated -> {
                        Text(
                            "Simulated in tutorial",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = { nfcController.beginWrite(currentUri) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Write Another NFC Tag")
                        }
                    }
                    is NfcWriteState.Error -> {
                        Text(state.message, color = MaterialTheme.colorScheme.error)
                        Button(
                            onClick = { nfcController.beginWrite(currentUri) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Try Again")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                nfcController.cancelWrite()
                onDismiss()
            }) { Text("Done") }
        }
    )
}
