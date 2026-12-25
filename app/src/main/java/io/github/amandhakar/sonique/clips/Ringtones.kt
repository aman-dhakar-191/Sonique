package io.github.amandhakar.sonique.clips

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Makes a clip the phone's ringtone, notification sound or alarm. */
object Ringtones {
    /** Adding a sound to Android's library without asking for storage access needs Android 10. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** The "Modify system settings" switch, which only the user can turn on. */
    fun allowed(context: Context): Boolean = Settings.System.canWrite(context)

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    suspend fun set(context: Context, store: ClipStore, clip: Clip, use: SoundUse) =
        withContext(Dispatchers.IO) {
            check(supported) { "Setting sounds needs Android 10 or newer" }
            check(allowed(context)) { "Sonique isn't allowed to change system settings yet" }
            val saved = clip.published[use]?.let(Uri::parse)?.takeIf { exists(context, it) }
            val uri = saved ?: publish(context, store, clip, use)
            RingtoneManager.setActualDefaultRingtoneUri(context, use.type, uri)
            if (saved == null) store.published(clip.id, use, uri.toString())
        }

    /** Whether the phone's [use] sound is this clip right now. */
    fun isCurrent(context: Context, clip: Clip, use: SoundUse): Boolean {
        val mine = clip.published[use]?.let(Uri::parse) ?: return false
        val current = runCatching { RingtoneManager.getActualDefaultRingtoneUri(context, use.type) }.getOrNull() ?: return false
        return current.lastPathSegment == mine.lastPathSegment
    }

    private fun exists(context: Context, uri: Uri): Boolean =
        runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.moveToFirst() }
        }.getOrNull() == true

    /** Android can only play sounds from its own library, so the clip is copied there. */
    private fun publish(context: Context, store: ClipStore, clip: Clip, use: SoundUse): Uri {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "${clip.name}.m4a")
                put(MediaStore.Audio.Media.TITLE, clip.name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${use.folder}/Sonique")
                put(MediaStore.Audio.Media.IS_RINGTONE, use == SoundUse.RINGTONE)
                put(MediaStore.Audio.Media.IS_NOTIFICATION, use == SoundUse.NOTIFICATION)
                put(MediaStore.Audio.Media.IS_ALARM, use == SoundUse.ALARM)
                put(MediaStore.Audio.Media.IS_MUSIC, false)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = checkNotNull(resolver.insert(collection, values)) { "Android didn't accept the sound" }
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { out -> store.file(clip.id).inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }
}
