package io.github.amandhakar.sonique

import io.github.amandhakar.sonique.clips.ClipMath
import io.github.amandhakar.sonique.clips.JamendoLicence
import io.github.amandhakar.sonique.clips.JamendoText
import io.github.amandhakar.sonique.playback.ChunkPlanner
import io.github.amandhakar.sonique.playback.SkipPolicy
import io.github.amandhakar.sonique.source.Artwork
import io.github.amandhakar.sonique.source.Track
import io.github.amandhakar.sonique.source.formatDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

class SkipPolicyTest {
    @Test fun brokenSongIsSkipped() {
        assertTrue(SkipPolicy.shouldSkip(noConnection = false, skipsInARow = 0, hasNext = true))
    }

    @Test fun offlineStaysOnTheChosenSong() {
        assertFalse(SkipPolicy.shouldSkip(noConnection = true, skipsInARow = 0, hasNext = true))
    }

    @Test fun skippingStopsAfterAFewInARow() {
        assertFalse(SkipPolicy.shouldSkip(noConnection = false, skipsInARow = SkipPolicy.MAX_SKIPS, hasNext = true))
    }

    @Test fun findsAConnectionErrorAmongTheCauses() {
        val wrapped = java.io.IOException("Couldn't load", RuntimeException(java.net.UnknownHostException("music.youtube.com")))
        assertTrue(SkipPolicy.isConnectionError(wrapped))
        assertFalse(SkipPolicy.isConnectionError(java.io.IOException("This track is unavailable.")))
    }
}

class ClipMathTest {
    @Test fun startsThirtySecondsAWayIn() {
        assertEquals(60_000L to 90_000L, ClipMath.initialSelection(200_000))
        assertEquals(5_000L to 35_000L, ClipMath.initialSelection(35_000))
        assertEquals(0L to 10_000L, ClipMath.initialSelection(10_000))
    }

    @Test fun handlesKeepThreeSecondsApart() {
        assertEquals(7_000L, ClipMath.clampStart(9_000, 10_000))
        assertEquals(0L, ClipMath.clampStart(-500, 10_000))
        assertEquals(13_000L, ClipMath.clampEnd(1_000, 10_000, 60_000))
        assertEquals(60_000L, ClipMath.clampEnd(99_000, 10_000, 60_000))
    }

    @Test fun movingKeepsTheLength() {
        assertEquals(30_000L to 60_000L, ClipMath.move(0, 30_000, 45_000, 60_000))
        assertEquals(0L to 30_000L, ClipMath.move(10_000, 40_000, -5_000, 60_000))
    }

    @Test fun viewStaysInsideTheSong() {
        assertEquals(0L to 60_000L, ClipMath.viewWindow(0, 30_000, 200_000))
        assertEquals(140_000L to 200_000L, ClipMath.viewWindow(170_000, 200_000, 200_000))
        assertEquals(0L to 20_000L, ClipMath.viewWindow(2_000, 8_000, 20_000))
    }

    @Test fun fadesBothEnds() {
        assertEquals(0f, ClipMath.fadeGain(0, 30_000, 2_000, 2_000), 0.001f)
        assertEquals(0.5f, ClipMath.fadeGain(1_000, 30_000, 2_000, 2_000), 0.001f)
        assertEquals(1f, ClipMath.fadeGain(15_000, 30_000, 2_000, 2_000), 0.001f)
        assertEquals(0.5f, ClipMath.fadeGain(29_000, 30_000, 2_000, 2_000), 0.001f)
        assertEquals(1f, ClipMath.fadeGain(0, 30_000, 0, 2_000), 0.001f)
        // A short clip gives each fade half of itself.
        assertEquals(1f, ClipMath.fadeGain(1_500, 3_000, 2_000, 2_000), 0.001f)
    }

    @Test fun timesReadBothWays() {
        assertEquals("0:42.0", ClipMath.timeLabel(42_000))
        assertEquals("1:12.3", ClipMath.timeLabel(72_345))
        assertEquals(42_500L, ClipMath.parseTime("42.5"))
        assertEquals(72_000L, ClipMath.parseTime("1:12"))
        assertNull(ClipMath.parseTime("soon"))
        assertNull(ClipMath.parseTime("-4"))
    }

    @Test fun namesAreSafeForFiles() {
        assertEquals("AC DC live (clip)", ClipMath.cleanName("AC/DC: live (clip)"))
    }
}

class JamendoLicenceTest {
    @Test fun readsTheLicence() {
        assertEquals("CC BY-NC-SA", JamendoLicence.label("http://creativecommons.org/licenses/by-nc-sa/3.0/"))
        assertTrue(JamendoLicence.allowsEdits("http://creativecommons.org/licenses/by-nc-sa/3.0/"))
        assertFalse(JamendoLicence.allowsEdits("http://creativecommons.org/licenses/by-nc-nd/3.0/"))
        assertFalse(JamendoLicence.allowsEdits("https://creativecommons.org/licenses/by-nd/4.0/"))
        assertTrue(JamendoLicence.allowsEdits("https://creativecommons.org/publicdomain/zero/1.0/"))
        assertFalse(JamendoLicence.allowsEdits(""))
    }
}

class JamendoTextTest {
    @Test fun unescapesNames() {
        assertEquals("Bessonn&sa", JamendoText.unescape("Bessonn&amp;sa"))
        assertEquals("Don't \"Stop\"", JamendoText.unescape("Don&#39;t &quot;Stop&#x22;"))
        assertEquals("A & B &nope; &#99999999;", JamendoText.unescape("A & B &nope; &#99999999;"))
    }
}

class SameSongTest {
    @Test fun matchesTitleAndArtist() {
        assertTrue(ClipMath.sameSong("Kesariya (From \"Brahmastra\")", "Arijit Singh, Pritam", "Kesariya", "Arijit Singh"))
        assertTrue(ClipMath.sameSong("Like JENNIE", "JENNIE", "like jennie", "Jennie"))
        assertFalse(ClipMath.sameSong("Kesariya", "Arijit Singh", "Kesariya", "Unknown artist"))
        assertFalse(ClipMath.sameSong("Ruby", "JENNIE", "Ruby", "Kaiser Chiefs"))
        assertFalse(ClipMath.sameSong("Intro", "Al", "Intro", "Alan Walker"))
    }
}
