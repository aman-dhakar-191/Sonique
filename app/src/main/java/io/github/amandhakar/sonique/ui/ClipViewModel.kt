package io.github.amandhakar.sonique.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.clips.Clip
import io.github.amandhakar.sonique.clips.ClipMath
import io.github.amandhakar.sonique.clips.PhoneSong
import io.github.amandhakar.sonique.clips.PhoneSongs
import io.github.amandhakar.sonique.clips.PreviewPlayer
import io.github.amandhakar.sonique.clips.Ringtones
import io.github.amandhakar.sonique.clips.SoundUse
import io.github.amandhakar.sonique.clips.Waveform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** The clip screens, in the order they are used. */
internal sealed interface ClipStep {
    data object Pick : ClipStep

    data object Edit : ClipStep

    data class Use(val clipId: String) : ClipStep
}

internal data class EditorState(
    val song: PhoneSong,
    val startMs: Long,
    val endMs: Long,
    /** The part of the song the large waveform shows. It holds still while a handle is dragged. */
    val viewFromMs: Long,
    val viewToMs: Long,
    /** Null while the song is being read. */
    val peaks: FloatArray? = null,
    val fadeIn: Boolean = true,
    val fadeOut: Boolean = true,
    val saving: Boolean = false,
)

internal data class ClipMessage(val text: String, val failed: Boolean = false)

internal class ClipViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as SoniqueApplication).graph
    val clips = graph.clips.clips

    /** Null when no clip screen is open. */
    var step by mutableStateOf<ClipStep?>(null)
        private set
    var songs by mutableStateOf<List<PhoneSong>?>(null)
        private set
    var query by mutableStateOf("")
    var editor by mutableStateOf<EditorState?>(null)
        private set

    private val _messages = MutableSharedFlow<ClipMessage>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messages: SharedFlow<ClipMessage> = _messages.asSharedFlow()

    val preview = PreviewPlayer(app, viewModelScope) { say("Couldn't play this file.", failed = true) }

    private var peaksJob: Job? = null
    private var saveJob: Job? = null

    private fun say(text: String, failed: Boolean = false) {
        _messages.tryEmit(ClipMessage(text, failed))
    }

    fun newClip() {
        query = ""
        step = ClipStep.Pick
        loadSongs()
    }

    fun loadSongs() {
        if (!PhoneSongs.allowed(getApplication())) {
            songs = null
            return
        }
        viewModelScope.launch {
            songs =
                try {
                    PhoneSongs.list(getApplication())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    say("Couldn't read the songs on your phone.", failed = true)
                    emptyList()
                }
        }
    }

    fun edit(song: PhoneSong) {
        val (start, end) = ClipMath.initialSelection(song.durationMs)
        val (from, to) = ClipMath.viewWindow(start, end, song.durationMs)
        editor = EditorState(song, start, end, from, to)
        step = ClipStep.Edit
        peaksJob?.cancel()
        peaksJob =
            viewModelScope.launch {
                val peaks =
                    try {
                        Waveform.peaks(getApplication(), song.uri, song.durationMs)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The handles and times still work without a drawing.
                        say("Couldn't draw this song's waveform.", failed = true)
                        FloatArray(1)
                    }
                editor?.takeIf { it.song.id == song.id }?.let { editor = it.copy(peaks = peaks) }
            }
    }

    private fun change(transform: (EditorState) -> EditorState) {
        val before = editor ?: return
        if (before.saving) return
        preview.stop()
        editor = transform(before)
    }

    fun setStart(ms: Long) = change { it.copy(startMs = ClipMath.clampStart(ms, it.endMs)) }

    fun setEnd(ms: Long) = change { it.copy(endMs = ClipMath.clampEnd(ms, it.startMs, it.song.durationMs)) }

    /** Moves the whole selection so that its middle is at [ms]. */
    fun centreOn(ms: Long) {
        change {
            val (start, end) = ClipMath.move(it.startMs, it.endMs, ms - (it.endMs - it.startMs) / 2, it.song.durationMs)
            it.copy(startMs = start, endMs = end)
        }
        reframe()
    }

    fun reframe() {
        val e = editor ?: return
        val (from, to) = ClipMath.viewWindow(e.startMs, e.endMs, e.song.durationMs)
        editor = e.copy(viewFromMs = from, viewToMs = to)
    }

    fun nudgeStart(by: Long) {
        editor?.let { setStart(it.startMs + by) }
        editor?.let { if (it.startMs < it.viewFromMs) reframe() }
    }

    fun nudgeEnd(by: Long) {
        editor?.let { setEnd(it.endMs + by) }
        editor?.let { if (it.endMs > it.viewToMs) reframe() }
    }

    fun toggleFadeIn() = change { it.copy(fadeIn = !it.fadeIn) }

    fun toggleFadeOut() = change { it.copy(fadeOut = !it.fadeOut) }

    fun togglePreview() {
        if (preview.position.value != null) {
            preview.stop()
            return
        }
        val e = editor ?: return
        preview.play(
            e.song.uri,
            e.startMs,
            e.endMs,
            if (e.fadeIn) ClipMath.FADE_MS else 0,
            if (e.fadeOut) ClipMath.FADE_MS else 0,
        )
    }

    fun toggleClip(clip: Clip) {
        if (preview.position.value != null) preview.stop() else preview.play(Uri.fromFile(graph.clips.file(clip.id)))
    }

    fun save() {
        val e = editor ?: return
        if (e.saving) return
        preview.stop()
        editor = e.copy(saving = true)
        saveJob =
            viewModelScope.launch {
                try {
                    val clip =
                        graph.clipMaker.make(e.song.uri, "${e.song.title} (clip)", e.startMs, e.endMs, e.fadeIn, e.fadeOut)
                    step = ClipStep.Use(clip.id)
                    say("Clip saved")
                } catch (ex: CancellationException) {
                    // A timeout ends up here too; leaving the screen cancels the whole job.
                    if (saveJob?.isCancelled != true) say("Saving took too long.", failed = true)
                    throw ex
                } catch (ex: Exception) {
                    say("Couldn't save the clip from this file.", failed = true)
                } finally {
                    editor = editor?.copy(saving = false)
                }
            }
    }

    fun openClip(clip: Clip) {
        preview.stop()
        editor = null
        step = ClipStep.Use(clip.id)
    }

    fun setSound(clip: Clip, use: SoundUse) {
        viewModelScope.launch {
            try {
                Ringtones.set(getApplication(), graph.clips, clip, use)
                say("Set as your ${use.label}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Couldn't set your ${use.label}.", failed = true)
            }
        }
    }

    fun delete(clip: Clip) {
        preview.stop()
        graph.clips.delete(clip.id)
    }

    fun back() {
        preview.stop()
        saveJob?.cancel()
        when (step) {
            ClipStep.Edit -> {
                peaksJob?.cancel()
                editor = null
                step = ClipStep.Pick
                loadSongs()
            }
            else -> close()
        }
    }

    fun close() {
        preview.stop()
        peaksJob?.cancel()
        saveJob?.cancel()
        editor = null
        step = null
    }

    override fun onCleared() = preview.stop()
}
