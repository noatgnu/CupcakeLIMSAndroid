package info.proteo.cupcakelims.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OutboxOperationTypeTest {

    @Test
    fun everyCaseRoundTripsThroughWireValue() {
        for (entry in OutboxOperationType.entries) {
            assertEquals(entry, OutboxOperationType.fromWireValue(entry.wireValue))
        }
    }

    @Test
    fun wireValuesAreAllDistinct() {
        val wireValues = OutboxOperationType.entries.map { it.wireValue }
        assertEquals(wireValues.size, wireValues.toSet().size)
    }

    @Test
    fun unknownWireValueThrows() {
        assertThrows(NoSuchElementException::class.java) {
            OutboxOperationType.fromWireValue("notARealOperation")
        }
    }
}
