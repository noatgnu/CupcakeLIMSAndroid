package info.proteo.cupcakelims.storage.data

import java.net.URI

enum class CupcakeBenchAction(val wireValue: String, val displayTitle: String) {
    NEXT_STEP("next-step", "Next Step"),
    PREVIOUS_STEP("prev-step", "Previous Step"),
    TIMER_TOGGLE("timer-toggle", "Start / Pause Timer"),
    TAKE_PHOTO("take-photo", "Take Photo"),
    START_NOTE("start-note", "Start Note"),
    READ_DISPLAY("read-display", "Read Instrument Display"),
    CONFIRM("confirm", "Confirm"),
    CANCEL("cancel", "Cancel");

    companion object {
        fun fromWireValue(value: String?): CupcakeBenchAction? {
            val normalized = value?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.wireValue == normalized }
        }
    }
}

sealed interface CupcakeScanPayload {
    data class StoredReagent(val serverId: Long, val storageObjectServerId: Long? = null) : CupcakeScanPayload
    data class StorageObject(val serverId: Long) : CupcakeScanPayload
    data class Instrument(val serverId: Long) : CupcakeScanPayload
    data class SessionAnnotation(val sessionServerId: Long, val annotationServerId: Long? = null) : CupcakeScanPayload
    data class BenchAction(val action: CupcakeBenchAction) : CupcakeScanPayload
    data class Barcode(val value: String) : CupcakeScanPayload
}

val CupcakeScanPayload.benchInterruptionDescription: String
    get() = when (this) {
        is CupcakeScanPayload.StoredReagent -> "a stored reagent"
        is CupcakeScanPayload.StorageObject -> "a storage location"
        is CupcakeScanPayload.Instrument -> "an instrument"
        is CupcakeScanPayload.SessionAnnotation -> "a session note"
        is CupcakeScanPayload.BenchAction -> "a Bench Mode action card"
        is CupcakeScanPayload.Barcode -> "a barcode"
    }

object CupcakeScanPayloadParser {
    fun parse(raw: String): CupcakeScanPayload? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val uri = runCatching { URI(trimmed) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        if (uri != null && scheme == "cupcake") {
            parseCupcakeScheme(uri)?.let { return it }
        } else if (uri != null && (scheme == "http" || scheme == "https")) {
            parseWebUrl(uri)?.let { return it }
        }

        return CupcakeScanPayload.Barcode(trimmed)
    }

    fun webOrigin(serverBaseUrl: String?): String? {
        val raw = serverBaseUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host ?: return null

        var path = (uri.path ?: "").trimEnd('/')
        when {
            path.lowercase().endsWith("/api/v1") -> path = path.dropLast("/api/v1".length)
            path.lowercase().endsWith("/api") -> path = path.dropLast("/api".length)
        }
        path = path.trimEnd('/')
        val portPart = if (uri.port != -1) ":${uri.port}" else ""
        return "$scheme://$host$portPart$path"
    }

    fun shareUrlForStoredReagent(
        serverBaseUrl: String?,
        storedReagentServerId: Long,
        storageObjectServerId: Long?
    ): String {
        val origin = webOrigin(serverBaseUrl)
        if (origin != null && storageObjectServerId != null) {
            return "$origin/#/storage/$storageObjectServerId?reagentId=$storedReagentServerId"
        }
        return if (storageObjectServerId != null) {
            "cupcake://reagent/$storedReagentServerId?storage=$storageObjectServerId"
        } else {
            "cupcake://reagent/$storedReagentServerId"
        }
    }

    fun shareUrlForStorageObject(serverBaseUrl: String?, storageObjectServerId: Long): String {
        val origin = webOrigin(serverBaseUrl)
        return if (origin != null) "$origin/#/storage/$storageObjectServerId" else "cupcake://storage/$storageObjectServerId"
    }

    fun shareUrlForInstrument(serverBaseUrl: String?, instrumentServerId: Long): String {
        val origin = webOrigin(serverBaseUrl)
        return if (origin != null) "$origin/#/instruments/$instrumentServerId" else "cupcake://instrument/$instrumentServerId"
    }

    fun actionUri(action: CupcakeBenchAction): String = "cupcake://action/${action.wireValue}"

    fun parseIdCsv(csv: String?): List<Long> =
        csv.orEmpty()
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .distinct()
            .sorted()

    fun formatIdCsv(ids: Collection<Long>): String =
        ids.distinct().sorted().joinToString(",")

    private fun parseCupcakeScheme(uri: URI): CupcakeScanPayload? {
        val host = uri.host?.lowercase() ?: return null
        val segments = (uri.path ?: "").split("/").filter { it.isNotBlank() }
        val query = parseQueryParams(uri.rawQuery)

        return when (host) {
            "reagent", "stored-reagent" -> {
                val id = (segments.firstOrNull() ?: query["id"] ?: query["reagentId"])?.toLongOrNull() ?: return null
                val storageId = (query["storage"] ?: query["storageId"])?.toLongOrNull()
                CupcakeScanPayload.StoredReagent(id, storageId)
            }
            "storage" -> {
                val storageId = (segments.firstOrNull() ?: query["id"])?.toLongOrNull() ?: return null
                val reagentId = (query["reagentId"] ?: query["reagent"])?.toLongOrNull()
                if (reagentId != null) {
                    CupcakeScanPayload.StoredReagent(reagentId, storageId)
                } else {
                    CupcakeScanPayload.StorageObject(storageId)
                }
            }
            "instrument", "instruments" -> {
                val id = (segments.firstOrNull() ?: query["id"])?.toLongOrNull() ?: return null
                CupcakeScanPayload.Instrument(id)
            }
            "action" -> {
                val action = CupcakeBenchAction.fromWireValue(segments.firstOrNull() ?: query["name"]) ?: return null
                CupcakeScanPayload.BenchAction(action)
            }
            "annotation" -> {
                val sessionId = query["session"]?.toLongOrNull() ?: return null
                val annotationId = query["id"]?.toLongOrNull()
                CupcakeScanPayload.SessionAnnotation(sessionId, annotationId)
            }
            else -> null
        }
    }

    private fun parseWebUrl(uri: URI): CupcakeScanPayload? {
        val fragment = uri.rawFragment
        if (fragment != null && fragment.startsWith("/")) {
            val routePath = fragment.substringBefore("?")
            val routeQuery = fragment.substringAfter("?", "").ifEmpty { null }
            parseWebRoute(routePath, parseQueryParams(routeQuery))?.let { return it }
        }
        return parseWebRoute(uri.path ?: "", parseQueryParams(uri.rawQuery))
    }

    private fun parseWebRoute(path: String, query: Map<String, String>): CupcakeScanPayload? {
        val segments = path.split("/").filter { it.isNotBlank() }

        val storageIndex = segments.indexOfLast { it.equals("storage", ignoreCase = true) }
        if (storageIndex >= 0 && storageIndex + 1 < segments.size) {
            val storageId = segments[storageIndex + 1].toLongOrNull()
            if (storageId != null) {
                val reagentId = (query["reagentId"] ?: query["reagent"])?.toLongOrNull()
                return if (reagentId != null) {
                    CupcakeScanPayload.StoredReagent(reagentId, storageId)
                } else {
                    CupcakeScanPayload.StorageObject(storageId)
                }
            }
        }

        val instrumentIndex = segments.indexOfLast { it.equals("instruments", ignoreCase = true) }
        if (instrumentIndex >= 0 && instrumentIndex + 1 < segments.size) {
            val instrumentId = segments[instrumentIndex + 1].toLongOrNull()
            if (instrumentId != null) {
                return CupcakeScanPayload.Instrument(instrumentId)
            }
        }

        return null
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (pair in rawQuery.split("&")) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = pair.substring(0, idx)
                val value = pair.substring(idx + 1)
                result[key] = value
            }
        }
        return result
    }
}
