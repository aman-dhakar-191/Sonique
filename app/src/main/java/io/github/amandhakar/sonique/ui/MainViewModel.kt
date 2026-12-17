package io.github.amandhakar.sonique.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.playback.PlayerConnection
import io.github.amandhakar.sonique.source.BrowsableSource
import io.github.amandhakar.sonique.source.CollectionPage
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.HomeChip
import io.github.amandhakar.sonique.source.HomeFeed
import io.github.amandhakar.sonique.source.Shelf
import io.github.amandhakar.sonique.source.ShelfItem
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.library.Playlist
import io.github.amandhakar.sonique.source.LOCAL_PLAYLISTS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchUiState(
    val loading: Boolean = false,
    val results: List<Track> = emptyList(),
    val error: String? = null,
    val searched: Boolean = false,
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

private fun Exception.userMessage(what: String) = "$what didn't load: ${message ?: javaClass.simpleName}"

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as SoniqueApplication).graph

    val player = PlayerConnection(app).also { it.connect(viewModelScope) }
    val liked = graph.library.liked
    val playlists = graph.playlists.playlists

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
    }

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
                        home.copy(loading = false, error = e.userMessage("Home"))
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
        val source = graph.sources.get(ref.sourceId) as? BrowsableSource ?: return
        collections += CollectionUiState(ref)
        val index = collections.lastIndex
        viewModelScope.launch {
            val result =
                try {
                    val page = withContext(Dispatchers.IO) { source.open(ref) }
                    CollectionUiState(page.ref, loading = false, page = page)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CollectionUiState(ref, loading = false, error = e.userMessage(ref.title))
                }
            if (index < collections.size && collections[index].ref.id == ref.id) collections[index] = result
        }
    }

    fun closeCollection() {
        if (collections.isNotEmpty()) collections.removeAt(collections.lastIndex)
    }

    fun closeAllCollections() = collections.clear()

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

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                search = search.copy(loading = true, error = null)
                search =
                    try {
                        val results = withContext(Dispatchers.IO) { graph.sources.all.first().search(q) }
                        SearchUiState(results = results, searched = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SearchUiState(error = "Search didn't work: ${e.message ?: e.javaClass.simpleName}", searched = true)
                    }
            }
    }

    /** Plays [track] now, then fills the queue with similar songs. */
    fun playWithRadio(track: Track) {
        player.play(listOf(track), 0)
        viewModelScope.launch {
            val radio =
                try {
                    withContext(Dispatchers.IO) { graph.sources.streaming(track.sourceId)?.radio(track).orEmpty() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            player.appendIfCurrent(track.id, radio)
        }
    }

    fun playLiked(index: Int) {
        val tracks = liked.value
        if (index in tracks.indices) player.play(tracks, index)
    }

    fun toggleLike(track: Track) = graph.library.toggle(track)

    fun openPlaylist(playlist: Playlist) =
        openCollection(CollectionRef(LOCAL_PLAYLISTS, CollectionRef.Kind.PLAYLIST, playlist.id, playlist.name, artworkUrl = playlist.tracks.firstOrNull()?.artworkUrl))

    fun createPlaylist(name: String, tracks: List<Track> = emptyList()) = graph.playlists.create(name, tracks)

    fun addToPlaylist(playlistId: String, track: Track) = graph.playlists.add(playlistId, listOf(track))

    fun removeFromPlaylist(playlistId: String, track: Track) = graph.playlists.remove(playlistId, setOf(track.id))

    fun deletePlaylist(playlistId: String) {
        graph.playlists.delete(playlistId)
        collections.removeAll { it.ref.sourceId == LOCAL_PLAYLISTS && it.ref.id == playlistId }
    }

    override fun onCleared() {
        player.release()
    }
}
