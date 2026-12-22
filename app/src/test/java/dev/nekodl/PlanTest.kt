package dev.nekodl

import org.junit.Assert.*
import org.junit.Test

class PlanTest {
    @Test fun hapticsAreOptIn() {
        assertFalse(Options().haptics)
        assertTrue(Options(haptics = true).copy(quality = Quality.UHD).haptics)
    }

    @Test fun safeComponent() {
        assertEquals("safe name", safeName("../../safe\u0000/name?.."))
        assertEquals("NekoDL", safeName(" .. "))
        assertTrue(safeName("😸".repeat(90)).toByteArray().size <= 160)
        assertEquals("Ana - Song", Template.AUTHOR.baseName("Song","Ana",""))
    }
    @Test fun batchesAreStable() {
        assertEquals(listOf("one", "two"), parseBatch(" one\r\n\ntwo\none "))
    }
    @Test fun originalDirectStreamAndUnavailableSocialQuality() {
        val plan = Preview(Source("https://example.org/media.mp4"), "Clip",
            variants = mapOf("0" to Variant(listOf("file"))))
        assertNotNull(plan.variant(Quality.HD))
        assertNull(plan.copy(source = plan.source.copy(platform = "YouTube")).variant(Quality.HD))
    }
    @Test fun fractionalFrameRatesAndLegacyDefaults() {
        assertTrue(VideoInfo(rates = listOf(29.97, 59.94)).bothRates)
        assertFalse(VideoInfo(rates = listOf(24.0, 60.0)).bothRates)
        assertFalse(VideoInfo().bothRates)
        assertEquals(Quality.MP3, Quality.entries[5])
        assertEquals("2160", Quality.UHD.key)
        assertEquals("1440", Quality.QHD.key)
    }
    @Test fun thumbnailSizingStartsAtOneAndRejectsInvalidBounds() {
        assertEquals(1, previewSample(480, 360))
        assertEquals(2, previewSample(1280, 720))
        assertEquals(4, previewSample(1080, 1920))
        assertTrue(runCatching { previewSample(-1, 0) }.isFailure)
    }

    @Test fun fallbackPicturesUseOnlyTheCanonicalVideoId() {
        val page = Links.parse("https://youtu.be/aBcD-_98765?si=example")!!
        assertEquals("https://i.ytimg.com/vi/aBcD-_98765/hqdefault.jpg", page.youtubePictures()[1])
        assertEquals(3, page.youtubePictures().distinct().size)
        assertTrue(Links.parse("https://example.org/movie.mp4")!!.youtubePictures().isEmpty())
    }
    @Test fun chooseHardwareCodecAtRequestedResolution() {
        val av1 = Variant(listOf("a"), height = 2160, fps = 60.0, codec = "AV1", decoder = Decoder.SOFTWARE)
        val vp9 = av1.copy(codec = "VP9", decoder = Decoder.HARDWARE, fps = 30.0)
        assertEquals(vp9, pickVariant(listOf(av1, vp9)))
        val avc = vp9.copy(codec = "H.264", height = 1080)
        assertEquals(avc, pickVariant(listOf(av1, avc)))
        assertEquals(vp9, pickVariant(listOf(avc, vp9)))
        assertEquals(av1, pickVariant(listOf(av1)))
        assertEquals(avc, pickVariant(listOf(avc, vp9.copy(decoder = Decoder.UNAVAILABLE))))
    }
}
