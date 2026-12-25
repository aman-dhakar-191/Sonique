package io.github.amandhakar.sonique.clips

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs

/** The loudness of a song, one value (0 to 1) for every [BUCKET_MS], for drawing its waveform. */
object Waveform {
    const val BUCKET_MS = 100L

    suspend fun peaks(context: Context, uri: Uri, durationMs: Long): FloatArray =
        withContext(Dispatchers.Default) {
            val peaks = FloatArray((durationMs / BUCKET_MS).toInt() + 1)
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                val track =
                    (0 until extractor.trackCount).firstOrNull {
                        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
                    } ?: throw IllegalStateException("No audio in this file")
                extractor.selectTrack(track)
                val format = extractor.getTrackFormat(track)
                val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
                codec = decoder
                decoder.configure(format, null, null, 0)
                decoder.start()
                val info = MediaCodec.BufferInfo()
                var floats = false
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    ensureActive()
                    if (!inputDone) {
                        val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                        if (index >= 0) {
                            val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val out = decoder.outputFormat
                        floats =
                            out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                                out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    } else if (index >= 0) {
                        val buffer = decoder.getOutputBuffer(index)!!
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        buffer.order(ByteOrder.nativeOrder())
                        var peak = 0f
                        if (floats) {
                            val samples = buffer.asFloatBuffer()
                            while (samples.hasRemaining()) peak = maxOf(peak, abs(samples.get()))
                        } else {
                            val samples = buffer.asShortBuffer()
                            while (samples.hasRemaining()) peak = maxOf(peak, abs(samples.get().toInt()) / 32768f)
                        }
                        val bucket = (info.presentationTimeUs / (BUCKET_MS * 1000)).toInt().coerceIn(0, peaks.lastIndex)
                        peaks[bucket] = maxOf(peaks[bucket], peak)
                        decoder.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            } finally {
                codec?.release()
                extractor.release()
            }
            val loudest = peaks.maxOrNull() ?: 0f
            if (loudest > 0f) for (i in peaks.indices) peaks[i] = peaks[i] / loudest
            peaks
        }

    private const val TIMEOUT_US = 10_000L
}
