package io.github.amandhakar.sonique

import android.app.Application
import android.content.Context
import io.github.amandhakar.sonique.clips.ClipMaker
import io.github.amandhakar.sonique.clips.ClipStore
import io.github.amandhakar.sonique.clips.Jamendo
import io.github.amandhakar.sonique.library.LibraryStore
import io.github.amandhakar.sonique.library.PlaylistStore
import io.github.amandhakar.sonique.playback.QueueStore
import io.github.amandhakar.sonique.playback.SoniqueDataSource
import io.github.amandhakar.sonique.source.SourceRegistry
import io.github.amandhakar.sonique.source.youtube.YouTubeMusicSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class SoniqueApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
    }
}

data class PlaybackFailure(val mediaId: String, val title: String, val noConnection: Boolean)

/** The app's long-lived objects. Add new music sources to [sources]. */
class AppGraph(context: Context) {
    val okHttp: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

    private val httpClient = HttpClient(OkHttp) { engine { preconfigured = okHttp } }

    val youtube = YouTubeMusicSource(httpClient)
    val sources = SourceRegistry(listOf(youtube))
    val library = LibraryStore(context)
    val playlists = PlaylistStore(context)
    val clips = ClipStore(context)
    val clipMaker = ClipMaker(context, clips)
    val dataSourceFactory = SoniqueDataSource.Factory(context, sources, okHttp)
    val queue = QueueStore(context)
    val prefs = AppPrefs(context)
    val jamendo = Jamendo(context, okHttp, prefs)
    val network = NetworkStatus(context)

    /** Songs the player couldn't play, for the message the app shows. */
    val playbackFailures =
        MutableSharedFlow<PlaybackFailure>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
}
