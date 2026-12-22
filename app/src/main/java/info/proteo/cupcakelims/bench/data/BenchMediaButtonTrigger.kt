package info.proteo.cupcakelims.bench.data

import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class BenchMediaButtonTrigger @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var mediaSession: MediaSession? = null

    fun activate(
        resolveTrigger: (Int) -> BenchCommandTrigger? = { BenchInputConfiguration.DEFAULT.resolveMediaKeyCode(it) },
        onTrigger: (BenchCommandTrigger) -> Unit
    ) {
        if (mediaSession != null) return
        val session = MediaSession(context, "CupcakeBenchMode")
        session.setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                } ?: return false

                if (event.action != KeyEvent.ACTION_DOWN) return true
                val trigger = resolveTrigger(event.keyCode) ?: return false
                onTrigger(trigger)
                return true
            }
        })
        val state = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_STOP or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS
            )
            .setState(PlaybackState.STATE_PAUSED, 0L, 1f)
            .build()
        session.setPlaybackState(state)
        session.isActive = true
        mediaSession = session
    }

    fun deactivate() {
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
    }

    companion object {
        fun resolveMediaButton(keyCode: Int): BenchMediaButton? =
            BenchMediaButton.fromKeyCode(keyCode)
    }
}
