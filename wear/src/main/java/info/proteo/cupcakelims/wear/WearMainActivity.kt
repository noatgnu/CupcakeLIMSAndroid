package info.proteo.cupcakelims.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.wear.compose.material.MaterialTheme

class WearMainActivity : ComponentActivity() {
    private lateinit var repository: WearBenchRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = WearBenchRepository(applicationContext)
        val previewScreen = intent?.getStringExtra(EXTRA_PREVIEW_SCREEN)
        val openSessionId = intent?.getStringExtra(EXTRA_OPEN_SESSION_ID)
        if (!previewScreen.isNullOrBlank()) {
            repository.injectPreviewSnapshot(previewScreen)
        }
        setContent {
            MaterialTheme {
                WearCupcakeApp(
                    repository = repository,
                    initialPreviewScreen = previewScreen,
                    initialOpenSessionId = openSessionId
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (intent?.getStringExtra(EXTRA_PREVIEW_SCREEN).isNullOrBlank()) {
            repository.startListening()
        }
    }

    override fun onStop() {
        super.onStop()
        repository.stopListening()
    }

    companion object {
        const val EXTRA_PREVIEW_SCREEN = "cupcake_wear_preview_screen"
        const val EXTRA_OPEN_SESSION_ID = "cupcake_wear_open_session_id"
    }
}
