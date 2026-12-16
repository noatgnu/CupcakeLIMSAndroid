package info.proteo.cupcakelims.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

sealed class ApiError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Transport(cause: Throwable) : ApiError(cause.message ?: "Network error", cause)
    class Http(val status: Int, val body: String) : ApiError("HTTP $status")
    class Decoding(cause: Throwable, val body: String) : ApiError("Failed to decode response", cause)
}

val ApiError.isIdempotentRequestInProgress: Boolean
    get() {
        if (this !is ApiError.Http || status != 409) return false
        val detail = runCatching {
            ((Json.parseToJsonElement(body) as? JsonObject)?.get("detail") as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
        }.getOrNull() ?: return false
        return "Idempotency-Key" in detail && "still being processed" in detail
    }

val ApiError.userFacingMessage: String
    get() = when (this) {
        is ApiError.Transport -> cause?.message ?: "Network error"
        is ApiError.Decoding -> "Failed to decode response"
        is ApiError.Http -> parseDrfErrorBody(body) ?: "Request failed ($status)"
    }

private fun parseDrfErrorBody(body: String): String? {
    if (body.isBlank()) return null
    return try {
        val json = Json.parseToJsonElement(body)
        val obj = json as? kotlinx.serialization.json.JsonObject ?: return null
        obj["non_field_errors"]?.let { joinStrings(it) }?.let { return it }
        obj["detail"]?.let { joinStrings(it) }?.let { return it }
        obj["error"]?.let { joinStrings(it) }?.let { return it }
        val fieldMessages = obj.entries.mapNotNull { (key, value) ->
            joinStrings(value)?.let { "$key: $it" }
        }
        fieldMessages.takeIf { it.isNotEmpty() }?.joinToString("; ")
    } catch (e: Exception) {
        null
    }
}

private fun joinStrings(element: JsonElement): String? = when (element) {
    is JsonArray -> element.mapNotNull { it.jsonPrimitive.contentOrNull }
        .joinToString(", ")
        .takeIf { it.isNotEmpty() }
    is JsonPrimitive -> element.contentOrNull
    else -> null
}
