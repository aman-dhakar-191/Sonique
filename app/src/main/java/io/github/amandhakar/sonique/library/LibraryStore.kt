package io.github.amandhakar.sonique.library

import android.content.Context
import io.github.amandhakar.sonique.source.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Liked songs, newest first, kept in a small JSON file in the app's storage.
 * (A Room database can replace this when the phone-files library arrives.)
 */
class LibraryStore(context: Context) {
    private val file = File(context.filesDir, "liked.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _liked = MutableStateFlow<List<Track>>(emptyList())
    val liked: StateFlow<List<Track>> = _liked.asStateFlow()

    init {
        scope.launch { _liked.value = load() }
    }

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

    private fun load(): List<Track> =
        runCatching {
            if (!file.exists()) return emptyList()
            val array = JSONArray(file.readText())
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Track(
                    id = o.getString("id"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = o.optString("album").ifBlank { null },
                    durationMs = o.optLong("durationMs", -1L).takeIf { it > 0 },
                    artworkUrl = o.optString("artworkUrl").ifBlank { null },
                )
            }
        }.getOrDefault(emptyList())

    @Synchronized
    private fun save(tracks: List<Track>) {
        val array = JSONArray()
        tracks.forEach { t ->
            array.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("album", t.album ?: "")
                    .put("durationMs", t.durationMs ?: -1L)
                    .put("artworkUrl", t.artworkUrl ?: ""),
            )
        }
        val tmp = File(file.parentFile, "liked.json.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(file)
    }
}
