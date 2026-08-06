package info.proteo.cupcakelims.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import info.proteo.cupcakelims.instrument.ui.CreateInstrumentScreen
import info.proteo.cupcakelims.instrument.ui.InstrumentDetailScreen
import info.proteo.cupcakelims.instrument.ui.InstrumentListScreen
import info.proteo.cupcakelims.job.ui.CreateJobScreen
import info.proteo.cupcakelims.job.ui.JobDetailScreen
import info.proteo.cupcakelims.job.ui.JobListScreen
import info.proteo.cupcakelims.labgroup.ui.CreateLabGroupScreen
import info.proteo.cupcakelims.labgroup.ui.LabGroupDetailScreen
import info.proteo.cupcakelims.labgroup.ui.LabGroupListScreen
import info.proteo.cupcakelims.labgroup.ui.PendingInvitationsScreen
import info.proteo.cupcakelims.protocol.ui.CreateProtocolScreen
import info.proteo.cupcakelims.protocol.ui.EditProtocolScreen
import info.proteo.cupcakelims.protocol.ui.ProtocolDetailScreen
import info.proteo.cupcakelims.protocol.ui.ProtocolListScreen
import info.proteo.cupcakelims.protocol.ui.SectionDetailScreen
import info.proteo.cupcakelims.settings.ui.AccountSettingsScreen
import info.proteo.cupcakelims.settings.ui.AppearanceSettingsScreen
import info.proteo.cupcakelims.settings.ui.DeviceTokensScreen
import info.proteo.cupcakelims.session.ui.CreateSessionScreen
import info.proteo.cupcakelims.storage.ui.CreateStorageLocationScreen
import info.proteo.cupcakelims.storage.ui.CreateStoredReagentScreen
import info.proteo.cupcakelims.storage.ui.StorageLocationScreen
import info.proteo.cupcakelims.storage.ui.StoredReagentDetailScreen
import info.proteo.cupcakelims.session.ui.EditSessionScreen
import info.proteo.cupcakelims.session.ui.SessionDetailScreen
import info.proteo.cupcakelims.session.ui.SessionListScreen

@Composable
fun CupcakeNavHost(navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = SplashRoute) {
        composable<SplashRoute> { SplashGate(navController) }

        composable<InstanceListRoute> {
            InstanceListScreen(
                onAddInstance = { navController.navigate(AddInstanceRoute) },
                onNeedsLogin = { instanceId -> navController.navigate(LoginRoute(instanceId)) },
                onSignedIn = { navController.navigateAndClear(HomeRoute) }
            )
        }

        composable<AddInstanceRoute> {
            AddInstanceScreen(
                onAdded = { instanceId ->
                    navController.navigate(LoginRoute(instanceId)) {
                        popUpTo(AddInstanceRoute) { inclusive = true }
                    }
                }
            )
        }

        composable<LoginRoute> {
            LoginScreen(
                onSignedIn = { navController.navigateAndClear(HomeRoute) },
                onSwitchInstance = { navController.navigateAndClear(InstanceListRoute) }
            )
        }

        composable<HomeRoute> {
            HomeScreen(
                onSwitchInstance = { navController.navigateAndClear(InstanceListRoute) },
                onSignedOut = { navController.navigateAndClear(InstanceListRoute) },
                onOpenProtocols = { navController.navigate(ProtocolListRoute) },
                onOpenSessions = { navController.navigate(SessionListRoute) },
                onOpenJobs = { navController.navigate(JobListRoute) },
                onOpenLabGroups = { navController.navigate(LabGroupListRoute) },
                onOpenInstruments = { navController.navigate(InstrumentListRoute) },
                onOpenAccountSettings = { navController.navigate(AccountSettingsRoute) },
                onOpenApiTokens = { navController.navigate(DeviceTokensRoute) },
                onOpenStorage = { navController.navigate(StorageLocationRoute()) },
                onOpenAppearance = { navController.navigate(AppearanceSettingsRoute) }
            )
        }

        composable<ProtocolListRoute> {
            ProtocolListScreen(
                onBack = { navController.popBackStack() },
                onCreateProtocol = { navController.navigate(CreateProtocolRoute) },
                onOpenProtocol = { clientId -> navController.navigate(ProtocolDetailRoute(clientId)) }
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
                onBack = { navController.popBackStack() },
                onOpenSection = { clientId -> navController.navigate(SectionDetailRoute(clientId)) },
                onEdit = { navController.navigate(EditProtocolRoute(route.clientId)) },
                onDeleted = { navController.popBackStack(ProtocolListRoute, inclusive = false) }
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
            SessionListScreen(
                onBack = { navController.popBackStack() },
                onCreateSession = { navController.navigate(CreateSessionRoute) },
                onOpenSession = { clientId -> navController.navigate(SessionDetailRoute(clientId)) }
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
                onBack = { navController.popBackStack() },
                onEdit = { navController.navigate(EditSessionRoute(route.clientId)) },
                onDeleted = { navController.popBackStack(SessionListRoute, inclusive = false) }
            )
        }

        composable<EditSessionRoute> {
            EditSessionScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<JobListRoute> {
            JobListScreen(
                onBack = { navController.popBackStack() },
                onCreateJob = { navController.navigate(CreateJobRoute) },
                onOpenJob = { clientId -> navController.navigate(JobDetailRoute(clientId)) }
            )
        }

        composable<CreateJobRoute> {
            CreateJobScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<JobDetailRoute> {
            JobDetailScreen(onBack = { navController.popBackStack() })
        }

        composable<LabGroupListRoute> {
            LabGroupListScreen(
                onBack = { navController.popBackStack() },
                onCreateLabGroup = { navController.navigate(CreateLabGroupRoute()) },
                onOpenLabGroup = { serverId -> navController.navigate(LabGroupDetailRoute(serverId)) },
                onOpenPendingInvitations = { navController.navigate(LabGroupPendingInvitationsRoute) }
            )
        }

        composable<CreateLabGroupRoute> {
            CreateLabGroupScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<LabGroupDetailRoute> {
            LabGroupDetailScreen(
                onBack = { navController.popBackStack() },
                onEdit = { serverId -> navController.navigate(CreateLabGroupRoute(serverId)) },
                onLeft = { navController.popBackStack() }
            )
        }

        composable<LabGroupPendingInvitationsRoute> {
            PendingInvitationsScreen(
                onBack = { navController.popBackStack() }
            )
        }

        composable<InstrumentListRoute> {
            InstrumentListScreen(
                onBack = { navController.popBackStack() },
                onCreateInstrument = { navController.navigate(CreateInstrumentRoute()) },
                onOpenInstrument = { serverId -> navController.navigate(InstrumentDetailRoute(serverId)) }
            )
        }

        composable<CreateInstrumentRoute> {
            CreateInstrumentScreen(
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable<InstrumentDetailRoute> {
            InstrumentDetailScreen(
                onBack = { navController.popBackStack() },
                onEdit = { serverId -> navController.navigate(CreateInstrumentRoute(serverId)) }
            )
        }

        composable<AccountSettingsRoute> {
            AccountSettingsScreen(onBack = { navController.popBackStack() })
        }

        composable<AppearanceSettingsRoute> {
            AppearanceSettingsScreen(onBack = { navController.popBackStack() })
        }

        composable<DeviceTokensRoute> {
            DeviceTokensScreen(
                onBack = { navController.popBackStack() },
                onSignedOut = { navController.navigateAndClear(InstanceListRoute) }
            )
        }

        composable<StorageLocationRoute> {
            StorageLocationScreen(
                onBack = { navController.popBackStack() },
                onOpenLocation = { serverId -> navController.navigate(StorageLocationRoute(serverId)) },
                onCreateLocation = { parentServerId -> navController.navigate(CreateStorageLocationRoute(parentServerId)) },
                onEditLocation = { parentServerId, editingServerId ->
                    navController.navigate(CreateStorageLocationRoute(parentServerId, editingServerId))
                },
                onOpenReagent = { clientId -> navController.navigate(StoredReagentDetailRoute(clientId)) },
                onCreateReagent = { locationServerId -> navController.navigate(CreateStoredReagentRoute(locationServerId)) }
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

        composable<StoredReagentDetailRoute> {
            StoredReagentDetailScreen(onBack = { navController.popBackStack() })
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
