package info.proteo.cupcakelims.protocol.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.data.sync.SyncTrigger
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test

class ProtocolListScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun seedProtocol(clientId: String = "client-1", title: String = "Cell Lysis") = ProtocolEntity(
        clientId = clientId,
        protocolTitle = title,
        isLocallyAuthored = false,
        serverId = 7L,
        createdAt = 0L,
        updatedAt = 0L
    )

    private fun viewModelWithProtocols(protocols: List<ProtocolEntity>): ProtocolListViewModel {
        val instanceRepository = mockk<InstanceRepository> {
            every { activeContext } returns flowOf(ActiveContext.Standalone)
            every { currentContext() } returns ActiveContext.Standalone
        }
        val protocolRepository = mockk<ProtocolRepository> {
            every { observeAvailableProtocols(any()) } returns flowOf(protocols)
        }
        val syncTrigger = mockk<SyncTrigger>(relaxed = true)
        return ProtocolListViewModel(instanceRepository, protocolRepository, syncTrigger)
    }

    @Test
    fun listRendersASeededProtocolByTitle() {
        val protocol = seedProtocol()
        composeRule.setContent {
            ProtocolListScreen(
                onBack = {},
                onCreateProtocol = {},
                onImportProtocol = {},
                onBrowseProtocolsIO = {},
                onOpenProtocol = {},
                viewModel = viewModelWithProtocols(listOf(protocol))
            )
        }

        composeRule.onNodeWithTag("protocolListItem_${protocol.clientId}").assertExists()
        composeRule.onNodeWithText("Cell Lysis").assertExists()
    }

    @Test
    fun tappingARowNavigatesWithItsClientId() {
        val protocol = seedProtocol(clientId = "client-42")
        var navigatedTo: String? = null
        composeRule.setContent {
            ProtocolListScreen(
                onBack = {},
                onCreateProtocol = {},
                onImportProtocol = {},
                onBrowseProtocolsIO = {},
                onOpenProtocol = { navigatedTo = it },
                viewModel = viewModelWithProtocols(listOf(protocol))
            )
        }

        composeRule.onNodeWithTag("protocolListItem_client-42").performClick()

        assert(navigatedTo == "client-42") { "expected navigation to client-42, got $navigatedTo" }
    }

    @Test
    fun tappingNewProtocolButtonInvokesCallback() {
        var createTapped = false
        composeRule.setContent {
            ProtocolListScreen(
                onBack = {},
                onCreateProtocol = { createTapped = true },
                onImportProtocol = {},
                onBrowseProtocolsIO = {},
                onOpenProtocol = {},
                viewModel = viewModelWithProtocols(emptyList())
            )
        }

        composeRule.onNodeWithTag("newProtocolButton").performClick()

        assert(createTapped)
    }
}
