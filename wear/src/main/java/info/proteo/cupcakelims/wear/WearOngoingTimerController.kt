package info.proteo.cupcakelims.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import info.proteo.cupcakelims.wear.shared.WearBenchActiveTimer
import info.proteo.cupcakelims.wear.shared.WearBenchReconciler
import info.proteo.cupcakelims.wear.shared.WearBenchSnapshot

object WearOngoingTimerController {

    private const val CHANNEL_ID = "cupcake_wear_ongoing_timer"
    private const val ONGOING_NOTIFICATION_ID = 4201
    private const val TOUCH_REQUEST_CODE = 4202

    fun sync(context: Context, snapshot: WearBenchSnapshot?, nowEpochMs: Long = System.currentTimeMillis()) {
        val activeTimer = WearBenchReconciler.activeRunningTimer(snapshot, nowEpochMs)
        if (activeTimer == null) {
            cancel(context)
            return
        }
        show(context, activeTimer)
    }

    fun show(context: Context, activeTimer: WearBenchActiveTimer) {
        if (activeTimer.remainingSeconds <= 0) {
            cancel(context)
            return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Active Step Timer",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows the active preset protocol step timer on the Wear OS watch face"
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val touchIntent = Intent(context, WearMainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(WearMainActivity.EXTRA_OPEN_SESSION_ID, activeTimer.sessionClientId)
        }
        val touchPendingIntent = PendingIntent.getActivity(
            context,
            TOUCH_REQUEST_CODE,
            touchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val endElapsedRealtimeMs = SystemClock.elapsedRealtime() + activeTimer.remainingSeconds * 1000L
        val ongoingStatus = Status.Builder()
            .addTemplate("S#step# #time#")
            .addPart("step", Status.TextPart(activeTimer.stepNumber.toString()))
            .addPart("time", Status.TimerPart(endElapsedRealtimeMs))
            .build()

        val subtitle = buildString {
            append("Step ${activeTimer.stepNumber}/${activeTimer.totalSteps}")
            if (activeTimer.sectionTitle.isNotBlank()) {
                append(" · ")
                append(activeTimer.sectionTitle)
            }
        }

        val notificationBuilder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bench_timer)
            .setContentTitle(activeTimer.sessionName)
            .setContentText(subtitle)
            .setContentIntent(touchPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        val ongoingActivity = OngoingActivity.Builder(
            context,
            ONGOING_NOTIFICATION_ID,
            notificationBuilder
        )
            .setStaticIcon(R.drawable.ic_bench_timer)
            .setTouchIntent(touchPendingIntent)
            .setStatus(ongoingStatus)
            .setTitle(activeTimer.sessionName)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .build()

        ongoingActivity.apply(context)

        runCatching {
            NotificationManagerCompat.from(context).notify(
                ONGOING_NOTIFICATION_ID,
                notificationBuilder.build()
            )
        }
    }

    fun cancel(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(ONGOING_NOTIFICATION_ID)
        }
    }
}
