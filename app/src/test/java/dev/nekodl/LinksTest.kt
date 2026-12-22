package dev.nekodl

import org.junit.Assert.*
import org.junit.Test

class LinksTest {
    @Test fun youtubeVideoAndShorts() {
        val id = "aBcD-_98765"
        listOf(
            "https://youtu.be/$id?si=tracking",
            "https://www.youtube.com/shorts/$id?feature=share",
            "https://m.youtube.com/watch?list=ignore&v=$id&t=12",
            "https://youtube.com/watch?v=$id"
        ).forEach { assertEquals(Source("https://www.youtube.com/watch?v=$id", "YouTube"), Links.parse(it)) }
    }

    @Test fun reelsPostsAndTrackingParameters() {
        val link = Links.fromShare("Shared a Reel\nhttps://www.instagram.com/reel/Foo_456/?igsh=example text")
        assertEquals(Source("https://www.instagram.com/reel/Foo_456/", "Instagram"), Links.parse(link!!))
        assertEquals("https://www.instagram.com/p/test-id/", Links.parse("https://instagram.com/p/test-id/")?.url)
    }

    @Test fun rejectsBadPageUrlsAndCredentials() {
        listOf("https://youtube.com/playlist?list=test", "https://www.instagram.com/name/",
            "http://youtu.be/aBcD-_98765", "https://bad@youtube.com/watch?v=aBcD-_98765",
            "https://youtube.com/watch?v=bad").forEach { assertNull(Links.parse(it)) }
        assertNull(Links.fromShare("Unrelated text"))
    }

    @Test fun noSocialDispatchOnSimilarDomainsOrDirectFiles() {
        val file = "https://video.example/a.mp4?token=abc%2BX&part=1"
        assertEquals(Source(file), Links.parse(file))
        assertNull(Links.parse("https://instagram.com.example/reel/123")?.platform)
    }

    @Test fun canonicalTikTokVideoAndShortShares() {
        val id = "7206382937372134662"
        assertEquals(Source("https://www.tiktok.com/@name.1/video/$id", "TikTok"),
            Links.parse("https://m.tiktok.com/@name.1/video/$id/?_t=tracking"))
        for (host in listOf("vm.tiktok.com", "vt.tiktok.com", "www.tiktok.com/t")) {
            val url = "https://$host/ZTR45GpSF/"
            assertEquals(Source(url, "TikTok"), Links.parse(Links.fromShare("Video $url?_r=1 via TikTok")!!))
        }
        assertEquals("https://www.tiktok.com/share/video/$id", Links.parse("https://m.tiktok.com/v/$id.html")?.url)
        assertNull(Links.parse("https://www.tiktok.com/@name"))
        assertNull(Links.parse("https://www.tiktok.com/@name/video/notanid"))
        assertNull(Links.parse("https://vm.tiktok.com/foo/bar"))
        assertNull(Links.parse("https://tiktok.com.example.org/@name/video/$id")?.platform)
    }

    @Test fun postIndexSurvivesRetryWithoutSigningParameters() {
        val url = "https://www.instagram.com/p/AbcDef/"
        val source = Links.parse(url + "?igsh=tracking&img_index=3")!!
        assertEquals(Source(url, "Instagram", 3), source)
        assertEquals(source, Links.parse(source.queueUrl(url)))
        assertEquals(url + "?img_index=3", source.queueUrl(url))
        assertNull(Links.parse(url + "?img_index=0"))
        assertEquals("https://www.instagram.com/share/p/Abcdef/",
            Links.parse("https://instagram.com/share/p/Abcdef/?igsh=x")?.url)
        val photo = Variant(listOf("https://s.cdninstagram.com/image"))
        val plan = Preview(source, "Photo", variants = mapOf("photo" to photo))
        assertTrue(plan.photo)
        assertSame(photo, plan.variant(Quality.MP3))
        assertSame(photo, plan.variant(Quality.UHD))
        assertFalse(Options().haptics)
    }
}
