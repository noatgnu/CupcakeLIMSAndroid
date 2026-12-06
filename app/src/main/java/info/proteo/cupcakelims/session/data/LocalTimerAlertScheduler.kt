package info.proteo.cupcakelims.session.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.R
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalTimerAlertScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun schedule(timeKeeperClientId: String, delaySeconds: Int) {
        if (delaySeconds <= 0) {
            cancel(timeKeeperClientId)
            return
        }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAtMillis = System.currentTimeMillis() + delaySeconds * 1000L
        val pendingIntent = buildPendingIntent(timeKeeperClientId)
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    fun cancel(timeKeeperClientId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildPendingIntent(timeKeeperClientId))
    }

    private fun buildPendingIntent(timeKeeperClientId: String): PendingIntent {
        val intent = Intent(context, TimerAlertReceiver::class.java).apply {
            putExtra(TimerAlertReceiver.EXTRA_TIMER_CLIENT_ID, timeKeeperClientId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, timeKeeperClientId.hashCode(), intent, flags)
    }
}

class TimerAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val clientId = intent.getStringExtra(EXTRA_TIMER_CLIENT_ID) ?: "step_timer"
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Step Timers",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Step Timer Complete")
            .setContentText("Your protocol step timer has finished.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(clientId.hashCode(), notification)
        } catch (_: SecurityException) {
        }
    }

    companion object {
        const val CHANNEL_ID = "cupcake_step_timers"
        const val EXTRA_TIMER_CLIENT_ID = "timer_client_id"
    }
}
