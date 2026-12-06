package info.proteo.cupcakelims.vocabulary.data

import kotlinx.serialization.Serializable

@Serializable
data class VocabularyDto(
    val id: Int,
    val key: String,
    val label: String,
    val kind: String,
    val description: String,
    val provider: String,
    val storage: String,
    val status: String,
    val approved: Boolean,
    val labGroup: Long? = null,
    val labGroupName: String? = null,
    val owner: Long? = null,
    val ownerUsername: String? = null,
    val plugin: Long? = null,
    val pluginName: String? = null,
    val sdrfShortName: String = "",
    val liveSearch: Boolean = false,
    val canManage: Boolean = false,
    val termCount: Int = 0,
    val lastLoadedAt: String? = null,
    val lastError: String? = null
)

@Serializable
data class VocabularyTermDto(
    val id: Int,
    val vocabulary: String,
    val externalId: String,
    val name: String,
    val description: String = "",
    val synonyms: List<String> = emptyList(),
    val obsolete: Boolean = false,
    val fetchedAt: String? = null
)
