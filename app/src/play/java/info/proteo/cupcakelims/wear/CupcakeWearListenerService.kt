package info.proteo.cupcakelims.wear

import android.util.Log
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import info.proteo.cupcakelims.wear.shared.WearBenchCodec
import info.proteo.cupcakelims.wear.shared.WearBenchWireKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject

@AndroidEntryPoint
class CupcakeWearListenerService : WearableListenerService() {

    @Inject
    lateinit var wearBenchSyncManager: WearBenchSyncManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            WearBenchWireKeys.ACTION_BATCH_PATH -> {
                val payload = messageEvent.data.toString(Charsets.UTF_8)
                serviceScope.launch {
                    runCatching {
                        val actions = WearBenchCodec.decodeActions(payload)
                        wearBenchSyncManager.ingestActions(actions)
                    }.onFailure { err ->
                        Log.w(TAG, "Failed to ingest Wear action batch: ${err.message}")
                    }
                }
            }

            WearBenchWireKeys.SYNC_REQUEST_PATH -> {
                serviceScope.launch {
                    wearBenchSyncManager.pushSnapshot()
                }
            }
        }
    }

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (!channel.path.startsWith(WearBenchWireKeys.AUDIO_CHANNEL_PATH_PREFIX)) return
        serviceScope.launch {
            runCatching {
                val channelClient = Wearable.getChannelClient(this@CupcakeWearListenerService)
                val inputStream = channelClient.getInputStream(channel).await()
                val audioDir = File(cacheDir, "wear_audio").apply { mkdirs() }
                inputStream.use { rawStream ->
                    val dataIn = DataInputStream(rawStream)
                    val metaLength = dataIn.readInt()
                    if (metaLength <= 0 || metaLength > 65_536) {
                        throw IllegalArgumentException("Invalid Wear audio metadata length: $metaLength")
                    }
                    val metaBytes = ByteArray(metaLength)
                    dataIn.readFully(metaBytes)
                    val action = WearBenchCodec.decodeSingleAction(metaBytes.toString(Charsets.UTF_8))
                    val outFile = File(audioDir, "${action.actionId}.m4a")
                    FileOutputStream(outFile).use { out ->
                        dataIn.copyTo(out)
                    }
                    wearBenchSyncManager.ingestActions(
                        actions = listOf(action),
                        audioFiles = mapOf(action.actionId to outFile)
                    )
                }
                channelClient.close(channel).await()
            }.onFailure { err ->
                Log.w(TAG, "Failed to receive Wear audio channel: ${err.message}")
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "CupcakeWearListener"
    }
}
