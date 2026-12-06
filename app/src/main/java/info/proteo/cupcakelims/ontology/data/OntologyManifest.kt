package info.proteo.cupcakelims.ontology.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OntologyManifest(
    @SerialName("format_version") val formatVersion: Int = 1,
    val tables: List<OntologyManifestTable> = emptyList()
)

@Serializable
data class OntologyManifestTable(
    val dataset: String = "",
    val name: String,
    val file: String,
    @SerialName("row_count") val rowCount: Long = 0,
    @SerialName("uncompressed_bytes") val uncompressedBytes: Long = 0,
    @SerialName("compressed_bytes") val compressedBytes: Long = 0
)

@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String? = null,
    val assets: List<GitHubReleaseAsset> = emptyList()
)

@Serializable
data class GitHubReleaseAsset(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val size: Long = 0
)

data class OntologyBundleState(
    val typeKey: String,
    val importedAtMillis: Long?,
    val sizeBytes: Long
) {
    val isImported: Boolean get() = importedAtMillis != null
}
