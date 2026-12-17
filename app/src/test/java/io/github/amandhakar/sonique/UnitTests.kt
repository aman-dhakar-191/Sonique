package io.github.amandhakar.sonique

import io.github.amandhakar.sonique.playback.ChunkPlanner
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.source.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackTest {
    @Test fun idRoundTrips() {
        val id = Track.id("yt", "abc:def")
        assertEquals("yt:abc:def", id)
        assertEquals("yt", Track.sourceIdOf(id))
        assertEquals("abc:def", Track.sourceTrackIdOf(id))
    }
}

class ArtworkTest {
    @Test fun upscalesGoogleThumbnails() {
        assertEquals(
            "https://lh3.googleusercontent.com/x=w544-h544-l90-rj",
            Artwork.large("https://lh3.googleusercontent.com/x=w60-h60-l90-rj"),
        )
    }

    @Test fun leavesOtherUrlsAlone() {
        assertEquals("https://i.ytimg.com/vi/a/hq.jpg", Artwork.large("https://i.ytimg.com/vi/a/hq.jpg"))
        assertNull(Artwork.large(null))
    }

    @Test fun formatsDurations() {
        assertEquals("--:--", formatDuration(null))
        assertEquals("0:05", formatDuration(5_000))
        assertEquals("3:07", formatDuration(187_000))
        assertEquals("1:01:01", formatDuration(3_661_000))
    }
}

class ChunkPlannerTest {
    @Test fun firstChunkIsBounded() {
        val (end, header) = ChunkPlanner.next(position = 0, endExclusive = null, chunkSize = 100)
        assertEquals(100L, end)
        assertEquals("bytes=0-99", header)
    }

    @Test fun lastChunkStopsAtTheEnd() {
        val (end, header) = ChunkPlanner.next(position = 250, endExclusive = 300, chunkSize = 100)
        assertEquals(300L, end)
        assertEquals("bytes=250-299", header)
    }

    @Test fun readsTotalFromContentRange() {
        assertEquals(1234L, ChunkPlanner.totalFromContentRange("bytes 0-99/1234"))
        assertNull(ChunkPlanner.totalFromContentRange("bytes 0-99/*"))
        assertNull(ChunkPlanner.totalFromContentRange(null))
    }
}
