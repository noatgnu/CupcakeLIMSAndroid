package info.proteo.cupcakelims.core.network

object AuthHeaders {
    fun bearer(accessToken: String) = "Bearer $accessToken"
    fun deviceToken(token: String) = "DeviceToken $token"
}
