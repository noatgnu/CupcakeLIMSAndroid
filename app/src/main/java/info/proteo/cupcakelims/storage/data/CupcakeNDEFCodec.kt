package info.proteo.cupcakelims.storage.data

import android.nfc.NdefMessage
import android.nfc.NdefRecord

data class CupcakeNDEFRecord(
    val tnf: Short,
    val type: ByteArray,
    val identifier: ByteArray = ByteArray(0),
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CupcakeNDEFRecord) return false
        return tnf == other.tnf &&
            type.contentEquals(other.type) &&
            identifier.contentEquals(other.identifier) &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = tnf.toInt()
        result = 31 * result + type.contentHashCode()
        result = 31 * result + identifier.contentHashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        const val TNF_WELL_KNOWN: Short = 0x01
        val URI_TYPE: ByteArray = byteArrayOf(0x55)
        val TEXT_TYPE: ByteArray = byteArrayOf(0x54)
    }
}

object CupcakeNDEFCodec {
    private val uriPrefixes = listOf(
        "",
        "http://www.",
        "https://www.",
        "http://",
        "https://",
        "tel:",
        "mailto:",
        "ftp://anonymous:anonymous@",
        "ftp://ftp.",
        "ftps://",
        "sftp://",
        "smb://",
        "nfs://",
        "ftp://",
        "dav://",
        "news:",
        "telnet://",
        "imap:",
        "rtsp://",
        "urn:",
        "pop:",
        "sip:",
        "sips:",
        "tftp:",
        "btspp://",
        "btl2cap://",
        "btgoep://",
        "tcpobex://",
        "irdaobex://",
        "file://",
        "urn:epc:id:",
        "urn:epc:tag:",
        "urn:epc:pat:",
        "urn:epc:raw:",
        "urn:epc:",
        "urn:nfc:"
    )

    fun encodeUriPayload(uriString: String): ByteArray? {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return null

        var matchedCode = 0
        var matchedPrefixLen = 0
        for (i in 1 until uriPrefixes.size) {
            val prefix = uriPrefixes[i]
            if (trimmed.startsWith(prefix) && prefix.length > matchedPrefixLen) {
                matchedCode = i
                matchedPrefixLen = prefix.length
            }
        }
        val suffixBytes = trimmed.substring(matchedPrefixLen).toByteArray(Charsets.UTF_8)
        val payload = ByteArray(1 + suffixBytes.size)
        payload[0] = matchedCode.toByte()
        System.arraycopy(suffixBytes, 0, payload, 1, suffixBytes.size)
        return payload
    }

    fun decodeUriPayload(payload: ByteArray): String? {
        if (payload.isEmpty()) return null
        val code = payload[0].toInt() and 0xFF
        if (code >= uriPrefixes.size) return null
        val suffix = payload.copyOfRange(1, payload.size).toString(Charsets.UTF_8)
        val full = (uriPrefixes[code] + suffix).trim()
        return full.takeIf { it.isNotEmpty() }
    }

    fun decodeTextPayload(payload: ByteArray): String? {
        if (payload.isEmpty()) return null
        val status = payload[0].toInt() and 0xFF
        val isUtf16 = (status and 0x80) != 0
        val langLen = status and 0x3F
        val textStart = 1 + langLen
        if (textStart > payload.size) return null
        val charset = if (isUtf16) Charsets.UTF_16 else Charsets.UTF_8
        val decoded = payload.copyOfRange(textStart, payload.size).toString(charset).trim()
        return decoded.takeIf { it.isNotEmpty() }
    }

    fun makeUriRecord(uriString: String): CupcakeNDEFRecord? {
        val payload = encodeUriPayload(uriString) ?: return null
        return CupcakeNDEFRecord(
            tnf = CupcakeNDEFRecord.TNF_WELL_KNOWN,
            type = CupcakeNDEFRecord.URI_TYPE,
            payload = payload
        )
    }

    fun extractPayloadString(records: List<CupcakeNDEFRecord>): String? {
        for (record in records) {
            if (record.tnf == CupcakeNDEFRecord.TNF_WELL_KNOWN && record.type.contentEquals(CupcakeNDEFRecord.URI_TYPE)) {
                decodeUriPayload(record.payload)?.let { return it }
            }
        }
        for (record in records) {
            if (record.tnf == CupcakeNDEFRecord.TNF_WELL_KNOWN && record.type.contentEquals(CupcakeNDEFRecord.TEXT_TYPE)) {
                decodeTextPayload(record.payload)?.let { return it }
            }
        }
        return null
    }

    fun parseScanPayload(records: List<CupcakeNDEFRecord>): CupcakeScanPayload? {
        val raw = extractPayloadString(records) ?: return null
        return CupcakeScanPayloadParser.parse(raw)
    }

    fun estimatedNdefMessageByteSize(uriString: String): Int {
        val payload = encodeUriPayload(uriString) ?: return 0
        val headerOverhead = if (payload.size < 256) 4 else 7
        return headerOverhead + payload.size
    }

    fun uriForStoredReagent(
        serverId: Long,
        storageObjectServerId: Long?,
        serverBaseUrl: String?,
        mode: CupcakeQRLabelEncodingMode
    ): String = when (mode) {
        CupcakeQRLabelEncodingMode.WEB_SHARE_URL ->
            CupcakeScanPayloadParser.shareUrlForStoredReagent(serverBaseUrl, serverId, storageObjectServerId)
        CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI ->
            if (storageObjectServerId != null) {
                "cupcake://reagent/$serverId?storage=$storageObjectServerId"
            } else {
                "cupcake://reagent/$serverId"
            }
    }

    fun uriForStorageObject(
        serverId: Long,
        serverBaseUrl: String?,
        mode: CupcakeQRLabelEncodingMode
    ): String = when (mode) {
        CupcakeQRLabelEncodingMode.WEB_SHARE_URL ->
            CupcakeScanPayloadParser.shareUrlForStorageObject(serverBaseUrl, serverId)
        CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI ->
            "cupcake://storage/$serverId"
    }

    fun uriForInstrument(
        serverId: Long,
        serverBaseUrl: String?,
        mode: CupcakeQRLabelEncodingMode
    ): String = when (mode) {
        CupcakeQRLabelEncodingMode.WEB_SHARE_URL ->
            CupcakeScanPayloadParser.shareUrlForInstrument(serverBaseUrl, serverId)
        CupcakeQRLabelEncodingMode.OFFLINE_CUPCAKE_URI ->
            "cupcake://instrument/$serverId"
    }

    fun toAndroidNdefMessage(uriString: String): NdefMessage? {
        val payload = encodeUriPayload(uriString) ?: return null
        val record = NdefRecord(
            NdefRecord.TNF_WELL_KNOWN,
            NdefRecord.RTD_URI,
            ByteArray(0),
            payload
        )
        return NdefMessage(arrayOf(record))
    }

    fun fromAndroidNdefMessages(messages: List<NdefMessage>): List<CupcakeNDEFRecord> =
        messages.flatMap { msg ->
            msg.records.map { record ->
                CupcakeNDEFRecord(
                    tnf = record.tnf,
                    type = record.type,
                    identifier = record.id,
                    payload = record.payload
                )
            }
        }
}
