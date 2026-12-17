package io.github.amandhakar.sonique.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import android.content.Context
import io.github.amandhakar.sonique.source.ResolvedStream
import io.github.amandhakar.sonique.source.SourceRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream

/**
 * Reads "sonique://<sourceId>/<trackId>" URIs. It asks the source for the audio's real location
 * when the player opens the song (so URLs are fresh), then reads it in HTTP range chunks, or hands
 * a local file to the platform data source.
 */
@OptIn(UnstableApi::class)
class SoniqueDataSource(
    private val sources: SourceRegistry,
    private val okHttp: OkHttpClient,
    private val localFactory: DataSource.Factory,
) : BaseDataSource(true) {

    class Factory(
        context: Context,
        private val sources: SourceRegistry,
        private val okHttp: OkHttpClient,
    ) : DataSource.Factory {
        private val localFactory = DefaultDataSource.Factory(context)

        override fun createDataSource(): DataSource = SoniqueDataSource(sources, okHttp, localFactory)
    }

    private var uri: Uri? = null
    private var trackId: String? = null
    private var sourceId: String? = null
    private var local: DataSource? = null
    private var http: ResolvedStream.Http? = null
    private var position = 0L
    private var endExclusive: Long? = null
    private var knownTotal: Long? = null
    private var chunkEnd: Long? = null
    private var response: Response? = null
    private var body: InputStream? = null
    private var refreshedAfter403 = false
    private var opened = false

    /**
     * Runs a resolve. The player only treats an IOException as a problem with this song (and moves on to the next);
     * anything else would show as "Unexpected ..." and stop the queue, so it is passed on as an IOException.
     */
    private fun <T> resolveOrIoError(block: suspend () -> T): T =
        try {
            runBlocking { block() }
        } catch (e: IOException) {
            throw e
        } catch (e: InterruptedException) {
            throw java.io.InterruptedIOException("Stopped").apply { initCause(e) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw java.io.InterruptedIOException("Stopped").apply { initCause(e) }
        } catch (e: Exception) {
            throw IOException(e.message ?: "Couldn't load this song", e)
        }

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val source = dataSpec.uri.authority.orEmpty()
        val track = dataSpec.uri.lastPathSegment ?: throw IOException("No track in ${dataSpec.uri}")
        sourceId = source
        trackId = track
        val streaming = sources.streaming(source) ?: throw IOException("Unknown music source '$source'")

        when (val resolved = resolveOrIoError { streaming.resolve(track) }) {
            is ResolvedStream.Local -> {
                val delegate = localFactory.createDataSource()
                local = delegate
                return delegate.open(dataSpec.buildUpon().setUri(Uri.parse(resolved.uri)).build())
            }
            is ResolvedStream.Http -> {
                transferInitializing(dataSpec)
                http = resolved
                position = dataSpec.position
                knownTotal = resolved.contentLength
                endExclusive =
                    if (dataSpec.length != C.LENGTH_UNSET.toLong()) position + dataSpec.length else knownTotal
                openChunk()
                opened = true
                transferStarted(dataSpec)
                return endExclusive?.let { it - dataSpec.position } ?: C.LENGTH_UNSET.toLong()
            }
        }
    }

    /** Opens the range starting at [position]. Returns false when the file has no more bytes. */
    private fun openChunk(): Boolean {
        closeResponse()
        val stream = http ?: return false
        val limit = endExclusive ?: knownTotal
        if (limit != null && position >= limit) return false
        val (end, range) = ChunkPlanner.next(position, limit, stream.chunkSizeBytes)
        val request =
            Request.Builder()
                .url(stream.url)
                .apply { stream.headers.forEach { (name, value) -> header(name, value) } }
                .header("Range", range)
                .build()
        val result = okHttp.newCall(request).execute()
        when {
            result.code == 403 && !refreshedAfter403 -> {
                // The URL expired or was refused: ask the source again once, then retry.
                result.close()
                refreshedAfter403 = true
                val fresh = resolveOrIoError { sources.streaming(sourceId.orEmpty())?.resolve(trackId.orEmpty(), forceRefresh = true) }
                http = fresh as? ResolvedStream.Http ?: throw IOException("Couldn't refresh the stream")
                return openChunk()
            }
            result.code == 416 && position > 0 -> {
                result.close()
                return false
            }
            !result.isSuccessful -> {
                result.close()
                throw IOException("The music server answered HTTP ${result.code}")
            }
        }
        ChunkPlanner.totalFromContentRange(result.header("Content-Range"))?.let { knownTotal = it }
        val input = requireNotNull(result.body).byteStream()
        if (result.code == 200 && position > 0) {
            // The server ignored the range and sent the whole file: skip to where we are.
            var toSkip = position
            while (toSkip > 0) {
                val skipped = input.skip(toSkip)
                if (skipped <= 0) throw IOException("Couldn't seek in the stream")
                toSkip -= skipped
            }
            chunkEnd = null
        } else {
            chunkEnd = end
        }
        response = result
        body = input
        return true
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        local?.let { return it.read(buffer, offset, length) }
        if (length == 0) return 0
        val limit = endExclusive
        if (limit != null && position >= limit) return C.RESULT_END_OF_INPUT
        val wanted = if (limit != null) minOf(length.toLong(), limit - position).toInt() else length
        var read = body?.read(buffer, offset, wanted) ?: -1
        if (read == -1) {
            // This range is used up. Carry on with the next one if the file goes on.
            val rangeDone = chunkEnd?.let { position >= it } ?: false
            val fileGoesOn = limit != null && position < limit
            if (!(rangeDone || fileGoesOn) || !openChunk()) return C.RESULT_END_OF_INPUT
            read = body?.read(buffer, offset, wanted) ?: -1
            if (read == -1) return C.RESULT_END_OF_INPUT
        }
        position += read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        local?.let {
            local = null
            it.close()
        }
        closeResponse()
        http = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun closeResponse() {
        try {
            body?.close()
        } catch (_: IOException) {
        }
        response?.close()
        body = null
        response = null
    }
}
