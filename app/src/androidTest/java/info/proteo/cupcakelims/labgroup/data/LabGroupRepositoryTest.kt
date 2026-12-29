package info.proteo.cupcakelims.labgroup.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import info.proteo.cupcakelims.core.network.ApiClientProvider
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.data.db.CupcakeDatabase
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LabGroupRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var db: CupcakeDatabase
    private lateinit var repository: LabGroupRepository
    private val knownInstanceStore = mockk<KnownInstanceStore>()
    private val secureTokenStore = mockk<SecureTokenStore>()

    private val instanceId = "test-instance"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CupcakeDatabase::class.java
        ).allowMainThreadQueries().build()

        val databaseProvider = mockk<CupcakeDatabaseProvider> { every { databaseFor(any()) } returns db }

        every { knownInstanceStore.instances } returns flowOf(
            listOf(KnownInstance(id = instanceId, label = "Test", baseUrl = server.url("/").toString()))
        )

        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            namingStrategy = JsonNamingStrategy.SnakeCase
        }
        val apiClientProvider = ApiClientProvider(OkHttpClient(), json)

        repository = LabGroupRepository(apiClientProvider, databaseProvider, secureTokenStore, knownInstanceStore)
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    private val emptyListPage = """{"count": 0, "next": null, "previous": null, "results": []}"""

    @Test
    fun signedOutCreateLabGroupFailsWithNoOfflineFallback() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns null

        val result = repository.createLabGroup(instanceId, "New Group", null, allowMemberInvites = true, allowProcessJobs = false)

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ApiError.Transport)
        assertEquals(0, server.requestCount)
        assertEquals(0, db.labGroupDao().allServerIds().size)
    }

    @Test
    fun signedInCreateLabGroupSucceedsAndUpsertsEntity() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 7, "name": "New Group", "allow_member_invites": true, "allow_process_jobs": false}""")
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.createLabGroup(instanceId, "New Group", null, allowMemberInvites = true, allowProcessJobs = false)

        assertTrue(result.isSuccess)
        assertEquals("New Group", db.labGroupDao().getByServerId(7L)?.name)
    }

    @Test
    fun fetchMembersParsesResultsFromPaginatedResponse() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(
                    """{"count": 1, "next": null, "previous": null, "results": [
                        {"id": 1, "username": "testuser", "email": "testuser@example.com"}
                    ]}"""
                )
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.fetchMembers(instanceId, 7L)

        assertTrue(result.isSuccess)
        val members = result.getOrThrow()
        assertEquals(1, members.size)
        assertEquals("testuser", members[0].username)
    }

    @Test
    fun inviteUserSucceedsThenRefetchesAllGroups() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"id": 100, "lab_group": 7, "inviter": 1, "invited_email": "new@example.com", "status": "pending", "expires_at": "2026-09-01T00:00:00Z", "created_at": "2026-08-01T00:00:00Z", "updated_at": "2026-08-01T00:00:00Z"}""")
                .setHeader("Content-Type", "application/json")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(emptyListPage).setHeader("Content-Type", "application/json"))

        val result = repository.inviteUser(instanceId, 7L, "new@example.com", null)

        assertTrue(result.isSuccess)
        assertEquals(2, server.requestCount)
        val inviteRequest = server.takeRequest()
        assertEquals("/lab-groups/7/invite_user/", inviteRequest.path)
        val refetchRequest = server.takeRequest()
        assertEquals("/lab-groups/", refetchRequest.path)
    }

    @Test
    fun removeMemberSucceedsThenRefetchesAllGroups() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(200).setBody(emptyListPage).setHeader("Content-Type", "application/json"))

        val result = repository.removeMember(instanceId, 7L, userId = 42L)

        assertTrue(result.isSuccess)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun fetchMyPendingInvitationsParsesPlainJsonArrayNotPaginatedWrapper() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody(
                    """[
                        {"id": 5, "lab_group": 7, "lab_group_name": "Test Lab Group", "inviter": 1, "invited_email": "me@example.com", "status": "pending", "expires_at": "2026-09-01T00:00:00Z", "can_accept": true, "created_at": "2026-08-01T00:00:00Z", "updated_at": "2026-08-01T00:00:00Z"}
                    ]"""
                )
                .setHeader("Content-Type", "application/json")
        )

        val result = repository.fetchMyPendingInvitations(instanceId)

        assertTrue(result.isSuccess)
        val invitations = result.getOrThrow()
        assertEquals(1, invitations.size)
        assertEquals("Test Lab Group", invitations[0].labGroupName)
        assertTrue(invitations[0].canAccept)
    }

    @Test
    fun acceptInvitationSucceedsThenRefetchesAllGroups() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "fake-device-token"
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200).setBody(emptyListPage).setHeader("Content-Type", "application/json"))

        val result = repository.acceptInvitation(instanceId, invitationId = 5L)

        assertTrue(result.isSuccess)
        assertEquals(2, server.requestCount)
    }

    private fun json(body: String) = MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body)

    @Test
    fun setPermissionPatchesAnExistingRecordAndSendsFalseFlags() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "token"
        server.enqueue(json("""{"count":1,"next":null,"previous":null,"results":[{"id":40,"user":7,"lab_group":3,"can_view":true,"can_invite":true,"can_manage":false,"can_process_jobs":false}]}"""))
        server.enqueue(json("""{"id":40,"user":7,"lab_group":3,"can_view":true,"can_invite":false,"can_manage":false,"can_process_jobs":false}"""))

        val result = repository.setPermission(instanceId, 3L, 7L, LabGroupPermissionFlags(canView = true, canInvite = false, canManage = false, canProcessJobs = false))

        assertTrue(result.isSuccess)
        assertEquals(false, result.getOrNull()?.canInvite)
        val lookup = server.takeRequest()
        assertEquals("GET", lookup.method)
        assertTrue(lookup.path!!.contains("lab_group=3") && lookup.path!!.contains("user=7"))
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("/lab-group-permissions/40/", patch.path)
        val body = patch.body.readUtf8()
        assertTrue(body, body.contains("\"can_invite\":false") && body.contains("\"can_process_jobs\":false") && body.contains("\"can_view\":true"))
    }

    @Test
    fun setPermissionCreatesARecordWhenTheMemberHasNone() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "token"
        server.enqueue(json(emptyListPage))
        server.enqueue(json("""{"id":41,"user":8,"lab_group":3,"can_view":true,"can_invite":false,"can_manage":false,"can_process_jobs":true}"""))

        val result = repository.setPermission(instanceId, 3L, 8L, LabGroupPermissionFlags(canView = true, canInvite = false, canManage = false, canProcessJobs = true))

        assertTrue(result.isSuccess)
        server.takeRequest()
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/lab-group-permissions/", post.path)
        val body = post.body.readUtf8()
        assertTrue(body, body.contains("\"user\":8") && body.contains("\"lab_group\":3") && body.contains("\"can_process_jobs\":true"))
    }

    @Test
    fun fetchPermissionsFollowsEveryPage() = runTest {
        every { secureTokenStore.deviceToken(instanceId) } returns "token"
        val next = server.url("/lab-group-permissions/?lab_group=3&page=2").toString()
        server.enqueue(json("""{"count":2,"next":"$next","previous":null,"results":[{"id":40,"user":7,"lab_group":3,"can_view":true}]}"""))
        server.enqueue(json("""{"count":2,"next":null,"previous":null,"results":[{"id":41,"user":8,"lab_group":3,"can_manage":true}]}"""))

        val result = repository.fetchPermissions(instanceId, 3L)

        assertEquals(listOf(7L, 8L), result.getOrNull()?.map { it.user })
        assertEquals(true, result.getOrNull()?.last()?.canManage)
    }
}
