package info.proteo.cupcakelims.navigation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.data.db.NotebookRecoveryArchive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class NotebookRecoveryViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val databaseProvider: CupcakeDatabaseProvider
) : ViewModel() {
    private val mutableExport = MutableStateFlow<RecoveryExportState>(RecoveryExportState.Idle)
    internal val export = mutableExport.asStateFlow()
    private var archive: File? = null

    internal fun prepare(instanceId: String?) {
        if (mutableExport.value.busy) return
        mutableExport.value = RecoveryExportState.Preparing
        viewModelScope.launch {
            var prepared: File? = null
            try {
                withContext(Dispatchers.IO) {
                    val staged = databaseProvider.stageRecoveryCopy(instanceId)
                    prepared = NotebookRecoveryArchive.compress(staged, context.cacheDir)
                }
                archive = prepared
                mutableExport.value = RecoveryExportState.Ready
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableExport.value = RecoveryExportState.Finished(error.message ?: "Could not prepare the recovery ZIP.")
            } finally {
                if (prepared != archive) prepared?.delete()
            }
        }
    }

    internal fun pickerOpened() {
        mutableExport.value = RecoveryExportState.ChoosingDestination
    }

    internal fun pickerUnavailable() {
        archive?.delete()
        archive = null
        mutableExport.value = RecoveryExportState.Finished("No file picker is available.")
    }

    internal fun destinationSelected(destination: Uri?) {
        val prepared = archive ?: return
        archive = null
        if (destination == null) {
            prepared.delete()
            mutableExport.value = RecoveryExportState.Idle
            return
        }
        mutableExport.value = RecoveryExportState.Saving
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    NotebookRecoveryArchive.writeTo(prepared, destination, context.contentResolver)
                }
                mutableExport.value = RecoveryExportState.Finished("The recovery ZIP was saved.")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableExport.value = RecoveryExportState.Finished(error.message ?: "Could not save the recovery ZIP.")
            } finally {
                prepared.delete()
            }
        }
    }

    override fun onCleared() {
        archive?.delete()
        archive = null
    }
}

internal sealed interface RecoveryExportState {
    data object Idle : RecoveryExportState
    data object Preparing : RecoveryExportState
    data object Ready : RecoveryExportState
    data object ChoosingDestination : RecoveryExportState
    data object Saving : RecoveryExportState
    data class Finished(val message: String) : RecoveryExportState

    val busy: Boolean get() = this != Idle && this !is Finished
}
