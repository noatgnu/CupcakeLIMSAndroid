package info.proteo.cupcakelims.metadata.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

val METADATA_COLUMN_TYPE_OPTIONS = listOf("characteristics", "comment", "factor_value", "source_name", "special")

@Serializable
data class MetadataColumnModifierDto(
    val samples: String,
    val value: String
)

@Serializable
data class MetadataColumnDto(
    val id: Long,
    val name: String,
    val displayName: String? = null,
    val type: String,
    val columnPosition: Int = 0,
    val value: String? = null,
    val notApplicable: Boolean = false,
    val notAvailable: Boolean = false,
    val mandatory: Boolean = false,
    val hidden: Boolean = false,
    val readonly: Boolean = false,
    val staffOnly: Boolean = false,
    val ontologyType: String? = null,
    val ontologyOptions: List<String>? = null,
    val possibleDefaultValues: List<JsonElement>? = null,
    val validators: List<JsonObject>? = null,
    val inputType: String? = null,
    val units: List<String>? = null,
    val customValidationRules: JsonObject? = null,
    val modifiers: List<MetadataColumnModifierDto> = emptyList(),
    val updatedAt: String? = null,
    val template: Long? = null
)

@Serializable
data class MetadataTableDto(
    val id: Long,
    val name: String? = null,
    val sampleCount: Int = 0,
    val columns: List<MetadataColumnDto> = emptyList(),
    val canEdit: Boolean = false,
    val isLocked: Boolean = false,
    val shareToken: String? = null
)

@Serializable
data class MetadataTableListItemDto(
    val id: Long,
    val name: String? = null,
    val description: String? = null,
    val sampleCount: Int = 0,
    val ownerUsername: String? = null,
    val labGroup: Long? = null,
    val labGroupName: String? = null,
    val isLocked: Boolean = false,
    val isPublished: Boolean = false,
    val columnCount: Int = 0,
    val sampleRange: String? = null,
    val canEdit: Boolean = false,
    val canDelete: Boolean? = null
) {
    val isDeletable: Boolean get() = canDelete ?: canEdit
}

@Serializable
data class UpdateMetadataTableRequest(
    val name: String,
    val description: String?,
    val sampleCount: Int,
    val sampleCountConfirmed: Boolean?,
    val labGroup: Long?,
    val isPublished: Boolean,
    val isLocked: Boolean
)

@Serializable
data class CreateMetadataTableRequest(
    val name: String,
    val sampleCount: Int
)

@Serializable
data class ImportSdrfSyncResponse(
    val message: String? = null,
    val createdColumns: Int? = null,
    val createdPools: Int? = null,
    val sampleRows: Int? = null
)

@Serializable
data class AttachLocalSdrfToJobPayload(
    val localDocumentId: String,
    val jobClientId: String,
    val jobName: String,
    val fileName: String,
    val tsvSnapshot: String,
    val snapshotVersion: Int,
    val metadataTableServerId: Long? = null
)

@Serializable
data class ShareTokenResponse(val shareToken: String)

@Serializable
data class RemoveSamplesRequestDto(val sampleIndices: List<Int>)

@Serializable
data class SamplesRemovedResponseDto(
    val oldSampleCount: Int,
    val newSampleCount: Int,
    val removed: List<Int>
)

@Serializable
data class AddMetadataColumnRequest(
    val name: String,
    val type: String,
    val value: String?,
    val ontologyType: String? = null,
    val templateId: Long? = null
)

@Serializable
data class AddMetadataColumnResponse(
    val column: MetadataColumnDto
)

@Serializable
data class UpdateMetadataValueRequest(
    val columnId: Long,
    val value: String
)

@Serializable
data class CreateMetadataColumnRequest(
    val metadataTable: Long,
    val name: String,
    val type: String,
    val value: String?,
    val ontologyType: String? = null,
    val template: Long? = null
)

@Serializable
data class PatchMetadataColumnValueRequest(
    val value: String
)

@Serializable
data class UpdateColumnValueRequest(
    val value: String,
    val sampleIndices: List<Int>? = null,
    val valueType: String = "default",
    val expectedUpdatedAt: String? = null
)

@Serializable
data class UpdateColumnValueResponse(
    val message: String? = null,
    val column: MetadataColumnDto
)

@Serializable
data class BulkSampleValueEntry(
    val sampleIndex: Int,
    val value: String
)

@Serializable
data class BulkUpdateSampleValuesRequest(
    val updates: List<BulkSampleValueEntry>,
    val expectedUpdatedAt: String? = null
)

@Serializable
data class BulkUpdateSampleValuesResponse(
    val message: String? = null,
    val updatedCount: Int = 0,
    val failedCount: Int = 0,
    val column: MetadataColumnDto
)

@Serializable
data class CreateMetadataTableTemplateRequest(
    val name: String
)

@Serializable
data class MetadataTableTemplateDto(
    val id: Long,
    val name: String,
    val description: String? = null,
    val ownerUsername: String? = null,
    val labGroup: Long? = null,
    val visibility: String = "private",
    val isDefault: Boolean = false,
    val columnCount: Int = 0,
    val schemaNames: List<String> = emptyList(),
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val userColumns: List<MetadataColumnDto>? = null
)

@Serializable
data class GroupedColumnTemplateDto(
    val columnName: String,
    val columnType: String,
    val schemaCount: Int = 0,
    val schemas: List<String> = emptyList(),
    val templateIds: List<Long> = emptyList(),
    val sampleTemplate: MetadataColumnTemplateDto? = null
)

@Serializable
data class MetadataColumnTemplateDto(
    val id: Long,
    val name: String,
    val description: String? = null,
    val columnName: String,
    val columnType: String,
    val defaultValue: String? = null,
    val defaultPosition: Int? = null,
    val ontologyType: String? = null,
    val visibility: String = "private",
    val ownerUsername: String? = null,
    val labGroupName: String? = null,
    val schemaName: String? = null,
    val schema: Long? = null,
    val sourceSchema: String? = null,
    val isActive: Boolean = true,
    val usageCount: Int = 0,
    val tags: List<String> = emptyList(),
    val category: String? = null,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val labGroup: Long? = null,
    val isSystemTemplate: Boolean = false,
    val enableTypeahead: Boolean = true,
    val notAvailable: Boolean = false,
    val excelValidation: Boolean = true
)

@Serializable
data class SamplePoolDto(
    val id: Long,
    val poolName: String,
    val poolDescription: String? = null,
    val pooledOnlySamples: List<Int> = emptyList(),
    val pooledAndIndependentSamples: List<Int> = emptyList(),
    val isReference: Boolean = false,
    val sdrfValue: String? = null,
    val totalSamples: Int = 0
)

@Serializable
data class CreateSamplePoolRequest(
    val metadataTable: Long,
    val poolName: String,
    val poolDescription: String?,
    val pooledOnlySamples: List<Int>,
    val pooledAndIndependentSamples: List<Int>,
    val isReference: Boolean
)

@Serializable
data class UpdateSamplePoolRequest(
    val poolName: String,
    val poolDescription: String?,
    val pooledOnlySamples: List<Int>,
    val pooledAndIndependentSamples: List<Int>,
    val isReference: Boolean
)


@Serializable
data class ReplaceColumnValueRequest(
    val oldValue: String,
    val newValue: String,
    val updatePools: Boolean
)

@Serializable
data class ReplaceColumnValueResponse(
    val message: String? = null,
    val oldValue: String? = null,
    val newValue: String? = null,
    val defaultValueUpdated: Boolean = false,
    val modifiersMerged: Int = 0,
    val modifiersDeleted: Int = 0,
    val samplesRevertedToDefault: Int = 0,
    val poolColumnsUpdated: Int = 0
)

@Serializable
data class AutofillVariationDto(
    val columnId: Long,
    val type: String,
    val start: Int? = null,
    val end: Int? = null,
    val step: Int? = null,
    val values: List<String>? = null,
    val pattern: String? = null,
    val count: Int? = null
)

@Serializable
data class AdvancedAutofillRequestDto(
    val templateSamples: List<Int>,
    val targetSampleCount: Int,
    val variations: List<AutofillVariationDto>,
    val fillStrategy: String
)

@Serializable
data class AdvancedAutofillResponseDto(
    val status: String? = null,
    val samplesModified: Int? = null,
    val columnsModified: Int? = null,
    val variationsCombinations: Int? = null,
    val strategy: String? = null
)

@Serializable
data class UpdateMetadataColumnSettingsRequest(
    val name: String,
    val type: String,
    val mandatory: Boolean,
    val hidden: Boolean,
    val readonly: Boolean,
    val staffOnly: Boolean,
    val ontologyType: String
)

@Serializable
data class CreateTableFromTemplateRequest(
    val name: String,
    val templateId: Long,
    val description: String? = null,
    val sampleCount: Int,
    val labGroupId: Long? = null
)
