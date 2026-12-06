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

    fun activate(onTrigger: (BenchCommandTrigger) -> Unit) {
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
                return when (event.keyCode) {
                    KeyEvent.KEYCODE_HEADSETHOOK,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        onTrigger(BenchCommandTrigger.PUSH_TO_TALK_TOGGLE)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        onTrigger(BenchCommandTrigger.PUSH_TO_TALK_START)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PAUSE,
                    KeyEvent.KEYCODE_MEDIA_STOP -> {
                        onTrigger(BenchCommandTrigger.PUSH_TO_TALK_STOP)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        onTrigger(BenchCommandTrigger.NEXT_STEP)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        onTrigger(BenchCommandTrigger.PREVIOUS_STEP)
                        true
                    }
                    else -> false
                }
            }
        })
        val state = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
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
}
