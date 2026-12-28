package info.proteo.cupcakelims.protocol.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.captureManualScreenshot
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.data.backup.BackupReplayRepository
import info.proteo.cupcakelims.data.backup.DeletedResourceDto
import info.proteo.cupcakelims.data.backup.DeletedResourceQuery
import info.proteo.cupcakelims.protocol.data.ProtocolEntity
import info.proteo.cupcakelims.protocol.data.ProtocolRepository
import info.proteo.cupcakelims.protocol.data.ProtocolWithSections
import info.proteo.cupcakelims.protocolsio.data.ProtocolsIORepository
import info.proteo.cupcakelims.session.data.SessionRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import java.io.File
import org.junit.Rule
import org.junit.Test

class ProtocolDetailMissingTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aMissingProtocolShowsItsNameAsMissingAndOffersNoEditing() {
        val protocol = ProtocolEntity(
            clientId = "protocol-1",
            serverId = 42L,
            protocolTitle = "Rab10 starter culture",
            isLocallyAuthored = true,
            createdAt = 0L,
            updatedAt = 0L,
            missingSince = 1_700_000_000_000L
        )
        val backupReplayRepository = mockk<BackupReplayRepository> {
            coEvery { lookupDeletedResources(listOf(DeletedResourceQuery("protocol", 42L))) } returns
                listOf(DeletedResourceDto(type = "protocol", id = 42L, deletedAt = "2026-12-20T10:00:00Z", deletedBy = "testuser"))
        }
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
            sessionRepository = mockk<SessionRepository>(relaxed = true),
            backupReplayRepository = backupReplayRepository
        )
        composeRule.setContent {
            ProtocolDetailScreen(
                clientId = "protocol-1",
                onBack = {},
                onOpenSection = {},
                onEdit = {},
                onDeleted = {},
                onManageAccess = {},
                onSessionStarted = {},
                viewModel = viewModel
            )
        }

        composeRule.onNodeWithText("Rab10 starter culture · Missing").assertExists()
        composeRule.onNodeWithTag("protocol.startSession").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Add section").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Edit protocol").assertDoesNotExist()

        composeRule.onNodeWithText("Rab10 starter culture · Missing").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasText("by testuser", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.captureManualScreenshot(
            "steps-android",
            "missing-record-badge",
            "A deleted protocol keeps its name with a Missing badge. Tap the badge to see who deleted it and when.",
            fullWindow = true
        )
        val screenshotsDir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "manual_screenshots"
        )
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("rm -rf /sdcard/manual_screenshots_missing_record")
        device.executeShellCommand("cp -r ${screenshotsDir.absolutePath} /sdcard/manual_screenshots_missing_record")
    }
}
