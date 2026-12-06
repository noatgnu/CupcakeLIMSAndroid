package info.proteo.cupcakelims.transcription.data

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class PcmAudioDecoderTest {

    private lateinit var workingDir: File

    @Before
    fun setUp() {
        workingDir = File.createTempFile("pcmdecoder", "").let {
            it.delete()
            it.mkdirs()
            it
        }
    }

    @After
    fun tearDown() {
        workingDir.deleteRecursively()
    }

    @Test
    fun decodesAnAacRecordingBackToPcmOfTheOriginalShape() {
        val sampleRate = 44_100
        val seconds = 1
        val pcm = sineWavePcm(sampleRate, seconds)
        val m4a = encodeToM4a(pcm, sampleRate)

        val decoded = PcmAudioDecoder.decode(m4a)

        assertEquals(sampleRate, decoded.sampleRate)
        assertEquals(1, decoded.channelCount)
        assertTrue("decoded PCM was empty", decoded.bytes.isNotEmpty())

        val expectedBytes = sampleRate * seconds * 2
        val ratio = decoded.bytes.size.toDouble() / expectedBytes
        assertTrue(
            "decoded ${decoded.bytes.size} bytes, expected roughly $expectedBytes (ratio $ratio)",
            ratio in 0.5..1.6
        )
        assertTrue("decoded audio was pure silence", decoded.bytes.any { it.toInt() != 0 })
    }

    @Test
    fun aFileWithNoAudioTrackIsReportedAsATranscriptionError() {
        val bogus = File(workingDir, "not-audio.m4a").apply { writeBytes(ByteArray(2048) { 0x11 }) }
        val error = runCatching { PcmAudioDecoder.decode(bogus) }.exceptionOrNull()
        assertTrue("expected TranscriptionError but was $error", error is TranscriptionError)
    }

    private fun sineWavePcm(sampleRate: Int, seconds: Int): ByteArray {
        val totalSamples = sampleRate * seconds
        val out = ByteArray(totalSamples * 2)
        for (i in 0 until totalSamples) {
            val value = (sin(2.0 * PI * 440.0 * i / sampleRate) * Short.MAX_VALUE * 0.6).toInt().toShort()
            out[i * 2] = (value.toInt() and 0xFF).toByte()
            out[i * 2 + 1] = ((value.toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun encodeToM4a(pcm: ByteArray, sampleRate: Int): File {
        val output = File(workingDir, "sample.m4a")
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()

        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxerStarted = false
        val bufferInfo = MediaCodec.BufferInfo()

        var offset = 0
        var presentationTimeUs = 0L
        var sawInputEos = false
        var sawOutputEos = false

        while (!sawOutputEos) {
            if (!sawInputEos) {
                val inputIndex = codec.dequeueInputBuffer(10_000)
                if (inputIndex >= 0) {
                    val inputBuffer: ByteBuffer = codec.getInputBuffer(inputIndex)!!
                    inputBuffer.clear()
                    val chunk = minOf(inputBuffer.capacity(), pcm.size - offset)
                    if (chunk <= 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, presentationTimeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        sawInputEos = true
                    } else {
                        inputBuffer.put(pcm, offset, chunk)
                        codec.queueInputBuffer(inputIndex, 0, chunk, presentationTimeUs, 0)
                        offset += chunk
                        presentationTimeUs += (chunk / 2L) * 1_000_000L / sampleRate
                    }
                }
            }

            val outputIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
            when {
                outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                outputIndex >= 0 -> {
                    val encoded = codec.getOutputBuffer(outputIndex)!!
                    if (bufferInfo.size > 0 && muxerStarted &&
                        bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                    ) {
                        encoded.position(bufferInfo.offset)
                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndex, encoded, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outputIndex, false)
                    if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) sawOutputEos = true
                }
            }
        }

        codec.stop()
        codec.release()
        if (muxerStarted) muxer.stop()
        muxer.release()
        return output
    }
}
