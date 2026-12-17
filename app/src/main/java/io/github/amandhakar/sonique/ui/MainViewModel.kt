package io.github.amandhakar.sonique.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.playback.PlayerConnection
import io.github.amandhakar.sonique.source.Track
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

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as SoniqueApplication).graph

    val player = PlayerConnection(app).also { it.connect(viewModelScope) }
    val liked = graph.library.liked

    var query by mutableStateOf("")
    var search by mutableStateOf(SearchUiState())
        private set

    private var searchJob: Job? = null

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

    override fun onCleared() {
        player.release()
    }
}
