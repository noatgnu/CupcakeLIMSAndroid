package info.proteo.cupcakelims.navigation

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class AppStartViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val databaseProvider: CupcakeDatabaseProvider
) : ViewModel() {

    internal suspend fun inspectActiveNotebook(): NotebookAvailability {
        val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
        return inspectNotebook(instanceId)
    }

    internal suspend fun inspectNotebook(instanceId: String?): NotebookAvailability = withContext(Dispatchers.IO) {
        val canOpen = try {
            databaseProvider.databaseFor(instanceId).openHelper.writableDatabase
            true
        } catch (_: SQLiteException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: IOException) {
            false
        }
        NotebookAvailability(instanceId, canOpen)
    }

    suspend fun resolveStartDestination(): Any = withContext(Dispatchers.Main.immediate) {
        when (val ctx = instanceRepository.awaitCurrentContext()) {
            ActiveContext.Standalone -> HomeRoute
            is ActiveContext.Restored -> HomeRoute
            is ActiveContext.Tutorial -> HomeRoute
            is ActiveContext.Instance -> {
                val hasToken = instanceRepository.deviceTokenFor(ctx.instance.id) != null
                if (hasToken) HomeRoute else LoginRoute(ctx.instance.id)
            }
            ActiveContext.None -> InstanceListRoute
        }
    }
}

internal data class NotebookAvailability(val instanceId: String?, val canOpen: Boolean)
