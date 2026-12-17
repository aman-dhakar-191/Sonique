package io.github.amandhakar.sonique.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.amandhakar.sonique.source.Track

private const val EXTRA_DURATION_MS = "sonique.durationMs"

/** "sonique://yt/dQw4w9WgXcQ": read by [SoniqueDataSource]. */
fun playbackUri(trackId: String): Uri =
    Uri.Builder()
        .scheme("sonique")
        .authority(Track.sourceIdOf(trackId))
        .appendPath(Track.sourceTrackIdOf(trackId))
        .build()

fun Track.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id)
        .setUri(playbackUri(id))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setExtras(Bundle().apply { putLong(EXTRA_DURATION_MS, durationMs ?: -1L) })
                .build(),
        ).build()

/** Media items lose their URI when a controller sends them to the service; put it back. */
fun MediaItem.withPlaybackUri(): MediaItem = buildUpon().setUri(playbackUri(mediaId)).build()

fun MediaItem.toTrack(): Track =
    Track(
        id = mediaId,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        album = mediaMetadata.albumTitle?.toString(),
        durationMs = mediaMetadata.extras?.getLong(EXTRA_DURATION_MS, -1L)?.takeIf { it > 0 },
        artworkUrl = mediaMetadata.artworkUri?.toString(),
    )
