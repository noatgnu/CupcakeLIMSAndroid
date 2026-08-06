package info.proteo.cupcakelims.auth.data

import kotlinx.serialization.Serializable

/**
 * Wire shapes verified directly against the Django source
 * (`ccc/authentication.py`, `ccc/view_modules/auth_views.py`,
 * `ccc/device_token/serializer.py`) rather than trusting the iOS reference
 * doc's field list blind.
 */
@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
    val rememberMe: Boolean = false
)

@Serializable
data class ExchangeAuthCodeRequest(
    val authCode: String
)

@Serializable
data class AuthUserDto(
    val id: Long,
    val username: String,
    val email: String,
    val firstName: String,
    val lastName: String,
    val isStaff: Boolean,
    val isSuperuser: Boolean,
    val dateJoined: String? = null,
    val lastLogin: String? = null
)

@Serializable
data class LoginResponse(
    val accessToken: String,
    val refreshToken: String,
    val user: AuthUserDto
)

@Serializable
data class UpdateProfileRequest(
    val firstName: String? = null,
    val lastName: String? = null,
    val email: String? = null,
    val currentPassword: String? = null
)

@Serializable
data class UpdateProfileResponse(
    val message: String,
    val user: AuthUserDto
)

@Serializable
data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String,
    val confirmPassword: String
)

@Serializable
data class ChangePasswordResponse(
    val message: String
)

@Serializable
data class DeviceTokenCreateRequest(
    val label: String,
    val description: String? = null,
    val permission: String = "write",
    val expiresAt: String? = null
)

@Serializable
data class DeviceTokenDto(
    val id: Long,
    val token: String,
    val label: String,
    val description: String? = null,
    val permission: String,
    val enabled: Boolean,
    val user: Long,
    val username: String,
    val createdAt: String,
    val lastUsedAt: String? = null,
    val expiresAt: String? = null,
    val isExpired: Boolean
)

@Serializable
data class RotateTokenResponse(
    val token: String
)

@Serializable
data class ToggleTokenResponse(
    val enabled: Boolean
)
