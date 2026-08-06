package info.proteo.cupcakelims.data.db

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class CupcakeDatabaseProviderInstanceIsolationTest {

    private val instanceA = "test-instance-a"
    private val instanceB = "test-instance-b"

    private fun provider() = CupcakeDatabaseProvider(ApplicationProvider.getApplicationContext())

    private fun protocol(clientId: String, title: String) = ProtocolEntity(
        clientId = clientId,
        protocolTitle = title,
        isLocallyAuthored = true,
        createdAt = System.currentTimeMillis(),
        updatedAt = System.currentTimeMillis()
    )

    @After
    fun tearDown() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        for (instanceId in listOf(instanceA, instanceB, null)) {
            context.getDatabasePath("cupcake-${instanceId ?: "standalone"}.db").let { file ->
                if (file.exists()) File(file.path).delete()
            }
        }
    }

    @Test
    fun writesToDifferentInstancesDoNotCrossContaminate() = runTest {
        val provider = provider()

        provider.databaseFor(instanceA).protocolDao().upsert(protocol("client-a", "Only in A"))
        provider.databaseFor(instanceB).protocolDao().upsert(protocol("client-b", "Only in B"))

        val fromA = provider.databaseFor(instanceA).protocolDao().getByClientId("client-a")
        val bLeakedIntoA = provider.databaseFor(instanceA).protocolDao().getByClientId("client-b")
        val fromB = provider.databaseFor(instanceB).protocolDao().getByClientId("client-b")
        val aLeakedIntoB = provider.databaseFor(instanceB).protocolDao().getByClientId("client-a")

        assertEquals("Only in A", fromA?.protocolTitle)
        assertNull(bLeakedIntoA)
        assertEquals("Only in B", fromB?.protocolTitle)
        assertNull(aLeakedIntoB)
    }

    @Test
    fun standaloneInstanceIsIsolatedFromNamedInstances() = runTest {
        val provider = provider()

        provider.databaseFor(null).protocolDao().upsert(protocol("client-standalone", "Standalone only"))
        provider.databaseFor(instanceA).protocolDao().upsert(protocol("client-a2", "Instance A only"))

        assertNull(provider.databaseFor(instanceA).protocolDao().getByClientId("client-standalone"))
        assertNull(provider.databaseFor(null).protocolDao().getByClientId("client-a2"))
    }

    @Test
    fun sameInstanceIdReusesTheSameDatabaseAcrossCalls() = runTest {
        val provider = provider()

        provider.databaseFor(instanceA).protocolDao().upsert(protocol("client-reuse", "Persists"))

        assertEquals("Persists", provider.databaseFor(instanceA).protocolDao().getByClientId("client-reuse")?.protocolTitle)
    }
}
