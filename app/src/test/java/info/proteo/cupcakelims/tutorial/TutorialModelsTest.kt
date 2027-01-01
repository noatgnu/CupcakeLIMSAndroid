package info.proteo.cupcakelims.tutorial

import info.proteo.cupcakelims.BuildConfig
import info.proteo.cupcakelims.tutorial.data.TutorialCatalog
import info.proteo.cupcakelims.tutorial.data.TutorialCompletion
import info.proteo.cupcakelims.tutorial.data.TutorialDecodeException
import info.proteo.cupcakelims.tutorial.data.TutorialTopicGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TutorialModelsTest {

    private fun assetTutorialFile(id: String): File {
        val flavor = BuildConfig.FLAVOR
        val candidates = listOf(
            File("src/$flavor/assets/tutorial/tutorials/$id.json"),
            File("app/src/$flavor/assets/tutorial/tutorials/$id.json")
        )
        return candidates.first { it.isFile }
    }

    @Test
    fun flavorIndexMatchesCurrentAndroidTargetAndHasNoLegacyMainDir() {
        val index = TutorialCatalog.decodeIndex(assetTutorialFile("index").readText())
        assertEquals(2, index.version)
        assertEquals(TutorialCatalog.currentTargetId, index.target)
        assertEquals("en", index.language)
        assertTrue(index.tokenFallbacks.containsKey("transcription.engines"))
        assertTrue(index.tokenFallbacks.containsKey("transcription.modelsHint"))
        val legacyDirs = listOf(
            File("src/main/assets/tutorial/tutorials"),
            File("app/src/main/assets/tutorial/tutorials")
        )
        assertFalse(legacyDirs.any { it.exists() })
    }

    @Test
    fun parsesAllBundledTutorialJsonFiles() {
        val tutorials = TutorialCatalog.decodeIndex(assetTutorialFile("index").readText()).tutorials.map { id ->
            TutorialCatalog.decode(assetTutorialFile(id).readText())
        }
        assertEquals(
            listOf(
                "find-your-way-around",
                "back-up-your-notebook",
                "run-a-session",
                "active-timers",
                "lab-annotations",
                "rich-media-notes",
                "author-a-protocol",
                "template-reagents",
                "edit-a-protocol",
                "use-a-reagent",
                "manage-inventory",
                "scan-a-reagent",
                "bench-mode",
                "bench-mode-commands",
                "accessible-bench",
                "explore-instruments",
                "project-and-job",
                "describe-job-samples"
            ),
            tutorials.map { it.id }
        )
        assertEquals(listOf(6, 4, 8, 5, 5, 5, 5, 6, 5, 5, 6, 5, 5, 6, 5, 4, 5, 4), tutorials.map { it.steps.size })
        assertEquals("tab.storage", tutorials[9].steps.first().resolvedAnchor)
        assertEquals("Open the Storage tab to browse your lab's storage locations.", tutorials[9].steps.first().resolvedBody)
        assertEquals("more.projects", tutorials[16].steps.first().resolvedAnchor)
        assertEquals("more.instruments", tutorials[15].steps.first().resolvedAnchor)
        val endsWithOverview = setOf(
            "project-and-job",
            "template-reagents",
            "bench-mode",
            "lab-annotations",
            "manage-inventory",
            "bench-mode-commands",
            "accessible-bench",
            "explore-instruments",
            "rich-media-notes",
            "active-timers"
        )
        tutorials.filter { it.id in endsWithOverview }.forEach { tutorial ->
            assertTrue(tutorial.id, tutorial.steps.last().completion is TutorialCompletion.Manual)
        }
    }

    private fun bundledTutorials() =
        TutorialCatalog.decodeIndex(assetTutorialFile("index").readText()).tutorials.map { id ->
            TutorialCatalog.decode(assetTutorialFile(id).readText())
        }

    @Test
    fun groupsBundledTutorialsByTopicInCatalogOrder() {
        val tutorials = bundledTutorials()
        val groups = TutorialTopicGroup.grouping(tutorials)
        assertEquals(listOf("Getting started", "Sessions", "Protocols", "Stock", "Bench Mode", "Lab"), groups.map { it.topic })
        assertEquals(tutorials.map { it.id }, groups.flatMap { it.tutorials }.map { it.id })
        assertEquals(listOf("use-a-reagent", "manage-inventory", "scan-a-reagent"), groups[3].tutorials.map { it.id })
    }

    @Test
    fun searchMatchesTitleSummaryTopicAndStepTitlesForEveryTerm() {
        val tutorials = bundledTutorials()
        val ids = { query: String -> tutorials.filter { it.matchesSearch(query) }.map { it.id } }
        assertEquals(tutorials.size, ids("").size)
        assertEquals(tutorials.size, ids("   ").size)
        assertEquals(listOf("bench-mode", "bench-mode-commands", "accessible-bench"), ids("bench mode"))
        assertEquals(listOf("lab-annotations"), ids("MOLARITY"))
        assertEquals(listOf("use-a-reagent"), ids("stock kanamycin"))
        assertTrue(ids("instruments").contains("explore-instruments"))
        assertTrue(ids("nothing-matches-this").isEmpty())
    }

    @Test
    fun groupingKeepsSplitTopicsTogetherAndFallsBackToOther() {
        val base = bundledTutorials().first()
        val groups = TutorialTopicGroup.grouping(
            listOf(base.copy(id = "a", topic = "Lab"), base.copy(id = "b", topic = null), base.copy(id = "c", topic = "Lab"))
        )
        assertEquals(listOf("Lab", "Other"), groups.map { it.topic })
        assertEquals(listOf("a", "c"), groups[0].tutorials.map { it.id })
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
