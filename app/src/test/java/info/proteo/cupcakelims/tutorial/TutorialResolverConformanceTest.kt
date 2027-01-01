package info.proteo.cupcakelims.tutorial

import androidx.compose.ui.geometry.Rect
import info.proteo.cupcakelims.tutorial.data.AndroidTutorialCapabilityProvider
import info.proteo.cupcakelims.tutorial.data.TutorialCatalog
import info.proteo.cupcakelims.tutorial.data.TutorialCompletion
import info.proteo.cupcakelims.tutorial.data.TutorialCondition
import info.proteo.cupcakelims.tutorial.data.TutorialDefinition
import info.proteo.cupcakelims.tutorial.data.TutorialEngine
import info.proteo.cupcakelims.tutorial.data.TutorialProgressMapping
import info.proteo.cupcakelims.tutorial.data.TutorialResolver
import info.proteo.cupcakelims.tutorial.data.TutorialStep
import info.proteo.cupcakelims.tutorial.data.TutorialStepVariant
import info.proteo.cupcakelims.tutorial.data.TutorialTargetsContract
import info.proteo.cupcakelims.tutorial.data.TutorialTokenValue
import info.proteo.cupcakelims.tutorial.data.TutorialUiState
import info.proteo.cupcakelims.tutorial.ui.resolveTutorialAnchorTarget
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TutorialResolverConformanceTest {

    private fun readContractText(name: String): String {
        val candidates = buildList {
            System.getenv("CUPCAKE_TUTORIALS_REPO")?.let { add(File(it, "contract/$name.json")) }
            add(File("../cupcake-tutorials/contract/$name.json"))
            add(File("cupcake-tutorials/contract/$name.json"))
        }
        val repoFile = candidates.firstOrNull { it.isFile }
        if (repoFile != null) return repoFile.readText()
        return requireNotNull(javaClass.getResourceAsStream("/tutorial-contract-$name.json"))
            .bufferedReader().use { it.readText() }
    }

    private fun readFixtureText(relativePath: String): String {
        val candidates = buildList {
            System.getenv("CUPCAKE_TUTORIALS_REPO")?.let { add(File(it, "fixtures/v2/$relativePath")) }
            add(File("../cupcake-tutorials/fixtures/v2/$relativePath"))
            add(File("cupcake-tutorials/fixtures/v2/$relativePath"))
        }
        val repoFile = candidates.firstOrNull { it.isFile }
        if (repoFile != null) return repoFile.readText()
        return requireNotNull(javaClass.getResourceAsStream("/tutorial-v2-fixtures/$relativePath"))
            .bufferedReader().use { it.readText() }
    }

    @Test
    fun passesAllV2ResolverConformanceCases() {
        val contract = TutorialTargetsContract.decode(readContractText("targets"))
        val manifest = Json.parseToJsonElement(readFixtureText("manifest.json")).jsonObject
        assertEquals(2, manifest.getValue("version").jsonPrimitive.int)
        val cases = manifest.getValue("cases").jsonArray
        assertTrue(cases.isNotEmpty())

        for (rawCase in cases) {
            val item = rawCase.jsonObject
            val caseId = item.getValue("id").jsonPrimitive.content
            val tutorialFile = item.getValue("tutorialFile").jsonPrimitive.content
            val target = item.getValue("target").jsonPrimitive.content
            val runtimeCaps = item.getValue("runtimeCapabilities").jsonObject.mapValues { (_, v) ->
                v.jsonPrimitive.boolean
            }
            val tutorial = TutorialCatalog.decode(readFixtureText(tutorialFile))
            val actual = TutorialResolver.resolve(tutorial, target, runtimeCaps, contract)
            val expectedElement = item.getValue("expected")

            if (expectedElement is JsonNull) {
                assertNull("Expected null for $caseId", actual)
                continue
            }

            val expectedObj = expectedElement.jsonObject
            assertNotNull("Expected non-null tutorial for $caseId", actual)
            val resolved = actual!!
            assertEquals(caseId, expectedObj.getValue("id").jsonPrimitive.content, resolved.id)
            assertEquals(caseId, expectedObj.getValue("version").jsonPrimitive.int, resolved.version)
            assertEquals(caseId, expectedObj.getValue("language").jsonPrimitive.content, resolved.language)
            assertEquals(caseId, expectedObj.getValue("title").jsonPrimitive.content, resolved.title)
            assertEquals(caseId, expectedObj.getValue("summary").jsonPrimitive.content, resolved.summary)
            assertEquals(caseId, expectedObj.getValue("topic").jsonPrimitive.content, resolved.topic)
            assertEquals(caseId, expectedObj.getValue("estimatedMinutes").jsonPrimitive.int, resolved.estimatedMinutes)

            val expectedSteps = expectedObj.getValue("steps").jsonArray
            assertEquals("Step count mismatch for $caseId", expectedSteps.size, resolved.steps.size)
            for (i in expectedSteps.indices) {
                val expStep = expectedSteps[i].jsonObject
                val actStep = resolved.steps[i]
                val label = "$caseId step[$i]"
                assertEquals(label, expStep.getValue("id").jsonPrimitive.content, actStep.id)
                assertEquals(label, expStep.getValue("title").jsonPrimitive.content, actStep.title)
                assertEquals(label, expStep.getValue("body").jsonPrimitive.content, actStep.body)
                val expAnchor = expStep["anchor"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                val expFallback = expStep["fallbackAnchor"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
                assertEquals(label, expAnchor, actStep.anchor)
                assertEquals(label, expFallback, actStep.fallbackAnchor)
                assertEquals(label, TutorialCatalog.parseCompletion(expStep.getValue("completion").jsonObject), actStep.completion)
            }
        }
    }

    @Test
    fun passesAllV2TokenConformanceCases() {
        val capabilities = Json.parseToJsonElement(readContractText("capabilities")).jsonObject
        val tokensDef = capabilities.getValue("tokens").jsonObject
        val manifest = Json.parseToJsonElement(readFixtureText("manifest.json")).jsonObject
        val tokenCases = manifest.getValue("tokenCases").jsonArray
        assertTrue(tokenCases.isNotEmpty())

        for (rawCase in tokenCases) {
            val item = rawCase.jsonObject
            val caseId = item.getValue("id").jsonPrimitive.content
            val text = item.getValue("text").jsonPrimitive.content
            val target = item.getValue("target").jsonPrimitive.content
            val language = item.getValue("language").jsonPrimitive.content
            val expected = item.getValue("expected").jsonPrimitive.content

            val fallbacks = buildMap {
                for ((tokenName, defElement) in tokensDef) {
                    val fb = defElement.jsonObject.getValue("fallback").jsonObject[target]?.jsonPrimitive?.content
                    if (fb != null) put(tokenName, fb)
                }
            }
            val values = item.getValue("tokenValues").jsonObject.mapValues { (_, v) ->
                if (v is JsonArray) {
                    TutorialTokenValue.ListValue(v.map { it.jsonPrimitive.content })
                } else {
                    TutorialTokenValue.StringValue(v.jsonPrimitive.content)
                }
            }
            val rendered = TutorialResolver.renderTokens(text, values, fallbacks, language)
            assertEquals("Token case mismatch for $caseId", expected, rendered)
        }
    }

    @Test
    fun androidCapabilityReportReflectsWhisperRecognizerTranslatorAndFallbacks() {
        val playSnapshot = AndroidTutorialCapabilityProvider.buildSnapshot(
            targetId = "android-play",
            tokenFallbacks = mapOf("transcription.engines" to "fallback"),
            whisperModelDownloaded = true,
            speechRecognizerAvailable = true,
            translatorAvailable = true,
            cameraAvailable = true,
            ocrModelDownloaded = true,
            watchPaired = true
        )
        assertEquals(true, playSnapshot.runtimeCapabilities["device.whisperModelDownloaded"])
        assertEquals(true, playSnapshot.runtimeCapabilities["device.speechRecognizer"])
        assertEquals(true, playSnapshot.runtimeCapabilities["device.ocrModelDownloaded"])
        assertEquals(true, playSnapshot.runtimeCapabilities["device.watchPaired"])
        assertTrue(playSnapshot.translatorAvailable)
        assertEquals(
            TutorialTokenValue.ListValue(listOf("Whisper", "Android Speech")),
            playSnapshot.tokenValues["transcription.engines"]
        )
        assertNull(playSnapshot.tokenValues["transcription.modelsHint"])

        val fossNothingReady = AndroidTutorialCapabilityProvider.buildSnapshot(
            targetId = "android-foss",
            tokenFallbacks = mapOf(
                "transcription.engines" to "Whisper と音声認識",
                "transcription.modelsHint" to "設定からモデルをダウンロードしてください。"
            ),
            whisperModelDownloaded = false,
            speechRecognizerAvailable = false,
            translatorAvailable = false,
            cameraAvailable = true,
            ocrModelDownloaded = false,
            watchPaired = true
        )
        assertEquals(false, fossNothingReady.runtimeCapabilities["device.whisperModelDownloaded"])
        assertEquals(false, fossNothingReady.runtimeCapabilities["device.speechRecognizer"])
        assertEquals(false, fossNothingReady.runtimeCapabilities["device.ocrModelDownloaded"])
        assertEquals(false, fossNothingReady.runtimeCapabilities["device.watchPaired"])
        assertFalse(fossNothingReady.translatorAvailable)
        assertNull(fossNothingReady.tokenValues["transcription.engines"])
        assertNull(fossNothingReady.tokenValues["transcription.modelsHint"])

        val rendered = TutorialResolver.renderTokens(
            text = "{{transcription.engines}}。{{transcription.modelsHint}}",
            values = fossNothingReady.tokenValues,
            fallbacks = fossNothingReady.tokenFallbacks,
            language = "ja"
        )
        assertEquals("Whisper と音声認識。設定からモデルをダウンロードしてください。", rendered)
    }

    @Test
    fun progressMappingPreservesHiddenTutorialsAndResolvesByStepId() {
        val watchTutorial = TutorialDefinition(
            id = "watch-only",
            version = 1,
            title = "Watch",
            summary = "Watch tutorial",
            estimatedMinutes = 1,
            steps = listOf(TutorialStep("w1", "W1", "W1", null, completion = TutorialCompletion.Manual)),
            requires = TutorialCondition.Leaf("device.watchPaired")
        )
        val partialTutorial = TutorialDefinition(
            id = "partial",
            version = 1,
            title = "Partial",
            summary = "Has hidden step",
            estimatedMinutes = 2,
            steps = listOf(
                TutorialStep("p1", "P1", "P1", null, completion = TutorialCompletion.Manual),
                TutorialStep(
                    "p-watch",
                    "Watch step",
                    "Watch step",
                    null,
                    completion = TutorialCompletion.Manual,
                    whenCondition = TutorialCondition.Leaf("device.watchPaired")
                ),
                TutorialStep("p3", "P3", "P3", null, completion = TutorialCompletion.Manual)
            )
        )
        val rawTutorials = listOf(watchTutorial, partialTutorial)

        val savedStepIds = mapOf("partial" to "p3", "watch-only" to "w1")
        val rawIndices = TutorialProgressMapping.rawIndicesFromStepIds(savedStepIds, rawTutorials)
        assertEquals(mapOf("partial" to 2, "watch-only" to 0), rawIndices)
        assertEquals(savedStepIds, TutorialProgressMapping.stepIdsFromRawIndices(rawIndices, rawTutorials))

        val unpairedSnapshot = AndroidTutorialCapabilityProvider.buildSnapshot(
            targetId = "android-play",
            whisperModelDownloaded = false,
            speechRecognizerAvailable = false,
            translatorAvailable = true,
            cameraAvailable = true,
            ocrModelDownloaded = true,
            watchPaired = false
        )
        val visibleCatalog = TutorialEngine.resolveCatalog(rawTutorials, unpairedSnapshot)
        assertEquals(listOf("partial"), visibleCatalog.map { it.id })
        val resolvedPartial = visibleCatalog.single()
        assertEquals(listOf("p1", "p3"), resolvedPartial.steps.map { it.id })

        val startIndex = TutorialProgressMapping.resolveStartIndex(
            tutorialId = "partial",
            resolved = resolvedPartial,
            completedTutorialIds = setOf("watch-only"),
            stepIdByTutorial = savedStepIds
        )
        assertEquals(1, startIndex)

        val uiState = TutorialUiState(
            tutorials = visibleCatalog,
            completedTutorialIds = setOf("watch-only"),
            stepIdByTutorial = savedStepIds
        )
        assertTrue(uiState.isCompleted("watch-only"))
        assertEquals(1, uiState.savedStepIndex("partial"))
    }

    @Test
    fun activeResolvedTutorialStaysFixedWhenCatalogRefreshes() {
        val tutorial = TutorialDefinition(
            id = "snapshot-flow",
            version = 1,
            title = "Use {{transcription.engines}}",
            summary = "Snapshot check",
            estimatedMinutes = 1,
            steps = listOf(
                TutorialStep(
                    id = "s1",
                    title = "Step 1",
                    body = "Ready with {{transcription.engines}}.",
                    anchor = null,
                    completion = TutorialCompletion.Manual,
                    variants = listOf(
                        TutorialStepVariant(
                            id = "no-model",
                            whenCondition = TutorialCondition.Not(TutorialCondition.Leaf("device.whisperModelDownloaded")),
                            body = "Download Whisper or use {{transcription.engines}}."
                        )
                    )
                ),
                TutorialStep(
                    id = "s2",
                    title = "Step 2",
                    body = "Whisper ready.",
                    anchor = null,
                    completion = TutorialCompletion.Manual,
                    whenCondition = TutorialCondition.Leaf("device.whisperModelDownloaded")
                )
            )
        )
        val beforeSnapshot = AndroidTutorialCapabilityProvider.buildSnapshot(
            targetId = "android-play",
            whisperModelDownloaded = false,
            speechRecognizerAvailable = true,
            translatorAvailable = true,
            cameraAvailable = true,
            ocrModelDownloaded = true,
            watchPaired = false
        )
        val afterSnapshot = AndroidTutorialCapabilityProvider.buildSnapshot(
            targetId = "android-play",
            whisperModelDownloaded = true,
            speechRecognizerAvailable = true,
            translatorAvailable = true,
            cameraAvailable = true,
            ocrModelDownloaded = true,
            watchPaired = false
        )
        val activeRun = TutorialEngine.resolveSingle(tutorial, beforeSnapshot)!!
        val refreshedCatalog = TutorialEngine.resolveCatalog(listOf(tutorial), afterSnapshot)

        val state = TutorialUiState(
            tutorials = refreshedCatalog,
            activeTutorialId = tutorial.id,
            activeResolvedTutorial = activeRun,
            currentStepIndex = 0,
            isTutorialContextActive = true
        )
        assertEquals(1, state.activeTutorial?.steps?.size)
        assertEquals("Download Whisper or use Android Speech.", state.currentStep?.body)
        assertEquals(2, state.tutorials.single().steps.size)
    }

    @Test
    fun overlayAnchorTargetFallsBackToFallbackAnchor() {
        val step = TutorialStep(
            id = "scan",
            title = "Scan",
            body = "Scan label.",
            anchor = "storage.scanBarcode",
            completion = TutorialCompletion.Manual,
            fallbackAnchor = "tab.storage"
        )
        val primaryRect = Rect(10f, 20f, 110f, 68f)
        val fallbackRect = Rect(0f, 700f, 100f, 756f)

        val chosenPrimary = resolveTutorialAnchorTarget(
            step,
            mapOf("storage.scanBarcode" to primaryRect, "tab.storage" to fallbackRect)
        )
        assertEquals("storage.scanBarcode" to primaryRect, chosenPrimary)

        val chosenFallback = resolveTutorialAnchorTarget(
            step,
            mapOf("tab.storage" to fallbackRect)
        )
        assertEquals("tab.storage" to fallbackRect, chosenFallback)

        val chosenNone = resolveTutorialAnchorTarget(step, emptyMap())
        assertNull(chosenNone)
    }
}
