package io.github.amandhakar.sonique.clips

/** The numbers behind the clip editor, kept free of Android so they can be tested. All times are in milliseconds. */
object ClipMath {
    const val FADE_MS = 2_000L
    const val MIN_MS = 3_000L
    const val NUDGE_MS = 100L
    private const val DEFAULT_MS = 30_000L

    /** 30 seconds starting a little way into the song, or the whole song if it is shorter than that. */
    fun initialSelection(durationMs: Long): Pair<Long, Long> {
        val length = minOf(DEFAULT_MS, durationMs)
        val start = minOf(durationMs * 3 / 10, durationMs - length)
        return start to start + length
    }

    fun clampStart(newStart: Long, endMs: Long): Long = newStart.coerceIn(0, maxOf(0, endMs - MIN_MS))

    fun clampEnd(newEnd: Long, startMs: Long, durationMs: Long): Long =
        newEnd.coerceIn(minOf(startMs + MIN_MS, durationMs), durationMs)

    /** The same length, starting as close to [newStart] as the song allows. */
    fun move(startMs: Long, endMs: Long, newStart: Long, durationMs: Long): Pair<Long, Long> {
        val length = endMs - startMs
        val start = newStart.coerceIn(0, maxOf(0, durationMs - length))
        return start to start + length
    }

    /** The part of the song the large waveform shows: the selection with room on both sides. */
    fun viewWindow(startMs: Long, endMs: Long, durationMs: Long): Pair<Long, Long> {
        val length = minOf(maxOf((endMs - startMs) * 2, DEFAULT_MS), durationMs)
        val from = ((startMs + endMs - length) / 2).coerceIn(0, durationMs - length)
        return from to from + length
    }

    /** Volume (0 to 1) at [positionMs] inside a clip. A fade never takes more than half the clip. */
    fun fadeGain(positionMs: Long, lengthMs: Long, fadeInMs: Long, fadeOutMs: Long): Float {
        val fadeIn = minOf(fadeInMs, lengthMs / 2)
        val fadeOut = minOf(fadeOutMs, lengthMs / 2)
        var gain = 1f
        if (fadeIn > 0 && positionMs < fadeIn) gain = positionMs.toFloat() / fadeIn
        val left = lengthMs - positionMs
        if (fadeOut > 0 && left < fadeOut) gain = minOf(gain, left.toFloat() / fadeOut)
        return gain.coerceIn(0f, 1f)
    }

    /** "0:42.0" */
    fun timeLabel(ms: Long): String {
        val tenths = (ms + 50) / 100
        val seconds = tenths / 10
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}.${tenths % 10}"
    }

    /** Reads "42", "42.5" or "1:12.5" as milliseconds; null if it isn't a time. */
    fun parseTime(text: String): Long? {
        val match = Regex("""(?:(\d{1,3}):)?(\d{1,5}(?:\.\d+)?)""").matchEntire(text.trim()) ?: return null
        val minutes = match.groupValues[1].ifEmpty { "0" }.toLong()
        val seconds = match.groupValues[2].toDouble()
        return minutes * 60_000 + Math.round(seconds * 1000)
    }

    private fun plain(text: String) =
        text.lowercase().replace(Regex("""\([^)]*\)|\[[^\]]*]"""), " ").replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ").trim()

    /** Whether a file on the phone is the song [title] by [artist]: same title, and one artist name inside the other. */
    fun sameSong(title: String, artist: String, fileTitle: String, fileArtist: String): Boolean {
        val wanted = plain(title)
        val first = plain(artist.split(",", "&").first())
        val other = plain(fileArtist.split(",", "&").first())
        return wanted.isNotEmpty() && wanted == plain(fileTitle) && first.isNotEmpty() && other.isNotEmpty() &&
            " $first " in " ${plain(fileArtist)} " && " $other " in " ${plain(artist)} "
    }

    /** A name that is safe to use for a file. */
    fun cleanName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(60).trim()
}
