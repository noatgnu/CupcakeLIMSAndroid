package info.proteo.cupcakelims.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import info.proteo.cupcakelims.wear.shared.WearBenchWireKeys

class WearSnapshotListenerService : WearableListenerService() {
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearBenchWireKeys.SNAPSHOT_DATA_PATH
            ) {
                val raw = DataMapItem.fromDataItem(event.dataItem)
                    .dataMap
                    .getString(WearBenchWireKeys.SNAPSHOT_JSON_KEY)
                if (!raw.isNullOrBlank()) {
                    WearBenchRepository.persistRawSnapshotToDisk(applicationContext, raw)
                }
            }
        }
    }
}
