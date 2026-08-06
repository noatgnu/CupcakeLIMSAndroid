package info.proteo.cupcakelims.integration

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.AuthRepository
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.AuthHeaders
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.sync.SyncCoordinator
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SignInAndOfflineCreateSyncTest {

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var protocolRepository: ProtocolRepository
    @Inject lateinit var syncCoordinator: SyncCoordinator
    @Inject lateinit var knownInstanceStore: KnownInstanceStore
    @Inject lateinit var secureTokenStore: SecureTokenStore
    @Inject lateinit var apiClientProvider: ApiClientProvider

    private val realBaseUrl = "http://127.0.0.1:8002/api/v1/"
    private val unroutableBaseUrl = "http://127.0.0.1:9/"

    private lateinit var instance: KnownInstance
    private var createdProtocolServerId: Long? = null

    @Before
    fun setUp() {
        hiltRule.inject()
        instance = KnownInstance(id = "androidTest-${UUID.randomUUID()}", label = "androidTest", baseUrl = realBaseUrl)
    }

    @After
    fun tearDown() = runBlocking {
        val serverId = createdProtocolServerId
        val auth = secureTokenStore.deviceToken(instance.id)
        if (serverId != null && auth != null) {
            runCatching {
                apiClientProvider.protocolApi(realBaseUrl).deleteProtocol(AuthHeaders.deviceToken(auth), serverId)
            }
        }
        knownInstanceStore.remove(instance.id)
        secureTokenStore.clear(instance.id)
    }

    @Test
    fun signInThenOfflineCreateSyncsBackWithARealServerId() = runBlocking {
        knownInstanceStore.addOrUpdate(instance)

        val signInResult = authRepository.signIn(
            instanceId = instance.id,
            baseUrl = instance.baseUrl,
            username = "testuser",
            password = "testuser123",
            deviceLabel = "androidTest-${System.currentTimeMillis()}"
        )
        assertTrue("sign-in against the real local backend failed: ${signInResult.exceptionOrNull()}", signInResult.isSuccess)
        assertNotNull(secureTokenStore.deviceToken(instance.id))

        syncCoordinator.syncAll(instance.id, pullAll = true)

        knownInstanceStore.addOrUpdate(instance.copy(baseUrl = unroutableBaseUrl))
        val uniqueTitle = "androidTest offline protocol ${UUID.randomUUID()}"
        val createResult = protocolRepository.createProtocol(instance.id, uniqueTitle, null, enabled = false)
        assertTrue(createResult.isSuccess)

        val localRowAfterOfflineCreate = protocolRepository.observeProtocols(instance.id).first()
            .first { it.protocolTitle == uniqueTitle }
        assertNull("row should stay local-only while the network call failed", localRowAfterOfflineCreate.serverId)
        val clientId = localRowAfterOfflineCreate.clientId

        knownInstanceStore.addOrUpdate(instance.copy(baseUrl = realBaseUrl))
        syncCoordinator.syncAll(instance.id, pullAll = false)

        val localRowAfterReplay = protocolRepository.getProtocol(instance.id, clientId)
        assertNotNull("outbox replay should have assigned a real server ID", localRowAfterReplay?.serverId)
        createdProtocolServerId = localRowAfterReplay?.serverId

        syncCoordinator.syncAll(instance.id, pullAll = true)
        val afterSecondPull = protocolRepository.getProtocol(instance.id, clientId)
        assertEquals(uniqueTitle, afterSecondPull?.protocolTitle)
        assertEquals(createdProtocolServerId, afterSecondPull?.serverId)
    }
}
