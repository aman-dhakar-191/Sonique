package io.github.amandhakar.sonique.clips

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** An audio file on the phone. */
data class PhoneSong(val id: Long, val title: String, val artist: String, val durationMs: Long, val uri: Uri)

/** The songs Android has indexed on this phone, newest first. Ringtones and alarms are left out. */
object PhoneSongs {
    val permission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed(context: Context): Boolean = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    suspend fun list(context: Context): List<PhoneSong> =
        withContext(Dispatchers.IO) {
            val songs = ArrayList<PhoneSong>()
            val columns =
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.DURATION,
                )
            val where =
                "${MediaStore.Audio.Media.DURATION} >= ${ClipMath.MIN_MS} AND ${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
                    "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND ${MediaStore.Audio.Media.IS_ALARM} = 0"
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                columns,
                where,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val artist = c.getString(2)
                    songs +=
                        PhoneSong(
                            id = id,
                            title = c.getString(1).orEmpty().ifBlank { "Untitled" },
                            artist = if (artist.isNullOrBlank() || artist == "<unknown>") "Unknown artist" else artist,
                            durationMs = c.getLong(3),
                            uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                        )
                }
            }
            songs
        }
}
