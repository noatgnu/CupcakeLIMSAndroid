package info.proteo.cupcakelims.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.wear.compose.material.MaterialTheme

class WearMainActivity : ComponentActivity() {
    private lateinit var repository: WearBenchRepository
    private lateinit var bleController: WearBLEController
    private var requestedSessionId by mutableStateOf<String?>(null)
    private var requestedSessionNonce by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = WearBenchRepository(applicationContext)
        bleController = WearBLEController(applicationContext)
        val previewScreen = intent?.getStringExtra(EXTRA_PREVIEW_SCREEN)
        requestedSessionId = intent?.getStringExtra(EXTRA_OPEN_SESSION_ID)
        if (!requestedSessionId.isNullOrBlank()) {
            requestedSessionNonce += 1L
        }
        if (!previewScreen.isNullOrBlank()) {
            repository.injectPreviewSnapshot(previewScreen)
        }
        setContent {
            MaterialTheme {
                WearCupcakeApp(
                    repository = repository,
                    bleController = bleController,
                    initialPreviewScreen = previewScreen,
                    openSessionId = requestedSessionId,
                    openSessionNonce = requestedSessionNonce
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val sessionId = intent.getStringExtra(EXTRA_OPEN_SESSION_ID)
        if (!sessionId.isNullOrBlank()) {
            requestedSessionId = sessionId
            requestedSessionNonce += 1L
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

    override fun onDestroy() {
        bleController.disconnect()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PREVIEW_SCREEN = "cupcake_wear_preview_screen"
        const val EXTRA_OPEN_SESSION_ID = "cupcake_wear_open_session_id"
    }
}
