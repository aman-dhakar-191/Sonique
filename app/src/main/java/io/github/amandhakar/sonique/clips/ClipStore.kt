package io.github.amandhakar.sonique.clips

import android.content.Context
import android.media.RingtoneManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What a clip can be set as. */
enum class SoundUse(val label: String, val type: Int, val folder: String) {
    RINGTONE("ringtone", RingtoneManager.TYPE_RINGTONE, "Ringtones"),
    NOTIFICATION("notification sound", RingtoneManager.TYPE_NOTIFICATION, "Notifications"),
    ALARM("alarm", RingtoneManager.TYPE_ALARM, "Alarms"),
}

/** A cut-out of a song on this phone. [published] holds the copy Android plays for each use it was set as. */
data class Clip(
    val id: String,
    val name: String,
    val lengthMs: Long,
    val fadeIn: Boolean,
    val fadeOut: Boolean,
    val createdAtMs: Long,
    val published: Map<SoundUse, String> = emptyMap(),
)

/** Clips, newest first: one audio file each in the app's storage, listed in a small JSON file. */
class ClipStore(context: Context) {
    private val dir = File(context.filesDir, "clips").apply { mkdirs() }
    private val index = File(dir, "clips.json")
    private val _clips = MutableStateFlow(load())
    val clips: StateFlow<List<Clip>> = _clips.asStateFlow()

    fun file(id: String): File = File(dir, "$id.m4a")

    fun get(id: String): Clip? = _clips.value.firstOrNull { it.id == id }

    @Synchronized
    fun add(clip: Clip) = change(listOf(clip) + _clips.value)

    @Synchronized
    fun published(id: String, use: SoundUse, uri: String) =
        change(_clips.value.map { if (it.id == id) it.copy(published = it.published + (use to uri)) else it })

    /** A sound already set from this clip keeps working: Android has its own copy. */
    @Synchronized
    fun delete(id: String) {
        change(_clips.value.filterNot { it.id == id })
        file(id).delete()
    }

    private fun change(clips: List<Clip>) {
        _clips.value = clips
        val array = JSONArray()
        clips.forEach { c ->
            val published = JSONObject()
            c.published.forEach { (use, uri) -> published.put(use.name, uri) }
            array.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("lengthMs", c.lengthMs)
                    .put("fadeIn", c.fadeIn)
                    .put("fadeOut", c.fadeOut)
                    .put("createdAtMs", c.createdAtMs)
                    .put("published", published),
            )
        }
        val tmp = File(dir, "clips.json.tmp")
        tmp.writeText(array.toString())
        tmp.renameTo(index)
    }

    private fun load(): List<Clip> =
        runCatching {
            if (!index.exists()) return emptyList()
            val array = JSONArray(index.readText())
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val published = o.optJSONObject("published") ?: JSONObject()
                Clip(
                    id = o.getString("id"),
                    name = o.optString("name"),
                    lengthMs = o.optLong("lengthMs"),
                    fadeIn = o.optBoolean("fadeIn"),
                    fadeOut = o.optBoolean("fadeOut"),
                    createdAtMs = o.optLong("createdAtMs"),
                    published =
                        SoundUse.entries.filter { published.has(it.name) }.associateWith { published.getString(it.name) },
                )
            }.filter { file(it.id).exists() }
        }.getOrDefault(emptyList())
}
