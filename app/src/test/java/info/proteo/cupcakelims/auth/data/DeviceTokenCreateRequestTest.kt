package info.proteo.cupcakelims.auth.data

import info.proteo.cupcakelims.core.network.NetworkModule
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceTokenCreateRequestTest {
    private val json = NetworkModule.provideJson()

    @Test
    fun signInTokenRequestsWritePermission() {
        val body = json.parseToJsonElement(json.encodeToString(DeviceTokenCreateRequest(label = "Pixel"))).jsonObject
        assertEquals("write", body["permission"]?.jsonPrimitive?.content)
    }

    @Test
    fun explicitWritePermissionIsSent() {
        val body = json.parseToJsonElement(
            json.encodeToString(DeviceTokenCreateRequest(label = "Pixel", permission = "write"))
        ).jsonObject
        assertEquals("write", body["permission"]?.jsonPrimitive?.content)
    }

    @Test
    fun readPermissionIsSent() {
        val body = json.parseToJsonElement(
            json.encodeToString(DeviceTokenCreateRequest(label = "Pixel", permission = "read"))
        ).jsonObject
        assertEquals("read", body["permission"]?.jsonPrimitive?.content)
    }
}
