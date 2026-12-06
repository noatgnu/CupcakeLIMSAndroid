package info.proteo.cupcakelims.storage.data

import kotlinx.serialization.Serializable

@Serializable
data class ReagentDto(
    val id: Long,
    val name: String,
    val unit: String
)

@Serializable
data class CreateReagentRequest(
    val name: String,
    val unit: String
)

@Serializable
data class StoredReagentDto(
    val id: Long,
    val reagent: Long? = null,
    val reagentName: String? = null,
    val reagentUnit: String? = null,
    val storageObject: Long? = null,
    val storageObjectName: String? = null,
    val quantity: Double = 0.0,
    val currentQuantity: Double? = null,
    val molecularWeight: Double? = null,
    val notes: String? = null,
    val barcode: String? = null,
    val shareable: Boolean = true,
    val expirationDate: String? = null,
    val lowStockThreshold: Double? = null,
    val notifyOnLowStock: Boolean = false,
    val metadataTableId: Long? = null
)

@Serializable
data class CreateStoredReagentRequest(
    val reagent: Long,
    val storageObject: Long,
    val quantity: Double,
    val molecularWeight: Double?,
    val notes: String?,
    val barcode: String?,
    val shareable: Boolean,
    val expirationDate: String?,
    val lowStockThreshold: Double?,
    val notifyOnLowStock: Boolean
)

data class ReagentSuggestion(
    val reagent: StoredReagentDto,
    val locationBreadcrumb: String?
)

@Serializable
data class ReagentActionDto(
    val id: Long,
    val reagent: Long,
    val actionType: String = "add",
    val quantity: Double = 0.0,
    val notes: String? = null
)

@Serializable
data class CreateReagentActionRequest(
    val reagent: Long,
    val actionType: String,
    val quantity: Double,
    val notes: String?
)
