package io.github.amandhakar.sonique.clips

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cuts a part out of an audio file, applies the fades and saves it as an AAC clip. */
@OptIn(UnstableApi::class)
class ClipMaker(private val context: Context, private val store: ClipStore) {
    suspend fun make(source: Uri, name: String, startMs: Long, endMs: Long, fadeIn: Boolean, fadeOut: Boolean): Clip {
        require(endMs - startMs >= ClipMath.MIN_MS) { "A clip has to be at least ${ClipMath.MIN_MS / 1000} seconds" }
        val id = UUID.randomUUID().toString().take(8)
        val out = store.file(id)
        val tmp = File(out.parentFile, "$id.tmp")
        try {
            export(source, startMs, endMs, fadeIn, fadeOut, tmp)
            check(tmp.length() > 0 && tmp.renameTo(out)) { "The clip couldn't be saved" }
        } finally {
            tmp.delete()
        }
        val clip =
            Clip(
                id = id,
                name = ClipMath.cleanName(name).ifEmpty { "Clip" },
                lengthMs = endMs - startMs,
                fadeIn = fadeIn,
                fadeOut = fadeOut,
                createdAtMs = System.currentTimeMillis(),
            )
        store.add(clip)
        return clip
    }

    // Transformer has to be used from one thread with a looper, so this runs on the main one.
    private suspend fun export(source: Uri, startMs: Long, endMs: Long, fadeIn: Boolean, fadeOut: Boolean, out: File): Unit =
        withContext(Dispatchers.Main.immediate) {
            withTimeout(EXPORT_TIMEOUT_MS) {
                suspendCancellableCoroutine<Unit> { done ->
                    val transformer =
                        Transformer.Builder(context)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            // Nothing is written while the song before and after the clip is read.
                            .setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)
                            .addListener(
                                object : Transformer.Listener {
                                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                        done.resume(Unit)
                                    }

                                    override fun onError(
                                        composition: Composition,
                                        exportResult: ExportResult,
                                        exportException: ExportException,
                                    ) {
                                        done.resumeWithException(exportException)
                                    }
                                },
                            ).build()
                    // The processor does the cutting, sample by sample: seeking in some MP3s is only approximate.
                    val cut = CutProcessor(startMs, endMs, if (fadeIn) ClipMath.FADE_MS else 0, if (fadeOut) ClipMath.FADE_MS else 0)
                    val item =
                        EditedMediaItem.Builder(MediaItem.fromUri(source))
                            .setRemoveVideo(true)
                            .setEffects(Effects(listOf<AudioProcessor>(cut), emptyList()))
                            .build()
                    // Cancelling has to happen on the transformer's own thread, whichever one gave up.
                    done.invokeOnCancellation { Handler(Looper.getMainLooper()).post { transformer.cancel() } }
                    transformer.start(item, out.absolutePath)
                }
            }
        }

    private companion object {
        const val EXPORT_TIMEOUT_MS = 3 * 60_000L
    }
}

/** Keeps only the audio between [startMs] and [endMs] and fades its ends. */
@OptIn(UnstableApi::class)
internal class CutProcessor(
    private val startMs: Long,
    private val endMs: Long,
    private val fadeInMs: Long,
    private val fadeOutMs: Long,
) : BaseAudioProcessor() {
    private var frame = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        frame = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val frameSize = inputAudioFormat.bytesPerFrame
        val frames = inputBuffer.remaining() / frameSize
        if (frames == 0) return
        val rate = inputAudioFormat.sampleRate
        val first = startMs * rate / 1000
        val end = endMs * rate / 1000
        val output = replaceOutputBuffer(frames * frameSize)
        repeat(frames) {
            if (frame >= first && frame < end) {
                val gain = ClipMath.fadeGain((frame - first) * 1000 / rate, endMs - startMs, fadeInMs, fadeOutMs)
                repeat(inputAudioFormat.channelCount) { output.putShort((inputBuffer.short * gain).toInt().toShort()) }
            } else {
                inputBuffer.position(inputBuffer.position() + frameSize)
            }
            frame++
        }
        output.flip()
    }
}
