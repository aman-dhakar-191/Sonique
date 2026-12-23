package io.github.amandhakar.sonique.playback

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** What to do when a song can't be played. */
object SkipPolicy {
    /** Songs skipped in a row, at most, before the player stops and waits. */
    const val MAX_SKIPS = 3

    /**
     * A song that is broken on its own is skipped. With no connection every song would fail the same way, so the
     * player stays on the chosen one.
     */
    fun shouldSkip(noConnection: Boolean, skipsInARow: Int, hasNext: Boolean): Boolean =
        !noConnection && skipsInARow < MAX_SKIPS && hasNext

    /** True when [error] or anything that caused it says the server couldn't be reached. */
    fun isConnectionError(error: Throwable?): Boolean =
        generateSequence(error) { it.cause }.take(10).any {
            it is UnknownHostException ||
                it is ConnectException ||
                it is NoRouteToHostException ||
                it is SocketException ||
                it is SocketTimeoutException ||
                it is SSLException
        }
}
