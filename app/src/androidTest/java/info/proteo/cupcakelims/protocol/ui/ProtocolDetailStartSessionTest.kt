package info.proteo.cupcakelims.protocol.ui

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolWithSections
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIORepository
import info.proteo.cupcakelims.session.data.SessionRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProtocolDetailStartSessionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val protocol = ProtocolEntity(
        clientId = "protocol-1",
        protocolTitle = "Expression and purification of Rab10 (1-181)",
        isLocallyAuthored = true,
        createdAt = 0L,
        updatedAt = 0L
    )

    @Test
    fun startSessionCreatesALocalSessionForThisProtocolAndOpensIt() {
        val sessionRepository = mockk<SessionRepository>()
        coEvery {
            sessionRepository.createSession(any(), "Rab10 run", false, listOf("protocol-1"), any())
        } returns Result.success("session-9")
        val viewModel = ProtocolDetailViewModel(
            clientId = "protocol-1",
            instanceRepository = mockk<InstanceRepository> {
                every { activeContext } returns flowOf(ActiveContext.Standalone)
                every { currentContext() } returns ActiveContext.Standalone
            },
            protocolRepository = mockk<ProtocolRepository>(relaxed = true) {
                every { observeProtocolWithSections(any(), "protocol-1") } returns
                    flowOf(ProtocolWithSections(protocol, emptyList()))
            },
            protocolsIORepository = mockk<ProtocolsIORepository>(relaxed = true),
            sessionRepository = sessionRepository,
            backupReplayRepository = mockk<BackupReplayRepository>(relaxed = true)
        )
        var opened: String? = null
        composeRule.setContent {
            ProtocolDetailScreen(
                clientId = "protocol-1",
                onBack = {},
                onOpenSection = {},
                onEdit = {},
                onDeleted = {},
                onManageAccess = {},
                onSessionStarted = { opened = it },
                viewModel = viewModel
            )
        }

        composeRule.onNodeWithTag("protocol.startSession").performClick()
        composeRule.onNodeWithTag("protocol.startSession.name")
            .assertTextContains("Expression and purification of Rab10 (1-181), ", substring = true)
            .performTextClearance()
        composeRule.onNodeWithTag("protocol.startSession.name").performTextInput("Rab10 run")
        composeRule.onNodeWithTag("protocol.startSession.confirm").performClick()
        composeRule.waitUntil(5_000) { opened != null }

        assertEquals("session-9", opened)
        coVerify(exactly = 1) {
            sessionRepository.createSession(any(), "Rab10 run", false, listOf("protocol-1"), any())
        }
    }
}
