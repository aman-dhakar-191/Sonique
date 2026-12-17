package io.github.amandhakar.sonique.source

/** YouTube Music thumbnails carry their size in the URL ("=w60-h60-..."); ask for a bigger one. */
object Artwork {
    private val sizeSuffix = Regex("=w\\d+-h\\d+")

    fun large(url: String?, size: Int = 544): String? =
        url?.let { if (sizeSuffix.containsMatchIn(it)) sizeSuffix.replace(it, "=w$size-h$size") else it }
}

fun formatDuration(ms: Long?): String {
    if (ms == null || ms < 0) return "--:--"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
