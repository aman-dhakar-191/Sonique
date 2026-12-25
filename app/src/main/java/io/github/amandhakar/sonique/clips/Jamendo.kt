package io.github.amandhakar.sonique.clips

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import io.github.amandhakar.sonique.AppPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

/** A song on Jamendo. [canDownload] is the artist's own switch; the licence says whether it may be cut. */
data class JamendoTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val licenceUrl: String,
    val pageUrl: String,
    val downloadUrl: String?,
) {
    val licence: String get() = JamendoLicence.label(licenceUrl)
    val editable: Boolean get() = JamendoLicence.allowsEdits(licenceUrl)
    val canDownload: Boolean get() = downloadUrl != null

    /** A clip is an edit, so both the artist and the licence have to allow it. */
    val canClip: Boolean get() = canDownload && editable

    /** Why it can't be downloaded and clipped, or null when it can. */
    val whyNot: String?
        get() =
            when {
                !canDownload -> "The artist doesn't allow downloads"
                !editable -> "The licence ($licence) doesn't allow edits"
                else -> null
            }
}

/** Jamendo sends some names HTML-escaped, like "Bessonn&amp;sa". */
object JamendoText {
    private val entity = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);")
    private val named = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'")

    fun unescape(text: String): String =
        entity.replace(text) { match ->
            val name = match.groupValues[1]
            val code =
                when {
                    name.startsWith("#x") -> name.drop(2).toIntOrNull(16)
                    name.startsWith("#") -> name.drop(1).toIntOrNull()
                    else -> null
                }
            code?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) } ?: named[name] ?: match.value
        }
}

object JamendoLicence {
    private fun code(url: String): String? = Regex("/licenses/([a-z+-]+)/").find(url.lowercase())?.groupValues?.get(1)

    private fun publicDomain(url: String) = url.lowercase().contains("/publicdomain/")

    fun label(url: String): String =
        code(url)?.let { "CC ${it.uppercase()}" } ?: if (publicDomain(url)) "Public domain" else "Licence on Jamendo"

    /** "ND" means no derivatives. A licence that can't be read counts as not allowing edits. */
    fun allowsEdits(url: String): Boolean = code(url)?.let { "nd" !in it.split('-') } ?: publicDomain(url)
}

/** Jamendo refused the request; [badKey] when it is the Client ID it didn't accept. */
class JamendoException(message: String, val badKey: Boolean = false) : IOException(message)

/**
 * Searches Jamendo and downloads the songs whose artists allow it, into Music/Sonique on the phone. It needs the
 * user's own Client ID, pasted into the app and kept in its settings.
 */
class Jamendo(private val context: Context, private val http: OkHttpClient, private val prefs: AppPrefs) {
    /** Adding a file to the phone's music without asking for storage access needs Android 10. */
    val canSave: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    suspend fun search(query: String, limit: Int = 30): List<JamendoTrack> =
        if (query.isBlank()) fetch("order" to "popularity_month", limit = limit) else fetch("search" to query.trim(), limit = limit)

    suspend fun track(id: String): JamendoTrack? = fetch("id" to id, limit = 1).firstOrNull { it.id == id }

    private suspend fun fetch(filter: Pair<String, String>, limit: Int): List<JamendoTrack> {
        val key = prefs.jamendoClientId.value
        if (key.isEmpty()) throw JamendoException("No Jamendo Client ID yet", badKey = true)
        val url =
            "https://api.jamendo.com/v3.0/tracks/".toHttpUrl().newBuilder()
                .addQueryParameter("client_id", key)
                .addQueryParameter("format", "json")
                .addQueryParameter("limit", limit.coerceIn(1, 100).toString())
                .addQueryParameter("audiodlformat", "mp32")
                .addQueryParameter(filter.first, filter.second)
                .build()
        val body =
            runInterruptible(Dispatchers.IO) {
                http.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) throw JamendoException("Jamendo answered ${response.code}")
                    response.body?.string().orEmpty()
                }
            }
        val json = JSONObject(body)
        val headers = json.getJSONObject("headers")
        if (headers.optString("status") != "success") {
            val why = headers.optString("error_message")
            throw JamendoException(why.ifBlank { "Jamendo refused the request" }, badKey = why.contains("client", ignoreCase = true))
        }
        val results = json.getJSONArray("results")
        return (0 until results.length()).map { i ->
            val o = results.getJSONObject(i)
            val download = o.optString("audiodownload").replaceFirst("http://", "https://")
            JamendoTrack(
                id = o.getString("id"),
                title = JamendoText.unescape(o.optString("name")).ifBlank { "Untitled" },
                artist = JamendoText.unescape(o.optString("artist_name")).ifBlank { "Unknown artist" },
                durationMs = o.optLong("duration") * 1000,
                licenceUrl = o.optString("license_ccurl"),
                pageUrl = o.optString("shareurl"),
                downloadUrl = download.takeIf { o.optBoolean("audiodownload_allowed") && it.startsWith("https://") },
            )
        }
    }

    private fun marker(id: String) = "(jamendo $id)"

    /** The file already downloaded for [track], if it is still on the phone. */
    suspend fun saved(track: JamendoTrack): PhoneSong? =
        withContext(Dispatchers.IO) {
            val where = "${MediaStore.Audio.Media.DISPLAY_NAME} LIKE ?"
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DURATION),
                where,
                arrayOf("%${marker(track.id)}%"),
                null,
            )?.use { c ->
                if (!c.moveToFirst()) return@use null
                val id = c.getLong(0)
                val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())
                PhoneSong(id, track.title, track.artist, c.getLong(1).takeIf { it > 0 } ?: duration(uri, track), uri)
            }
        }

    suspend fun download(track: JamendoTrack): PhoneSong =
        withContext(Dispatchers.IO) {
            check(canSave) { "Downloading needs Android 10 or newer" }
            require(track.canDownload) { "The artist doesn't allow this song to be downloaded" }
            require(track.editable) { "This song's licence (${track.licence}) doesn't allow edits, so it can't be clipped" }
            saved(track)?.let { return@withContext it }
            val resolver = context.contentResolver
            val name = ClipMath.cleanName("${track.artist} - ${track.title}").ifEmpty { "Song" }
            val values =
                ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, "$name ${marker(track.id)}.mp3")
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Sonique")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = checkNotNull(resolver.insert(collection, values)) { "Android didn't accept the file" }
            try {
                http.newCall(Request.Builder().url(track.downloadUrl!!).build()).execute().use { response ->
                    if (!response.isSuccessful) throw JamendoException("Jamendo answered ${response.code}")
                    val input = checkNotNull(response.body) { "Jamendo sent nothing" }.byteStream()
                    checkNotNull(resolver.openOutputStream(uri)).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            total += read
                        }
                        check(total > 0) { "Jamendo sent an empty file" }
                    }
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
            PhoneSong(uri.lastPathSegment!!.toLong(), track.title, track.artist, duration(uri, track), uri)
        }

    /** The file's own length: the waveform and the handles have to agree with it. */
    private fun duration(uri: Uri, track: JamendoTrack): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: track.durationMs
        } catch (e: RuntimeException) {
            track.durationMs
        } finally {
            retriever.release()
        }
    }
}
