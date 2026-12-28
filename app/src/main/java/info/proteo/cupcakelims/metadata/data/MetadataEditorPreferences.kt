package info.proteo.cupcakelims.metadata.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

enum class MetadataEditorWideLayout(val storageValue: String, val label: String) {
    GRID("GRID", "Grid"),
    GROUPED("GROUPED", "Grouped");

    companion object {
        fun fromStorage(raw: String?): MetadataEditorWideLayout =
            entries.firstOrNull { it.storageValue == raw } ?: GRID
    }
}

@Singleton
class MetadataEditorPreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("metadata_editor_prefs", Context.MODE_PRIVATE)

    fun loadWideLayout(): MetadataEditorWideLayout =
        MetadataEditorWideLayout.fromStorage(prefs.getString("wide_layout", null))

    fun saveWideLayout(layout: MetadataEditorWideLayout) {
        prefs.edit().putString("wide_layout", layout.storageValue).apply()
    }

    fun loadIncludeAnnotationTool(): Boolean = prefs.getBoolean("include_annotation_tool", false)

    fun saveIncludeAnnotationTool(include: Boolean) {
        prefs.edit().putBoolean("include_annotation_tool", include).apply()
    }
}
