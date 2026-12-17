package io.github.amandhakar.sonique

import android.app.Application
import android.content.Context
import io.github.amandhakar.sonique.library.LibraryStore
import io.github.amandhakar.sonique.library.PlaylistStore
import io.github.amandhakar.sonique.playback.SoniqueDataSource
import io.github.amandhakar.sonique.source.SourceRegistry
import io.github.amandhakar.sonique.source.youtube.YouTubeMusicSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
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
    val dataSourceFactory = SoniqueDataSource.Factory(context, sources, okHttp)
}
