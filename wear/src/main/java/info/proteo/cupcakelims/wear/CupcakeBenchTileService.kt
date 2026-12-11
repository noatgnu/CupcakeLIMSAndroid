package info.proteo.cupcakelims.wear

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.material.ChipColors
import androidx.wear.protolayout.material.CompactChip
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.protolayout.material.layouts.PrimaryLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import info.proteo.cupcakelims.wear.shared.WearBenchReconciler
import info.proteo.cupcakelims.wear.shared.WearBenchTileSummary
import java.util.Locale

class CupcakeBenchTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val repo = WearBenchRepository(applicationContext)
        val clickedId = requestParams.currentState.lastClickableId
        if (clickedId == CLICK_ID_TOGGLE_TIMER) {
            val nowMs = System.currentTimeMillis()
            val summary = WearBenchReconciler.tileSummary(
                snapshot = repo.snapshot.value,
                nowEpochMs = nowMs,
                pendingActionCount = repo.pendingActions.value.size
            )
            if (summary != null) {
                val session = repo.snapshot.value?.sessions?.firstOrNull { it.sessionClientId == summary.sessionClientId }
                val step = session?.steps?.getOrNull(session.activeStepIndex.coerceIn(0, (session.steps.size - 1).coerceAtLeast(0)))
                if (step != null && step.hasPresetTimer) {
                    repo.toggleTimer(summary.sessionClientId, step)
                }
            }
        }

        val nowMs = System.currentTimeMillis()
        val summary = WearBenchReconciler.tileSummary(
            snapshot = repo.snapshot.value,
            nowEpochMs = nowMs,
            pendingActionCount = repo.pendingActions.value.size
        )

        val layout = buildLayout(requestParams.deviceConfiguration, summary)
        val timeline = TimelineBuilders.Timeline.Builder()
            .addTimelineEntry(
                TimelineBuilders.TimelineEntry.Builder()
                    .setLayout(
                        LayoutElementBuilders.Layout.Builder()
                            .setRoot(layout)
                            .build()
                    )
                    .build()
            )
            .build()

        val freshnessMs = if (summary?.timerRunning == true) 15_000L else 600_000L
        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(freshnessMs)
            .setTileTimeline(timeline)
            .build()

        return Futures.immediateFuture(tile)
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> {
        return Futures.immediateFuture(
            ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .build()
        )
    }

    private fun buildLayout(
        deviceParams: DeviceParametersBuilders.DeviceParameters,
        summary: WearBenchTileSummary?
    ): LayoutElementBuilders.LayoutElement {
        val openClickable = buildOpenActivityClickable(summary?.sessionClientId)
        val primaryBuilder = PrimaryLayout.Builder(deviceParams)
            .setResponsiveContentInsetEnabled(true)

        if (summary == null) {
            primaryBuilder
                .setPrimaryLabelTextContent(
                    Text.Builder(this, "Cupcake")
                        .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                        .setColor(argb(0xFF8AB4F8.toInt()))
                        .build()
                )
                .setContent(
                    Text.Builder(this, "Pin or open a session on your phone")
                        .setTypography(Typography.TYPOGRAPHY_BODY2)
                        .setColor(argb(0xFFE0E0E0.toInt()))
                        .setMaxLines(2)
                        .build()
                )
                .setPrimaryChipContent(
                    CompactChip.Builder(this, "Open Cupcake", openClickable, deviceParams)
                        .build()
                )
            return primaryBuilder.build()
        }

        val timerText = when {
            summary.timerRunning && summary.timerRemainingSeconds != null ->
                formatDuration(summary.timerRemainingSeconds!!)
            summary.timerRemainingSeconds != null ->
                formatDuration(summary.timerRemainingSeconds!!)
            else ->
                "Step ${summary.stepNumber} of ${summary.totalSteps}"
        }
        val timerColor = if (summary.timerRunning) 0xFF34C759.toInt() else 0xFFFFFFFF.toInt()
        val subtitle = buildString {
            append("Step ${summary.stepNumber}/${summary.totalSteps}")
            if (summary.sectionTitle.isNotBlank()) {
                append(" · ")
                append(summary.sectionTitle)
            }
            if (summary.pendingActionCount > 0) {
                append(" · ${summary.pendingActionCount} queued")
            }
        }

        val contentColumn = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(
                Text.Builder(this, timerText)
                    .setTypography(Typography.TYPOGRAPHY_DISPLAY3)
                    .setColor(argb(timerColor))
                    .setMaxLines(1)
                    .build()
            )
            .addContent(
                LayoutElementBuilders.Spacer.Builder()
                    .setHeight(DimensionBuilders.dp(4f))
                    .build()
            )
            .addContent(
                Text.Builder(this, subtitle)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                    .setColor(argb(0xFFB0B0B0.toInt()))
                    .setMaxLines(2)
                    .build()
            )
            .build()

        primaryBuilder
            .setPrimaryLabelTextContent(
                Text.Builder(this, summary.sessionName)
                    .setTypography(Typography.TYPOGRAPHY_CAPTION1)
                    .setColor(argb(0xFF8AB4F8.toInt()))
                    .setMaxLines(1)
                    .build()
            )
            .setContent(contentColumn)

        if (summary.timerPresetSeconds != null) {
            val toggleClickable = ModifiersBuilders.Clickable.Builder()
                .setId(CLICK_ID_TOGGLE_TIMER)
                .setOnClick(ActionBuilders.LoadAction.Builder().build())
                .build()
            val chipLabel = if (summary.timerRunning) "Pause" else "Start"
            val chipColors = if (summary.timerRunning) {
                ChipColors(0xFFFF9F0A.toInt(), 0xFF000000.toInt())
            } else {
                ChipColors(0xFF34C759.toInt(), 0xFF000000.toInt())
            }
            primaryBuilder.setPrimaryChipContent(
                CompactChip.Builder(this, chipLabel, toggleClickable, deviceParams)
                    .setChipColors(chipColors)
                    .build()
            )
        } else {
            primaryBuilder.setPrimaryChipContent(
                CompactChip.Builder(this, "Open Step", openClickable, deviceParams)
                    .build()
            )
        }

        return LayoutElementBuilders.Box.Builder()
            .setWidth(DimensionBuilders.expand())
            .setHeight(DimensionBuilders.expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(openClickable)
                    .build()
            )
            .addContent(primaryBuilder.build())
            .build()
    }

    private fun buildOpenActivityClickable(sessionClientId: String?): ModifiersBuilders.Clickable {
        val activityBuilder = ActionBuilders.AndroidActivity.Builder()
            .setPackageName(packageName)
            .setClassName(WearMainActivity::class.java.name)
        if (!sessionClientId.isNullOrBlank()) {
            activityBuilder.addKeyToExtraMapping(
                WearMainActivity.EXTRA_OPEN_SESSION_ID,
                ActionBuilders.stringExtra(sessionClientId)
            )
        }
        return ModifiersBuilders.Clickable.Builder()
            .setId(CLICK_ID_OPEN_APP)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(activityBuilder.build())
                    .build()
            )
            .build()
    }

    private fun formatDuration(seconds: Int): String {
        val clamped = maxOf(0, seconds)
        val hrs = clamped / 3600
        val mins = (clamped % 3600) / 60
        val secs = clamped % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val CLICK_ID_OPEN_APP = "open_cupcake_session"
        private const val CLICK_ID_TOGGLE_TIMER = "toggle_cupcake_timer"

        fun requestUpdate(context: Context) {
            runCatching {
                getUpdater(context).requestUpdate(CupcakeBenchTileService::class.java)
            }
        }
    }
}
