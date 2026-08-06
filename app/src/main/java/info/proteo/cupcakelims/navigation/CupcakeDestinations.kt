package info.proteo.cupcakelims.navigation

import kotlinx.serialization.Serializable

@Serializable
data object SplashRoute

@Serializable
data object InstanceListRoute

@Serializable
data object AddInstanceRoute

@Serializable
data class LoginRoute(val instanceId: String)

@Serializable
data object HomeRoute

@Serializable
data object ProtocolListRoute

@Serializable
data object CreateProtocolRoute

@Serializable
data class ProtocolDetailRoute(val clientId: String)

@Serializable
data class EditProtocolRoute(val clientId: String)

@Serializable
data class SectionDetailRoute(val clientId: String)

@Serializable
data object SessionListRoute

@Serializable
data object CreateSessionRoute

@Serializable
data class SessionDetailRoute(val clientId: String)

@Serializable
data class EditSessionRoute(val clientId: String)

@Serializable
data object JobListRoute

@Serializable
data object CreateJobRoute

@Serializable
data class JobDetailRoute(val clientId: String)

@Serializable
data object LabGroupListRoute

@Serializable
data class CreateLabGroupRoute(val editingServerId: Long? = null)

@Serializable
data class LabGroupDetailRoute(val serverId: Long)

@Serializable
data object LabGroupPendingInvitationsRoute

@Serializable
data object InstrumentListRoute

@Serializable
data class CreateInstrumentRoute(val editingServerId: Long? = null)

@Serializable
data class InstrumentDetailRoute(val serverId: Long)

@Serializable
data object AccountSettingsRoute

@Serializable
data object AppearanceSettingsRoute

@Serializable
data object DeviceTokensRoute

@Serializable
data class StorageLocationRoute(val parentServerId: Long? = null)

@Serializable
data class CreateStorageLocationRoute(val parentServerId: Long? = null, val editingServerId: Long? = null)

@Serializable
data class CreateStoredReagentRoute(val locationServerId: Long)

@Serializable
data class StoredReagentDetailRoute(val clientId: String)
