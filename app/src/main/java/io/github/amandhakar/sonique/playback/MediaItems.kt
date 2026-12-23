package io.github.amandhakar.sonique.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.source.Track

private const val EXTRA_DURATION_MS = "sonique.durationMs"
private const val EXTRA_ARTWORK = "sonique.artworkUrl"
private const val EXTRA_ARTIST_ID = "sonique.artistId"
private const val EXTRA_ALBUM_ID = "sonique.albumId"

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
                // The large cover, for the notification and lock screen; the list-sized address is kept in the extras.
                .setArtworkUri(Artwork.large(artworkUrl)?.let(Uri::parse))
                .setExtras(
                    Bundle().apply {
                        putLong(EXTRA_DURATION_MS, durationMs ?: -1L)
                        putString(EXTRA_ARTWORK, artworkUrl)
                        putString(EXTRA_ARTIST_ID, artistId)
                        putString(EXTRA_ALBUM_ID, albumId)
                    },
                )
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
        artworkUrl = mediaMetadata.extras?.getString(EXTRA_ARTWORK) ?: mediaMetadata.artworkUri?.toString(),
        artistId = mediaMetadata.extras?.getString(EXTRA_ARTIST_ID),
        albumId = mediaMetadata.extras?.getString(EXTRA_ALBUM_ID),
    )
