package info.proteo.cupcakelims

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

internal fun ComposeTestRule.captureManualScreenshot(
    lineup: String,
    name: String,
    caption: String,
    fullWindow: Boolean = false
) {
    val bitmap = if (fullWindow) {
        checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
    } else {
        onRoot().captureToImage().asAndroidBitmap()
    }
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val lineupDir = File(File(context.getExternalFilesDir(null), "manual_screenshots"), lineup)
    lineupDir.mkdirs()
    FileOutputStream(File(lineupDir, "$name.png")).use { stream ->
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
    }

    val root = File(context.getExternalFilesDir(null), "manual_screenshots")
    val manifestFile = File(root, "manifest.json")
    val manifest = if (manifestFile.isFile) JSONObject(manifestFile.readText()) else JSONObject().put("screenshots", JSONArray())
    val screenshots = manifest.getJSONArray("screenshots")
    val file = "$lineup/$name.png"
    var replaced = false
    for (i in 0 until screenshots.length()) {
        val entry = screenshots.getJSONObject(i)
        if (entry.getString("file") == file) {
            entry.put("caption", caption)
            replaced = true
            break
        }
    }
    if (!replaced) {
        screenshots.put(JSONObject().put("name", name).put("lineup", lineup).put("file", file).put("caption", caption))
    }
    manifestFile.writeText(manifest.toString(2))
}
