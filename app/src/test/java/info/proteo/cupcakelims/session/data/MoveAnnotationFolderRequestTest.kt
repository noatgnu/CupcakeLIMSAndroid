package info.proteo.cupcakelims.session.data

import info.proteo.cupcakelims.core.network.NetworkModule
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Test

class MoveAnnotationFolderRequestTest {

    private val json = NetworkModule.provideJson()

    @Test
    fun movingToTheTopSendsAnExplicitNullParent() {
        assertEquals("""{"parent_folder":null}""", json.encodeToString(MoveAnnotationFolderRequest(null as Long?)))
    }

    @Test
    fun movingIntoAFolderSendsItsId() {
        assertEquals("""{"parent_folder":9}""", json.encodeToString(MoveAnnotationFolderRequest(9L)))
    }
}
