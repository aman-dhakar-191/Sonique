package io.github.amandhakar.sonique.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.library.Playlist
import io.github.amandhakar.sonique.playback.PlayerConnection
import io.github.amandhakar.sonique.source.BrowsableSource
import io.github.amandhakar.sonique.source.CollectionPage
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.HomeChip
import io.github.amandhakar.sonique.source.HomeFeed
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS
import io.github.amandhakar.sonique.source.Shelf
import io.github.amandhakar.sonique.source.ShelfItem
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.source.youtube.YouTubeMusicSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchUiState(
    val loading: Boolean = false,
    /** What the results are for; null before the first search. */
    val searched: String? = null,
    val songs: List<Track> = emptyList(),
    val artists: List<CollectionRef> = emptyList(),
    val albums: List<CollectionRef> = emptyList(),
    val error: String? = null,
)

data class HomeUiState(
    val loading: Boolean = true,
    val feed: HomeFeed? = null,
    val chip: HomeChip? = null,
    val chips: List<HomeChip> = emptyList(),
    val error: String? = null,
)

data class CollectionUiState(
    val ref: CollectionRef,
    val loading: Boolean = true,
    val page: CollectionPage? = null,
    val error: String? = null,
)

/** A short message at the bottom of the screen, often with Undo or Try again. */
data class Notice(
    val text: String,
    val actionLabel: String? = null,
    val failed: Boolean = false,
    val action: () -> Unit = {},
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as SoniqueApplication).graph

    val player = PlayerConnection(app).also { it.connect(viewModelScope) }
    val liked = graph.library.liked
    val playlists = graph.playlists.playlists
    val online = graph.network.online
    val recentSearches = graph.prefs.recentSearches

    private val _notices = MutableSharedFlow<Notice>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val notices: SharedFlow<Notice> = _notices.asSharedFlow()

    var query by mutableStateOf("")
    var search by mutableStateOf(SearchUiState())
        private set
    private var searchJob: Job? = null

    private val browsable: BrowsableSource? = graph.sources.all.filterIsInstance<BrowsableSource>().firstOrNull()

    var home by mutableStateOf(HomeUiState())
        private set
    private var homeJob: Job? = null

    /** Open playlists, albums and artists, the newest last. */
    val collections = mutableStateListOf<CollectionUiState>()

    init {
        loadHome()
        viewModelScope.launch {
            graph.playbackFailures.collect { failure ->
                val name = failure.title.ifBlank { "that song" }
                val why =
                    when {
                        !online.value -> "You're offline, so “$name” didn't play."
                        failure.noConnection -> "No connection, so “$name” didn't play."
                        else -> "Couldn't play “$name”."
                    }
                notify(Notice(why, "Try again", failed = true) { player.retry(failure.mediaId) })
            }
        }
    }

    private fun notify(notice: Notice) {
        _notices.tryEmit(notice)
    }

    /** A message from another part of the app, shown where this screen's own ones are. */
    fun say(text: String, failed: Boolean = false) = notify(Notice(text, failed = failed))

    /** Plain words for a failed load: never a server code. */
    private fun failure(what: String) =
        if (online.value) "Couldn't load $what. Try again in a moment." else "Couldn't load $what. Check your connection."

    fun loadHome(chip: HomeChip? = home.chip) {
        val source = browsable ?: return
        homeJob?.cancel()
        homeJob =
            viewModelScope.launch {
                home = home.copy(loading = true, error = null, chip = chip)
                home =
                    try {
                        val feed = withContext(Dispatchers.IO) { source.home(chip) }
                        // Keep the first chip list: a chip's own feed may not repeat it.
                        home.copy(loading = false, feed = feed, chips = home.chips.ifEmpty { feed.chips })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The songs already loaded stay on screen; the message sits above them.
                        home.copy(loading = false, error = failure("Home"))
                    }
            }
    }

    fun selectChip(chip: HomeChip) = loadHome(if (home.chip == chip) null else chip)

    fun openCollection(ref: CollectionRef) {
        if (ref.sourceId == LOCAL_PLAYLISTS) {
            // Shown live from the playlist store by the screen, so edits show up at once.
            collections += CollectionUiState(ref, loading = false)
            return
        }
        collections += CollectionUiState(ref)
        load(collections.lastIndex, ref)
    }

    fun reload(index: Int) {
        val ref = collections.getOrNull(index)?.ref ?: return
        collections[index] = CollectionUiState(ref)
        load(index, ref)
    }

    private fun load(index: Int, ref: CollectionRef) {
        val source = graph.sources.get(ref.sourceId) as? BrowsableSource ?: return
        viewModelScope.launch {
            val result =
                try {
                    val page = withContext(Dispatchers.IO) { source.open(ref) }
                    CollectionUiState(page.ref, loading = false, page = page)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CollectionUiState(ref, loading = false, error = failure(ref.title.ifBlank { "this page" }))
                }
            if (index < collections.size && collections[index].ref.id == ref.id) collections[index] = result
        }
    }

    fun closeCollection() {
        if (collections.isNotEmpty()) collections.removeAt(collections.lastIndex)
    }

    fun closeAllCollections() = collections.clear()

    fun openArtist(track: Track) {
        val id = track.artistId ?: return
        openCollection(CollectionRef(track.sourceId, CollectionRef.Kind.ARTIST, id, track.artist.substringBefore(", ")))
    }

    fun openAlbum(track: Track) {
        val id = track.albumId ?: return
        openCollection(
            CollectionRef(track.sourceId, CollectionRef.Kind.ALBUM, id, track.album.orEmpty(), artworkUrl = track.artworkUrl),
        )
    }

    fun playTracks(tracks: List<Track>, index: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        if (shuffle) player.play(tracks.shuffled(), 0) else player.play(tracks, index.coerceIn(tracks.indices))
    }

    /** A tap on a shelf card. A song plays with the shelf's other songs after it. */
    fun onShelfItem(shelf: Shelf, item: ShelfItem) {
        when (item) {
            is ShelfItem.Collection -> openCollection(item.ref)
            is ShelfItem.Song -> {
                val songs = shelf.tracks
                if (songs.size > 1) playTracks(songs, songs.indexOf(item.track)) else playWithRadio(item.track)
            }
        }
    }

    fun search(text: String = query) {
        val q = text.trim()
        if (q.isEmpty()) return
        query = q
        graph.prefs.addSearch(q)
        val youtube: YouTubeMusicSource = graph.youtube
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                search = SearchUiState(loading = true)
                search =
                    try {
                        withContext(Dispatchers.IO) {
                            coroutineScope {
                                // Artists and albums are extras: if they fail, the songs still show.
                                val artists = async { orEmpty { youtube.searchArtists(q) } }
                                val albums = async { orEmpty { youtube.searchAlbums(q) } }
                                val songs = youtube.search(q)
                                SearchUiState(searched = q, songs = songs, artists = artists.await(), albums = albums.await())
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val why = if (online.value) "Search didn't work. Try again in a moment." else "Search needs a connection."
                        SearchUiState(searched = q, error = why)
                    }
            }
    }

    private suspend fun <T> orEmpty(block: suspend () -> List<T>): List<T> =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    fun clearSearch() {
        searchJob?.cancel()
        query = ""
        search = SearchUiState()
    }

    fun removeRecentSearch(text: String) = graph.prefs.removeSearch(text)

    /** Plays [track] now, then fills the queue with similar songs. */
    fun playWithRadio(track: Track) {
        player.play(listOf(track), 0)
        viewModelScope.launch {
            val radio = withContext(Dispatchers.IO) { orEmpty { graph.sources.streaming(track.sourceId)?.radio(track).orEmpty() } }
            player.appendIfCurrent(track.id, radio)
        }
    }

    fun playLiked(index: Int) {
        val tracks = liked.value
        if (index in tracks.indices) player.play(tracks, index)
    }

    fun toggleLike(track: Track) {
        val index = liked.value.indexOfFirst { it.id == track.id }
        graph.library.toggle(track)
        if (index >= 0) notify(Notice("Removed from liked songs", "Undo") { graph.library.restore(track, index) })
    }

    fun playNext(track: Track) {
        val state = player.state.value
        val at = state.currentIndex + 1
        player.playNext(track)
        if (state.queue.isNotEmpty()) notify(Notice("Playing next", "Undo") { player.removeQueued(track.id, at) })
    }

    fun addToQueue(track: Track) {
        val state = player.state.value
        val at = state.queue.size
        player.addToQueue(track)
        if (state.queue.isNotEmpty()) notify(Notice("Added to queue", "Undo") { player.removeQueued(track.id, at) })
    }

    fun removeFromQueue(index: Int) {
        val track = player.state.value.queue.getOrNull(index) ?: return
        player.removeQueued(track.id, index)
        notify(Notice("Removed from queue", "Undo") { player.insertInQueue(index, track) })
    }

    fun shuffleUpcoming() {
        val state = player.state.value
        val upcoming = state.queue.drop(state.currentIndex + 1)
        if (upcoming.size < 2) return
        player.setUpcoming(upcoming.shuffled())
        notify(Notice("Shuffled what's next", "Undo") { player.setUpcoming(upcoming) })
    }

    fun openPlaylist(playlist: Playlist) =
        openCollection(
            CollectionRef(
                LOCAL_PLAYLISTS,
                CollectionRef.Kind.PLAYLIST,
                playlist.id,
                playlist.name,
                artworkUrl = playlist.tracks.firstOrNull()?.artworkUrl,
            ),
        )

    fun createPlaylist(name: String, track: Track? = null) {
        graph.playlists.create(name, listOfNotNull(track))
        if (track != null) notify(Notice("Added to ${name.trim()}"))
    }

    fun renamePlaylist(playlistId: String, name: String) = graph.playlists.rename(playlistId, name)

    fun addToPlaylist(playlist: Playlist, track: Track) {
        graph.playlists.add(playlist.id, listOf(track))
        notify(Notice("Added to ${playlist.name}", "Undo") { graph.playlists.remove(playlist.id, setOf(track.id)) })
    }

    fun removeFromPlaylist(playlistId: String, track: Track) {
        val playlist = graph.playlists.get(playlistId) ?: return
        graph.playlists.remove(playlistId, setOf(track.id))
        notify(Notice("Removed from ${playlist.name}", "Undo") { graph.playlists.restore(playlistId, playlist.tracks) })
    }

    fun deletePlaylist(playlistId: String) {
        graph.playlists.delete(playlistId)
        collections.removeAll { it.ref.sourceId == LOCAL_PLAYLISTS && it.ref.id == playlistId }
    }

    override fun onCleared() {
        player.release()
    }
}
