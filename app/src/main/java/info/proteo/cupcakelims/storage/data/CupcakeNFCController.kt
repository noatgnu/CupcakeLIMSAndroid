package info.proteo.cupcakelims.storage.data

import android.content.Context
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.navigation.AppDeepLinkDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

sealed interface NfcWriteState {
    data object Idle : NfcWriteState
    data class WaitingForTag(val uriString: String) : NfcWriteState
    data class Success(val uriString: String) : NfcWriteState
    data class Simulated(val uriString: String) : NfcWriteState
    data class Error(val message: String) : NfcWriteState
}

data class PendingBenchModeInterruption(
    val rawPayload: String,
    val payload: CupcakeScanPayload
)

@Singleton
class CupcakeNFCController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deepLinkDispatcher: AppDeepLinkDispatcher,
    private val knownInstanceStore: KnownInstanceStore
) {
    private val _writeState = MutableStateFlow<NfcWriteState>(NfcWriteState.Idle)
    val writeState: StateFlow<NfcWriteState> = _writeState.asStateFlow()

    @Volatile
    var activeBenchScanHandler: ((String) -> Unit)? = null

    private val _pendingBenchModeInterruption = MutableStateFlow<PendingBenchModeInterruption?>(null)
    val pendingBenchModeInterruption: StateFlow<PendingBenchModeInterruption?> = _pendingBenchModeInterruption.asStateFlow()

    fun offerBenchModeInterruption(rawPayload: String, payload: CupcakeScanPayload) {
        _pendingBenchModeInterruption.value = PendingBenchModeInterruption(rawPayload, payload)
    }

    fun consumePendingBenchModeInterruption(): PendingBenchModeInterruption? {
        val value = _pendingBenchModeInterruption.value
        _pendingBenchModeInterruption.value = null
        return value
    }

    val isNfcAvailable: Boolean
        get() = NfcAdapter.getDefaultAdapter(context) != null

    val isNfcEnabled: Boolean
        get() = NfcAdapter.getDefaultAdapter(context)?.isEnabled == true

    val isTutorialMode: Boolean
        get() = knownInstanceStore.isTutorialActive()

    fun beginWrite(uriString: String) {
        if (knownInstanceStore.isTutorialActive()) {
            _writeState.value = NfcWriteState.Simulated(uriString)
            TutorialNotebook.reportSimulatedAction("NFC tag write")
            return
        }
        if (!isNfcAvailable) {
            _writeState.value = NfcWriteState.Error("NFC hardware is not available on this device.")
            return
        }
        if (!isNfcEnabled) {
            _writeState.value = NfcWriteState.Error("NFC is turned off. Enable NFC in Android Settings.")
            return
        }
        _writeState.value = NfcWriteState.WaitingForTag(uriString)
    }

    fun cancelWrite() {
        _writeState.value = NfcWriteState.Idle
    }

    fun handleIntent(intent: Intent): Boolean {
        val action = intent.action ?: return false
        if (action != NfcAdapter.ACTION_NDEF_DISCOVERED &&
            action != NfcAdapter.ACTION_TECH_DISCOVERED &&
            action != NfcAdapter.ACTION_TAG_DISCOVERED
        ) {
            return false
        }

        val currentWrite = _writeState.value
        if (currentWrite is NfcWriteState.WaitingForTag) {
            val tag = extractTag(intent)
            if (tag == null) {
                _writeState.value = NfcWriteState.Error("Could not read NFC tag hardware handle.")
            } else {
                writeTag(tag, currentWrite.uriString)
            }
            return true
        }

        val payload = extractPayloadFromIntent(intent) ?: return true
        val benchHandler = activeBenchScanHandler
        if (benchHandler != null) {
            benchHandler(payload)
        } else {
            deepLinkDispatcher.handleRaw(payload)
        }
        return true
    }

    private fun extractPayloadFromIntent(intent: Intent): String? {
        val messages = extractNdefMessages(intent)
        if (messages.isNotEmpty()) {
            val records = CupcakeNDEFCodec.fromAndroidNdefMessages(messages)
            CupcakeNDEFCodec.extractPayloadString(records)?.let { return it }
        }
        return intent.dataString?.takeIf { it.isNotBlank() }
    }

    @Suppress("DEPRECATION")
    private fun extractTag(intent: Intent): Tag? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }

    @Suppress("DEPRECATION")
    private fun extractNdefMessages(intent: Intent): List<NdefMessage> {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java)
        } else {
            intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
        }
        return raw?.mapNotNull { it as? NdefMessage }.orEmpty()
    }

    private fun writeTag(tag: Tag, uriString: String) {
        val message = CupcakeNDEFCodec.toAndroidNdefMessage(uriString)
        if (message == null) {
            _writeState.value = NfcWriteState.Error("Invalid URI payload for NFC tag.")
            return
        }
        val sizeBytes = message.toByteArray().size
        try {
            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.connect()
                try {
                    if (!ndef.isWritable) {
                        _writeState.value = NfcWriteState.Error("This NFC tag is read-only.")
                        return
                    }
                    if (ndef.maxSize < sizeBytes) {
                        _writeState.value = NfcWriteState.Error(
                            "Tag capacity (${ndef.maxSize} bytes) is smaller than payload ($sizeBytes bytes). Try Compact Offline URI."
                        )
                        return
                    }
                    ndef.writeNdefMessage(message)
                    _writeState.value = NfcWriteState.Success(uriString)
                } finally {
                    runCatching { ndef.close() }
                }
            } else {
                val formatable = NdefFormatable.get(tag)
                if (formatable == null) {
                    _writeState.value = NfcWriteState.Error("This NFC tag is not NDEF compliant.")
                    return
                }
                formatable.connect()
                try {
                    formatable.format(message)
                    _writeState.value = NfcWriteState.Success(uriString)
                } finally {
                    runCatching { formatable.close() }
                }
            }
        } catch (e: Exception) {
            _writeState.value = NfcWriteState.Error(e.message ?: "Failed to write NFC tag.")
        }
    }
}
