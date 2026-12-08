package info.proteo.cupcakelims.storage.data

enum class CupcakeQRLabelEncodingMode(val title: String, val description: String) {
    WEB_SHARE_URL(
        title = "Web Share URL",
        description = "Opens in web browsers and Cupcake native apps."
    ),
    OFFLINE_CUPCAKE_URI(
        title = "Compact Offline URI",
        description = "Compact cupcake:// URI for tiny cryovial labels and offline-only scanning."
    )
}

data class CupcakeQRLabelSpec(
    val id: String,
    val badge: String,
    val title: String,
    val subtitle: String? = null,
    val payload: String,
    val footer: String? = null
) {
    companion object {
        fun benchActionDeck(): List<CupcakeQRLabelSpec> =
            CupcakeBenchAction.entries.map { action ->
                CupcakeQRLabelSpec(
                    id = "bench-action-${action.wireValue}",
                    badge = "BENCH ACTION",
                    title = action.displayTitle,
                    subtitle = action.benchHint(),
                    payload = CupcakeScanPayloadParser.actionUri(action),
                    footer = "cupcake://action/${action.wireValue}"
                )
            }

        fun forStoredReagent(
            name: String,
            serverId: Long,
            storageObjectServerId: Long?,
            storageLocationName: String?,
            barcode: String?,
            quantitySummary: String?,
            serverBaseUrl: String?,
            mode: CupcakeQRLabelEncodingMode
        ): CupcakeQRLabelSpec {
            val payload = when (mode) {
                CupcakeQRLabelEncodingMode.WEB_SHARE_URL ->
                    CupcakeScanPayloadParser.shareUrlForStoredReagent(serverBaseUrl, serverId, storageObjectServerId)
                CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI ->
                    if (storageObjectServerId != null) {
                        "cupcake://reagent/$serverId?storage=$storageObjectServerId"
                    } else {
                        "cupcake://reagent/$serverId"
                    }
            }
            val subtitle = listOfNotNull(
                storageLocationName?.trim()?.takeIf { it.isNotEmpty() },
                quantitySummary?.trim()?.takeIf { it.isNotEmpty() }
            ).joinToString(" · ").takeIf { it.isNotEmpty() }

            val footer = listOfNotNull(
                barcode?.trim()?.takeIf { it.isNotEmpty() }?.let { "Barcode: $it" },
                "ID #$serverId"
            ).joinToString(" · ")

            return CupcakeQRLabelSpec(
                id = "reagent-$serverId-${mode.name}",
                badge = "REAGENT",
                title = name,
                subtitle = subtitle,
                payload = payload,
                footer = footer
            )
        }

        fun forStorageLocation(
            name: String,
            objectType: String,
            serverId: Long,
            breadcrumb: String?,
            serverBaseUrl: String?,
            mode: CupcakeQRLabelEncodingMode
        ): CupcakeQRLabelSpec {
            val payload = when (mode) {
                CupcakeQRLabelEncodingMode.WEB_SHARE_URL ->
                    CupcakeScanPayloadParser.shareUrlForStorageObject(serverBaseUrl, serverId)
                CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI ->
                    "cupcake://storage/$serverId"
            }
            return CupcakeQRLabelSpec(
                id = "storage-$serverId-${mode.name}",
                badge = "STORAGE",
                title = name,
                subtitle = breadcrumb?.trim()?.takeIf { it.isNotEmpty() } ?: objectType,
                payload = payload,
                footer = "$objectType · ID #$serverId"
            )
        }

        fun forInstrument(
            name: String,
            serverId: Long,
            description: String?,
            serverBaseUrl: String?,
            mode: CupcakeQRLabelEncodingMode
        ): CupcakeQRLabelSpec {
            val payload = when (mode) {
                CupcakeQRLabelEncodingMode.WEB_SHARE_URL ->
                    CupcakeScanPayloadParser.shareUrlForInstrument(serverBaseUrl, serverId)
                CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI ->
                    "cupcake://instrument/$serverId"
            }
            return CupcakeQRLabelSpec(
                id = "instrument-$serverId-${mode.name}",
                badge = "INSTRUMENT",
                title = name,
                subtitle = description?.trim()?.takeIf { it.isNotEmpty() },
                payload = payload,
                footer = "Instrument #$serverId"
            )
        }
    }
}

fun CupcakeBenchAction.benchHint(): String = when (this) {
    CupcakeBenchAction.NEXT_STEP -> "Advance to the next protocol step"
    CupcakeBenchAction.PREVIOUS_STEP -> "Return to the previous protocol step"
    CupcakeBenchAction.TIMER_TOGGLE -> "Start or pause the active step timer"
    CupcakeBenchAction.TAKE_PHOTO -> "Capture a photo for the current step"
    CupcakeBenchAction.START_NOTE -> "Start voice dictation for a step note"
    CupcakeBenchAction.READ_DISPLAY -> "Open instrument display OCR reader"
    CupcakeBenchAction.CONFIRM -> "Confirm the pending voice or scan action"
    CupcakeBenchAction.CANCEL -> "Cancel the pending confirmation"
}
