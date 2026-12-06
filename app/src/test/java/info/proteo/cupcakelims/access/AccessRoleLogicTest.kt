package info.proteo.cupcakelims.access

import info.proteo.cupcakelims.access.data.AccessResponseDto
import info.proteo.cupcakelims.access.data.AccessRole
import info.proteo.cupcakelims.access.data.AccessState
import info.proteo.cupcakelims.access.data.Grantee
import info.proteo.cupcakelims.access.data.applyRemoval
import info.proteo.cupcakelims.access.data.applyRoleAssignment
import info.proteo.cupcakelims.access.data.buildGrantees
import info.proteo.cupcakelims.access.data.toAccessState
import org.junit.Assert.assertEquals
import org.junit.Test

class AccessRoleLogicTest {

    private val state = AccessState(
        ownerUsername = "testuser",
        editors = listOf(Grantee(3, "visibility_owner_test")),
        viewers = listOf(Grantee(4, "visibility_member_test"))
    )

    @Test
    fun `promoting a viewer to editor moves them across rather than duplicating`() {
        val request = applyRoleAssignment(state, userId = 4, role = AccessRole.EDITOR)
        assertEquals(listOf(3L, 4L), request.editors)
        assertEquals(emptyList<Long>(), request.viewers)
    }

    @Test
    fun `demoting an editor to viewer moves them across`() {
        val request = applyRoleAssignment(state, userId = 3, role = AccessRole.VIEWER)
        assertEquals(emptyList<Long>(), request.editors)
        assertEquals(listOf(4L, 3L), request.viewers)
    }

    @Test
    fun `adding someone already in the role is a no-op rather than a duplicate`() {
        val request = applyRoleAssignment(state, userId = 3, role = AccessRole.EDITOR)
        assertEquals(listOf(3L), request.editors)
        assertEquals(listOf(4L), request.viewers)
    }

    @Test
    fun `adding a brand new user appends without disturbing the other role`() {
        val request = applyRoleAssignment(state, userId = 9, role = AccessRole.VIEWER)
        assertEquals(listOf(3L), request.editors)
        assertEquals(listOf(4L, 9L), request.viewers)
    }

    @Test
    fun `removing an editor leaves viewers untouched`() {
        val request = applyRemoval(state, userId = 3, role = AccessRole.EDITOR)
        assertEquals(emptyList<Long>(), request.editors)
        assertEquals(listOf(4L), request.viewers)
    }

    @Test
    fun `removing a viewer leaves editors untouched`() {
        val request = applyRemoval(state, userId = 4, role = AccessRole.VIEWER)
        assertEquals(listOf(3L), request.editors)
        assertEquals(emptyList<Long>(), request.viewers)
    }

    @Test
    fun `removing by the wrong role does not remove the id from the other list`() {
        val request = applyRemoval(state, userId = 3, role = AccessRole.VIEWER)
        assertEquals(listOf(3L), request.editors)
        assertEquals(listOf(4L), request.viewers)
    }

    @Test
    fun `a short usernames array still yields one grantee per id`() {
        val grantees = buildGrantees(listOf(1L, 2L, 3L), listOf("alice"))
        assertEquals(3, grantees.size)
        assertEquals("alice", grantees[0].username)
        assertEquals("User 2", grantees[1].username)
        assertEquals(3L, grantees[2].id)
    }

    @Test
    fun `the server response maps onto grantee pairs`() {
        val dto = AccessResponseDto(
            id = 274,
            ownerUsername = "testuser",
            editors = listOf(3),
            editorsUsernames = listOf("visibility_owner_test"),
            viewers = listOf(4),
            viewersUsernames = listOf("visibility_member_test")
        )
        val mapped = dto.toAccessState()
        assertEquals("testuser", mapped.ownerUsername)
        assertEquals(Grantee(3, "visibility_owner_test"), mapped.editors.single())
        assertEquals(Grantee(4, "visibility_member_test"), mapped.viewers.single())
    }
}
