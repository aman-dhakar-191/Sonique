package io.github.amandhakar.sonique.library

import android.content.Context
import io.github.amandhakar.sonique.source.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

/**
 * Liked songs, newest first, kept in a small JSON file in the app's storage.
 * (A Room database can replace this when the phone-files library arrives.)
 */
class LibraryStore(context: Context) {
    private val file = File(context.filesDir, "liked.json")
    // One write at a time, in order, so an older list never overwrites a newer one.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    // Read before anything can change it: a like made while it was still loading replaced the saved list.
    private val _liked = MutableStateFlow(load())
    val liked: StateFlow<List<Track>> = _liked.asStateFlow()

    fun isLiked(id: String): Boolean = _liked.value.any { it.id == id }

    /** Likes or unlikes [track]. A liked song moves to the top. */
    fun setLiked(track: Track, liked: Boolean) {
        if (isLiked(track.id) != liked) toggle(track)
    }

    fun toggle(track: Track) {
        _liked.update { list -> if (list.any { it.id == track.id }) list.filterNot { it.id == track.id } else listOf(track) + list }
        val snapshot = _liked.value
        scope.launch { save(snapshot) }
    }

    /** Likes [track] again at [index], where it was before an unlike that is being undone. */
    fun restore(track: Track, index: Int) {
        _liked.update { list ->
            if (list.any { it.id == track.id }) list else list.toMutableList().apply { add(index.coerceIn(0, size), track) }
        }
        val snapshot = _liked.value
        scope.launch { save(snapshot) }
    }

    private fun load(): List<Track> =
        runCatching {
            if (!file.exists()) return emptyList()
            val array = JSONArray(file.readText())
            (0 until array.length()).map { trackFromJson(array.getJSONObject(it)) }
        }.getOrDefault(emptyList())

    @Synchronized
    private fun save(tracks: List<Track>) {
        val array = JSONArray()
        tracks.forEach { array.put(trackToJson(it)) }
        val tmp = File(file.parentFile, "liked.json.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(file)
    }
}
