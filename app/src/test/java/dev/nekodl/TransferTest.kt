package dev.nekodl

import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    @Test fun unknownSizeNeverInventsProgress() {
        val transfer = Transfer(456, -1, 50)
        assertNull(transfer.fraction)
        assertNull(transfer.secondsLeft)
    }

    @Test fun largeFileProgressAndEta() {
        val transfer = Transfer(5_000_000_000, 10_000_000_000, 3_000_000)
        assertEquals(0.5f, transfer.fraction!!, 0.0001f)
        assertEquals(1667L, transfer.secondsLeft!!)
        assertNull(transfer.copy(rate = 0).secondsLeft)
    }

    @Test fun generatedNamesUseOnlyKnownSuffixes() {
        assertEquals("NekoDL-123.mp4", Media.MP4.filename(123))
        assertEquals(mapOf(Media.MP4 to 1, Media.WEBM to 2, Media.M4A to 3,
            Media.MP3 to 4, Media.OPUS to 5, Media.JPEG to 6, Media.PNG to 7, Media.WEBP to 8),
            Media.entries.associateWith { it.code })
        assertEquals(listOf("jpg", "png", "webp"), Media.entries.filter { it.photo }.map { it.suffix })
        Media.entries.forEach {
            assertTrue(it.filename(123).matches(Regex("NekoDL-[0-9]+[.][a-z0-9]+")))
        }
    }

    @Test fun trackTotalsStayUnknownUntilBothLengthsArrive() {
        val pair = TrackProgress()
        assertNull(pair.update(true, Transfer(20, 80, 8)).fraction)
        assertEquals(Transfer(25, 100, 10), pair.update(false, Transfer(5, 20, 2)))
        assertEquals(Transfer(40, 100, 8), pair.update(false, Transfer(20, 20)))
        assertEquals(1f, pair.update(true, Transfer(80, 80)).fraction!!, 0f)
    }
}
