package io.github.amandhakar.sonique.source

/**
 * One song from any source. [id] is "<sourceId>:<trackId in that source>", for example
 * "yt:dQw4w9WgXcQ", so a queue or the liked list can mix sources.
 */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long? = null,
    val artworkUrl: String? = null,
    /** The first artist's and the album's page in the source, when the source links them. */
    val artistId: String? = null,
    val albumId: String? = null,
) {
    val sourceId: String get() = sourceIdOf(id)
    val sourceTrackId: String get() = sourceTrackIdOf(id)

    companion object {
        fun id(sourceId: String, sourceTrackId: String) = "$sourceId:$sourceTrackId"
        fun sourceIdOf(id: String) = id.substringBefore(':')
        fun sourceTrackIdOf(id: String) = id.substringAfter(':')
    }
}

/** Where the player reads a song's audio from, once a source has resolved it. */
sealed interface ResolvedStream {
    /** Audio over HTTP. When [chunkSizeBytes] is set, it is read in range requests of that size. */
    data class Http(
        val url: String,
        val headers: Map<String, String>,
        val contentLength: Long?,
        val chunkSizeBytes: Long?,
        val expiresAtMs: Long?,
    ) : ResolvedStream

    /** A file or content:// URI on the phone (for the local files source). */
    data class Local(val uri: String) : ResolvedStream
}

/** Anything Sonique can search. */
interface MusicSource {
    /** Short stable id used in [Track.id] and in playback URIs. */
    val id: String
    val displayName: String

    suspend fun search(query: String): List<Track>
}

/**
 * A source whose audio Sonique plays itself, through its own ExoPlayer: YouTube Music now;
 * phone files, Audius and Jamendo next.
 */
interface StreamingSource : MusicSource {
    /** Finds the audio for a track. [forceRefresh] skips any cached URL (for example after HTTP 403). */
    suspend fun resolve(sourceTrackId: String, forceRefresh: Boolean = false): ResolvedStream

    /** Songs to queue after [track] when it is played on its own ("radio"). */
    suspend fun radio(track: Track): List<Track> = emptyList()
}

/**
 * A source that plays in another app and is only controlled from Sonique. This is where a
 * Spotify source would go later: it needs Spotify Premium and the Spotify app, and drives that
 * app through Spotify's App Remote SDK instead of streaming through Sonique's player.
 * Nothing implements it yet.
 */
interface RemoteControlledSource : MusicSource {
    /** False when the other app is missing or the account can't be controlled (no Premium). */
    suspend fun isAvailable(): Boolean

    suspend fun play(track: Track)

    suspend fun pause()

    suspend fun resume()
}

class SourceRegistry(sources: List<MusicSource>) {
    private val byId = sources.associateBy { it.id }

    val all: List<MusicSource> = sources

    fun get(id: String): MusicSource? = byId[id]

    fun streaming(id: String): StreamingSource? = byId[id] as? StreamingSource
}
