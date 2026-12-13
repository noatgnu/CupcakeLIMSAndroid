package info.proteo.cupcakelims.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

class WearTimerAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val stepId = intent.getStringExtra(EXTRA_STEP_ID) ?: "step"
        val sectionTitle = intent.getStringExtra(EXTRA_SECTION_TITLE).orEmpty()
        val stepNumber = intent.getIntExtra(EXTRA_STEP_NUMBER, 1)

        WearTimerAlertScheduler.vibrateTimerComplete(context)
        runCatching {
            val repo = WearBenchRepository(context.applicationContext)
            WearOngoingTimerController.sync(context.applicationContext, repo.snapshot.value)
        }
        CupcakeBenchTileService.requestUpdate(context.applicationContext)
        CupcakeBenchComplicationService.requestUpdate(context.applicationContext)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Bench Step Timers",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Silent haptic and local completion alerts for protocol step timers"
            enableVibration(true)
        }
        nm.createNotificationChannel(channel)

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val title = if (sectionTitle.isNotBlank()) "Step $stepNumber Complete" else "Step Timer Complete"
        val body = if (sectionTitle.isNotBlank()) sectionTitle else "Your preset step timer has finished."

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bench_timer)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(stepId.hashCode(), notification)
    }

    companion object {
        const val CHANNEL_ID = "cupcake_wear_step_timers"
        const val EXTRA_STEP_ID = "step_client_id"
        const val EXTRA_SECTION_TITLE = "section_title"
        const val EXTRA_STEP_NUMBER = "step_number"
    }
}
