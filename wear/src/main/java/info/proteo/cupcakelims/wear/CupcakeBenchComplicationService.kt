package info.proteo.cupcakelims.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import info.proteo.cupcakelims.wear.shared.WearBenchReconciler
import info.proteo.cupcakelims.wear.shared.WearBenchTileSummary
import java.time.Instant
import java.util.Locale

class CupcakeBenchComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val sample = WearBenchTileSummary(
            sessionClientId = "preview",
            sessionName = "HEp-3 Run 1",
            stepNumber = 1,
            totalSteps = 2,
            sectionTitle = "Cell lysis",
            timerRunning = false,
            timerRemainingSeconds = 300,
            timerPresetSeconds = 300
        )
        return buildComplicationData(type, sample, tapAction = null)
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val repo = WearBenchRepository(applicationContext)
        val nowMs = System.currentTimeMillis()
        val summary = WearBenchReconciler.tileSummary(
            snapshot = repo.snapshot.value,
            nowEpochMs = nowMs,
            pendingActionCount = repo.pendingActions.value.size
        )
        val tapIntent = buildTapPendingIntent(summary?.sessionClientId)
        return buildComplicationData(request.complicationType, summary, tapIntent)
    }

    private fun buildComplicationData(
        type: ComplicationType,
        summary: WearBenchTileSummary?,
        tapAction: PendingIntent?
    ): ComplicationData? {
        val contentDesc = PlainComplicationText.Builder(
            summary?.let { "${it.sessionName} Step ${it.stepNumber} of ${it.totalSteps}" } ?: "Cupcake Bench"
        ).build()

        val primaryText = when {
            summary == null -> PlainComplicationText.Builder("Bench").build()
            summary.timerRunning && summary.timerEndEpochMs != null ->
                TimeDifferenceComplicationText.Builder(
                    style = TimeDifferenceStyle.STOPWATCH,
                    countDownTimeReference = CountDownTimeReference(Instant.ofEpochMilli(summary.timerEndEpochMs!!))
                ).build()
            summary.timerRemainingSeconds != null ->
                PlainComplicationText.Builder(formatShortDuration(summary.timerRemainingSeconds!!)).build()
            else ->
                PlainComplicationText.Builder("${summary.stepNumber}/${summary.totalSteps}").build()
        }

        val titleText = PlainComplicationText.Builder(
            summary?.let { "S${it.stepNumber}/${it.totalSteps}" } ?: "Cupcake"
        ).build()

        return when (type) {
            ComplicationType.SHORT_TEXT -> {
                ShortTextComplicationData.Builder(primaryText, contentDesc)
                    .setTitle(titleText)
                    .setTapAction(tapAction)
                    .build()
            }

            ComplicationType.LONG_TEXT -> {
                val longTitle = PlainComplicationText.Builder(
                    summary?.sessionName ?: "Cupcake Bench"
                ).build()
                LongTextComplicationData.Builder(primaryText, contentDesc)
                    .setTitle(longTitle)
                    .setTapAction(tapAction)
                    .build()
            }

            ComplicationType.RANGED_VALUE -> {
                val (value, maxValue) = when {
                    summary?.timerPresetSeconds != null && summary.timerRemainingSeconds != null ->
                        summary.timerRemainingSeconds!!.toFloat() to summary.timerPresetSeconds!!.toFloat().coerceAtLeast(1f)
                    summary != null ->
                        summary.stepNumber.toFloat() to summary.totalSteps.toFloat().coerceAtLeast(1f)
                    else -> 0f to 1f
                }
                RangedValueComplicationData.Builder(
                    value = value.coerceIn(0f, maxValue),
                    min = 0f,
                    max = maxValue,
                    contentDescription = contentDesc
                )
                    .setText(primaryText)
                    .setTitle(titleText)
                    .setTapAction(tapAction)
                    .build()
            }

            else -> null
        }
    }

    private fun buildTapPendingIntent(sessionClientId: String?): PendingIntent {
        val intent = Intent(this, WearMainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!sessionClientId.isNullOrBlank()) {
                putExtra(WearMainActivity.EXTRA_OPEN_SESSION_ID, sessionClientId)
            }
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun formatShortDuration(seconds: Int): String {
        val clamped = maxOf(0, seconds)
        val mins = clamped / 60
        val secs = clamped % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    companion object {
        fun requestUpdate(context: Context) {
            runCatching {
                ComplicationDataSourceUpdateRequester.create(
                    context = context,
                    complicationDataSourceComponent = ComponentName(context, CupcakeBenchComplicationService::class.java)
                ).requestUpdateAll()
            }
        }
    }
}
