package io.github.amandhakar.sonique.playback

import android.content.Context
import io.github.amandhakar.sonique.library.trackFromJson
import io.github.amandhakar.sonique.library.trackToJson
import io.github.amandhakar.sonique.source.Track
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The queue as it was, so closing Sonique doesn't lose what was playing. */
data class SavedQueue(
    val tracks: List<Track>,
    val index: Int,
    val positionMs: Long,
    val repeatMode: Int,
)

class QueueStore(context: Context) {
    private val file = File(context.filesDir, "queue.json")

    val exists: Boolean get() = file.exists()

    fun load(): SavedQueue? =
        runCatching {
            if (!file.exists()) return null
            val o = JSONObject(file.readText())
            val array = o.getJSONArray("tracks")
            val tracks = (0 until array.length()).map { trackFromJson(array.getJSONObject(it)) }
            if (tracks.isEmpty()) {
                null
            } else {
                SavedQueue(
                    tracks = tracks,
                    index = o.optInt("index").coerceIn(tracks.indices),
                    positionMs = o.optLong("positionMs").coerceAtLeast(0),
                    repeatMode = o.optInt("repeatMode"),
                )
            }
        }.getOrNull()

    @Synchronized
    fun save(queue: SavedQueue?) {
        if (queue == null || queue.tracks.isEmpty()) {
            file.delete()
            return
        }
        val o =
            JSONObject()
                .put("index", queue.index)
                .put("positionMs", queue.positionMs)
                .put("repeatMode", queue.repeatMode)
                .put("tracks", JSONArray().apply { queue.tracks.forEach { put(trackToJson(it)) } })
        val tmp = File(file.parentFile, "queue.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(file)
    }
}
