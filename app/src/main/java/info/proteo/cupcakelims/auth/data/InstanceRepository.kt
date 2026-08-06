package info.proteo.cupcakelims.auth.data

import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Known-instance list + which one is active — mirrors `AppSession.ActiveContext`. */
@Singleton
class InstanceRepository @Inject constructor(
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore
) {
    val activeContext: Flow<ActiveContext> = knownInstanceStore.activeContext
    val knownInstances: Flow<List<KnownInstance>> = knownInstanceStore.instances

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

    suspend fun removeInstance(instance: KnownInstance) {
        secureTokenStore.clear(instance.id)
        knownInstanceStore.remove(instance.id)
    }

    fun deviceTokenFor(instanceId: String?): String? = secureTokenStore.deviceToken(instanceId)
}
