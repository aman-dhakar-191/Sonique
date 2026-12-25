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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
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
            .addInterceptor { chain ->
                val url = chain.request().url
                fun reply(type: String, bytes: ByteArray) =
                    okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(200)
                        .message("OK").body(bytes.toResponseBody(type.toMediaType())).build()
                when (url.host) {
                    "api.jamendo.com" -> {
                        fun row(id: String, name: String, licence: String, allowed: Boolean) =
                            """{"id":"$id","name":"$name","artist_name":"Ilo Marsh","duration":40,""" +
                                """"license_ccurl":"http://creativecommons.org/licenses/$licence/3.0/","shareurl":"https://www.jamendo.com/track/$id",""" +
                                """"audiodownload":"https://fake.jamendo.test/$id","audiodownload_allowed":$allowed}"""
                        val good = url.queryParameter("client_id") == "testkey"
                        val body =
                            if (good) {
                                """{"headers":{"status":"success","code":0,"error_message":""},"results":[""" +
                                    listOf(row("101", "Open Road", "by", true), row("102", "Locked Song", "by-nd", true),
                                        row("103", "Closed Door", "by-nc", false)).joinToString(",") + "]}"
                            } else {
                                """{"headers":{"status":"failed","code":5,"error_message":"Your client id is not valid"},"results":[]}"""
                            }
                        reply("application/json", body.toByteArray())
                    }
                    "fake.jamendo.test" -> reply("audio/mpeg", java.io.File(context.filesDir, "fake.mp3").readBytes())
                    else -> chain.proceed(chain.request())
                }
            }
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
