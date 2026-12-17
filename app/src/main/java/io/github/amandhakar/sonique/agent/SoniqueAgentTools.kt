package io.github.amandhakar.sonique.agent

import io.github.amandhakar.agenttools.AgentTool
import io.github.amandhakar.agenttools.AgentToolService
import io.github.amandhakar.agenttools.ToolResult
import io.github.amandhakar.agenttools.schema
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.playback.PlayerConnection
import io.github.amandhakar.sonique.source.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Sonique's tools for AI agents (Agent Tools SDK). Off until the user turns on Settings > AI agents, and each agent
 * app must be allowed once from a notification. Nothing here can't be undone: the worst a tool does is change what's
 * playing or the liked list, so no tool asks on the phone.
 */
class SoniqueAgentTools : AgentToolService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val graph get() = (application as SoniqueApplication).graph
    private var connection: PlayerConnection? = null

    override fun isEnabled(): Boolean = AgentPrefs(this).enabled

    override fun instructions(): String =
        "Sonique is the user's music player for YouTube Music. Song ids look like yt:dQw4w9WgXcQ. Use search_songs, " +
            "then play_song with an id from the results (or just a query to play the top result). Playing a single " +
            "song fills the queue with similar songs. Ask the user in chat before changing their liked songs " +
            "unless they asked for it."

    override fun tools(): List<AgentTool> =
        listOf(searchSongs, playSong, pauseResume, skip, nowPlaying, likeSong, listLiked, playLiked)

    override fun onDestroy() {
        connection?.release()
        connection = null
        scope.cancel()
        super.onDestroy()
    }

    // ------------------------------------------------------------------------------------------ Helpers

    /** The player, connected. Runs on the main thread. */
    private suspend fun player(): PlayerConnection =
        withContext(Dispatchers.Main.immediate) {
            val p = connection ?: PlayerConnection(this@SoniqueAgentTools).also {
                it.connect(scope)
                connection = it
            }
            check(p.awaitConnected()) { "Sonique's player didn't start. Open Sonique once and try again." }
            p
        }

    private fun trackJson(t: Track): JSONObject =
        JSONObject()
            .put("id", t.id)
            .put("title", t.title)
            .put("artist", t.artist)
            .apply {
                t.album?.let { put("album", it) }
                t.durationMs?.let { put("seconds", it / 1000) }
                if (graph.library.isLiked(t.id)) put("liked", true)
            }

    private fun tracksJson(list: List<Track>) = JSONArray().apply { list.forEach { put(trackJson(it)) } }

    private suspend fun search(query: String): List<Track> {
        val results = withContext(Dispatchers.IO) { graph.youtube.search(query) }
        if (seen.size > 500) seen.clear()
        results.forEach { seen[it.id] = it }
        return results
    }

    /** A song the agent named by id: from earlier search results, the liked list or what's in the queue. */
    private fun known(id: String): Track? =
        seen[id] ?: graph.library.liked.value.firstOrNull { it.id == id }
            ?: connection?.state?.value?.queue?.firstOrNull { it.id == id }

    private suspend fun playWithRadio(p: PlayerConnection, track: Track) {
        withContext(Dispatchers.Main.immediate) { p.play(listOf(track), 0) }
        scope.launch {
            val radio =
                runCatching {
                    withContext(Dispatchers.IO) { graph.sources.streaming(track.sourceId)?.radio(track).orEmpty() }
                }.getOrDefault(emptyList())
            p.appendIfCurrent(track.id, radio)
        }
    }

    /** What's playing now, after giving the player a moment to settle. */
    private suspend fun stateJson(p: PlayerConnection, settleMs: Long = 600): JSONObject {
        delay(settleMs)
        val s = p.state.value
        return JSONObject().apply {
            put("playing", s.isPlaying)
            s.current?.let { put("song", trackJson(it)) } ?: put("song", JSONObject.NULL)
            if (s.current != null) {
                put("positionSeconds", s.positionMs / 1000)
                s.durationMs?.let { put("durationSeconds", it / 1000) }
            }
            s.error?.let { put("error", it) }
            val upNext = s.queue.drop(s.currentIndex + 1).take(5)
            if (upNext.isNotEmpty()) put("upNext", tracksJson(upNext))
            put("queueLength", s.queue.size)
        }
    }

    // ------------------------------------------------------------------------------------------ Tools

    private val searchSongs =
        AgentTool(
            name = "search_songs",
            title = "Search songs",
            description = "Searches YouTube Music for songs. Returns id, title, artist, album and length for each.",
            inputSchema =
                schema {
                    string("query", "What to search for, like a song, artist or \"lofi beats\"", required = true)
                    integer("limit", "Most songs to return (default 10)", min = 1, max = 30)
                },
        ) { args ->
            val query = args.optString("query").trim()
            require(query.isNotEmpty()) { "query is empty" }
            val limit = args.optInt("limit", 10).coerceIn(1, 30)
            val results = search(query).take(limit)
            ToolResult.json(JSONObject().put("songs", tracksJson(results)).put("count", results.size))
        }

    private val playSong =
        AgentTool(
            name = "play_song",
            title = "Play a song",
            description = "Plays a song now and fills the queue with similar songs. Give an id from search_songs or " +
                "list_liked_songs, or a query to play the top search result.",
            readOnly = false,
            inputSchema =
                schema {
                    string("id", "Song id, like yt:dQw4w9WgXcQ")
                    string("query", "Search and play the top result, if no id")
                },
        ) { args ->
            val id = args.optString("id").trim()
            val query = args.optString("query").trim()
            val track =
                when {
                    id.isNotEmpty() ->
                        known(id) ?: throw IllegalArgumentException("Unknown song id $id. Use search_songs first.")
                    query.isNotEmpty() ->
                        search(query).firstOrNull() ?: throw IllegalArgumentException("Nothing found for \"$query\"")
                    else -> throw IllegalArgumentException("Give id or query")
                }
            val p = player()
            playWithRadio(p, track)
            ToolResult.json(stateJson(p, settleMs = 1500).put("started", trackJson(track)))
        }

    private val pauseResume =
        AgentTool(
            name = "pause_resume",
            title = "Pause or resume",
            description = "Pauses or resumes playback.",
            readOnly = false,
            inputSchema = schema { string("action", "pause, resume or toggle (default toggle)") },
        ) { args ->
            val p = player()
            val action = args.optString("action").trim().lowercase().ifEmpty { "toggle" }
            withContext(Dispatchers.Main.immediate) {
                when (action) {
                    "pause" -> p.pause()
                    "resume", "play" -> p.resume()
                    "toggle" -> p.togglePlay()
                    else -> throw IllegalArgumentException("action must be pause, resume or toggle")
                }
            }
            ToolResult.json(stateJson(p))
        }

    private val skip =
        AgentTool(
            name = "skip",
            title = "Next or previous song",
            description = "Skips to the next song, or goes back to the previous one.",
            readOnly = false,
            inputSchema = schema { string("direction", "next or previous (default next)") },
        ) { args ->
            val p = player()
            withContext(Dispatchers.Main.immediate) {
                when (args.optString("direction").trim().lowercase().ifEmpty { "next" }) {
                    "next" -> p.next()
                    "previous", "back", "prev" -> p.previous()
                    else -> throw IllegalArgumentException("direction must be next or previous")
                }
            }
            ToolResult.json(stateJson(p))
        }

    private val nowPlaying =
        AgentTool(
            name = "now_playing",
            title = "Now playing",
            description = "What's playing: the song, whether it's playing or paused, position, and the next few songs.",
        ) { _ -> ToolResult.json(stateJson(player(), settleMs = 0)) }

    private val likeSong =
        AgentTool(
            name = "like_song",
            title = "Like a song",
            description = "Adds a song to liked songs, or takes it off. Without an id it's the song playing now.",
            readOnly = false,
            inputSchema =
                schema {
                    string("id", "Song id (default: the song playing now)")
                    boolean("like", "true to like (default), false to unlike")
                },
        ) { args ->
            val id = args.optString("id").trim()
            val track =
                if (id.isEmpty()) {
                    player().state.value.current ?: throw IllegalArgumentException("Nothing is playing")
                } else {
                    known(id) ?: throw IllegalArgumentException("Unknown song id $id. Use search_songs first.")
                }
            val like = args.optBoolean("like", true)
            graph.library.setLiked(track, like)
            ToolResult.json(JSONObject().put("song", trackJson(track)).put("liked", like))
        }

    private val listLiked =
        AgentTool(
            name = "list_liked_songs",
            title = "List liked songs",
            description = "The user's liked songs, newest first.",
            inputSchema =
                schema {
                    integer("limit", "Most songs to return (default 30)", min = 1, max = 200)
                    integer("offset", "Skip this many, for the next page", min = 0)
                },
        ) { args ->
            val all = graph.library.liked.value
            val offset = args.optInt("offset", 0).coerceAtLeast(0)
            val page = all.drop(offset).take(args.optInt("limit", 30).coerceIn(1, 200))
            ToolResult.json(JSONObject().put("total", all.size).put("songs", tracksJson(page)))
        }

    private val playLiked =
        AgentTool(
            name = "play_liked_songs",
            title = "Play liked songs",
            description = "Plays the liked songs, newest first or shuffled.",
            readOnly = false,
            inputSchema = schema { boolean("shuffle", "Shuffle them (default false)") },
        ) { args ->
            val liked = graph.library.liked.value
            require(liked.isNotEmpty()) { "There are no liked songs yet" }
            val tracks = if (args.optBoolean("shuffle", false)) liked.shuffled() else liked
            val p = player()
            withContext(Dispatchers.Main.immediate) { p.play(tracks, 0) }
            ToolResult.json(stateJson(p, settleMs = 1500))
        }

    private companion object {
        /** Songs agents have seen in search results, so play_song and like_song can take their ids. */
        val seen = ConcurrentHashMap<String, Track>()
    }
}
