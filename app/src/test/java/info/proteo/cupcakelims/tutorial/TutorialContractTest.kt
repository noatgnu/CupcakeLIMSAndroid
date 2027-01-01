package info.proteo.cupcakelims.tutorial

import info.proteo.cupcakelims.tutorial.data.TutorialTargetsContract
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TutorialContractTest {
    @Test
    fun contractMatchesAndroidRegistrationsAndEvaluator() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val files = root.walkTopDown().filter { it.extension == "kt" }.map { it.readText() }.toList()
        val lines = files.flatMap { it.lines() }
        for ((screen, reference) in contract("screens")) {
            val literal = if (reference == JsonNull) "\"$screen\"" else "\"$screen:"
            assertTrue("Missing screen $screen", lines.any { "TutorialScreenEffect(" in it && literal in it })
        }

        val anchors = contract("anchors").getValue("android").jsonObject
        for ((anchor, reference) in anchors) {
            val prefix = anchor.substringBefore('{')
            val literal = if (reference == JsonNull) "\"$anchor\"" else "\"$prefix"
            val declared = lines.any { ".tutorialAnchor(" in it && literal in it }
            val declaredTab = anchor.startsWith("tab.") &&
                lines.any { ".tutorialAnchor(tab.tutorialAnchorId)" in it } &&
                lines.any { "Icons.Outlined." in it && literal in it }
            assertTrue("Missing anchor $anchor", declared || declaredTab)
        }

        val evaluator = files.first { "object TutorialCompletionEvaluator" in it }
        val supported = evaluator.split("        \"")
        for ((entity, fields) in contract("fields")) {
            val branch = supported.firstOrNull { it.startsWith("$entity\" ->") }
            assertTrue("Missing entity $entity", branch != null)
            val nextEntity = Regex("""(?m)^ {8}"[a-z_]+" ->""")
            val body = evaluator.substringAfter("        \"$entity\" ->").split(nextEntity, limit = 2).first()
            for (field in fields.jsonObject.keys) {
                assertTrue("Missing field $entity.$field", "\"$field\"" in body)
            }
        }
    }

    @Test
    fun builtInAndroidTargetsMatchContract() {
        val parsed = TutorialTargetsContract.decode(readContractText("targets"))
        for (targetId in listOf("android-play", "android-foss")) {
            assertEquals(
                parsed.targets[targetId],
                TutorialTargetsContract.builtInAndroid.targets[targetId]
            )
        }
    }

    private fun readContractText(name: String): String {
        val repoCandidates = buildList {
            System.getenv("CUPCAKE_TUTORIALS_REPO")?.let { add(File(it, "contract/$name.json")) }
            add(File("../cupcake-tutorials/contract/$name.json"))
            add(File("cupcake-tutorials/contract/$name.json"))
        }
        val repoFile = repoCandidates.firstOrNull { it.isFile }
        if (repoFile != null) {
            return repoFile.readText()
        }
        return requireNotNull(javaClass.getResourceAsStream("/tutorial-contract-$name.json"))
            .bufferedReader().use { it.readText() }
    }

    private fun contract(name: String) = Json.parseToJsonElement(readContractText(name)).jsonObject
}
