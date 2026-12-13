package info.proteo.cupcakelims.data.backup

import java.util.UUID

internal object PortableRecordValuesV1 {
    val timestampRange = -9_007_199_254_740_991L..9_007_199_254_740_991L

    fun isLocalId(value: String): Boolean = runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

    fun isServerId(value: String): Boolean {
        val id = value.toLongOrNull() ?: return false
        return id > 0 && id.toString() == value
    }

    fun canonicalId(value: String): String = UUID.fromString(value).toString().also { canonical ->
        require(canonical.equals(value, ignoreCase = true)) { "Invalid notebook record ID" }
    }
}
