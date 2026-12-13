package info.proteo.cupcakelims.auth.data

import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InstanceRepository @Inject constructor(
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val pendingAnnotationFileStorage: PendingAnnotationFileStorage
) {
    val activeContext: Flow<ActiveContext> = knownInstanceStore.activeContext
    val knownInstances: Flow<List<KnownInstance>> = knownInstanceStore.instances
    val restoredNotebooks: Flow<List<RestoredNotebookSummary>> = knownInstanceStore.restoredNotebooks

    suspend fun addInstance(label: String, baseUrl: String): KnownInstance {
        val instance = KnownInstance(id = UUID.randomUUID().toString(), label = label, baseUrl = baseUrl)
        knownInstanceStore.addOrUpdate(instance)
        switchToInstance(instance)
        return instance
    }

    suspend fun switchToInstance(instance: KnownInstance) {
        knownInstanceStore.setActiveInstance(instance.id)
        databaseProvider.databaseFor(instance.id)
    }

    suspend fun switchToStandalone() {
        knownInstanceStore.setActiveStandalone()
        databaseProvider.databaseFor(null)
    }

    suspend fun switchToRestoredNotebook(notebook: RestoredNotebookSummary) {
        knownInstanceStore.addOrUpdateRestored(notebook)
        knownInstanceStore.setActiveRestored(notebook.id)
        databaseProvider.databaseFor(notebook.storageKey)
    }

    suspend fun registerRestoredNotebook(notebook: RestoredNotebookSummary, openImmediately: Boolean) {
        knownInstanceStore.addOrUpdateRestored(notebook)
        if (openImmediately) {
            switchToRestoredNotebook(notebook)
        }
    }

    suspend fun removeRestoredNotebook(notebook: RestoredNotebookSummary) {
        knownInstanceStore.removeRestored(notebook.id)
        databaseProvider.deleteNotebookFiles(notebook.storageKey)
        pendingAnnotationFileStorage.removeContext(PendingAnnotationFileStorage.contextKey(notebook.storageKey))
    }

    suspend fun leaveActiveContext() {
        knownInstanceStore.clearActive()
    }

    suspend fun removeInstance(instance: KnownInstance) {
        secureTokenStore.clear(instance.id)
        knownInstanceStore.remove(instance.id)
        pendingAnnotationFileStorage.removeContext(PendingAnnotationFileStorage.contextKey(instance.id))
    }

    fun observeLastVerifiedBackup(storageKey: String): Flow<Long?> =
        knownInstanceStore.observeLastVerifiedBackup(storageKey)

    suspend fun recordVerifiedBackup(storageKey: String, epochMillis: Long = System.currentTimeMillis()) {
        knownInstanceStore.recordVerifiedBackup(storageKey, epochMillis)
    }

    fun deviceTokenFor(instanceId: String?): String? =
        if (RestoredNotebookSummary.isRestoredKey(instanceId)) null else secureTokenStore.deviceToken(instanceId)
}
