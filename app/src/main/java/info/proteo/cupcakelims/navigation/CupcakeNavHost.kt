package info.proteo.cupcakelims.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import info.proteo.cupcakelims.notification.ui.SystemNotificationsScreen
import info.proteo.cupcakelims.storage.data.CupcakeScanPayload
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import info.proteo.cupcakelims.auth.ui.AddInstanceScreen
import info.proteo.cupcakelims.auth.ui.HomeScreen
import info.proteo.cupcakelims.auth.ui.InstanceListScreen
import info.proteo.cupcakelims.auth.ui.LoginScreen
import info.proteo.cupcakelims.bench.ui.BenchModeScreen
import info.proteo.cupcakelims.instrument.ui.CreateInstrumentScreen
import info.proteo.cupcakelims.instrument.ui.InstrumentDetailScreen
import info.proteo.cupcakelims.instrument.ui.InstrumentListScreen
import info.proteo.cupcakelims.instrument.ui.InstrumentsTwoPane
import info.proteo.cupcakelims.job.ui.CreateJobScreen
import info.proteo.cupcakelims.job.ui.JobDetailScreen
import info.proteo.cupcakelims.job.ui.JobListScreen
import info.proteo.cupcakelims.labgroup.ui.CreateLabGroupScreen
import info.proteo.cupcakelims.labgroup.ui.LabGroupDetailScreen
import info.proteo.cupcakelims.labgroup.ui.LabGroupPermissionsScreen
import info.proteo.cupcakelims.labgroup.ui.LabGroupListScreen
import info.proteo.cupcakelims.labgroup.ui.LabGroupsTwoPane
import info.proteo.cupcakelims.labgroup.ui.PendingInvitationsScreen
import info.proteo.cupcakelims.protocol.ui.CreateProtocolScreen
import info.proteo.cupcakelims.protocol.ui.EditProtocolScreen
import info.proteo.cupcakelims.protocol.ui.ProtocolDetailScreen
import info.proteo.cupcakelims.protocol.ui.ProtocolListScreen
import info.proteo.cupcakelims.asynctask.ui.AsyncTaskCenterScreen
import info.proteo.cupcakelims.access.data.AccessTarget
import info.proteo.cupcakelims.access.ui.AccessManagementScreen
import info.proteo.cupcakelims.protocol.ui.ImportProtocolScreen
import info.proteo.cupcakelims.settings.ui.MetadataSettingsScreen
import info.proteo.cupcakelims.settings.ui.OpenSourceLicensesScreen
import info.proteo.cupcakelims.metadata.ui.FavouritesManagementScreen
import info.proteo.cupcakelims.metadata.ui.LocalSdrfBrowserScreen
import info.proteo.cupcakelims.metadata.ui.LocalSdrfEditorScreen
import info.proteo.cupcakelims.metadata.ui.MetadataTableEditorScreen
import info.proteo.cupcakelims.metadata.ui.MetadataTableEditorViewModel
import info.proteo.cupcakelims.metadata.ui.ColumnTemplatesScreen
import info.proteo.cupcakelims.metadata.ui.MetadataTablesBrowserScreen
import info.proteo.cupcakelims.metadata.ui.TableTemplateEditorScreen
import info.proteo.cupcakelims.metadata.ui.TableTemplatesScreen
import info.proteo.cupcakelims.ontology.ui.OfflineOntologyDataScreen
import info.proteo.cupcakelims.ontology.ui.OfflineOntologyDataViewModel
import info.proteo.cupcakelims.ontology.ui.ReferenceDataImportErrorDialog
import info.proteo.cupcakelims.ontology.ui.ReferenceDataPreloadPrompt
import info.proteo.cupcakelims.ontology.ui.ReferenceDataProgress
import info.proteo.cupcakelims.ontology.ui.OntologyBrowserScreen
import info.proteo.cupcakelims.sync.ui.SyncIssuesScreen
import info.proteo.cupcakelims.project.ui.CreateProjectScreen
import info.proteo.cupcakelims.project.ui.ProjectsTwoPane
import info.proteo.cupcakelims.protocol.ui.ProtocolsTwoPane
import info.proteo.cupcakelims.protocol.ui.SectionDetailScreen
import info.proteo.cupcakelims.settings.ui.AccountSettingsScreen
import info.proteo.cupcakelims.settings.ui.AccessibilitySettingsScreen
import info.proteo.cupcakelims.settings.ui.AppearanceSettingsScreen
import info.proteo.cupcakelims.settings.ui.BackupSettingsScreen
import info.proteo.cupcakelims.settings.ui.BenchInputSettingsScreen
import info.proteo.cupcakelims.settings.ui.TranscriptionSettingsScreen
import info.proteo.cupcakelims.settings.ui.DeviceTokensScreen
import info.proteo.cupcakelims.protocolsio.ui.ProtocolsIOAccountSettingsScreen
import info.proteo.cupcakelims.protocolsio.ui.ProtocolsIOBrowseScreen
import info.proteo.cupcakelims.protocolsio.ui.ProtocolsIOSessionExportScreen
import info.proteo.cupcakelims.vocabulary.ui.VocabularyBrowserScreen
import info.proteo.cupcakelims.vocabulary.ui.VocabularyTermsScreen
import info.proteo.cupcakelims.session.ui.AnnotationFoldersTwoPane
import info.proteo.cupcakelims.session.ui.CreateSessionScreen
import info.proteo.cupcakelims.storage.ui.CreateStorageLocationScreen
import info.proteo.cupcakelims.storage.ui.CreateStoredReagentScreen
import info.proteo.cupcakelims.storage.ui.StorageTwoPane
import info.proteo.cupcakelims.storage.ui.StoredReagentDetailScreen
import info.proteo.cupcakelims.session.ui.EditSessionScreen
import info.proteo.cupcakelims.session.ui.SessionDetailScreen
import info.proteo.cupcakelims.session.ui.SessionListScreen
import info.proteo.cupcakelims.session.ui.SessionsTwoPane
import info.proteo.cupcakelims.tutorial.ui.HelpSettingsScreen
import info.proteo.cupcakelims.tutorial.ui.TutorialListScreen
import info.proteo.cupcakelims.tutorial.ui.TutorialOverlayHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

@Composable
fun CupcakeNavHost(
    navController: NavHostController = rememberNavController(),
    deepLinkResolver: DeepLinkResolverViewModel = hiltViewModel(),
    referenceData: OfflineOntologyDataViewModel = hiltViewModel()
) {
    LaunchedEffect(deepLinkResolver) {
        deepLinkResolver.dispatcher.pending.filterNotNull().collect {
            val payload = deepLinkResolver.dispatcher.consume() ?: return@collect
            withContext(Dispatchers.Main.immediate) {
                when (payload) {
                    is CupcakeScanPayload.StoredReagent -> {
                        val clientId = deepLinkResolver.resolveReagentClientId(payload.serverId)
                        if (clientId != null) {
                            navController.navigate(StoredReagentDetailRoute(clientId))
                        } else if (payload.storageObjectServerId != null) {
                            navController.navigate(StorageLocationRoute(payload.storageObjectServerId))
                        }
                    }
                    is CupcakeScanPayload.StorageObject -> {
                        navController.navigate(StorageLocationRoute(payload.serverId))
                    }
                    is CupcakeScanPayload.Instrument -> {
                        navController.navigate(InstrumentDetailRoute(payload.serverId))
                    }
                    else -> Unit
                }
            }
        }
    }

    TutorialOverlayHost(
        onExitedToNone = { navController.navigateAndClear(InstanceListRoute) },
        onExitedToNotebook = { navController.navigateAndClear(HomeRoute) }
    ) {
        NavHost(navController = navController, startDestination = SplashRoute) {
        composable<SplashRoute> { SplashGate(navController) }

        composable<InstanceListRoute> {
            InstanceListScreen(
                onAddInstance = { navController.navigate(AddInstanceRoute) },
                onNeedsLogin = { instanceId -> navController.navigate(LoginRoute(instanceId)) },
                onSignedIn = { navController.navigateAndClear(HomeRoute) },
                onOpenLocalSdrf = { navController.navigate(LocalSdrfBrowserRoute) },
                onOpenTutorials = { navController.navigate(TutorialsRoute) }
            )
        }

        composable<AddInstanceRoute> {
            AddInstanceScreen(
                onAdded = { instanceId ->
                    navController.navigate(LoginRoute(instanceId)) {
                        popUpTo(AddInstanceRoute) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable<LoginRoute> { entry ->
            val instanceId = entry.toRoute<LoginRoute>().instanceId
            if (!notebookIsOpen(
                    key = instanceId,
                    onChooseNotebook = { navController.navigateAndClear(InstanceListRoute) },
                    inspect = { it.inspectNotebook(instanceId) }
                )
            ) return@composable
            LoginScreen(
                onSignedIn = { navController.navigateAndClear(HomeRoute) },
                onSwitchInstance = { navController.navigateAndClear(InstanceListRoute) }
            )
        }

        composable<HomeRoute> {
            if (!notebookIsOpen(
                    onChooseNotebook = { navController.navigateAndClear(InstanceListRoute) },
                    inspect = AppStartViewModel::inspectActiveNotebook
                )
            ) return@composable
            MainTabsScreen(
                onSwitchInstance = { navController.navigateAndClear(InstanceListRoute) },
                onSignedOut = { navController.navigateAndClear(InstanceListRoute) },
                onCreateProtocol = { navController.navigate(CreateProtocolRoute) },
                onImportProtocol = { navController.navigate(ImportProtocolRoute) },
                onBrowseProtocolsIO = { navController.navigate(ProtocolsIOBrowseRoute) },
                onOpenSection = { clientId -> navController.navigate(SectionDetailRoute(clientId)) },
                onManageProtocolAccess = { serverId -> navController.navigate(AccessManagementRoute("protocol", serverId)) },
                onOpenSession = { clientId -> navController.navigate(SessionDetailRoute(clientId)) },
                onEditProtocol = { clientId -> navController.navigate(EditProtocolRoute(clientId)) },
                onCreateSession = { navController.navigate(CreateSessionRoute) },
                onEditSession = { clientId -> navController.navigate(EditSessionRoute(clientId)) },
                onManageSessionAccess = { serverId -> navController.navigate(AccessManagementRoute("session", serverId)) },
                onExportSessionToProtocolsIO = { serverId -> navController.navigate(ProtocolsIOSessionExportRoute(serverId)) },
                onOpenSessionFolders = { clientId -> navController.navigate(AnnotationFoldersRoute(clientId)) },
                onOpenBenchMode = { clientId -> navController.navigate(BenchModeRoute(clientId)) },
                onCreateJob = { navController.navigate(CreateJobRoute) },
                onOpenMetadataEditor = { clientId -> navController.navigate(MetadataTableEditorRoute(clientId)) },
                onOpenLocalSdrf = { navController.navigate(LocalSdrfBrowserRoute) },
                onOpenMetadataTables = { navController.navigate(MetadataTablesBrowserRoute) },
                onOpenPendingLocalSdrfEditor = { docId ->
                    navController.navigate(LocalSdrfEditorRoute(docId, isPendingJobTable = true))
                },
                onOpenStorageLocation = { serverId -> navController.navigate(StorageLocationRoute(serverId)) },
                onCreateStorageLocation = { parentServerId ->
                    navController.navigate(CreateStorageLocationRoute(parentServerId))
                },
                onEditStorageLocation = { parentServerId, editingServerId ->
                    navController.navigate(CreateStorageLocationRoute(parentServerId, editingServerId))
                },
                onOpenReagent = { clientId -> navController.navigate(StoredReagentDetailRoute(clientId)) },
                onCreateReagent = { locationServerId, initialBarcode ->
                    navController.navigate(CreateStoredReagentRoute(locationServerId, initialBarcode))
                },
                onOpenInstrument = { serverId -> navController.navigate(InstrumentDetailRoute(serverId)) },
                onOpenProjects = { navController.navigate(ProjectListRoute) },
                onOpenSyncIssues = { navController.navigate(SyncIssuesRoute) },
                onOpenAsyncTasks = { navController.navigate(AsyncTaskCenterRoute) },
                onOpenOntologyBrowser = { navController.navigate(OntologyBrowserRoute) },
                onOpenVocabularyBrowser = { navController.navigate(VocabularyBrowserRoute) },
                onOpenMetadataSettings = { navController.navigate(MetadataSettingsRoute) },
                onOpenFavouritesManagement = { navController.navigate(FavouritesManagementRoute) },
                onOpenLabGroups = { navController.navigate(LabGroupListRoute) },
                onOpenInstruments = { navController.navigate(InstrumentListRoute) },
                onOpenAccountSettings = { navController.navigate(AccountSettingsRoute) },
                onOpenApiTokens = { navController.navigate(DeviceTokensRoute) },
                onOpenProtocolsIOAccount = { navController.navigate(ProtocolsIOAccountSettingsRoute) },
                onOpenAppearance = { navController.navigate(AppearanceSettingsRoute) },
                onOpenAccessibility = { navController.navigate(AccessibilitySettingsRoute) },
                onOpenBackupSettings = { navController.navigate(BackupSettingsRoute) },
                onOpenTranscription = { navController.navigate(TranscriptionSettingsRoute) },
                onOpenHelp = { navController.navigate(HelpSettingsRoute) },
                onOpenNotifications = { navController.navigate(SystemNotificationsRoute) },
                referenceDataProgress = {
                    if (referenceData.isPreparingPreload || referenceData.importingTypeKey != null) {
                        Surface { ReferenceDataProgress(referenceData) }
                    }
                }
            )
            ReferenceDataPreloadPrompt(referenceData)
            ReferenceDataImportErrorDialog(referenceData)
        }

        composable<ProtocolListRoute> {
            ProtocolsTwoPane(
                onBack = { navController.popBackStack() },
                onCreateProtocol = { navController.navigate(CreateProtocolRoute) },
                onImportProtocol = { navController.navigate(ImportProtocolRoute) },
                onBrowseProtocolsIO = { navController.navigate(ProtocolsIOBrowseRoute) },
                onOpenSection = { clientId -> navController.navigate(SectionDetailRoute(clientId)) },
                onEditProtocol = { clientId -> navController.navigate(EditProtocolRoute(clientId)) },
                onManageAccess = { serverId -> navController.navigate(AccessManagementRoute("protocol", serverId)) },
                onOpenSession = { clientId -> navController.navigate(SessionDetailRoute(clientId)) }
            )
        }

        composable<CreateProtocolRoute> {
            CreateProtocolScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<ProtocolDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ProtocolDetailRoute>()
            ProtocolDetailScreen(
                clientId = route.clientId,
                onBack = { navController.popBackStack() },
                onOpenSection = { clientId -> navController.navigate(SectionDetailRoute(clientId)) },
                onEdit = { navController.navigate(EditProtocolRoute(route.clientId)) },
                onDeleted = { navController.popBackStack(ProtocolListRoute, inclusive = false) },
                onManageAccess = { serverId -> navController.navigate(AccessManagementRoute("protocol", serverId)) },
                onSessionStarted = { clientId -> navController.navigate(SessionDetailRoute(clientId)) }
            )
        }

        composable<EditProtocolRoute> {
            EditProtocolScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<SectionDetailRoute> {
            SectionDetailScreen(onBack = { navController.popBackStack() })
        }

        composable<SessionListRoute> {
            SessionsTwoPane(
                onBack = { navController.popBackStack() },
                onCreateSession = { navController.navigate(CreateSessionRoute) },
                onEditSession = { clientId -> navController.navigate(EditSessionRoute(clientId)) },
                onOpenFolders = { clientId -> navController.navigate(AnnotationFoldersRoute(clientId)) },
                onOpenBenchMode = { clientId -> navController.navigate(BenchModeRoute(clientId)) },
                onManageAccess = { serverId -> navController.navigate(AccessManagementRoute("session", serverId)) },
                onExportToProtocolsIO = { serverId -> navController.navigate(ProtocolsIOSessionExportRoute(serverId)) }
            )
        }

        composable<ProtocolsIOSessionExportRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ProtocolsIOSessionExportRoute>()
            ProtocolsIOSessionExportScreen(
                sessionServerId = route.sessionServerId,
                onBack = { navController.popBackStack() }
            )
        }

        composable<CreateSessionRoute> {
            CreateSessionScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<SessionDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<SessionDetailRoute>()
            SessionDetailScreen(
                clientId = route.clientId,
                onBack = { navController.popBackStack() },
                onEdit = { navController.navigate(EditSessionRoute(route.clientId)) },
                onDeleted = { navController.popBackStack(SessionListRoute, inclusive = false) },
                onOpenFolders = { navController.navigate(AnnotationFoldersRoute(route.clientId)) },
                onOpenBenchMode = { navController.navigate(BenchModeRoute(route.clientId)) },
                onManageAccess = { serverId -> navController.navigate(AccessManagementRoute("session", serverId)) },
                onExportToProtocolsIO = { serverId -> navController.navigate(ProtocolsIOSessionExportRoute(serverId)) }
            )
        }

        composable<EditSessionRoute> {
            EditSessionScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<AnnotationFoldersRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<AnnotationFoldersRoute>()
            AnnotationFoldersTwoPane(
                sessionClientId = route.sessionClientId,
                initialFolderId = route.folderId,
                onBack = { navController.popBackStack() }
            )
        }

        composable<BenchModeRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<BenchModeRoute>()
            BenchModeScreen(
                sessionClientId = route.sessionClientId,
                onBack = { navController.popBackStack() },
                onCreateReagent = { locationServerId, initialBarcode ->
                    navController.navigate(CreateStoredReagentRoute(locationServerId, initialBarcode))
                },
                onOpenReagent = { clientId -> navController.navigate(StoredReagentDetailRoute(clientId)) },
                onOpenStorageLocation = { serverId -> navController.navigate(StorageLocationRoute(serverId)) },
                onOpenInstrument = { serverId -> navController.navigate(InstrumentDetailRoute(serverId)) }
            )
        }

        composable<JobListRoute> {
            JobListScreen(
                onBack = { navController.popBackStack() },
                onCreateJob = { navController.navigate(CreateJobRoute) },
                onOpenJob = { clientId -> navController.navigate(JobDetailRoute(clientId)) },
                onOpenLocalSdrf = { navController.navigate(LocalSdrfBrowserRoute) },
                onOpenMetadataTables = { navController.navigate(MetadataTablesBrowserRoute) }
            )
        }

        composable<MetadataTablesBrowserRoute> {
            MetadataTablesBrowserScreen(
                onBack = { navController.popBackStack() },
                onOpenTable = { tableId ->
                    navController.navigate(MetadataTableEditorRoute(MetadataTableEditorViewModel.standaloneKey(tableId)))
                },
                onOpenTableTemplates = { navController.navigate(TableTemplatesRoute) },
                onOpenColumnTemplates = { navController.navigate(ColumnTemplatesRoute) }
            )
        }

        composable<TableTemplatesRoute> {
            TableTemplatesScreen(
                onBack = { navController.popBackStack() },
                onOpenTemplate = { templateId -> navController.navigate(TableTemplateEditorRoute(templateId)) }
            )
        }

        composable<TableTemplateEditorRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<TableTemplateEditorRoute>()
            TableTemplateEditorScreen(templateId = route.templateId, onBack = { navController.popBackStack() })
        }

        composable<ColumnTemplatesRoute> {
            ColumnTemplatesScreen(onBack = { navController.popBackStack() })
        }

        composable<CreateJobRoute> {
            CreateJobScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<JobDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<JobDetailRoute>()
            JobDetailScreen(
                clientId = route.clientId,
                onBack = { navController.popBackStack() },
                onOpenMetadataEditor = { jobClientId -> navController.navigate(MetadataTableEditorRoute(jobClientId)) },
                onOpenPendingLocalSdrfEditor = { docId ->
                    navController.navigate(LocalSdrfEditorRoute(docId, isPendingJobTable = true))
                }
            )
        }

        composable<LocalSdrfBrowserRoute> {
            LocalSdrfBrowserScreen(
                onBack = { navController.popBackStack() },
                onOpenDocument = { docId -> navController.navigate(LocalSdrfEditorRoute(docId)) }
            )
        }

        composable<LocalSdrfEditorRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<LocalSdrfEditorRoute>()
            LocalSdrfEditorScreen(
                documentId = route.documentId,
                isPendingJobTable = route.isPendingJobTable,
                onBack = { navController.popBackStack() }
            )
        }

        composable<MetadataTableEditorRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<MetadataTableEditorRoute>()
            MetadataTableEditorScreen(
                jobClientId = route.jobClientId,
                onBack = { navController.popBackStack() }
            )
        }

        composable<LabGroupListRoute> {
            LabGroupsTwoPane(
                onBack = { navController.popBackStack() },
                onCreateLabGroup = { navController.navigate(CreateLabGroupRoute()) },
                onOpenPendingInvitations = { navController.navigate(LabGroupPendingInvitationsRoute) },
                onEditLabGroup = { serverId -> navController.navigate(CreateLabGroupRoute(serverId)) },
                onManagePermissions = { serverId -> navController.navigate(LabGroupPermissionsRoute(serverId)) }
            )
        }

        composable<CreateLabGroupRoute> {
            CreateLabGroupScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<LabGroupDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<LabGroupDetailRoute>()
            LabGroupDetailScreen(
                serverId = route.serverId,
                onBack = { navController.popBackStack() },
                onEdit = { serverId -> navController.navigate(CreateLabGroupRoute(serverId)) },
                onManagePermissions = { serverId -> navController.navigate(LabGroupPermissionsRoute(serverId)) },
                onLeft = { navController.popBackStack() }
            )
        }

        composable<LabGroupPermissionsRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<LabGroupPermissionsRoute>()
            LabGroupPermissionsScreen(
                labGroupId = route.labGroupId,
                onBack = { navController.popBackStack() }
            )
        }

        composable<LabGroupPendingInvitationsRoute> {
            PendingInvitationsScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable<InstrumentListRoute> {
            InstrumentsTwoPane(
                onBack = { navController.popBackStack() },
                onCreateInstrument = { navController.navigate(CreateInstrumentRoute()) },
                onEditInstrument = { serverId -> navController.navigate(CreateInstrumentRoute(serverId)) }
            )
        }

        composable<CreateInstrumentRoute> {
            CreateInstrumentScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<InstrumentDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<InstrumentDetailRoute>()
            InstrumentDetailScreen(
                serverId = route.serverId,
                onBack = { navController.popBackStack() },
                onEdit = { serverId -> navController.navigate(CreateInstrumentRoute(serverId)) }
            )
        }

        composable<AccountSettingsRoute> {
            AccountSettingsScreen(onBack = { navController.popBackStack() })
        }

        composable<ProtocolsIOAccountSettingsRoute> {
            ProtocolsIOAccountSettingsScreen(onBack = { navController.popBackStack() })
        }

        composable<AccessManagementRoute> { entry ->
            val route = entry.toRoute<AccessManagementRoute>()
            val target = if (route.kind == "session") {
                AccessTarget.Session(route.serverId)
            } else {
                AccessTarget.Protocol(route.serverId)
            }
            AccessManagementScreen(target = target, onBack = { navController.popBackStack() })
        }
        composable<OntologyBrowserRoute> {
            OntologyBrowserScreen(
                onBack = { navController.popBackStack() },
                onOpenOfflineData = { navController.navigate(OfflineOntologyDataRoute) }
            )
        }
        composable<OfflineOntologyDataRoute> {
            OfflineOntologyDataScreen(onBack = { navController.popBackStack() }, viewModel = referenceData)
        }

        composable<VocabularyBrowserRoute> {
            VocabularyBrowserScreen(
                onBack = { navController.popBackStack() },
                onOpenVocabulary = { key, label -> navController.navigate(VocabularyTermsRoute(key, label)) }
            )
        }

        composable<VocabularyTermsRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<VocabularyTermsRoute>()
            VocabularyTermsScreen(
                vocabularyKey = route.vocabularyKey,
                vocabularyLabel = route.vocabularyLabel,
                onBack = { navController.popBackStack() }
            )
        }
        composable<ImportProtocolRoute> {
            ImportProtocolScreen(
                onBack = { navController.popBackStack() },
                onImported = { clientId ->
                    navController.popBackStack()
                    navController.navigate(ProtocolDetailRoute(clientId))
                }
            )
        }

        composable<ProtocolsIOBrowseRoute> {
            ProtocolsIOBrowseScreen(
                onBack = { navController.popBackStack() },
                onImported = { clientId ->
                    navController.popBackStack()
                    navController.navigate(ProtocolDetailRoute(clientId))
                }
            )
        }
        composable<MetadataSettingsRoute> {
            MetadataSettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenOfflineData = { navController.navigate(OfflineOntologyDataRoute) }
            )
        }
        composable<BackupSettingsRoute> {
            BackupSettingsScreen(
                onBack = { navController.popBackStack() },
                onSwitchToRestored = { navController.navigateAndClear(HomeRoute) },
                onLeaveRestored = { navController.navigateAndClear(InstanceListRoute) }
            )
        }
        composable<FavouritesManagementRoute> {
            FavouritesManagementScreen(onBack = { navController.popBackStack() })
        }
        composable<AsyncTaskCenterRoute> {
            AsyncTaskCenterScreen(onBack = { navController.popBackStack() })
        }
        composable<SyncIssuesRoute> {
            SyncIssuesScreen(onBack = { navController.popBackStack() })
        }

        composable<SystemNotificationsRoute> {
            SystemNotificationsScreen(onBack = { navController.popBackStack() })
        }

        composable<ProjectListRoute> {
            ProjectsTwoPane(
                onBack = { navController.popBackStack() },
                onCreateProject = { navController.navigate(CreateProjectRoute) }
            )
        }

        composable<CreateProjectRoute> {
            CreateProjectScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<TranscriptionSettingsRoute> {
            TranscriptionSettingsScreen(onBack = { navController.popBackStack() })
        }

        composable<AppearanceSettingsRoute> {
            AppearanceSettingsScreen(onBack = { navController.popBackStack() })
        }

        composable<AccessibilitySettingsRoute> {
            AccessibilitySettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenBenchInputSettings = { navController.navigate(BenchInputSettingsRoute) }
            )
        }

        composable<BenchInputSettingsRoute> {
            BenchInputSettingsScreen(onBack = { navController.popBackStack() })
        }

        composable<DeviceTokensRoute> {
            DeviceTokensScreen(
                onBack = { navController.popBackStack() },
                onSignedOut = { navController.navigateAndClear(InstanceListRoute) }
            )
        }

        composable<StorageLocationRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<StorageLocationRoute>()
            StorageTwoPane(
                initialParentServerId = route.parentServerId,
                onBack = { navController.popBackStack() },
                onCreateLocation = { parentServerId -> navController.navigate(CreateStorageLocationRoute(parentServerId)) },
                onEditLocation = { parentServerId, editingServerId ->
                    navController.navigate(CreateStorageLocationRoute(parentServerId, editingServerId))
                },
                onCreateReagent = { locationServerId, initialBarcode ->
                    navController.navigate(CreateStoredReagentRoute(locationServerId, initialBarcode))
                },
                onOpenInstrument = { serverId -> navController.navigate(InstrumentDetailRoute(serverId)) }
            )
        }

        composable<CreateStorageLocationRoute> {
            CreateStorageLocationScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<CreateStoredReagentRoute> {
            CreateStoredReagentScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<StoredReagentDetailRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<StoredReagentDetailRoute>()
            StoredReagentDetailScreen(
                clientId = route.clientId,
                onBack = { navController.popBackStack() }
            )
        }

        composable<HelpSettingsRoute> {
            HelpSettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenTutorials = { navController.navigate(TutorialsRoute) },
                onOpenLicenses = { navController.navigate(OpenSourceLicensesRoute) }
            )
        }

        composable<OpenSourceLicensesRoute> {
            OpenSourceLicensesScreen(onBack = { navController.popBackStack() })
        }

        composable<TutorialsRoute> {
            TutorialListScreen(
                onBack = { navController.popBackStack() },
                onStartedTutorial = { navController.navigateAndClear(HomeRoute) }
            )
        }
        }
    }
}

private fun NavHostController.navigateAndClear(route: Any) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
    }
}

@Composable
private fun SplashGate(navController: NavHostController, viewModel: AppStartViewModel = hiltViewModel()) {
    LaunchedEffect(Unit) {
        val destination = viewModel.resolveStartDestination()
        navController.navigate(destination) {
            popUpTo(SplashRoute) { inclusive = true }
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}
