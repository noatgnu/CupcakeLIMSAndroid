package info.proteo.cupcakelims.tutorial

import info.proteo.cupcakelims.tutorial.data.TutorialCatalog
import info.proteo.cupcakelims.tutorial.data.TutorialCompletion
import info.proteo.cupcakelims.tutorial.data.TutorialDecodeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TutorialModelsTest {

    private fun assetTutorialFile(id: String): File {
        val candidates = listOf(
            File("src/main/assets/tutorial/tutorials/$id.json"),
            File("app/src/main/assets/tutorial/tutorials/$id.json")
        )
        return candidates.first { it.isFile }
    }

    @Test
    fun parsesAllFourBundledTutorialJsonFiles() {
        val tutorials = TutorialCatalog.decodeIndex(assetTutorialFile("index").readText()).tutorials.map { id ->
            TutorialCatalog.decode(assetTutorialFile(id).readText())
        }
        assertEquals(
            listOf("run-a-session", "use-a-reagent", "project-and-job", "template-reagents"),
            tutorials.map { it.id }
        )
        assertEquals(8, tutorials[0].steps.size)
        assertEquals(5, tutorials[1].steps.size)
        assertEquals(5, tutorials[2].steps.size)
        assertEquals(6, tutorials[3].steps.size)
        assertEquals("tab.storage", tutorials[1].steps.first().resolvedAnchor)
        assertEquals("more.projects", tutorials[2].steps.first().resolvedAnchor)
        assertTrue(tutorials[2].steps.last().completion is TutorialCompletion.Manual)
        assertTrue(tutorials[3].steps.last().completion is TutorialCompletion.Manual)
    }

    @Test(expected = TutorialDecodeException::class)
    fun rejectsUnknownCompletionKind() {
        val json = """
            {
              "id": "invalid-tutorial",
              "version": 1,
              "title": "Invalid",
              "summary": "Unknown completion kind test",
              "estimatedMinutes": 1,
              "steps": [
                {
                  "id": "step-1",
                  "title": "Bad step",
                  "body": "Should fail to parse.",
                  "anchor": "tab.protocols",
                  "completion": {
                    "kind": "unsupportedMagicKind"
                  }
                }
              ]
            }
        """.trimIndent()
        TutorialCatalog.decode(json)
    }

    @Test(expected = TutorialDecodeException::class)
    fun rejectsUnknownPredicateOperator() {
        val json = """
            {
              "id": "invalid-predicate",
              "version": 1,
              "title": "Invalid",
              "summary": "Unknown predicate test",
              "estimatedMinutes": 1,
              "steps": [
                {
                  "id": "step-1",
                  "title": "Bad predicate",
                  "body": "Should fail to parse.",
                  "completion": {
                    "kind": "recordExists",
                    "entity": "sessions",
                    "where": {
                      "name": {
                        "startsWith": "Rab10"
                      }
                    }
                  }
                }
              ]
            }
        """.trimIndent()
        TutorialCatalog.decode(json)
    }
}
