package info.proteo.cupcakelims

import androidx.hilt.work.HiltWorkerFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import info.proteo.cupcakelims.auth.data.AuthRepository
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PerUserNotebookTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var instanceRepository: InstanceRepository

    @Inject
    lateinit var secureTokenStore: SecureTokenStore

    @Inject
    lateinit var databaseProvider: CupcakeDatabaseProvider

    private val baseUrl = "http://10.0.2.2:8003/api/v1/"
    private val client = OkHttpClient()

    @Before
    fun setUp() {
        hiltRule.inject()
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().targetContext, workerFactory)
        runBlocking { serverInstances().forEach { forget(it) } }
    }

    @After
    fun tearDown() {
        runBlocking { serverInstances().forEach { forget(it) } }
    }

    @Test
    fun aSecondUserOnTheSameServerGetsTheirOwnNotebook() = runBlocking {
        val first = instanceRepository.addInstance("Manual Lab", baseUrl)
        signIn(first.id, "testuser", "testuser123")
        val firstToken = secureTokenStore.deviceToken(first.id)
        assertNotNull(firstToken)
        assertEquals(1L, instance(first.id).userId)

        signIn(first.id, "seconduser", "seconduser123")

        val instances = serverInstances()
        assertEquals(2, instances.size)
        val second = instances.single { it.id != first.id }
        assertEquals(62L, second.userId)
        assertEquals(1L, instance(first.id).userId)
        assertEquals(firstToken, secureTokenStore.deviceToken(first.id))
        assertNotNull(secureTokenStore.deviceToken(second.id))
        assertNotEquals(firstToken, secureTokenStore.deviceToken(second.id))
        assertEquals(ActiveContext.Instance(instance(second.id)), instanceRepository.awaitCurrentContext())
        assertEquals(1L, databaseProvider.databaseFor(first.id).instanceMetadataDao().get()?.currentUserId)
        assertEquals(62L, databaseProvider.databaseFor(second.id).instanceMetadataDao().get()?.currentUserId)
    }

    @Test
    fun signingInAgainAsTheSameUserKeepsTheNotebookAndRevokesTheOldToken() = runBlocking {
        val first = instanceRepository.addInstance("Manual Lab", baseUrl)
        signIn(first.id, "testuser", "testuser123")
        val oldToken = secureTokenStore.deviceToken(first.id)
        assertNotNull(oldToken)

        signIn(first.id, "testuser", "testuser123")

        assertEquals(listOf(first.id), serverInstances().map { it.id })
        val newToken = secureTokenStore.deviceToken(first.id)
        assertNotNull(newToken)
        assertNotEquals(oldToken, newToken)
        assertTrue(tokenIsValid(newToken!!))
        assertFalse(tokenIsValid(oldToken!!))
    }

    private suspend fun signIn(instanceId: String, username: String, password: String) {
        val result = authRepository.signIn(instanceId, baseUrl, username, password, "Per-user notebook test")
        assertTrue(result.exceptionOrNull()?.toString() ?: "", result.isSuccess)
    }

    private suspend fun serverInstances(): List<KnownInstance> =
        instanceRepository.knownInstances.first().filter { it.baseUrl == baseUrl }

    private suspend fun instance(id: String): KnownInstance =
        instanceRepository.knownInstances.first().single { it.id == id }

    private suspend fun forget(instance: KnownInstance) {
        authRepository.revokeDeviceToken(instance.id)
        instanceRepository.removeInstance(instance)
        databaseProvider.deleteNotebookFiles(instance.id)
    }

    private fun tokenIsValid(token: String): Boolean {
        val request = Request.Builder()
            .url("${baseUrl}device-tokens/?limit=1")
            .header("Authorization", "DeviceToken $token")
            .build()
        return client.newCall(request).execute().use { it.isSuccessful }
    }
}
