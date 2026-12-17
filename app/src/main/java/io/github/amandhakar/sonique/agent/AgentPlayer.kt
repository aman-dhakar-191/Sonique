package io.github.amandhakar.sonique.agent

import android.content.Context
import io.github.amandhakar.sonique.playback.PlayerConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One player connection shared by agent calls, kept alive for a few minutes after the last call. Tying it to the
 * tool service let Android tear the player down as soon as a call ended, before music had started.
 */
object AgentPlayer {
    private const val IDLE_RELEASE_MS = 5 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var connection: PlayerConnection? = null
    private var releaseJob: Job? = null

    fun current(): PlayerConnection? = connection

    suspend fun get(context: Context): PlayerConnection =
        withContext(Dispatchers.Main.immediate) {
            releaseJob?.cancel()
            val p = connection ?: PlayerConnection(context.applicationContext).also {
                it.connect(scope)
                connection = it
            }
            if (!p.awaitConnected(10_000)) {
                p.release()
                connection = null
                throw IllegalStateException("Sonique's player didn't start. Open Sonique once and try again.")
            }
            releaseJob = scope.launch {
                delay(IDLE_RELEASE_MS)
                connection?.release()
                connection = null
            }
            p
        }
}
