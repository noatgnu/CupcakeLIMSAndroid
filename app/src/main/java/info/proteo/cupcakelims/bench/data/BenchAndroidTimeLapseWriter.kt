package info.proteo.cupcakelims.bench.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import java.io.File
import kotlin.math.max

class BenchAndroidTimeLapseWriter(
    private val outputFile: File,
    width: Int = 640,
    height: Int = 360,
    private val playbackFps: Int = 2
) {
    private val encWidth = max(16, width - (width % 2))
    private val encHeight = max(16, height - (height % 2))
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var frameIndex = 0L
    private var inputSurface: Surface? = null

    fun start() {
        if (outputFile.exists()) outputFile.delete()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encWidth, encHeight).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, playbackFps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        inputSurface = encoder.createInputSurface()
        encoder.start()
        codec = encoder
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        trackIndex = -1
        muxerStarted = false
        frameIndex = 0L
    }

    fun appendFrame(bitmap: Bitmap): Double {
        val surface = inputSurface ?: return 0.0
        val canvas: Canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            surface.lockHardwareCanvas()
        } else {
            surface.lockCanvas(null)
        }
        try {
            canvas.drawBitmap(bitmap, null, Rect(0, 0, encWidth, encHeight), null)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
        drainEncoder(endOfStream = false)
        val timestampSeconds = frameIndex.toDouble() / playbackFps.toDouble()
        frameIndex += 1
        return timestampSeconds
    }

    fun finish(): File {
        runCatching {
            codec?.signalEndOfInputStream()
            drainEncoder(endOfStream = true)
        }
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { inputSurface?.release() }
        runCatching { if (muxerStarted) muxer?.stop() }
        runCatching { muxer?.release() }
        codec = null
        muxer = null
        inputSurface = null
        muxerStarted = false
        return outputFile
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val encoder = codec ?: return
        val mediaMuxer = muxer ?: return
        val bufferInfo = MediaCodec.BufferInfo()
        while (true) {
            val status = encoder.dequeueOutputBuffer(bufferInfo, 10_000)
            when {
                status == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = mediaMuxer.addTrack(encoder.outputFormat)
                        mediaMuxer.start()
                        muxerStarted = true
                    }
                }
                status >= 0 -> {
                    val encodedData = encoder.getOutputBuffer(status)
                    if (encodedData != null && bufferInfo.size > 0 && muxerStarted) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            val ptsUs = (frameIndex * 1_000_000L) / playbackFps.toLong()
                            bufferInfo.presentationTimeUs = ptsUs
                            mediaMuxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                        }
                    }
                    encoder.releaseOutputBuffer(status, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }
}
