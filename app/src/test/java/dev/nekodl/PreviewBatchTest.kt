package dev.nekodl

import org.junit.Assert.*
import org.junit.Test

class PreviewBatchTest {
    private val page = "https://www.instagram.com/p/Test_123/"
    private fun photo(i: Int) = Preview(Source(page, "Instagram", i), "Photo $i",
        variants = mapOf("photo" to Variant(listOf("https://s.cdninstagram.com/$i.jpg"))))
    private val album = (1..4).map(::photo)
    private fun batch(url: String = page) = PreviewBatch.from(listOf(url), listOf(album))

    @Test fun sparseSelectionKeepsItsOwnSlideAndOrder() {
        val selected = batch().set(0, false).set(2, false)
        assertTrue(selected.isPhotoAlbum)
        assertEquals(listOf(2, 4), selected.chosen.map { Links.parse(it.queueUrl)?.slide })
        assertEquals(listOf("Photo 2", "Photo 4"), selected.chosen.map { it.preview.title })
        assertTrue(selected.canQueue(Quality.MP3))
        assertTrue(selected.media.isEmpty())
    }

    @Test fun coversArrivingLateNeverResetSelection() {
        val selected = batch().selectAll(false).set(2, true).withCover(0, "one.jpg").withCover(2, "three.jpg")
        assertEquals("three.jpg", selected.chosen.single().preview.cover)
        assertEquals(3, selected.chosen.single().preview.source.slide)
    }

    @Test fun indexedLinkPreselectsOnlyThatSlide() {
        val selected = batch(page + "?img_index=3&igsh=tracking")
        assertEquals(4, selected.items.size)
        assertEquals(page + "?img_index=3", selected.chosen.single().queueUrl)
        assertTrue(selected.selectAll(true).allSelected)
        assertFalse(selected.selectAll(false).canQueue(Quality.BEST))
        assertFalse(batch(page + "?img_index=8").canQueue(Quality.BEST))
    }

    @Test fun onlyCheckedMediaConstrainQualityAndErrorsAreSkipped() {
        val video = Preview(Source(page, "Instagram", 2), "Video", variants = mapOf(
            "0" to Variant(listOf("https://v.cdninstagram.com/v.mp4"))))
        val error = photo(3).copy(error = Problem.UNAVAILABLE)
        val direct = "https://example.org/v.mp4?t=123"
        val input = PreviewBatch.from(listOf(page, direct), listOf(
            listOf(photo(1), video, error), listOf(Preview(Source(direct), "Clip"))))
        assertEquals(3, input.selectAll(true).chosen.size)
        assertFalse(input.canQueue(Quality.UHD))
        val selected = input.set(1, false)
        assertTrue(selected.canQueue(Quality.UHD))
        assertEquals(listOf(page + "?img_index=1", direct), selected.chosen.map { it.queueUrl })
    }
}
