package info.proteo.cupcakelims.metadata.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalSdrfDocumentStore private constructor(
    private val context: Context?,
    private val directory: File,
    private val templatesOverride: List<LocalSdrfBundledTemplate>?,
    private val externalWriter: ((String, ByteArray) -> Boolean)? = null
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context = context,
        directory = File(context.filesDir, "sdrf_documents"),
        templatesOverride = null
    )

    companion object {
        fun forTesting(
            directory: File,
            templates: List<LocalSdrfBundledTemplate> = emptyList(),
            externalWriter: ((String, ByteArray) -> Boolean)? = null
        ): LocalSdrfDocumentStore = LocalSdrfDocumentStore(
            context = null,
            directory = directory,
            templatesOverride = templates,
            externalWriter = externalWriter
        )
    }

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _documents = MutableStateFlow<List<LocalSdrfDocument>>(emptyList())
    val documents: StateFlow<List<LocalSdrfDocument>> = _documents.asStateFlow()
    private val _externalWriteFailures = MutableStateFlow<Set<String>>(emptySet())
    val externalWriteFailures: StateFlow<Set<String>> = _externalWriteFailures.asStateFlow()

    val bundledTemplates: List<LocalSdrfBundledTemplate> by lazy {
        templatesOverride ?: context?.let { LocalSdrfTemplateCatalog.loadFromAssets(it) }.orEmpty()
    }

    init {
        directory.mkdirs()
        reload()
    }

    fun reload() {
        directory.mkdirs()
        val files = directory.listFiles { file -> file.name.endsWith(".meta.json") }.orEmpty()
        val loaded = files.mapNotNull { file ->
            runCatching { json.decodeFromString<LocalSdrfDocument>(file.readText()) }.getOrNull()
        }.sortedByDescending { it.updatedAtEpochMs }
        _documents.value = loaded
    }

    fun document(id: String): LocalSdrfDocument? =
        _documents.value.firstOrNull { it.id == id }

    fun pendingDocumentForJob(jobClientId: String): LocalSdrfDocument? =
        _documents.value.firstOrNull { doc ->
            val state = doc.attachmentState
            state is LocalSdrfAttachmentState.WaitingToAttach && state.jobClientId == jobClientId
        }

    fun tsvFile(id: String): File = File(directory, "$id.sdrf.tsv")

    private fun metaFile(id: String): File = File(directory, "$id.meta.json")

    fun createFromTemplate(
        template: LocalSdrfBundledTemplate,
        name: String,
        sampleCount: Int
    ): LocalSdrfDocument {
        val doc = LocalSdrfTsvCodec.createFromTemplate(template, name, sampleCount)
        return save(doc, bumpVersion = false, writeExternal = false)
    }

    fun createBlank(name: String, sampleCount: Int = 6): LocalSdrfDocument {
        val clamped = sampleCount.coerceAtLeast(1)
        val sourceModifiers = if (clamped > 1) {
            MetadataSpreadsheetEngine
                .applyChangesToModifiers(emptyList(), (2..clamped).map { MetadataSampleCellChange(it, "sample $it") })
                .map { MetadataColumnModifierDto(it.samples, it.value) }
        } else {
            emptyList()
        }
        val doc = LocalSdrfDocument(
            name = name,
            sampleCount = clamped,
            columns = listOf(
                LocalSdrfColumn(
                    name = "source name",
                    displayName = "source name",
                    type = "special",
                    columnPosition = 0,
                    value = "sample 1",
                    mandatory = true,
                    modifiers = sourceModifiers
                ),
                LocalSdrfColumn(
                    name = "characteristics[organism]",
                    displayName = "organism",
                    type = "characteristics",
                    columnPosition = 1,
                    mandatory = true,
                    ontologyType = "ncbitaxon",
                    ontologyOptions = listOf("ncbitaxon")
                )
            )
        )
        return save(doc, bumpVersion = false, writeExternal = false)
    }

    fun importFromTsv(
        tsv: String,
        name: String,
        externalUriString: String? = null,
        externalDisplayName: String? = null
    ): LocalSdrfDocument {
        val parsed = LocalSdrfTsvCodec.parse(tsv, name, templates = bundledTemplates).copy(
            externalUriString = externalUriString,
            externalDisplayName = externalDisplayName
        )
        return save(parsed, bumpVersion = false, writeExternal = false)
    }

    fun importFromUri(uri: Uri): LocalSdrfDocument {
        val ctx = context ?: error("Context required for URI import")
        val tsv = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error("Could not read selected file")
        val displayName = resolveDisplayName(ctx, uri)
        val docName = displayName
            .removeSuffix(".sdrf.tsv")
            .removeSuffix(".SDRF.TSV")
            .removeSuffix(".tsv")
            .removeSuffix(".TSV")
            .ifBlank { "Imported SDRF" }
        return importFromTsv(
            tsv = tsv,
            name = docName,
            externalUriString = uri.toString(),
            externalDisplayName = displayName
        )
    }

    fun save(
        document: LocalSdrfDocument,
        bumpVersion: Boolean = true,
        writeExternal: Boolean = true
    ): LocalSdrfDocument {
        directory.mkdirs()
        val updated = document.copy(
            localVersion = if (bumpVersion) document.localVersion + 1 else document.localVersion,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        val tsv = LocalSdrfTsvCodec.write(updated)
        tsvFile(updated.id).writeText(tsv)
        metaFile(updated.id).writeText(json.encodeToString(updated))
        if (writeExternal) {
            if (writeBackToExternalUri(updated, tsv)) {
                _externalWriteFailures.value = _externalWriteFailures.value - updated.id
            } else {
                _externalWriteFailures.value = _externalWriteFailures.value + updated.id
            }
        }
        val current = _documents.value.toMutableList()
        val idx = current.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            current[idx] = updated
        } else {
            current.add(0, updated)
        }
        _documents.value = current.sortedByDescending { it.updatedAtEpochMs }
        return updated
    }

    fun exportToUri(documentId: String, destinationUri: Uri, annotationTool: String? = null): LocalSdrfDocument? {
        val ctx = context ?: error("Context required for URI export")
        val doc = document(documentId) ?: return null
        val tsv = LocalSdrfTsvCodec.write(doc, annotationTool)
        ctx.contentResolver.openOutputStream(destinationUri, "wt")?.use { out ->
            out.write(tsv.toByteArray(Charsets.UTF_8))
        } ?: error("Could not write to selected location")
        val displayName = resolveDisplayName(ctx, destinationUri)
        val saved = save(
            doc.copy(externalUriString = destinationUri.toString(), externalDisplayName = displayName),
            bumpVersion = false,
            writeExternal = false
        )
        _externalWriteFailures.value = _externalWriteFailures.value - documentId
        return saved
    }

    fun updateAttachmentState(documentId: String, state: LocalSdrfAttachmentState): LocalSdrfDocument? {
        val existing = document(documentId) ?: return null
        return save(existing.copy(attachmentState = state), bumpVersion = false, writeExternal = false)
    }

    fun delete(documentId: String) {
        tsvFile(documentId).delete()
        metaFile(documentId).delete()
        _documents.value = _documents.value.filterNot { it.id == documentId }
        _externalWriteFailures.value = _externalWriteFailures.value - documentId
    }

    private fun writeBackToExternalUri(document: LocalSdrfDocument, tsv: String): Boolean {
        val uriString = document.externalUriString ?: return true
        val writer = externalWriter ?: context?.let { ctx ->
            { target: String, bytes: ByteArray ->
                ctx.contentResolver.openOutputStream(Uri.parse(target), "wt")?.use { out -> out.write(bytes) } != null
            }
        } ?: return false
        return runCatching { writer(uriString, tsv.toByteArray(Charsets.UTF_8)) }.getOrDefault(false)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "metadata.sdrf.tsv"
    }
}
