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
data class AnnotationFoldersRoute(val sessionClientId: String, val folderId: Long? = null)

@Serializable
data class BenchModeRoute(val sessionClientId: String)

@Serializable
data object JobListRoute

@Serializable
data object CreateJobRoute

@Serializable
data class JobDetailRoute(val clientId: String)

@Serializable
data class MetadataTableEditorRoute(val jobClientId: String)

@Serializable
data object MetadataTablesBrowserRoute

@Serializable
data object TableTemplatesRoute

@Serializable
data class TableTemplateEditorRoute(val templateId: Long)

@Serializable
data object ColumnTemplatesRoute

@Serializable
data object LocalSdrfBrowserRoute

@Serializable
data class LocalSdrfEditorRoute(val documentId: String, val isPendingJobTable: Boolean = false)

@Serializable
data object LabGroupListRoute

@Serializable
data class CreateLabGroupRoute(val editingServerId: Long? = null)

@Serializable
data class LabGroupPermissionsRoute(val labGroupId: Long)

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
data object AccessibilitySettingsRoute

@Serializable
data object BenchInputSettingsRoute

@Serializable
data object BackupSettingsRoute

@Serializable
data object SyncIssuesRoute

@Serializable
data object SystemNotificationsRoute

@Serializable
data object AsyncTaskCenterRoute

@Serializable
data object OntologyBrowserRoute

@Serializable
data object VocabularyBrowserRoute

@Serializable
data class VocabularyTermsRoute(val vocabularyKey: String, val vocabularyLabel: String)

@Serializable
data object OfflineOntologyDataRoute

@Serializable
data object MetadataSettingsRoute

@Serializable
data object FavouritesManagementRoute

@Serializable
data object ImportProtocolRoute

@Serializable
data class AccessManagementRoute(val kind: String, val serverId: Long)

@Serializable
data object ProjectListRoute

@Serializable
data object CreateProjectRoute

@Serializable
data object TranscriptionSettingsRoute

@Serializable
data object DeviceTokensRoute

@Serializable
data object ProtocolsIOAccountSettingsRoute

@Serializable
data object ProtocolsIOBrowseRoute

@Serializable
data class ProtocolsIOSessionExportRoute(val sessionServerId: Long)

@Serializable
data class StorageLocationRoute(val parentServerId: Long? = null)

@Serializable
data class CreateStorageLocationRoute(val parentServerId: Long? = null, val editingServerId: Long? = null)

@Serializable
data class CreateStoredReagentRoute(val locationServerId: Long, val initialBarcode: String? = null)

@Serializable
data class StoredReagentDetailRoute(val clientId: String)

@Serializable
data object HelpSettingsRoute

@Serializable
data object OpenSourceLicensesRoute

@Serializable
data object TutorialsRoute
