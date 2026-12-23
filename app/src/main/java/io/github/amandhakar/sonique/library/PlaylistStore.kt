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
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** A playlist kept on the phone. Sonique isn't signed in to YouTube Music, so these aren't synced anywhere. */
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<Track>,
    val createdAtMs: Long,
)

/** Playlists, newest first, kept in a small JSON file in the app's storage, like liked songs. */
class PlaylistStore(context: Context) {
    private val file = File(context.filesDir, "playlists.json")
    // One write at a time, in order, as for liked songs.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    // Read before anything can change them: a playlist made while they were loading replaced the saved ones.
    private val _playlists = MutableStateFlow(load())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    fun get(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    /** The playlist with this exact name, ignoring case and spaces at the ends. */
    fun byName(name: String): Playlist? = _playlists.value.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }

    fun create(name: String, tracks: List<Track> = emptyList()): Playlist {
        val playlist = Playlist(UUID.randomUUID().toString().take(8), name.trim(), tracks.distinctBy { it.id }, System.currentTimeMillis())
        change { listOf(playlist) + it }
        return playlist
    }

    /** Adds [tracks] to the end, skipping songs already in it. Returns how many were added. */
    fun add(id: String, tracks: List<Track>): Int {
        var added = 0
        change { list ->
            list.map { p ->
                if (p.id != id) return@map p
                val have = p.tracks.mapTo(HashSet()) { it.id }
                val new = tracks.filter { have.add(it.id) }
                added = new.size
                p.copy(tracks = p.tracks + new)
            }
        }
        return added
    }

    /** Removes the songs with [trackIds]. Returns how many were removed. */
    fun remove(id: String, trackIds: Set<String>): Int {
        var removed = 0
        change { list ->
            list.map { p ->
                if (p.id != id) return@map p
                val kept = p.tracks.filterNot { it.id in trackIds }
                removed = p.tracks.size - kept.size
                p.copy(tracks = kept)
            }
        }
        return removed
    }

    /** Puts a playlist's songs back as they were, to undo a removal. */
    fun restore(id: String, tracks: List<Track>) = change { list -> list.map { if (it.id == id) it.copy(tracks = tracks) else it } }

    fun rename(id: String, name: String) = change { list -> list.map { if (it.id == id) it.copy(name = name.trim()) else it } }

    fun delete(id: String) = change { list -> list.filterNot { it.id == id } }

    private fun change(transform: (List<Playlist>) -> List<Playlist>) {
        _playlists.update(transform)
        val snapshot = _playlists.value
        scope.launch { save(snapshot) }
    }

    private fun load(): List<Playlist> =
        runCatching {
            if (!file.exists()) return emptyList()
            val array = JSONArray(file.readText())
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val songs = o.optJSONArray("tracks") ?: JSONArray()
                Playlist(
                    id = o.getString("id"),
                    name = o.optString("name"),
                    tracks = (0 until songs.length()).map { trackFromJson(songs.getJSONObject(it)) },
                    createdAtMs = o.optLong("createdAtMs"),
                )
            }
        }.getOrDefault(emptyList())

    @Synchronized
    private fun save(playlists: List<Playlist>) {
        val array = JSONArray()
        playlists.forEach { p ->
            array.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("createdAtMs", p.createdAtMs)
                    .put("tracks", JSONArray().apply { p.tracks.forEach { put(trackToJson(it)) } }),
            )
        }
        val tmp = File(file.parentFile, "playlists.json.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(file)
    }
}

internal fun trackToJson(t: Track): JSONObject =
    JSONObject()
        .put("id", t.id)
        .put("title", t.title)
        .put("artist", t.artist)
        .put("album", t.album ?: "")
        .put("durationMs", t.durationMs ?: -1L)
        .put("artworkUrl", t.artworkUrl ?: "")
        .put("artistId", t.artistId ?: "")
        .put("albumId", t.albumId ?: "")

internal fun trackFromJson(o: JSONObject): Track =
    Track(
        id = o.getString("id"),
        title = o.optString("title"),
        artist = o.optString("artist"),
        album = o.optString("album").ifBlank { null },
        durationMs = o.optLong("durationMs", -1L).takeIf { it > 0 },
        artworkUrl = o.optString("artworkUrl").ifBlank { null },
        artistId = o.optString("artistId").ifBlank { null },
        albumId = o.optString("albumId").ifBlank { null },
    )
