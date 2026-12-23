package io.github.amandhakar.sonique.source.youtube

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.pages.AlbumItem
import com.metrolist.innertubex.pages.ArtistItem
import com.metrolist.innertubex.pages.PlaylistItem
import com.metrolist.innertubex.pages.SearchFilter
import com.metrolist.innertubex.pages.Section
import com.metrolist.innertubex.pages.SongItem
import com.metrolist.innertubex.pages.YTItem
import com.metrolist.innertubex.pages.albumPage
import com.metrolist.innertubex.pages.artistPage
import com.metrolist.innertubex.pages.home
import com.metrolist.innertubex.pages.moreItems
import com.metrolist.innertubex.pages.moreQueue
import com.metrolist.innertubex.pages.moreSections
import com.metrolist.innertubex.pages.playlistPage
import com.metrolist.innertubex.pages.searchPage
import com.metrolist.innertubex.pages.watchQueue
import io.github.amandhakar.sonique.source.BrowsableSource
import io.github.amandhakar.sonique.source.CollectionPage
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.HomeChip
import io.github.amandhakar.sonique.source.HomeFeed
import io.github.amandhakar.sonique.source.ResolvedStream
import io.github.amandhakar.sonique.source.Shelf
import io.github.amandhakar.sonique.source.ShelfItem
import io.github.amandhakar.sonique.source.StreamingSource
import io.github.amandhakar.sonique.source.Track
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.ExperimentalTime

/**
 * YouTube Music through its internal InnerTube API, using InnerTubeX (the library Metrolist uses).
 * No Google sign-in. This is against YouTube's terms and breaks when YouTube changes things;
 * the fix is usually a newer InnerTubeX version.
 */
class YouTubeMusicSource(httpClient: HttpClient) : StreamingSource, BrowsableSource {
    override val id = ID
    override val displayName = "YouTube Music"

    private val innerTube = InnerTube(httpClient)
    private val configStore = RemotePlayerConfigStore(httpClient, PlayerConfigRepository.disabled())
    private val cipher = YouTubeCipherService(httpClient, configStore)
    private val extractor =
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(httpClient, innerTube, configStore, cipherService = cipher),
            cipherService = cipher,
            innerTube = innerTube,
        )

    private val cache = ConcurrentHashMap<String, ResolvedStream.Http>()
    private val resolveLock = Mutex()

    override suspend fun search(query: String): List<Track> =
        innerTube
            .searchPage(query, SearchFilter.SONGS)
            .items
            .filterIsInstance<SongItem>()
            .map { it.toTrack() }

    /** Albums matching [query], best match first. */
    suspend fun searchAlbums(query: String): List<CollectionRef> =
        innerTube
            .searchPage(query, SearchFilter.ALBUMS)
            .items
            .filterIsInstance<AlbumItem>()
            .map { CollectionRef(ID, CollectionRef.Kind.ALBUM, it.id, it.title, it.subtitleText(), it.thumbnail) }

    /** Artists matching [query], best match first. */
    suspend fun searchArtists(query: String): List<CollectionRef> =
        innerTube
            .searchPage(query, SearchFilter.ARTISTS)
            .items
            .filterIsInstance<ArtistItem>()
            .map { CollectionRef(ID, CollectionRef.Kind.ARTIST, it.id, it.title, it.subtitle, it.thumbnail) }

    override suspend fun radio(track: Track): List<Track> {
        // A song alone gives a queue of just that song. YouTube Music's "Start radio" asks for the song's mix
        // playlist (RDAMVM + video id), which holds similar songs; one more page brings it to about 50.
        val mixId = "RDAMVM${track.sourceTrackId}"
        val first = innerTube.watchQueue(videoId = track.sourceTrackId, playlistId = mixId).items
        val songs = first.items.toMutableList()
        first.continuation?.let { more ->
            runCatching { innerTube.moreQueue(more, playlistId = mixId) }.getOrNull()?.let { songs += it.items }
        }
        return songs.map { it.toTrack() }.filter { it.id != track.id }.distinctBy { it.id }
    }

    override suspend fun home(chip: HomeChip?): HomeFeed {
        // Set up YouTube's visitor id before the first browse, so home and playback share one session.
        ensureVisitorData()
        val first = innerTube.home(chip?.token)
        val sections = first.sections.toMutableList()
        // The first page holds only a few shelves; YouTube Music's app loads more as you scroll.
        var next = first.continuation
        repeat(HOME_EXTRA_PAGES) {
            val token = next ?: return@repeat
            val page = runCatching { innerTube.moreSections(token) }.getOrNull() ?: return@repeat
            sections += page.sections
            next = page.continuation
        }
        return HomeFeed(
            chips = first.chips.mapNotNull { link -> link.params?.let { HomeChip(link.title, it) } },
            shelves = sections.toShelves(),
        )
    }

    override suspend fun open(ref: CollectionRef): CollectionPage =
        when (ref.kind) {
            CollectionRef.Kind.PLAYLIST -> openPlaylist(ref)
            CollectionRef.Kind.ALBUM -> openAlbum(ref)
            CollectionRef.Kind.ARTIST -> openArtist(ref)
        }

    private suspend fun openPlaylist(ref: CollectionRef): CollectionPage {
        // Mixes ("RD...") have no playlist page; they play as a queue.
        if (!ref.id.startsWith("RD")) {
            val page = runCatching { innerTube.playlistPage(ref.id) }.getOrNull()
            if (page != null) {
                val songs = page.items.items.filterIsInstance<SongItem>().toMutableList()
                var next = page.items.continuation
                repeat(PLAYLIST_EXTRA_PAGES) {
                    val token = next ?: return@repeat
                    val more = runCatching { innerTube.moreItems(token) }.getOrNull() ?: return@repeat
                    songs += more.items.filterIsInstance<SongItem>()
                    next = more.continuation
                }
                if (songs.isNotEmpty()) {
                    return CollectionPage(
                        ref = ref.copy(artworkUrl = ref.artworkUrl ?: page.playlist.thumbnail),
                        description = listOfNotNull(page.countText, page.description).joinToString("\n").ifBlank { null },
                        tracks = songs.map { it.toTrack() },
                        shelves = page.sections.toShelves(),
                    )
                }
            }
        }
        val queue = innerTube.watchQueue(playlistId = ref.id).items.items
        return CollectionPage(ref, description = null, tracks = queue.map { it.toTrack() }, shelves = emptyList())
    }

    private suspend fun openAlbum(ref: CollectionRef): CollectionPage {
        val page = innerTube.albumPage(ref.id) ?: throw IOException("Couldn't open this album")
        val album = page.album
        val albumArtists = album.artists
        val tracks =
            page.songs.map { song ->
                song
                    .copy(
                        thumbnail = song.thumbnail ?: album.thumbnail,
                        artists = song.artists.ifEmpty { albumArtists },
                    ).toTrack()
                    .copy(album = album.title, albumId = ref.id)
            }
        return CollectionPage(
            ref = ref.copy(title = ref.title.ifBlank { album.title }, artworkUrl = album.thumbnail ?: ref.artworkUrl, subtitle = ref.subtitle ?: album.subtitleText()),
            description = page.description,
            tracks = tracks,
            shelves = page.sections.toShelves(),
        )
    }

    private suspend fun openArtist(ref: CollectionRef): CollectionPage {
        val page = innerTube.artistPage(ref.id) ?: throw IOException("Couldn't open this artist")
        val songs = page.sections.flatMap { s -> s.items.filterIsInstance<SongItem>() }.distinctBy { it.id }
        return CollectionPage(
            ref = ref.copy(artworkUrl = page.artist.thumbnail ?: ref.artworkUrl, subtitle = page.subscriberCountText ?: ref.subtitle),
            description = page.description,
            tracks = songs.map { it.toTrack() },
            shelves = page.sections.filter { s -> s.items.none { it is SongItem } }.toShelves(),
        )
    }

    override suspend fun resolve(sourceTrackId: String, forceRefresh: Boolean): ResolvedStream =
        resolveLock.withLock {
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                cache[sourceTrackId]
                    ?.takeIf { it.expiresAtMs == null || it.expiresAtMs - now > MIN_URL_LIFETIME_MS }
                    ?.let { return@withLock it }
            }
            val stream = withTimeout(RESOLVE_TIMEOUT_MS) { extract(sourceTrackId) }
            stream.toResolved().also { cache[sourceTrackId] = it }
        }

    private suspend fun extract(videoId: String): ExtractedStream {
        // Sonique's player reads plain audio files, so ask only for direct streams (no SABR, no HLS).
        // Each attempt can fail with "unavailable" when YouTube refuses that player client, so a failure moves on to
        // the next one instead of giving up: InnerTubeX's automatic pick first, then clients that need no PO token.
        val attempts =
            listOf(
                ContentHints().directOnly(),
                // Slower: this TV client makes us wait out its ads (6-30 s), but YouTube rarely refuses it.
                ContentHints(playbackClientOverrideId = "TVHTML5_SAMSUNG").directOnly(),
                ContentHints(playbackClientOverrideId = "VISIONOS_0_1").directOnly(),
                ContentHints(playbackClientOverrideId = "TVHTML5").directOnly(),
                // Last resort: a file with video too. Bigger, but the player only plays its sound.
                ContentHints().directOnly(allowProgressive = true),
            )
        ensureVisitorData()
        var firstFailure: StreamResolveException? = null
        for (hints in attempts) {
            try {
                extractor.extract(videoId = videoId, hints = hints, audioQuality = AudioQuality.HIGH)?.let { return it }
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (e: StreamResolveException) {
                if (e.reason == StreamResolveException.Reason.AGE_RESTRICTED) {
                    throw IOException("YouTube only plays this song for signed-in adults", e)
                }
                if (firstFailure == null) firstFailure = e
            } catch (e: IllegalArgumentException) {
                // An unknown client id in this InnerTubeX version: try the next one.
            }
        }
        throw IOException(
            "YouTube wouldn't play this song (${firstFailure?.message ?: "no playable stream"})",
            firstFailure,
        )
    }

    /**
     * YouTube refuses some token-free player clients ("unavailable") unless the request carries visitor data, which
     * InnerTubeX only fetches by itself when it has a PO-token provider. Fetch it once and keep it in the session.
     */
    private suspend fun ensureVisitorData() {
        if (!innerTube.visitorData.isNullOrBlank()) return
        try {
            innerTube.fetchFreshVisitorData() // keeps it in the session by itself
        } catch (e: CancellationException) {
            // InnerTubeX also uses this when its session changed mid-request; only our own cancellation stops here.
            currentCoroutineContext().ensureActive()
        } catch (_: Exception) {
            // Without it the extractor still tries the clients that don't need it.
        }
    }

    private fun ContentHints.directOnly(allowProgressive: Boolean = false) =
        withStreamCapabilities(
            allowHls = false,
            allowSabr = false,
            allowBoundedRange = true,
            allowProgressive = allowProgressive,
        )

    @OptIn(ExperimentalTime::class)
    private fun ExtractedStream.toResolved(): ResolvedStream.Http {
        val chunk =
            when {
                rangeChunkSizeBytes > 0 && (requireBoundedRange || useRangeChunks) -> rangeChunkSizeBytes
                else -> DEFAULT_CHUNK_BYTES
            }
        return ResolvedStream.Http(
            url = audioUrl,
            headers = headers,
            contentLength = contentLengthBytes?.takeIf { it > 0 },
            chunkSizeBytes = chunk,
            expiresAtMs = expiresAt?.toEpochMilliseconds(),
        )
    }

    companion object {
        const val ID = "yt"
        private const val RESOLVE_TIMEOUT_MS = 120_000L
        private const val HOME_EXTRA_PAGES = 2
        private const val PLAYLIST_EXTRA_PAGES = 4
        private const val MIN_URL_LIFETIME_MS = 5 * 60_000L

        // googlevideo slows down or refuses long open-ended reads; smaller ranges keep it fast.
        private const val DEFAULT_CHUNK_BYTES = 4L * 1024 * 1024
    }
}

internal fun SongItem.toTrack() =
    Track(
        id = Track.id(YouTubeMusicSource.ID, id),
        title = title,
        artist = artists.joinToString(", ") { it.name }.ifBlank { "Unknown artist" },
        album = album?.name,
        durationMs = durationSeconds?.let { it * 1000L },
        artworkUrl = thumbnail,
        artistId = artists.firstNotNullOfOrNull { it.id },
        albumId = album?.id,
    )

private fun AlbumItem.subtitleText(): String? =
    listOfNotNull(artists.joinToString(", ") { it.name }.ifBlank { null }, year?.toString())
        .joinToString(" · ")
        .ifBlank { null }

internal fun YTItem.toShelfItem(): ShelfItem? =
    when (this) {
        is SongItem -> ShelfItem.Song(toTrack())
        is AlbumItem ->
            ShelfItem.Collection(
                CollectionRef(YouTubeMusicSource.ID, CollectionRef.Kind.ALBUM, id, title, subtitleText(), thumbnail),
            )
        is PlaylistItem ->
            ShelfItem.Collection(
                CollectionRef(
                    YouTubeMusicSource.ID,
                    CollectionRef.Kind.PLAYLIST,
                    playlistId,
                    title,
                    subtitle ?: author?.name,
                    thumbnail,
                ),
            )
        is ArtistItem ->
            ShelfItem.Collection(
                CollectionRef(YouTubeMusicSource.ID, CollectionRef.Kind.ARTIST, id, title, subtitle, thumbnail),
            )
        else -> null
    }

internal fun List<Section>.toShelves(): List<Shelf> =
    mapNotNull { section ->
        val items = section.items.mapNotNull { it.toShelfItem() }
        if (items.isEmpty()) null else Shelf(section.title, items)
    }
