package io.github.amandhakar.sonique.agent

import io.github.amandhakar.agenttools.AgentTool
import io.github.amandhakar.agenttools.AgentToolService
import io.github.amandhakar.agenttools.ToolResult
import io.github.amandhakar.agenttools.schema
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.clips.Clip
import io.github.amandhakar.sonique.clips.ClipMath
import io.github.amandhakar.sonique.clips.PhoneSong
import io.github.amandhakar.sonique.clips.PhoneSongs
import io.github.amandhakar.sonique.clips.Ringtones
import io.github.amandhakar.sonique.clips.SoundUse
import io.github.amandhakar.sonique.playback.PlayerConnection
import io.github.amandhakar.sonique.library.Playlist
import io.github.amandhakar.sonique.source.CollectionPage
import io.github.amandhakar.sonique.source.CollectionRef
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.source.youtube.YouTubeMusicSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Sonique's tools for AI agents (Agent Tools SDK). Off until the user turns on Settings > AI agents, and each agent
 * app must be allowed once from a notification. Most tools only change what's playing, the liked list or Sonique's
 * own clips, so they don't ask on the phone. set_clip_sound changes the phone's sounds, so it asks every time.
 */
class SoniqueAgentTools : AgentToolService() {
    private val graph get() = (application as SoniqueApplication).graph

    override fun isEnabled(): Boolean = AgentPrefs(this).enabled

    override fun instructions(): String =
        "Sonique is the user's music player for YouTube Music. Song ids look like yt:dQw4w9WgXcQ. Use search_songs, " +
            "then play_song with an id from the results (or just a query to play the top result). Playing a single " +
            "song replaces the queue with that song and similar songs (like YouTube Music's Start radio); pass " +
            "mode next or end to add it to the current queue instead. Ask the user in chat before changing their liked songs " +
            "unless they asked for it. Playlists are kept on the phone; name them by id or exact name. To play an " +
            "album, use search_albums then play_album (or get_album to see its songs). Deleting a playlist is only " +
            "done in the app. To make a clip, pick a file with list_phone_songs, then make_clip with start and end " +
            "times; YouTube Music songs can't be clipped. set_clip_sound makes a clip the ringtone, notification " +
            "sound or alarm, and the user confirms it on the phone. For freely licensed songs that aren't on the phone, " +
            "use search_jamendo then download_jamendo, and make_clip with the song_id it returns."

    override fun tools(): List<AgentTool> =
        listOf(
            searchSongs, playSong, pauseResume, skip, nowPlaying, likeSong, listLiked, playLiked,
            listPlaylists, createPlaylist, addToPlaylist, removeFromPlaylist, playPlaylist, searchAlbums, getAlbum, playAlbum,
            listPhoneSongs, listClips, makeClip, setClipSound, searchJamendo, downloadJamendo,
        )

    // ------------------------------------------------------------------------------------------ Helpers

    private suspend fun player(): PlayerConnection = AgentPlayer.get(this)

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
            ?: graph.playlists.playlists.value.firstNotNullOfOrNull { p -> p.tracks.firstOrNull { it.id == id } }
            ?: AgentPlayer.current()?.state?.value?.queue?.firstOrNull { it.id == id }

    /**
     * Gets the stream for [track] ready before the player asks for it, so a song YouTube won't play is reported
     * to the agent now, instead of failing quietly after the call has returned. Returns the problem, or null.
     */
    private suspend fun prepare(track: Track): String? {
        val source = graph.sources.streaming(track.sourceId) ?: return "Sonique can't play songs from this source"
        return try {
            withContext(Dispatchers.IO) { withTimeout(PREPARE_TIMEOUT_MS) { source.resolve(track.sourceTrackId) } }
            null
        } catch (e: TimeoutCancellationException) {
            "YouTube took too long to answer"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    /**
     * Plays [tracks] from [startIndex]. If YouTube won't play that song, tries the next few. Waits until music is
     * actually playing, so the player service is running in the foreground before the call ends.
     */
    private suspend fun start(tracks: List<Track>, startIndex: Int): ToolResult {
        val p = player()
        val problems = JSONArray()
        var index = startIndex
        while (index < tracks.size && index < startIndex + MAX_TRIES) {
            val problem = prepare(tracks[index])
            if (problem == null) {
                withContext(Dispatchers.Main.immediate) { p.play(tracks, index) }
                val state = waitForPlayback(p, tracks[index].id)
                if (problems.length() > 0) state.put("skipped", problems)
                return ToolResult.json(state)
            }
            problems.put(JSONObject().put("song", trackJson(tracks[index])).put("problem", problem))
            index++
        }
        return ToolResult.error("YouTube wouldn't play these songs right now: $problems")
    }

    /**
     * Waits up to [timeoutMs] for the player to be playing [songId] (any song if null), or to report an error, then
     * describes it. Checking the song matters: the old song is still "playing" for a moment after a switch.
     */
    private suspend fun waitForPlayback(
        p: PlayerConnection,
        songId: String?,
        timeoutMs: Long = START_TIMEOUT_MS,
    ): JSONObject {
        withTimeoutOrNull(timeoutMs) {
            p.state.first { it.error != null || (it.isPlaying && (songId == null || it.current?.id == songId)) }
        }
        return stateJson(p, settleMs = 0)
    }

    private suspend fun radioFor(track: Track): List<Track> =
        withTimeoutOrNull(RADIO_TIMEOUT_MS) {
            runCatching {
                withContext(Dispatchers.IO) { graph.sources.streaming(track.sourceId)?.radio(track).orEmpty() }
            }.getOrDefault(emptyList())
        }.orEmpty().filterNot { it.id == track.id }.onEach { seen[it.id] = it }

    /** What's playing now, after giving the player a moment to settle. */
    private suspend fun stateJson(p: PlayerConnection, settleMs: Long = 600): JSONObject {
        delay(settleMs)
        val s = p.snapshot()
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
                    string(
                        "mode",
                        "now (default): play it now and replace the queue with similar songs. next: play it after " +
                            "the current song. end: add it to the end of the queue. next and end keep the queue.",
                    )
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
            val mode = args.optString("mode").trim().lowercase().ifEmpty { "now" }
            require(mode in setOf("now", "next", "end")) { "mode must be now, next or end" }
            if (mode != "now") {
                val problem = prepare(track)
                if (problem != null) {
                    return@AgentTool ToolResult.error("YouTube wouldn't play \"${track.title}\" right now: $problem")
                }
                val p = player()
                val wasEmpty = p.snapshot().queue.isEmpty()
                withContext(Dispatchers.Main.immediate) { if (mode == "next") p.playNext(track) else p.addToQueue(track) }
                val state = if (wasEmpty) waitForPlayback(p, track.id) else stateJson(p)
                return@AgentTool ToolResult.json(state.put("added", trackJson(track)).put("mode", mode))
            }
            coroutineScope {
                val radio = async { radioFor(track) }
                val problem = prepare(track)
                if (problem != null) {
                    radio.cancel()
                    ToolResult.error("YouTube wouldn't play \"${track.title}\" right now: $problem")
                } else {
                    val p = player()
                    val queue = listOf(track) + radio.await()
                    withContext(Dispatchers.Main.immediate) { p.play(queue, 0) }
                    ToolResult.json(waitForPlayback(p, track.id))
                }
            }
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
            ToolResult.json(if (action == "pause") stateJson(p) else waitForPlayback(p, null))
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
            val before = p.snapshot().current?.id
            withContext(Dispatchers.Main.immediate) {
                when (args.optString("direction").trim().lowercase().ifEmpty { "next" }) {
                    "next" -> p.next()
                    "previous", "back", "prev" -> p.previous()
                    else -> throw IllegalArgumentException("direction must be next or previous")
                }
            }
            withTimeoutOrNull(START_TIMEOUT_MS) {
                // "previous" can restart the same song, so only "next" waits for a different one.
                val forward = args.optString("direction").trim().lowercase().ifEmpty { "next" } == "next"
                p.state.first { it.error != null || (it.isPlaying && (!forward || it.current?.id != before)) }
            }
            ToolResult.json(stateJson(p, settleMs = 0))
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
                    player().snapshot().current ?: throw IllegalArgumentException("Nothing is playing")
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
            start(tracks, 0)
        }

    // ------------------------------------------------------------------------------------------ Playlists and albums

    private val playlists get() = graph.playlists

    /** The playlist an agent named, by id or exact name. */
    private fun playlist(args: JSONObject): Playlist {
        val key = args.optString("playlist").trim()
        require(key.isNotEmpty()) { "Give playlist (its id or name)" }
        return playlists.get(key) ?: playlists.byName(key)
            ?: throw IllegalArgumentException(
                "No playlist \"$key\". Playlists: " +
                    playlists.playlists.value.joinToString { "${it.name} (${it.id})" }.ifEmpty { "none yet" },
            )
    }

    /** The songs for [ids] (a JSON array or comma-separated string). Every id must be one the agent has seen. */
    private fun songs(args: JSONObject, key: String = "ids"): List<Track> {
        val raw = args.opt(key)
        val ids =
            when (raw) {
                is JSONArray -> (0 until raw.length()).map { raw.optString(it).trim() }
                is String -> raw.split(',').map { it.trim() }
                else -> emptyList()
            }.filter { it.isNotEmpty() }
        val unknown = ids.filter { known(it) == null }
        require(unknown.isEmpty()) {
            "Unknown song ids: ${unknown.joinToString()}. Use search_songs, list_liked_songs or get_album first."
        }
        return ids.mapNotNull { known(it) }.distinctBy { it.id }
    }

    private fun playlistJson(p: Playlist, withSongs: Boolean): JSONObject =
        JSONObject()
            .put("id", p.id)
            .put("name", p.name)
            .put("songCount", p.tracks.size)
            .apply { if (withSongs) put("songs", tracksJson(p.tracks)) }

    private fun albumJson(ref: CollectionRef): JSONObject =
        JSONObject().put("id", ref.id).put("title", ref.title).apply { ref.subtitle?.let { put("by", it) } }

    private suspend fun album(args: JSONObject): CollectionPage {
        val id = args.optString("id").trim()
        val query = args.optString("query").trim()
        val ref =
            when {
                id.isNotEmpty() -> albumsSeen[id] ?: CollectionRef(YouTubeMusicSource.ID, CollectionRef.Kind.ALBUM, id, "")
                query.isNotEmpty() ->
                    withContext(Dispatchers.IO) { graph.youtube.searchAlbums(query) }.firstOrNull()
                        ?: throw IllegalArgumentException("No album found for \"$query\"")
                else -> throw IllegalArgumentException("Give id or query")
            }
        val page = withContext(Dispatchers.IO) { graph.youtube.open(ref) }
        page.tracks.forEach { seen[it.id] = it }
        return page
    }

    private val listPlaylists =
        AgentTool(
            name = "list_playlists",
            title = "List playlists",
            description = "The user's playlists in Sonique, newest first. Give playlist to also get its songs.",
            inputSchema = schema { string("playlist", "A playlist's id or name, to list its songs") },
        ) { args ->
            if (args.optString("playlist").isNotBlank()) {
                ToolResult.json(playlistJson(playlist(args), withSongs = true))
            } else {
                val all = playlists.playlists.value
                ToolResult.json(JSONObject().put("playlists", JSONArray().apply { all.forEach { put(playlistJson(it, false)) } }))
            }
        }

    private val createPlaylist =
        AgentTool(
            name = "create_playlist",
            title = "Create a playlist",
            description = "Makes a new playlist, optionally with songs (ids from search_songs, list_liked_songs or get_album).",
            readOnly = false,
            inputSchema =
                schema {
                    string("name", "The playlist's name", required = true)
                    string("ids", "Song ids to put in it, comma-separated, in order")
                },
        ) { args ->
            val name = args.optString("name").trim()
            require(name.isNotEmpty()) { "name is empty" }
            require(playlists.byName(name) == null) { "A playlist named \"$name\" already exists. Use add_to_playlist." }
            val p = playlists.create(name, songs(args))
            ToolResult.json(playlistJson(p, withSongs = true))
        }

    private val addToPlaylist =
        AgentTool(
            name = "add_to_playlist",
            title = "Add songs to a playlist",
            description = "Adds songs to the end of a playlist. Songs already in it are skipped.",
            readOnly = false,
            inputSchema =
                schema {
                    string("playlist", "The playlist's id or name", required = true)
                    string("ids", "Song ids, comma-separated", required = true)
                },
        ) { args ->
            val p = playlist(args)
            val tracks = songs(args)
            require(tracks.isNotEmpty()) { "Give ids" }
            val added = playlists.add(p.id, tracks)
            ToolResult.json(playlistJson(playlists.get(p.id) ?: p, withSongs = false).put("added", added))
        }

    private val removeFromPlaylist =
        AgentTool(
            name = "remove_from_playlist",
            title = "Remove songs from a playlist",
            description = "Takes songs out of a playlist. The songs stay liked if they were.",
            readOnly = false,
            inputSchema =
                schema {
                    string("playlist", "The playlist's id or name", required = true)
                    string("ids", "Song ids to remove, comma-separated", required = true)
                },
        ) { args ->
            val p = playlist(args)
            val raw = args.optString("ids")
            val ids = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            require(ids.isNotEmpty()) { "Give ids" }
            val removed = playlists.remove(p.id, ids)
            ToolResult.json(playlistJson(playlists.get(p.id) ?: p, withSongs = false).put("removed", removed))
        }

    private val playPlaylist =
        AgentTool(
            name = "play_playlist",
            title = "Play a playlist",
            description = "Plays one of the user's playlists from the start, or shuffled. Replaces the queue.",
            readOnly = false,
            inputSchema =
                schema {
                    string("playlist", "The playlist's id or name", required = true)
                    boolean("shuffle", "Shuffle it (default false)")
                },
        ) { args ->
            val p = playlist(args)
            require(p.tracks.isNotEmpty()) { "\"${p.name}\" has no songs yet" }
            start(if (args.optBoolean("shuffle", false)) p.tracks.shuffled() else p.tracks, 0)
        }

    private val searchAlbums =
        AgentTool(
            name = "search_albums",
            title = "Search albums",
            description = "Searches YouTube Music for albums, like \"Ruby JENNIE\". Returns id, title and artist.",
            inputSchema =
                schema {
                    string("query", "Album, artist or both", required = true)
                    integer("limit", "Most albums to return (default 5)", min = 1, max = 20)
                },
        ) { args ->
            val query = args.optString("query").trim()
            require(query.isNotEmpty()) { "query is empty" }
            val found = withContext(Dispatchers.IO) { graph.youtube.searchAlbums(query) }.take(args.optInt("limit", 5).coerceIn(1, 20))
            found.forEach { albumsSeen[it.id] = it }
            ToolResult.json(JSONObject().put("albums", JSONArray().apply { found.forEach { put(albumJson(it)) } }))
        }

    private val getAlbum =
        AgentTool(
            name = "get_album",
            title = "Album songs",
            description = "Lists an album's songs (with ids for add_to_playlist). Give an id from search_albums, or a query.",
            inputSchema =
                schema {
                    string("id", "Album id from search_albums")
                    string("query", "Search and use the top album, if no id")
                },
        ) { args ->
            val page = album(args)
            ToolResult.json(albumJson(page.ref).put("songs", tracksJson(page.tracks)))
        }

    private val playAlbum =
        AgentTool(
            name = "play_album",
            title = "Play an album",
            description = "Plays an album from the first song, or shuffled. Replaces the queue. Give an id from search_albums, or a query.",
            readOnly = false,
            inputSchema =
                schema {
                    string("id", "Album id from search_albums")
                    string("query", "Search and play the top album, if no id")
                    boolean("shuffle", "Shuffle it (default false)")
                },
        ) { args ->
            val page = album(args)
            require(page.tracks.isNotEmpty()) { "\"${page.ref.title}\" has no playable songs" }
            val result = start(if (args.optBoolean("shuffle", false)) page.tracks.shuffled() else page.tracks, 0)
            result
        }

    // ------------------------------------------------------------------------------------------ Clips

    private fun clipJson(c: Clip): JSONObject =
        JSONObject()
            .put("id", c.id)
            .put("name", c.name)
            .put("seconds", c.lengthMs / 1000.0)
            .put("fadeIn", c.fadeIn)
            .put("fadeOut", c.fadeOut)
            .put(
                "setAs",
                JSONArray().apply {
                    SoundUse.entries.filter { Ringtones.isCurrent(this@SoniqueAgentTools, c, it) }.forEach { put(it.name.lowercase()) }
                },
            )

    private suspend fun phoneSongs(): List<PhoneSong> {
        require(PhoneSongs.allowed(this)) {
            "Sonique can't see the songs on the phone yet. Ask the user to open Sonique > Library > New clip and allow audio access."
        }
        return PhoneSongs.list(this)
    }

    private fun clip(args: JSONObject): Clip {
        val id = args.optString("id").trim()
        return graph.clips.get(id) ?: throw IllegalArgumentException("No clip with id \"$id\". Use list_clips.")
    }

    private fun use(args: JSONObject): SoundUse {
        val key = args.optString("use").trim().lowercase().ifEmpty { "ringtone" }
        return SoundUse.entries.firstOrNull { it.name.lowercase() == key }
            ?: throw IllegalArgumentException("use must be ringtone, notification or alarm")
    }

    private val listPhoneSongs =
        AgentTool(
            name = "list_phone_songs",
            title = "Songs on this phone",
            description = "Audio files on the phone that can be cut into clips, newest first. These are not YouTube Music songs.",
            inputSchema =
                schema {
                    string("query", "Only titles or artists containing this")
                    integer("limit", "Most songs to return (default 30)", min = 1, max = 200)
                    integer("offset", "Skip this many, for the next page", min = 0)
                },
        ) { args ->
            val query = args.optString("query").trim()
            val all = phoneSongs().filter { query.isEmpty() || it.title.contains(query, true) || it.artist.contains(query, true) }
            val page = all.drop(args.optInt("offset", 0).coerceAtLeast(0)).take(args.optInt("limit", 30).coerceIn(1, 200))
            val songs =
                JSONArray().apply {
                    page.forEach {
                        put(
                            JSONObject().put("id", it.id.toString()).put("title", it.title).put("artist", it.artist)
                                .put("seconds", it.durationMs / 1000),
                        )
                    }
                }
            ToolResult.json(JSONObject().put("total", all.size).put("songs", songs))
        }

    private val listClips =
        AgentTool(
            name = "list_clips",
            title = "List clips",
            description = "The clips saved in Sonique, newest first, and what each is set as.",
        ) { _ -> ToolResult.json(JSONObject().put("clips", JSONArray().apply { graph.clips.clips.value.forEach { put(clipJson(it)) } })) }

    private val makeClip =
        AgentTool(
            name = "make_clip",
            title = "Make a clip",
            description = "Cuts a part of a song on the phone and saves it as a clip in Sonique. Does not change any phone sound.",
            readOnly = false,
            inputSchema =
                schema {
                    string("song_id", "Id from list_phone_songs", required = true)
                    string("start", "Where the clip starts, in seconds or m:ss, like 42.5 or 1:12", required = true)
                    string("end", "Where it ends, in the same form; at least 3 seconds after start", required = true)
                    boolean("fade_in", "Fade in over 2 seconds (default true)")
                    boolean("fade_out", "Fade out over 2 seconds (default true)")
                    string("name", "The clip's name (default: the song's title and \"(clip)\")")
                },
        ) { args ->
            val songId = args.optString("song_id").trim()
            val song =
                phoneSongs().firstOrNull { it.id.toString() == songId }
                    ?: throw IllegalArgumentException("No song with id \"$songId\". Use list_phone_songs.")
            val start = ClipMath.parseTime(args.optString("start")) ?: throw IllegalArgumentException("start isn't a time")
            val end = ClipMath.parseTime(args.optString("end")) ?: throw IllegalArgumentException("end isn't a time")
            require(start < song.durationMs) { "start is past the end of the song" }
            val clip =
                graph.clipMaker.make(
                    song.uri,
                    args.optString("name").trim().ifEmpty { "${song.title} (clip)" },
                    start,
                    minOf(end, song.durationMs),
                    args.optBoolean("fade_in", true),
                    args.optBoolean("fade_out", true),
                )
            ToolResult.json(clipJson(clip))
        }

    private val setClipSound =
        AgentTool(
            name = "set_clip_sound",
            title = "Set clip as sound",
            description = "Makes a saved clip the phone's ringtone, notification sound or alarm. The user confirms it on the phone.",
            readOnly = false,
            confirm = { args -> "Set \"${clip(args).name}\" as your ${use(args).label}?" },
            inputSchema =
                schema {
                    string("id", "Clip id from list_clips or make_clip", required = true)
                    string("use", "ringtone (default), notification or alarm")
                },
        ) { args ->
            val clip = clip(args)
            val use = use(args)
            require(Ringtones.supported) { "Setting sounds needs Android 10 or newer" }
            require(Ringtones.allowed(this)) {
                "Sonique isn't allowed to change system settings yet. Ask the user to open the clip in Sonique > Library " +
                    "and tap Set once; Android then shows the switch."
            }
            Ringtones.set(this, graph.clips, clip, use)
            ToolResult.json(clipJson(clip(args)))
        }

    private val searchJamendo =
        AgentTool(
            name = "search_jamendo",
            title = "Search Jamendo",
            description = "Searches Jamendo for Creative Commons songs. can_clip says whether the artist and licence allow " +
                "downloading and cutting it, and why_not says why when they don't. A song with a song_id is already on " +
                "the phone, so use it in make_clip; otherwise download_jamendo first. Credit the artist and Jamendo " +
                "when naming a song.",
            inputSchema =
                schema {
                    string("query", "What to search for; empty gives this month's popular songs")
                    integer("limit", "Most songs to return (default 10)", min = 1, max = 50)
                },
        ) { args ->
            val tracks = graph.jamendo.search(args.optString("query"), args.optInt("limit", 10).coerceIn(1, 50))
            val songs =
                JSONArray().apply {
                    tracks.forEach {
                        val song =
                            JSONObject().put("id", it.id).put("title", it.title).put("artist", it.artist)
                                .put("seconds", it.durationMs / 1000).put("licence", it.licence).put("can_clip", it.canClip)
                                .put("page", it.pageUrl)
                        it.whyNot?.let { why -> song.put("why_not", why) }
                        if (it.canClip) graph.jamendo.saved(it)?.let { file -> song.put("song_id", file.id.toString()) }
                        put(song)
                    }
                }
            ToolResult.json(JSONObject().put("songs", songs).put("count", tracks.size))
        }

    private val downloadJamendo =
        AgentTool(
            name = "download_jamendo",
            title = "Download from Jamendo",
            description = "Saves a Jamendo song (id from search_jamendo) to Music/Sonique on the phone and returns its " +
                "song_id for make_clip. A song already there isn't downloaded again.",
            readOnly = false,
            inputSchema = schema { string("id", "Jamendo song id from search_jamendo", required = true) },
        ) { args ->
            val id = args.optString("id").trim()
            val track = graph.jamendo.track(id) ?: throw IllegalArgumentException("No Jamendo song with id \"$id\"")
            val song = graph.jamendo.download(track)
            ToolResult.json(
                JSONObject().put("song_id", song.id.toString()).put("title", song.title).put("artist", song.artist)
                    .put("seconds", song.durationMs / 1000).put("licence", track.licence),
            )
        }

    private companion object {
        const val PREPARE_TIMEOUT_MS = 60_000L
        const val START_TIMEOUT_MS = 20_000L
        const val RADIO_TIMEOUT_MS = 15_000L
        const val MAX_TRIES = 3

        /** Songs agents have seen in search results, so play_song and like_song can take their ids. */
        val seen = ConcurrentHashMap<String, Track>()

        /** Albums agents have seen in search_albums, so get_album and play_album keep their titles. */
        val albumsSeen = ConcurrentHashMap<String, CollectionRef>()
    }
}
