package info.proteo.cupcakelims.instrument.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class ExternalContactDetailDto(
    val id: Long,
    val contactMethodAltName: String = "",
    val contactType: String = "other",
    val contactValue: String = ""
)

@Serializable
data class ExternalContactDto(
    val id: Long,
    val contactName: String,
    val contactDetails: List<ExternalContactDetailDto> = emptyList()
)

@Serializable
data class SupportInformationDto(
    val id: Long,
    val vendorName: String? = null,
    val vendorContacts: List<ExternalContactDto> = emptyList(),
    val manufacturerName: String? = null,
    val manufacturerContacts: List<ExternalContactDto> = emptyList(),
    val serialNumber: String? = null,
    val maintenanceFrequencyDays: Int? = null,
    val locationName: String? = null,
    val warrantyStartDate: String? = null,
    val warrantyEndDate: String? = null
)

@Serializable
data class InstrumentSupportDetailDto(
    val id: Long,
    val user: Long? = null,
    val supportInformation: List<SupportInformationDto> = emptyList()
)

@Serializable
data class LinkSupportInformationRequest(val supportInformation: List<Long>)

@Serializable
data class SupportContactsRequest(val vendorContactsIds: List<Long>, val manufacturerContactsIds: List<Long>)

@Serializable
data class CreateContactDetailRequest(val contactMethodAltName: String, val contactType: String, val contactValue: String)

@Serializable
data class CreateExternalContactRequest(val contactName: String, val contactDetailsIds: List<Long>)

@Serializable
data class InstrumentPermissionDto(
    val id: Long,
    val instrument: Long,
    val user: Long,
    val userUsername: String? = null,
    val userDisplayName: String? = null,
    val canView: Boolean = false,
    val canBook: Boolean = false,
    val canManage: Boolean = false
)

@Serializable
data class CreateInstrumentPermissionRequest(
    val user: Long,
    val instrument: Long,
    val canView: Boolean,
    val canBook: Boolean,
    val canManage: Boolean
)

@Serializable
data class UpdateInstrumentPermissionRequest(val canView: Boolean, val canBook: Boolean, val canManage: Boolean)

@Serializable
data class AttachmentNoteData(val annotation: String, val annotationType: String)

@Serializable
data class CreateMaintenanceNoteRequest(val maintenanceLog: Long, val annotationData: AttachmentNoteData)

@Serializable
data class MaintenanceLogAnnotationDto(
    val id: Long,
    val maintenanceLog: Long,
    val annotation: Long? = null,
    val annotationName: String? = null,
    val annotationType: String? = null,
    val annotationText: String? = null,
    val fileUrl: String? = null,
    val createdAt: String? = null
)

@Serializable
data class AttachmentUploadResponse(
    val annotationId: Long? = null,
    val maintenanceLogAnnotationId: Long? = null,
    val message: String? = null,
    val warning: String? = null,
    val error: String? = null
)

@Serializable
data class InstrumentFileDto(
    val id: Long,
    val instrument: Long,
    val folder: Long? = null,
    val folderName: String? = null,
    val annotationName: String? = null,
    val annotationType: String? = null,
    val annotationText: String? = null,
    val fileUrl: String? = null,
    val createdAt: String? = null
) {
    val displayName: String
        get() = annotationName?.takeIf { it.isNotBlank() } ?: annotationText?.takeIf { it.isNotBlank() } ?: "Untitled"
}

@Serializable
data class InstrumentFileUploadResponse(
    val annotationId: Long? = null,
    val instrumentAnnotationId: Long? = null,
    val message: String? = null,
    val warning: String? = null,
    val error: String? = null
)

data class SupportInformationDraft(
    val id: Long? = null,
    val vendorName: String = "",
    val manufacturerName: String = "",
    val serialNumber: String = "",
    val maintenanceFrequencyDays: String = "",
    val warrantyStartDate: String = "",
    val warrantyEndDate: String = ""
) {
    val frequencyError: String?
        get() = maintenanceFrequencyDays.trim().takeIf { it.isNotEmpty() && (it.toIntOrNull() ?: 0) <= 0 }
            ?.let { "Enter a whole number of days" }

    val dateError: String?
        get() {
            val dates = listOf(warrantyStartDate, warrantyEndDate).map { it.trim() }.filter { it.isNotEmpty() }
            if (dates.any { !DATE_PATTERN.matches(it) }) return "Use YYYY-MM-DD"
            val start = warrantyStartDate.trim()
            val end = warrantyEndDate.trim()
            if (start.isNotEmpty() && end.isNotEmpty() && end < start) return "The warranty ends before it starts"
            return null
        }

    val canSave: Boolean
        get() = frequencyError == null && dateError == null &&
            listOf(vendorName, manufacturerName, serialNumber).any { it.isNotBlank() }

    fun toBody(): JsonObject = JsonObject(
        mapOf(
            "vendor_name" to text(vendorName),
            "manufacturer_name" to text(manufacturerName),
            "serial_number" to text(serialNumber),
            "maintenance_frequency_days" to (maintenanceFrequencyDays.trim().toIntOrNull()?.let { JsonPrimitive(it) } ?: JsonNull),
            "warranty_start_date" to text(warrantyStartDate),
            "warranty_end_date" to text(warrantyEndDate)
        )
    )

    private fun text(value: String) = value.trim().takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) } ?: JsonNull

    companion object {
        private val DATE_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun from(info: SupportInformationDto) = SupportInformationDraft(
            id = info.id,
            vendorName = info.vendorName.orEmpty(),
            manufacturerName = info.manufacturerName.orEmpty(),
            serialNumber = info.serialNumber.orEmpty(),
            maintenanceFrequencyDays = info.maintenanceFrequencyDays?.toString().orEmpty(),
            warrantyStartDate = info.warrantyStartDate.orEmpty(),
            warrantyEndDate = info.warrantyEndDate.orEmpty()
        )
    }
}

enum class WarrantyState { None, Active, EndingSoon, Expired }

fun warrantyState(endDate: String?, today: String): WarrantyState {
    val end = endDate?.takeIf { it.length == 10 } ?: return WarrantyState.None
    if (end < today) return WarrantyState.Expired
    val soon = runCatching { java.time.LocalDate.parse(today).plusDays(60).toString() }.getOrNull() ?: return WarrantyState.Active
    return if (end <= soon) WarrantyState.EndingSoon else WarrantyState.Active
}
