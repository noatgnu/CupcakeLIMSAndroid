package info.proteo.cupcakelims.wear

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object WearTimerAlertScheduler {

    fun schedule(
        context: Context,
        stepClientId: String,
        sectionTitle: String,
        stepNumber: Int,
        remainingSeconds: Int
    ) {
        if (remainingSeconds <= 0) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAtMillis = System.currentTimeMillis() + remainingSeconds * 1000L
        val pi = buildPendingIntent(context, stepClientId, sectionTitle, stepNumber)
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    fun cancel(context: Context, stepClientId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(context, stepClientId, "", 0)
        alarmManager.cancel(pi)
    }

    fun vibratePulse(context: Context, durationMs: Long = 50L, amplitude: Int = VibrationEffect.DEFAULT_AMPLITUDE) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        runCatching {
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
        }
    }

    fun vibrateTimerComplete(context: Context) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        runCatching {
            val pattern = longArrayOf(0L, 250L, 150L, 250L, 150L, 400L)
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        }
    }

    private fun buildPendingIntent(
        context: Context,
        stepClientId: String,
        sectionTitle: String,
        stepNumber: Int
    ): PendingIntent {
        val intent = Intent(context, WearTimerAlertReceiver::class.java).apply {
            putExtra(WearTimerAlertReceiver.EXTRA_STEP_ID, stepClientId)
            putExtra(WearTimerAlertReceiver.EXTRA_SECTION_TITLE, sectionTitle)
            putExtra(WearTimerAlertReceiver.EXTRA_STEP_NUMBER, stepNumber)
        }
        return PendingIntent.getBroadcast(
            context,
            stepClientId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
