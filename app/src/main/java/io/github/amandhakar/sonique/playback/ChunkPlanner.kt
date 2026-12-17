package io.github.amandhakar.sonique.playback

/** Works out the HTTP Range for the next request. Pure, so it is unit tested. */
object ChunkPlanner {
    /**
     * @param position first byte wanted
     * @param endExclusive end of what the player asked for, or of the file, if known
     * @param chunkSize largest range to ask for in one request, or null for no limit
     * @return the exclusive end of this request (null = to the end of the file) and the header value
     */
    fun next(position: Long, endExclusive: Long?, chunkSize: Long?): Pair<Long?, String> {
        val chunkEnd = chunkSize?.takeIf { it > 0 }?.let { position + it }
        val end = listOfNotNull(endExclusive, chunkEnd).minOrNull()
        val header = if (end != null) "bytes=$position-${end - 1}" else "bytes=$position-"
        return end to header
    }

    /** Total size from a Content-Range header such as "bytes 0-99/1234", or null. */
    fun totalFromContentRange(header: String?): Long? =
        header?.substringAfterLast('/', "")?.trim()?.toLongOrNull()
}
