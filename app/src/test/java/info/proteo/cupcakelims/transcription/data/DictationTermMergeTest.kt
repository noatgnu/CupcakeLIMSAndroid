package info.proteo.cupcakelims.transcription.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationTermMergeTest {
    private fun term(text: String, scope: TranscriptionTermScope, createdAt: Long, block: (TranscriptionTermEntity) -> TranscriptionTermEntity = { it }) =
        block(TranscriptionTermEntity(text = text, scope = scope.wireValue, createdAt = createdAt))

    @Test
    fun protocolThenProjectThenPersonalTermsComeBeforeAutomaticOnes() {
        val terms = listOf(
            term("Personal", TranscriptionTermScope.GLOBAL, 0),
            term("ProjectTerm", TranscriptionTermScope.PROJECT, 1) { it.copy(projectServerId = 9) },
            term("OtherProject", TranscriptionTermScope.PROJECT, 2) { it.copy(projectServerId = 10) },
            term("ProtocolTerm", TranscriptionTermScope.PROTOCOL, 3) { it.copy(protocolClientId = "p-1") },
            term("ServerProtocol", TranscriptionTermScope.PROTOCOL, 4) { it.copy(protocolServerId = 4) },
            term("OtherProtocol", TranscriptionTermScope.PROTOCOL, 5) { it.copy(protocolServerId = 5) },
            term("Deleted", TranscriptionTermScope.GLOBAL, 6) { it.copy(pendingDeletion = true) }
        )

        val vocabulary = DictationTermMerge.vocabulary(
            terms,
            protocolClientIds = setOf("p-1"),
            protocolServerIds = setOf(4),
            projectServerIds = setOf(9),
            automatic = listOf("Superdex 75", "personal")
        )

        assertEquals(listOf("ProtocolTerm", "ServerProtocol", "ProjectTerm", "Personal", "Superdex 75"), vocabulary)
    }

    @Test
    fun handEnteredTermsSurviveTheCapAheadOfAutomaticTerms() {
        val terms = listOf(term("RAB32", TranscriptionTermScope.GLOBAL, 0))
        val automatic = (1..150).map { "Term$it" }
        val vocabulary = DictationTermMerge.vocabulary(terms, emptySet(), emptySet(), emptySet(), automatic)
        assertEquals(ProtocolTranscriptionContext.MAX_TERMS, vocabulary.size)
        assertEquals("RAB32", vocabulary.first())
    }

    @Test
    fun spokenFormsIgnoreBlankAndDeletedTerms() {
        val terms = listOf(
            term("LRRK2", TranscriptionTermScope.PROJECT, 0) { it.copy(spokenForm = "lark two") },
            term("RAB8A", TranscriptionTermScope.GLOBAL, 1),
            term("MLi-2", TranscriptionTermScope.GLOBAL, 2) { it.copy(spokenForm = "em ell eye two", pendingDeletion = true) }
        )
        assertEquals(mapOf("lark two" to "LRRK2"), DictationTermMerge.spokenForms(terms))
    }
}
